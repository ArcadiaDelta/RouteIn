"""Menyusun jaringan transit dari feed GTFS.

Satu rute GTFS bisa punya banyak perjalanan (trip) per arah. Untuk graf, cukup
satu **varian** per (rute, arah): perjalanan dengan halte terbanyak dipakai
sebagai wakil. ID varian = "{route_id}:{direction_id}", sesuai aturan mesin rute
bahwa `route_id` harus berbeda per arah.
"""

import statistics
from collections import defaultdict
from dataclasses import dataclass

from backend.routing.geo import haversine_km
from backend.routing.models import RAIL_MODES
from scripts.transit.gtfs import SECONDS_PER_MINUTE, GtfsFeed, GtfsRoute, GtfsTrip

# --- Kategori GTFS (route_desc) → moda mesin rute ---
BRT_CATEGORY = "BRT"
MIKROTRANS_CATEGORY = "Mikrotrans"
# Kategori lain (Angkutan Umum Integrasi, Transjabodetabek, Royaltrans, Rusun,
# Bus Wisata) adalah bus di jalan umum → "metrotrans".
GROUP_BUS = "BUS"
GROUP_VAN = "VAN"
GROUP_TRAIN = "TRAIN"

# --- Asumsi (data GTFS tidak lengkap) ---
# Jarak jalan antarhalte ≈ garis lurus × 1,2 (tahap 1; tahap berikutnya dari shapes).
BUS_ROAD_FACTOR = 1.2
# Segmen dengan jadwal 0 menit (jam tiba sama) dianggap 0,5 menit.
MIN_SEGMENT_MIN = 0.5
# Headway bila rute tidak punya frequencies.txt.
DEFAULT_HEADWAY_MIN = {"brt": 10.0, "metrotrans": 20.0, "mikrotrans": 15.0}
# Tarif bila rute tidak punya fare_rules.txt.
DEFAULT_FARE_IDR = 3_500
METERS_PER_KM = 1000


def route_mode(route: GtfsRoute) -> str:
    """Moda mesin rute untuk satu rute GTFS."""
    if route.category == BRT_CATEGORY:
        return "brt"
    if route.category == MIKROTRANS_CATEGORY:
        return "mikrotrans"
    return "metrotrans"


def route_group(mode: str) -> str:
    """Kelompok tampilan aplikasi (Blueprint §2.1): TRAIN, BUS, atau VAN."""
    if mode in RAIL_MODES:
        return GROUP_TRAIN
    return GROUP_VAN if mode == "mikrotrans" else GROUP_BUS


@dataclass(frozen=True)
class RouteVariant:
    """Satu rute pada satu arah, diwakili satu perjalanan."""

    variant_id: str
    route: GtfsRoute
    mode: str
    trip: GtfsTrip
    stop_ids: tuple[str, ...]
    arrivals_s: tuple[int, ...]
    headway_min: float
    fare_idr: int


@dataclass(frozen=True)
class Segment:
    """Satu ruas antar-halte berurutan pada satu varian rute."""

    variant_id: str
    mode: str
    from_stop: str
    to_stop: str
    distance_km: float
    travel_min: float
    headway_min: float
    fare_idr: int


def _representative_trips(feed: GtfsFeed) -> dict[tuple[str, int], GtfsTrip]:
    """Untuk tiap (rute, arah), pilih perjalanan dengan halte terbanyak.

    Bila jumlah halte sama, pilih trip_id terkecil supaya hasilnya selalu sama.
    """
    best: dict[tuple[str, int], GtfsTrip] = {}
    for trip in sorted(feed.trips.values(), key=lambda t: t.trip_id):
        stop_count = len(feed.stop_times.get(trip.trip_id, []))
        if stop_count < 2:
            continue
        key = (trip.route_id, trip.direction_id)
        current = best.get(key)
        if current is None or stop_count > len(feed.stop_times[current.trip_id]):
            best[key] = trip
    return best


def _route_trips(feed: GtfsFeed, route_id: str) -> list[GtfsTrip]:
    return [trip for trip in feed.trips.values() if trip.route_id == route_id]


def route_headway_min(feed: GtfsFeed, route_id: str, mode: str) -> float:
    """Median headway semua perjalanan rute ini (menit), atau nilai default."""
    values = [
        frequency.headway_s
        for trip in _route_trips(feed, route_id)
        for frequency in feed.frequencies.get(trip.trip_id, [])
    ]
    if not values:
        return DEFAULT_HEADWAY_MIN[mode]
    return statistics.median(values) / SECONDS_PER_MINUTE


def route_operating_window_s(feed: GtfsFeed, route_id: str) -> tuple[int, int] | None:
    """(mulai, selesai) operasi rute dalam detik sejak tengah malam.

    Diambil dari frequencies.txt; bila tidak ada, dari jam tiba di stop_times.
    """
    starts, ends = [], []
    for trip in _route_trips(feed, route_id):
        for frequency in feed.frequencies.get(trip.trip_id, []):
            starts.append(frequency.start_s)
            ends.append(frequency.end_s)
        times = feed.stop_times.get(trip.trip_id, [])
        if times:
            starts.append(times[0].arrival_s)
            ends.append(times[-1].arrival_s)
    if not starts:
        return None
    return min(starts), max(ends)


def build_variants(feed: GtfsFeed) -> list[RouteVariant]:
    """Semua varian rute yang punya rute GTFS valid dan minimal 2 halte."""
    variants = []
    for (route_id, direction), trip in sorted(_representative_trips(feed).items()):
        route = feed.routes.get(route_id)
        if route is None:
            continue
        mode = route_mode(route)
        # Abaikan halte yang tidak ada di stops.txt (data rusak).
        times = [t for t in feed.stop_times[trip.trip_id] if t.stop_id in feed.stops]
        if len(times) < 2:
            continue
        variants.append(
            RouteVariant(
                variant_id=f"{route_id}:{direction}",
                route=route,
                mode=mode,
                trip=trip,
                stop_ids=tuple(t.stop_id for t in times),
                arrivals_s=tuple(t.arrival_s for t in times),
                headway_min=route_headway_min(feed, route_id, mode),
                fare_idr=feed.route_fares_idr.get(route_id, DEFAULT_FARE_IDR),
            )
        )
    return variants


def _stop_distance_km(feed: GtfsFeed, from_id: str, to_id: str) -> float:
    a, b = feed.stops[from_id], feed.stops[to_id]
    return haversine_km(a.lat, a.lon, b.lat, b.lon)


def build_segments(feed: GtfsFeed, variants: list[RouteVariant]) -> list[Segment]:
    """Ruas antar-halte berurutan untuk semua varian.

    Durasi dari selisih jam tiba di jadwal; jarak dari garis lurus × faktor jalan.
    Halte yang sama berturut-turut (data ganda) dilewati.
    """
    segments = []
    for variant in variants:
        stops, arrivals = variant.stop_ids, variant.arrivals_s
        for index in range(len(stops) - 1):
            from_stop, to_stop = stops[index], stops[index + 1]
            if from_stop == to_stop:
                continue
            minutes = (arrivals[index + 1] - arrivals[index]) / SECONDS_PER_MINUTE
            distance = _stop_distance_km(feed, from_stop, to_stop) * BUS_ROAD_FACTOR
            segments.append(
                Segment(
                    variant_id=variant.variant_id,
                    mode=variant.mode,
                    from_stop=from_stop,
                    to_stop=to_stop,
                    distance_km=distance,
                    travel_min=max(minutes, MIN_SEGMENT_MIN),
                    headway_min=variant.headway_min,
                    fare_idr=variant.fare_idr,
                )
            )
    return segments


def used_stop_ids(variants: list[RouteVariant]) -> list[str]:
    """Halte yang dilewati minimal satu varian, terurut."""
    return sorted({stop_id for v in variants for stop_id in v.stop_ids})


def serving_variants(variants: list[RouteVariant]) -> dict[str, list[str]]:
    """Untuk setiap halte: ID varian yang berhenti di sana."""
    serving: dict[str, set[str]] = defaultdict(set)
    for variant in variants:
        for stop_id in variant.stop_ids:
            serving[stop_id].add(variant.variant_id)
    return {stop_id: sorted(ids) for stop_id, ids in serving.items()}


def variant_geometry(
    feed: GtfsFeed, variant: RouteVariant
) -> list[tuple[float, float]]:
    """Titik (lat, lon) jalur varian: dari shapes bila ada, kalau tidak dari halte."""
    shape_id = variant.trip.shape_id
    if shape_id and len(feed.shapes.get(shape_id, [])) >= 2:
        return feed.shapes[shape_id]
    return [(feed.stops[s].lat, feed.stops[s].lon) for s in variant.stop_ids]


def distance_m(distance_km: float) -> int:
    """km → meter (bilangan bulat), untuk kolom `distanceMeters` di database."""
    return round(distance_km * METERS_PER_KM)
