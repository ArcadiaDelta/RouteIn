"""Menulis hasil olahan ke tiga bentuk keluaran.

1. GeoJSON untuk peta aplikasi (`transit_routes.geojson`, `transit_stops.geojson`).
2. Database SQLite untuk Room di aplikasi (`routein_transit.db`, Blueprint §8.2).
3. `network.json` untuk mesin rute Python (format `backend.routing.graph`).
"""

import json
import sqlite3
from pathlib import Path
from typing import Any

from backend.routing.crowd import DEFAULT_PEAK_BY_MODE, NEUTRAL_MULTIPLIER
from backend.routing.geo import find_close_pairs
from backend.routing.graph import MAX_WALK_TRANSFER_KM, walk_minutes
from backend.routing.models import RAIL_MODES, Stop
from scripts.transit.covered import hub_of, is_covered_transfer
from scripts.transit.gtfs import SECONDS_PER_HOUR, SECONDS_PER_MINUTE, GtfsFeed
from scripts.transit.network import (
    RouteVariant,
    Segment,
    distance_m,
    route_group,
    route_operating_window_s,
    serving_variants,
    used_stop_ids,
    variant_geometry,
)
from scripts.transit.offsets import (
    OffsetPiece,
    build_cell_index,
    densify,
    split_by_offset,
)
from scripts.transit.simplify import douglas_peucker

COORD_DECIMALS = 6  # ±0,1 m, untuk titik halte
# Garis rute: 5 desimal (±1 m) sudah jauh lebih teliti dari yang terlihat di peta,
# dan membuat file GeoJSON lebih kecil (ribuan potongan garis paralel).
ROUTE_COORD_DECIMALS = 5
STOP_TYPE_BUS = "BUS_STOP"
STOP_TYPE_TRAIN = "TRAIN_STATION"
RAIL_OR_BRT_MODES = RAIL_MODES | {"brt"}
# Operasi ≥ 23,5 jam dianggap layanan 24 jam (AMARI).
TWENTY_FOUR_HOUR_MIN_S = int(23.5 * SECONDS_PER_HOUR)
HOURS_PER_DAY = 24

# Skema harus SAMA PERSIS dengan entity Room di aplikasi (nama kolom, tipe,
# NOT NULL, primary key). Kalau berbeda, Room menolak database ini saat dibuka.
SCHEMA_SQL = """
CREATE TABLE transit_routes (
    id TEXT NOT NULL PRIMARY KEY,
    shortCode TEXT NOT NULL,
    name TEXT NOT NULL,
    "group" TEXT NOT NULL,
    subType TEXT NOT NULL,
    colorHex TEXT NOT NULL,
    startTerminus TEXT NOT NULL,
    endTerminus TEXT NOT NULL,
    operatingHours TEXT NOT NULL,
    baseFareIdr INTEGER NOT NULL,
    headwayMinutes REAL NOT NULL,
    isAmari24h INTEGER NOT NULL,
    geojsonCoords TEXT NOT NULL
);
CREATE TABLE stations_haltes (
    id TEXT NOT NULL PRIMARY KEY,
    name TEXT NOT NULL,
    type TEXT NOT NULL,
    lat REAL NOT NULL,
    lng REAL NOT NULL,
    servingRouteIdsJson TEXT NOT NULL,
    isCoveredSkybridge INTEGER NOT NULL,
    wagonBestCarsJson TEXT,
    wagonWomenCarsJson TEXT,
    wagonTipText TEXT
);
CREATE TABLE graph_edges (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    fromStopId TEXT NOT NULL,
    toStopId TEXT NOT NULL,
    routeId TEXT,
    durationMin REAL NOT NULL,
    distanceMeters INTEGER NOT NULL,
    isCovered INTEGER NOT NULL,
    isRailOrBrt INTEGER NOT NULL,
    peakCrowdFactor REAL NOT NULL
);
CREATE TABLE train_schedules (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    trainNo TEXT NOT NULL,
    operator TEXT NOT NULL,
    lineId TEXT NOT NULL,
    lineName TEXT NOT NULL,
    colorHex TEXT NOT NULL,
    stationId TEXT NOT NULL,
    stationName TEXT NOT NULL,
    destination TEXT NOT NULL,
    departureTime TEXT NOT NULL,
    platform TEXT,
    isLastTrain INTEGER NOT NULL
);
"""


# --- Bagian bersama ---


def simplified_lon_lat(feed: GtfsFeed, variant: RouteVariant) -> list[list[float]]:
    """Jalur varian yang sudah disederhanakan, dalam urutan GeoJSON [lon, lat]."""
    simplified = douglas_peucker(variant_geometry(feed, variant))
    return [
        [round(lon, COORD_DECIMALS), round(lat, COORD_DECIMALS)]
        for lat, lon in simplified
    ]


def walk_transfers(feed: GtfsFeed, stop_ids: list[str]) -> list[tuple[str, str, float]]:
    """Pasangan halte berjarak ≤ 400 m (aturan yang sama dengan mesin rute)."""
    stops = [
        Stop(s, feed.stops[s].name, feed.stops[s].lat, feed.stops[s].lon)
        for s in stop_ids
    ]
    pairs = find_close_pairs(stops, MAX_WALK_TRANSFER_KM)
    return sorted((a.id, b.id, distance) for a, b, distance in pairs)


def stop_types(variants: list[RouteVariant]) -> dict[str, str]:
    """Jenis tiap halte: TRAIN_STATION bila dilayani kereta, selain itu BUS_STOP."""
    types: dict[str, str] = {}
    for variant in variants:
        is_train = variant.mode in RAIL_MODES
        for stop_id in variant.stop_ids:
            if is_train or stop_id not in types:
                types[stop_id] = STOP_TYPE_TRAIN if is_train else STOP_TYPE_BUS
    return types


def _format_hhmm(seconds: int) -> str:
    hours = seconds // SECONDS_PER_HOUR % HOURS_PER_DAY
    minutes = seconds % SECONDS_PER_HOUR // SECONDS_PER_MINUTE
    return f"{hours:02d}:{minutes:02d}"


def _write_json(path: Path, content: Any) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    text = json.dumps(content, ensure_ascii=False, separators=(",", ":"))
    path.write_text(text, encoding="utf-8")


# --- 1. GeoJSON ---


def offset_pieces(
    feed: GtfsFeed, variants: list[RouteVariant]
) -> list[tuple[RouteVariant, OffsetPiece]]:
    """Potong setiap garis rute menurut offset garis paralel (lihat offsets.py).

    Kelompok = `route_id` tanpa arah, supaya dua arah satu koridor dihitung
    sebagai satu rute (keduanya memang lewat jalan yang sama).
    """
    dense = {
        v.variant_id: densify(douglas_peucker(variant_geometry(feed, v)))
        for v in variants
    }
    index = build_cell_index(
        [(v.route.route_id, dense[v.variant_id]) for v in variants]
    )
    return [
        (variant, piece)
        for variant in variants
        for piece in split_by_offset(
            variant.route.route_id, dense[variant.variant_id], index
        )
    ]


def write_routes_geojson(
    path: Path, feed: GtfsFeed, variants: list[RouteVariant]
) -> None:
    """Garis rute untuk peta, dipotong per `offset_index` (garis paralel).

    Satu varian bisa menjadi beberapa fitur: bagian yang berbagi jalan dengan
    rute lain mendapat offset ≠ 0, bagian sendirian offset 0.
    """
    features = []
    for number, (variant, piece) in enumerate(offset_pieces(feed, variants)):
        route = variant.route
        coordinates = [
            [round(lon, ROUTE_COORD_DECIMALS), round(lat, ROUTE_COORD_DECIMALS)]
            for lat, lon in douglas_peucker(piece.points)
        ]
        features.append(
            {
                "type": "Feature",
                "geometry": {"type": "LineString", "coordinates": coordinates},
                "properties": {
                    "id": variant.variant_id,
                    "piece": number,
                    "route_id": route.route_id,
                    "short_name": route.short_name,
                    "name": route.long_name,
                    "group": route_group(variant.mode),
                    "sub_type": route.category,
                    "mode": variant.mode,
                    "color": route.color,
                    "text_color": route.text_color,
                    "offset_index": piece.offset_index,
                },
            }
        )
    _write_json(path, {"type": "FeatureCollection", "features": features})


def write_stops_geojson(
    path: Path, feed: GtfsFeed, variants: list[RouteVariant]
) -> None:
    """Satu titik per halte yang dilewati minimal satu rute."""
    serving = serving_variants(variants)
    types = stop_types(variants)
    hubs = stop_hubs(feed, used_stop_ids(variants))
    features = []
    for stop_id in used_stop_ids(variants):
        stop = feed.stops[stop_id]
        features.append(
            {
                "type": "Feature",
                "geometry": {
                    "type": "Point",
                    "coordinates": [
                        round(stop.lon, COORD_DECIMALS),
                        round(stop.lat, COORD_DECIMALS),
                    ],
                },
                "properties": {
                    "id": stop_id,
                    "name": stop.name,
                    "type": types[stop_id],
                    "parent_station": stop.parent_station,
                    "route_ids": serving[stop_id],
                    "covered_hub": hubs[stop_id],
                },
            }
        )
    _write_json(path, {"type": "FeatureCollection", "features": features})


# --- 2. SQLite untuk Room ---


def _route_rows(feed: GtfsFeed, variants: list[RouteVariant]) -> list[tuple]:
    rows = []
    for variant in variants:
        route = variant.route
        window = route_operating_window_s(feed, route.route_id)
        hours = operating_hours_text(feed, route.route_id)
        is_24h = window is not None and window[1] - window[0] >= TWENTY_FOUR_HOUR_MIN_S
        rows.append(
            (
                variant.variant_id,
                route.short_name,
                route.long_name,
                route_group(variant.mode),
                route.category,
                route.color,
                feed.stops[variant.stop_ids[0]].name,
                feed.stops[variant.stop_ids[-1]].name,
                hours,
                variant.fare_idr,
                round(variant.headway_min, 2),
                int(is_24h),
                json.dumps(simplified_lon_lat(feed, variant), separators=(",", ":")),
            )
        )
    return rows


def operating_hours_text(feed: GtfsFeed, route_id: str) -> str:
    """Jam operasi rute 'HH:MM-HH:MM' (kosong bila tidak diketahui)."""
    window = route_operating_window_s(feed, route_id)
    if window is None:
        return ""
    return f"{_format_hhmm(window[0])}-{_format_hhmm(window[1])}"


def stop_hubs(feed: GtfsFeed, stop_ids: list[str]) -> dict[str, str | None]:
    """Simpul beratap tiap halte (lihat covered.py), atau None."""
    return {
        stop_id: hub_of(
            feed.stops[stop_id].name, feed.stops[stop_id].lat, feed.stops[stop_id].lon
        )
        for stop_id in stop_ids
    }


def _stop_rows(feed: GtfsFeed, variants: list[RouteVariant]) -> list[tuple]:
    serving = serving_variants(variants)
    types = stop_types(variants)
    stop_ids = used_stop_ids(variants)
    hubs = stop_hubs(feed, stop_ids)
    return [
        (
            stop_id,
            feed.stops[stop_id].name,
            types[stop_id],
            feed.stops[stop_id].lat,
            feed.stops[stop_id].lon,
            json.dumps(serving[stop_id]),
            int(hubs[stop_id] is not None),  # isCoveredSkybridge
            None,  # data posisi gerbong hanya untuk stasiun kereta
            None,
            None,
        )
        for stop_id in stop_ids
    ]


def _edge_rows(
    segments: list[Segment],
    walks: list[tuple[str, str, float]],
    hubs: dict[str, str | None],
) -> list[tuple]:
    rows = [
        (
            seg.from_stop,
            seg.to_stop,
            seg.variant_id,
            round(seg.travel_min, 3),
            distance_m(seg.distance_km),
            0,
            int(seg.mode in RAIL_OR_BRT_MODES),
            DEFAULT_PEAK_BY_MODE.get(seg.mode, NEUTRAL_MULTIPLIER),
        )
        for seg in segments
    ]
    for a, b, distance in walks:  # jalan kaki dua arah, routeId kosong
        minutes = round(walk_minutes(distance), 3)
        covered = int(is_covered_transfer(hubs.get(a), hubs.get(b)))
        for start, end in ((a, b), (b, a)):
            rows.append(
                (
                    start,
                    end,
                    None,
                    minutes,
                    distance_m(distance),
                    covered,
                    0,
                    NEUTRAL_MULTIPLIER,
                )
            )
    return rows


def write_sqlite(
    path: Path,
    feed: GtfsFeed,
    variants: list[RouteVariant],
    segments: list[Segment],
    walks: list[tuple[str, str, float]],
) -> None:
    """Tulis database baru (file lama ditimpa)."""
    path.parent.mkdir(parents=True, exist_ok=True)
    path.unlink(missing_ok=True)
    connection = sqlite3.connect(path)
    try:
        connection.executescript(SCHEMA_SQL)
        connection.executemany(
            "INSERT INTO transit_routes VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",
            _route_rows(feed, variants),
        )
        connection.executemany(
            "INSERT INTO stations_haltes VALUES (?,?,?,?,?,?,?,?,?,?)",
            _stop_rows(feed, variants),
        )
        connection.executemany(
            "INSERT INTO graph_edges (fromStopId, toStopId, routeId, durationMin, "
            "distanceMeters, isCovered, isRailOrBrt, peakCrowdFactor) "
            "VALUES (?,?,?,?,?,?,?,?)",
            _edge_rows(segments, walks, stop_hubs(feed, used_stop_ids(variants))),
        )
        connection.commit()
        connection.execute("VACUUM")  # perkecil ukuran file
    finally:
        connection.close()


# --- 3. network.json untuk mesin rute Python ---


def write_network_json(
    path: Path,
    feed: GtfsFeed,
    variants: list[RouteVariant],
    segments: list[Segment],
) -> None:
    """Graf dalam format `backend.routing.graph.load_network`.

    Transfer jalan kaki tidak ditulis: mesin rute menghitungnya sendiri.
    """
    modes_at_stop: dict[str, set[str]] = {}
    for variant in variants:
        for stop_id in variant.stop_ids:
            modes_at_stop.setdefault(stop_id, set()).add(variant.mode)

    hubs = stop_hubs(feed, used_stop_ids(variants))
    stops = [
        {
            "id": stop_id,
            "name": feed.stops[stop_id].name,
            "lat": feed.stops[stop_id].lat,
            "lon": feed.stops[stop_id].lon,
            "modes": sorted(modes_at_stop[stop_id]),
            "covered_hub": hubs[stop_id],
        }
        for stop_id in used_stop_ids(variants)
    ]
    hours = {
        variant.variant_id: operating_hours_text(feed, variant.route.route_id)
        for variant in variants
    }
    route_segments = [
        {
            "route_id": seg.variant_id,
            "mode": seg.mode,
            "from_stop": seg.from_stop,
            "to_stop": seg.to_stop,
            "distance_km": round(seg.distance_km, 4),
            "travel_min": round(seg.travel_min, 3),
            "headway_min": round(seg.headway_min, 2),
            "fare_idr": seg.fare_idr,
            "operating_hours": hours.get(seg.variant_id, ""),
        }
        for seg in segments
    ]
    _write_json(path, {"stops": stops, "route_segments": route_segments})
