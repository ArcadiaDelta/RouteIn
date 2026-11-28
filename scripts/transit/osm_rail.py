"""Data kereta (KRL, MRT, LRT) dari OpenStreetMap lewat Overpass API.

OSM menyimpan setiap jalur kereta sebagai *relation* dengan anggota berurutan:
- node berperan "stop" / "stop_entry_only" / "stop_exit_only" = stasiun, urut;
- way tanpa peran = potongan rel yang dilewati, juga urut.

OSM **tidak punya jadwal**, jadi waktu tempuh dan headway memakai asumsi
(konstanta di bawah). Hasilnya diubah ke struktur yang sama dengan data GTFS
(`GtfsStop`, `GtfsRoute`, `RouteVariant`, `Segment`) supaya bisa ditulis oleh
`writers.py` bersama data Transjakarta.
"""

import itertools
import json
import math
import re
import time
from dataclasses import dataclass
from pathlib import Path
from typing import Any

import httpx

from backend.routing.geo import haversine_km
from scripts.transit.gtfs import (
    SECONDS_PER_MINUTE,
    GtfsRoute,
    GtfsStop,
    GtfsTrip,
    LatLon,
)
from scripts.transit.network import RouteVariant, Segment

OVERPASS_URL = "https://overpass-api.de/api/interpreter"
# Kotak wilayah Jabodetabek (selatan, barat, utara, timur), sama dengan Blueprint.
BBOX = (-6.68, 106.10, -6.04, 107.25)
OVERPASS_TIMEOUT_SECONDS = 300.0
# Server Overpass publik sering penuh: coba lagi setelah jeda yang makin panjang.
RETRY_WAITS_SECONDS = (0, 30, 60, 120)
USER_AGENT = "RouteIn-student-project/0.1"

# network (tag OSM) → moda mesin rute
NETWORK_MODES = {
    "KAI Commuter": "krl",
    "MRT Jakarta": "mrt",
    "Jabodebek LRT": "lrt",
    "LRT Jakarta": "lrt_jakarta",
}
MODE_PREFIX = {"krl": "KRL", "mrt": "MRT", "lrt": "LRT", "lrt_jakarta": "LRTJ"}
MODE_CATEGORY = {
    "krl": "KRL Commuter Line",
    "mrt": "MRT Jakarta",
    "lrt": "LRT Jabodebek",
    "lrt_jakarta": "LRT Jakarta",
}
# MRT East–West (ref TB) ada di OSM tetapi diasumsikan belum beroperasi.
EXCLUDED_ROUTES = frozenset({("MRT Jakarta", "TB")})
STOP_ROLES = frozenset({"stop", "stop_entry_only", "stop_exit_only"})

# --- Penggabungan stasiun ---
# Titik berhenti satu moda dianggap satu stasiun bila berjarak ≤ 300 m (tiap arah
# punya titik sendiri di rel yang berbeda), atau bernama sama dan berjarak ≤ 1 km
# (stasiun besar dengan peron panjang, mis. Tanah Abang dan Bekasi ±330 m).
STATION_MERGE_KM = 0.3
SAME_NAME_MERGE_KM = 1.0

# --- Asumsi karena OSM tidak punya jadwal ---
# Panjang rel sedikit lebih panjang dari garis lurus antarstasiun.
RAIL_TRACK_FACTOR = 1.1
# Kecepatan rata-rata termasuk waktu berhenti di stasiun.
AVG_SPEED_KMH = {"krl": 40.0, "mrt": 35.0, "lrt": 35.0, "lrt_jakarta": 30.0}
HEADWAY_MIN = {"krl": 10.0, "mrt": 5.0, "lrt": 10.0, "lrt_jakarta": 10.0}
# Hanya informasi untuk kolom `baseFareIdr`; tarif kereta dihitung mesin rute.
BASE_FARE_IDR = {"krl": 3_000, "mrt": 3_000, "lrt": 5_000, "lrt_jakarta": 5_000}
# Sebagian relasi memakai nama warna, bukan kode hex.
COLOR_NAMES = {
    "blue": "#0072BC",
    "green": "#00A650",
    "pink": "#F06EAA",
    "brown": "#8B5A2B",
    "red": "#ED1C24",
}
DEFAULT_COLOR = "#94A3B8"
MINUTES_PER_HOUR = 60


@dataclass(frozen=True)
class OsmStop:
    name: str
    lat: float
    lon: float


@dataclass(frozen=True)
class OsmRoute:
    """Satu relasi rute kereta dari OSM (satu arah, satu pola perhentian)."""

    relation_id: int
    mode: str
    ref: str
    name: str
    color: str
    stops: tuple[OsmStop, ...]
    track: tuple[LatLon, ...]


@dataclass
class RailData:
    """Data kereta dalam struktur yang sama dengan data GTFS."""

    stops: dict[str, GtfsStop]
    routes: dict[str, GtfsRoute]
    shapes: dict[str, list[LatLon]]
    variants: list[RouteVariant]
    segments: list[Segment]


# --- Unduh ---


def build_overpass_query() -> str:
    """Query Overpass: semua relasi kereta komuter di Jabodetabek + anggotanya."""
    south, west, north, east = BBOX
    networks = "|".join(NETWORK_MODES)
    return (
        "[out:json][timeout:180];"
        'relation["type"="route"]["route"~"^(train|subway|light_rail)$"]'
        f'["network"~"^({networks})$"]({south},{west},{north},{east});'
        "out body;>;out body qt;"
    )


def download_osm_rail(path: Path) -> None:
    """Unduh data kereta dari Overpass dan simpan sebagai JSON (dengan coba ulang)."""
    last_error = "tidak diketahui"
    for wait in RETRY_WAITS_SECONDS:
        time.sleep(wait)
        try:
            response = httpx.post(
                OVERPASS_URL,
                data={"data": build_overpass_query()},
                headers={"User-Agent": USER_AGENT},
                timeout=OVERPASS_TIMEOUT_SECONDS,
            )
            response.raise_for_status()
            content = response.json()  # gagal bila respons terpotong / bukan JSON
        except (httpx.HTTPError, ValueError) as error:
            last_error = str(error)
            print(f"Overpass gagal ({last_error}); coba lagi...")
            continue
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(content), encoding="utf-8")
        print(f"Data OSM kereta disimpan: {path}")
        return
    raise RuntimeError(f"Overpass tetap gagal setelah beberapa kali coba: {last_error}")


def load_osm_rail(path: Path) -> dict[str, Any]:
    """Baca file JSON hasil `download_osm_rail`."""
    return json.loads(path.read_text(encoding="utf-8"))


# --- Membaca relasi ---


def normalize_color(value: str) -> str:
    """'#ec2329' / 'blue' / '' → '#RRGGBB'."""
    value = value.strip()
    if value.lower() in COLOR_NAMES:
        return COLOR_NAMES[value.lower()]
    if re.fullmatch(r"#?[0-9a-fA-F]{6}", value):
        return "#" + value.lstrip("#").upper()
    return DEFAULT_COLOR


def stitch_ways(ways: list[list[LatLon]]) -> list[LatLon]:
    """Sambung potongan rel menjadi satu garis, membalik potongan bila perlu.

    Potongan di relasi OSM sudah urut, tetapi arah gambarnya bisa terbalik.
    Untuk tiap potongan baru: kalau ujung belakangnya yang menyambung, balik dulu.
    Kalau potongan pertama yang terbalik, seluruh garis dibalik saat menyambung
    potongan kedua. Kalau tidak ada yang menyambung (data bolong), tetap disambung.
    """
    line: list[LatLon] = []
    for way in ways:
        if not way:
            continue
        if not line:
            line = list(way)
            continue
        if way[0] == line[-1]:
            line.extend(way[1:])
        elif way[-1] == line[-1]:
            line.extend(reversed(way[:-1]))
        elif way[0] == line[0] or way[-1] == line[0]:
            line.reverse()  # potongan sebelumnya ternyata terbalik
            line.extend(way[1:] if way[0] == line[-1] else reversed(way[:-1]))
        else:
            line.extend(way)
    return line


def parse_routes(raw: dict[str, Any]) -> list[OsmRoute]:
    """Ubah respons Overpass menjadi daftar `OsmRoute`."""
    elements = raw["elements"]
    nodes = {e["id"]: e for e in elements if e["type"] == "node"}
    ways = {e["id"]: e for e in elements if e["type"] == "way"}

    routes = []
    for relation in (e for e in elements if e["type"] == "relation"):
        tags = relation.get("tags", {})
        network = tags.get("network", "")
        if network not in NETWORK_MODES:
            continue
        if (network, tags.get("ref", "")) in EXCLUDED_ROUTES:
            continue

        stops, track_ways = [], []
        for member in relation["members"]:
            if member["role"] in STOP_ROLES and member["type"] == "node":
                node = nodes.get(member["ref"])
                if node is not None:
                    name = node.get("tags", {}).get("name", "").strip()
                    stops.append(OsmStop(name, node["lat"], node["lon"]))
            elif member["role"] == "" and member["type"] == "way":
                way = ways.get(member["ref"])
                if way is not None:
                    points = [
                        (nodes[n]["lat"], nodes[n]["lon"])
                        for n in way["nodes"]
                        if n in nodes
                    ]
                    track_ways.append(points)

        routes.append(
            OsmRoute(
                relation_id=relation["id"],
                mode=NETWORK_MODES[network],
                ref=tags.get("ref", "").strip() or str(relation["id"]),
                name=tags.get("name", "").strip(),
                color=normalize_color(tags.get("colour", "")),
                stops=tuple(stops),
                track=tuple(stitch_ways(track_ways)),
            )
        )
    return sorted(routes, key=lambda r: r.relation_id)


# --- Stasiun ---


def _slug(name: str) -> str:
    """'Tanah Abang' → 'TANAH-ABANG'."""
    return re.sub(r"[^A-Z0-9]+", "-", name.upper()).strip("-") or "STASIUN"


@dataclass
class _StationCluster:
    station_id: str
    name: str
    points: list[tuple[float, float]]

    def center(self) -> tuple[float, float]:
        lats = [p[0] for p in self.points]
        lons = [p[1] for p in self.points]
        return sum(lats) / len(lats), sum(lons) / len(lons)


def assign_stations(routes: list[OsmRoute]) -> dict[tuple[int, int], _StationCluster]:
    """Gabungkan titik berhenti satu moda yang berdekatan menjadi satu stasiun.

    Kembalian: (relation_id, indeks stop) → cluster stasiun.
    Ganti jalur di stasiun yang sama (mis. Manggarai) jadi tidak perlu jalan kaki,
    dan tarif KRL tetap satu perjalanan.
    """
    clusters: dict[str, list[_StationCluster]] = {mode: [] for mode in MODE_PREFIX}
    used_ids: set[str] = set()
    assignment = {}
    for route in routes:
        for index, stop in enumerate(route.stops):
            cluster = _nearest_cluster(clusters[route.mode], stop)
            if cluster is None:
                cluster = _new_cluster(route.mode, stop, used_ids)
                clusters[route.mode].append(cluster)
            cluster.points.append((stop.lat, stop.lon))
            assignment[(route.relation_id, index)] = cluster
    return assignment


def _nearest_cluster(
    clusters: list[_StationCluster], stop: OsmStop
) -> _StationCluster | None:
    best, best_km = None, math.inf
    for cluster in clusters:
        lat, lon = cluster.center()
        distance = haversine_km(lat, lon, stop.lat, stop.lon)
        same_name = _normalize_name(cluster.name) == _normalize_name(stop.name)
        limit = SAME_NAME_MERGE_KM if same_name else STATION_MERGE_KM
        if distance <= limit and distance < best_km:
            best, best_km = cluster, distance
    return best


def _normalize_name(name: str) -> str:
    """Nama untuk dibandingkan: huruf kecil, tanpa spasi berlebih."""
    return " ".join(name.lower().split())


def _new_cluster(mode: str, stop: OsmStop, used_ids: set[str]) -> _StationCluster:
    base = f"{MODE_PREFIX[mode]}-{_slug(stop.name)}"
    station_id, counter = base, 2
    while station_id in used_ids:  # nama sama tetapi tempat berbeda
        station_id, counter = f"{base}-{counter}", counter + 1
    used_ids.add(station_id)
    return _StationCluster(station_id, stop.name or station_id, [])


# --- Varian dan segmen ---


def _station_sequence(
    route: OsmRoute, assignment: dict[tuple[int, int], _StationCluster]
) -> list[str]:
    """Urutan ID stasiun satu relasi, tanpa stasiun sama berturut-turut."""
    sequence: list[str] = []
    for index in range(len(route.stops)):
        station_id = assignment[(route.relation_id, index)].station_id
        if not sequence or sequence[-1] != station_id:
            sequence.append(station_id)
    return sequence


def build_rail_data(raw: dict[str, Any]) -> RailData:
    """Olah respons Overpass menjadi stasiun, rute, varian, dan segmen."""
    routes = parse_routes(raw)
    assignment = assign_stations(routes)

    stops: dict[str, GtfsStop] = {}
    for cluster in assignment.values():
        if cluster.station_id in stops:
            continue
        lat, lon = cluster.center()
        stops[cluster.station_id] = GtfsStop(
            cluster.station_id, cluster.name, lat, lon, True, None
        )

    data = RailData(stops=stops, routes={}, shapes={}, variants=[], segments=[])
    seen_sequences: set[tuple[str, ...]] = set()
    for route in routes:
        sequence = _station_sequence(route, assignment)
        if len(sequence) < 2 or tuple(sequence) in seen_sequences:
            continue  # terlalu pendek, atau pola yang sama sudah ada
        seen_sequences.add(tuple(sequence))
        _add_variant(data, route, sequence)
    return data


def _add_variant(data: RailData, route: OsmRoute, sequence: list[str]) -> None:
    prefix = MODE_PREFIX[route.mode]
    route_id = f"{prefix}-{route.ref}"
    variant_id = f"{route_id}:{route.relation_id}"
    shape_id = f"osm-{route.relation_id}"

    gtfs_route = data.routes.setdefault(
        route_id,
        GtfsRoute(
            route_id=route_id,
            short_name=route.ref,
            long_name=route.name,
            category=MODE_CATEGORY[route.mode],
            color=route.color,
            text_color="#FFFFFF",
        ),
    )
    if len(route.track) >= 2:
        data.shapes[shape_id] = list(route.track)

    speed, headway = AVG_SPEED_KMH[route.mode], HEADWAY_MIN[route.mode]
    arrivals, elapsed_s = [0], 0
    for from_id, to_id in itertools.pairwise(sequence):
        a, b = data.stops[from_id], data.stops[to_id]
        distance = haversine_km(a.lat, a.lon, b.lat, b.lon) * RAIL_TRACK_FACTOR
        minutes = distance / speed * MINUTES_PER_HOUR
        data.segments.append(
            Segment(
                variant_id=variant_id,
                mode=route.mode,
                from_stop=from_id,
                to_stop=to_id,
                distance_km=distance,
                travel_min=minutes,
                headway_min=headway,
                fare_idr=BASE_FARE_IDR[route.mode],
            )
        )
        elapsed_s += round(minutes * SECONDS_PER_MINUTE)
        arrivals.append(elapsed_s)

    data.variants.append(
        RouteVariant(
            variant_id=variant_id,
            route=gtfs_route,
            mode=route.mode,
            trip=GtfsTrip(f"osm-{route.relation_id}", route_id, 0, shape_id),
            stop_ids=tuple(sequence),
            arrivals_s=tuple(arrivals),
            headway_min=headway,
            fare_idr=BASE_FARE_IDR[route.mode],
        )
    )
