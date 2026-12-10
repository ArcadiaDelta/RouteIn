"""Membangun graf transit dari data stops dan route_segments."""

import heapq
import json
from collections import defaultdict
from dataclasses import dataclass
from pathlib import Path
from typing import Protocol

from backend.routing.geo import find_close_pairs
from backend.routing.models import RAIL_MODES, WALK, Edge, Stop

MAX_WALK_TRANSFER_KM = 0.4
WALK_SPEED_KMH = 4.5
MINUTES_PER_HOUR = 60


@dataclass(frozen=True)
class RailDistance:
    """Jarak terpendek antara dua stasiun dalam satu sistem rel."""

    km: float
    stations: int  # jumlah ruas antarstasiun yang dilewati (untuk tarif MRT)


# rail_between[sistem][tap_in][tap_out] = RailDistance terpendek.
RailTables = dict[str, dict[str, dict[str, RailDistance]]]


@dataclass
class TransitGraph:
    """Graf berarah dalam bentuk adjacency list.

    `edges_from[stop_id]` = daftar semua edge yang keluar dari halte itu.
    `rail_between` = tabel jarak terpendek antarstasiun per sistem rel
    (KRL, MRT, LRT), untuk tarif yang dihitung saat tap-out.
    """

    stops: dict[str, Stop]
    edges_from: dict[str, list[Edge]]
    rail_between: RailTables

    def has_stop(self, stop_id: str) -> bool:
        """True bila halte `stop_id` ada di graf."""
        return stop_id in self.stops

    def outgoing(self, stop_id: str) -> list[Edge]:
        """Semua edge yang keluar dari `stop_id` (kosong bila tidak ada)."""
        return self.edges_from.get(stop_id, [])


class SearchGraph(Protocol):
    """Apa pun yang bisa ditelusuri Dijkstra: cukup punya `has_stop` dan `outgoing`.

    `TransitGraph` memenuhinya, begitu juga `RequestGraph` di planner.py
    (graf dasar + node virtual titik awal/tujuan).
    """

    def has_stop(self, stop_id: str) -> bool: ...

    def outgoing(self, stop_id: str) -> list[Edge]: ...


def walk_minutes(distance_km: float, speed_kmh: float = WALK_SPEED_KMH) -> float:
    """Waktu jalan kaki (menit) untuk jarak `distance_km`."""
    return distance_km / speed_kmh * MINUTES_PER_HOUR


def parse_operating_hours(text: str | None) -> tuple[int, int] | None:
    """'05:00-22:00' → (300, 1320) menit sejak 00.00; kosong/None → None.

    Selesai < mulai berarti melewati tengah malam (mis. '05:00-00:30').
    """
    if not text:
        return None
    start, end = text.split("-")
    return _minute_of_day(start), _minute_of_day(end)


def _minute_of_day(text: str) -> int:
    hours, minutes = text.strip().split(":")
    return int(hours) * MINUTES_PER_HOUR + int(minutes)


def load_network(path: Path) -> tuple[list[Stop], list[Edge]]:
    """Baca file JSON berisi `stops` dan `route_segments`.

    Format masih sementara (belum final dengan Anggota 1). Setiap segmen
    dianggap **satu arah**; arah sebaliknya harus ditulis sebagai segmen sendiri.
    """
    with path.open(encoding="utf-8") as file:
        raw = json.load(file)

    stops = [
        Stop(
            id=item["id"],
            name=item["name"],
            lat=item["lat"],
            lon=item["lon"],
            modes=tuple(item.get("modes", [])),
            covered_hub=item.get("covered_hub"),
        )
        for item in raw["stops"]
    ]
    segments = [
        Edge(
            from_stop=item["from_stop"],
            to_stop=item["to_stop"],
            mode=item["mode"],
            route_id=item["route_id"],
            distance_km=item["distance_km"],
            travel_min=item["travel_min"],
            headway_min=item["headway_min"],
            fare_idr=item.get("fare_idr"),  # opsional; data lama tidak punya
            service_window=parse_operating_hours(item.get("operating_hours")),
        )
        for item in raw["route_segments"]
    ]
    return stops, segments


def is_covered_walk(a: Stop, b: Stop) -> bool:
    """Jalan kaki beratap bila kedua halte di simpul beratap yang sama."""
    return a.covered_hub is not None and a.covered_hub == b.covered_hub


def build_walk_edges(stops: list[Stop], max_km: float) -> list[Edge]:
    """Buat edge jalan kaki dua arah untuk setiap pasangan halte berjarak <= `max_km`."""
    edges = []
    for a, b, distance in find_close_pairs(stops, max_km):
        minutes = walk_minutes(distance)
        covered = is_covered_walk(a, b)
        edges.append(Edge(a.id, b.id, WALK, None, distance, minutes, covered=covered))
        edges.append(Edge(b.id, a.id, WALK, None, distance, minutes, covered=covered))
    return edges


def _rail_distances_from(
    source: str, adjacency: dict[str, list[tuple[str, float]]]
) -> dict[str, RailDistance]:
    """Jarak terpendek dari `source` ke semua stasiun yang terjangkau.

    Dijkstra versi paling sederhana: state = stasiun saja, bobot = km.
    Jumlah ruas antarstasiun ikut dicatat di sepanjang jalur terpendek itu.
    """
    best = {source: RailDistance(0.0, 0)}
    queue = [(0.0, source)]
    while queue:
        distance, stop_id = heapq.heappop(queue)
        if distance > best[stop_id].km:
            continue  # entri usang
        stations = best[stop_id].stations
        for next_stop, km in adjacency.get(stop_id, []):
            new_distance = distance + km
            current = best.get(next_stop)
            if current is None or new_distance < current.km:
                best[next_stop] = RailDistance(new_distance, stations + 1)
                heapq.heappush(queue, (new_distance, next_stop))
    return best


def build_rail_tables(segments: list[Edge]) -> RailTables:
    """Tabel jarak terpendek per sistem rel, dari setiap stasiun tempat orang naik.

    Dihitung sekali saat graf dibangun (jumlah stasiun rel hanya ratusan).
    """
    adjacency: dict[str, dict[str, list[tuple[str, float]]]] = defaultdict(
        lambda: defaultdict(list)
    )
    for segment in segments:
        if segment.mode in RAIL_MODES:
            adjacency[segment.mode][segment.from_stop].append(
                (segment.to_stop, segment.distance_km)
            )
    return {
        system: {source: _rail_distances_from(source, links) for source in links}
        for system, links in adjacency.items()
    }


def build_graph(
    stops: list[Stop],
    segments: list[Edge],
    max_walk_km: float = MAX_WALK_TRANSFER_KM,
) -> TransitGraph:
    """Gabungkan halte, segmen kendaraan, dan transfer jalan kaki menjadi satu graf.

    Graf ini cukup dibangun sekali lalu dipakai ulang untuk semua request.
    """
    stops_by_id = {stop.id: stop for stop in stops}
    for segment in segments:
        for stop_id in (segment.from_stop, segment.to_stop):
            if stop_id not in stops_by_id:
                raise ValueError(
                    f"Segmen {segment.route_id} memakai halte {stop_id!r} yang tidak ada"
                )

    edges_from: dict[str, list[Edge]] = defaultdict(list)
    for edge in segments + build_walk_edges(stops, max_walk_km):
        edges_from[edge.from_stop].append(edge)

    return TransitGraph(
        stops=stops_by_id,
        edges_from=dict(edges_from),
        rail_between=build_rail_tables(segments),
    )
