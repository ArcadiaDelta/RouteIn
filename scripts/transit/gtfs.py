"""Membaca feed GTFS (file zip berisi beberapa CSV) menjadi dataclass Python.

GTFS (General Transit Feed Specification) adalah format standar data jadwal
angkutan umum. File yang dipakai di sini:
- routes.txt       daftar rute (kode, nama, kategori, warna)
- stops.txt        halte/peron dan koordinatnya
- trips.txt        perjalanan per rute dan arahnya
- stop_times.txt   urutan halte + jam tiba per perjalanan
- frequencies.txt  headway (selang kedatangan) per perjalanan
- shapes.txt       bentuk jalur (titik-titik koordinat)
- fare_*.txt       tarif per rute
"""

import csv
import io
import zipfile
from collections import defaultdict
from dataclasses import dataclass, field
from pathlib import Path

SECONDS_PER_HOUR = 3600
SECONDS_PER_MINUTE = 60

LatLon = tuple[float, float]


@dataclass(frozen=True)
class GtfsRoute:
    route_id: str
    short_name: str
    long_name: str
    category: str  # kolom route_desc, mis. "BRT", "Mikrotrans", "Royaltrans"
    color: str  # "#RRGGBB"
    text_color: str


@dataclass(frozen=True)
class GtfsStop:
    stop_id: str
    name: str
    lat: float
    lon: float
    is_station: bool  # location_type == 1: stasiun induk yang punya beberapa peron
    parent_station: str | None


@dataclass(frozen=True)
class GtfsTrip:
    trip_id: str
    route_id: str
    direction_id: int
    shape_id: str | None


@dataclass(frozen=True)
class StopTime:
    stop_id: str
    sequence: int
    arrival_s: int  # detik sejak tengah malam (boleh > 24 jam)


@dataclass(frozen=True)
class Frequency:
    """Selang waktu operasi dengan headway tetap (frequencies.txt)."""

    start_s: int
    end_s: int
    headway_s: int


@dataclass
class GtfsFeed:
    """Isi feed GTFS yang sudah dibaca. Daftar per perjalanan sudah terurut."""

    routes: dict[str, GtfsRoute]
    stops: dict[str, GtfsStop]
    trips: dict[str, GtfsTrip]
    stop_times: dict[str, list[StopTime]]
    shapes: dict[str, list[LatLon]]
    frequencies: dict[str, list[Frequency]] = field(default_factory=dict)  # per trip
    route_fares_idr: dict[str, int] = field(default_factory=dict)  # per route_id


def parse_gtfs_time(text: str) -> int:
    """'25:10:30' → detik sejak tengah malam. GTFS mengizinkan jam > 24."""
    hours, minutes, seconds = (int(part) for part in text.strip().split(":"))
    return hours * SECONDS_PER_HOUR + minutes * SECONDS_PER_MINUTE + seconds


def _normalize_color(value: str) -> str:
    """'ffb6db' → '#FFB6DB'. Warna kosong menjadi abu-abu."""
    value = value.strip().lstrip("#")
    return f"#{value.upper()}" if value else "#94A3B8"


def _read_csv(archive: zipfile.ZipFile, name: str) -> list[dict[str, str]]:
    """Baca satu CSV dari zip. File opsional yang tidak ada → daftar kosong."""
    if name not in archive.namelist():
        return []
    with archive.open(name) as raw:
        text = io.TextIOWrapper(raw, encoding="utf-8-sig")
        return list(csv.DictReader(text))


def _read_routes(archive: zipfile.ZipFile) -> dict[str, GtfsRoute]:
    return {
        row["route_id"]: GtfsRoute(
            route_id=row["route_id"],
            short_name=row.get("route_short_name", "").strip(),
            long_name=row.get("route_long_name", "").strip(),
            category=row.get("route_desc", "").strip(),
            color=_normalize_color(row.get("route_color", "")),
            text_color=_normalize_color(row.get("route_text_color", "")),
        )
        for row in _read_csv(archive, "routes.txt")
    }


def _read_stops(archive: zipfile.ZipFile) -> dict[str, GtfsStop]:
    return {
        row["stop_id"]: GtfsStop(
            stop_id=row["stop_id"],
            name=row.get("stop_name", "").strip(),
            lat=float(row["stop_lat"]),
            lon=float(row["stop_lon"]),
            is_station=row.get("location_type", "").strip() == "1",
            parent_station=row.get("parent_station", "").strip() or None,
        )
        for row in _read_csv(archive, "stops.txt")
    }


def _read_trips(archive: zipfile.ZipFile) -> dict[str, GtfsTrip]:
    return {
        row["trip_id"]: GtfsTrip(
            trip_id=row["trip_id"],
            route_id=row["route_id"],
            direction_id=int(row.get("direction_id") or 0),
            shape_id=row.get("shape_id", "").strip() or None,
        )
        for row in _read_csv(archive, "trips.txt")
    }


def _read_stop_times(archive: zipfile.ZipFile) -> dict[str, list[StopTime]]:
    by_trip: dict[str, list[StopTime]] = defaultdict(list)
    for row in _read_csv(archive, "stop_times.txt"):
        by_trip[row["trip_id"]].append(
            StopTime(
                stop_id=row["stop_id"],
                sequence=int(row["stop_sequence"]),
                arrival_s=parse_gtfs_time(row["arrival_time"]),
            )
        )
    return {
        trip_id: sorted(times, key=lambda t: t.sequence)
        for trip_id, times in by_trip.items()
    }


def _read_shapes(archive: zipfile.ZipFile) -> dict[str, list[LatLon]]:
    points: dict[str, list[tuple[int, LatLon]]] = defaultdict(list)
    for row in _read_csv(archive, "shapes.txt"):
        point = (float(row["shape_pt_lat"]), float(row["shape_pt_lon"]))
        points[row["shape_id"]].append((int(row["shape_pt_sequence"]), point))
    return {
        shape_id: [point for _, point in sorted(items)]
        for shape_id, items in points.items()
    }


def _read_frequencies(archive: zipfile.ZipFile) -> dict[str, list[Frequency]]:
    frequencies: dict[str, list[Frequency]] = defaultdict(list)
    for row in _read_csv(archive, "frequencies.txt"):
        frequencies[row["trip_id"]].append(
            Frequency(
                start_s=parse_gtfs_time(row["start_time"]),
                end_s=parse_gtfs_time(row["end_time"]),
                headway_s=int(row["headway_secs"]),
            )
        )
    return dict(frequencies)


def _read_route_fares(archive: zipfile.ZipFile) -> dict[str, int]:
    """Tarif per rute dari fare_rules.txt + fare_attributes.txt."""
    prices = {
        row["fare_id"]: int(float(row["price"]))
        for row in _read_csv(archive, "fare_attributes.txt")
    }
    fares = {}
    for row in _read_csv(archive, "fare_rules.txt"):
        route_id = row.get("route_id", "").strip()
        if route_id and row["fare_id"] in prices:
            fares[route_id] = prices[row["fare_id"]]
    return fares


def read_feed(path: Path) -> GtfsFeed:
    """Baca seluruh feed GTFS dari file zip."""
    with zipfile.ZipFile(path) as archive:
        return GtfsFeed(
            routes=_read_routes(archive),
            stops=_read_stops(archive),
            trips=_read_trips(archive),
            stop_times=_read_stop_times(archive),
            shapes=_read_shapes(archive),
            frequencies=_read_frequencies(archive),
            route_fares_idr=_read_route_fares(archive),
        )
