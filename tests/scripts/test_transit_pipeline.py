"""Test skrip data transit dengan GTFS mini (lihat conftest.py)."""

import json
import sqlite3
from pathlib import Path

import pytest

from backend.routing.dijkstra import find_path
from backend.routing.fares import FareConfig
from backend.routing.graph import build_graph, load_network
from backend.routing.weights import TripContext, fastest_step
from scripts.build_transit_assets import build
from scripts.transit.gtfs import parse_gtfs_time, read_feed
from scripts.transit.network import (
    DEFAULT_HEADWAY_MIN,
    MIN_SEGMENT_MIN,
    build_segments,
    build_variants,
    route_operating_window_s,
)
from scripts.transit.simplify import douglas_peucker, perpendicular_distance

# --- gtfs.py ---


@pytest.mark.parametrize(
    ("text", "seconds"),
    [("00:00:00", 0), ("05:04:10", 18250), ("24:30:00", 88200)],
)
def test_parse_gtfs_time(text: str, seconds: int) -> None:
    assert parse_gtfs_time(text) == seconds


def test_read_feed(mini_gtfs: Path) -> None:
    feed = read_feed(mini_gtfs)
    assert set(feed.routes) == {"1", "JAK.01"}
    assert feed.routes["1"].color == "#D22630"
    assert feed.routes["JAK.01"].color == "#94A3B8"  # warna kosong → abu-abu
    assert feed.stops["ST-B"].is_station
    assert feed.stops["B"].parent_station == "ST-B"
    assert [t.stop_id for t in feed.stop_times["1-L01"]] == ["A", "B", "C"]
    assert len(feed.shapes["SH1"]) == 5
    assert feed.route_fares_idr == {"1": 3500, "JAK.01": 0}


# --- network.py ---


def test_variants_pick_longest_trip_per_direction(mini_gtfs: Path) -> None:
    variants = {v.variant_id: v for v in build_variants(read_feed(mini_gtfs))}
    assert set(variants) == {"1:0", "1:1", "JAK.01:0"}
    assert variants["1:0"].trip.trip_id == "1-L01"  # bukan 1-L02 yang lebih pendek
    assert variants["1:1"].stop_ids == ("C", "B", "A")
    assert variants["1:0"].mode == "brt"
    assert variants["JAK.01:0"].mode == "mikrotrans"


def test_headway_and_fare(mini_gtfs: Path) -> None:
    variants = {v.variant_id: v for v in build_variants(read_feed(mini_gtfs))}
    assert variants["1:0"].headway_min == 7.5  # median dari 5 dan 10 menit
    assert variants["JAK.01:0"].headway_min == DEFAULT_HEADWAY_MIN["mikrotrans"]
    assert variants["1:0"].fare_idr == 3500
    assert variants["JAK.01:0"].fare_idr == 0


def test_segments_use_schedule_minutes(mini_gtfs: Path) -> None:
    feed = read_feed(mini_gtfs)
    segments = build_segments(feed, build_variants(feed))
    by_pair = {(s.variant_id, s.from_stop, s.to_stop): s for s in segments}
    assert by_pair[("1:0", "A", "B")].travel_min == 4.0
    assert by_pair[("1:0", "B", "C")].travel_min == 5.0
    # Jam tiba sama → minimal 0,5 menit.
    assert by_pair[("JAK.01:0", "C", "D")].travel_min == MIN_SEGMENT_MIN
    # Tarif rute ikut di setiap segmen (dipakai mesin rute).
    assert by_pair[("1:0", "A", "B")].fare_idr == 3500
    assert by_pair[("JAK.01:0", "C", "D")].fare_idr == 0


def test_operating_window(mini_gtfs: Path) -> None:
    window = route_operating_window_s(read_feed(mini_gtfs), "1")
    assert window == (parse_gtfs_time("05:00:00"), parse_gtfs_time("22:00:00"))


# --- simplify.py ---


def test_perpendicular_distance() -> None:
    assert perpendicular_distance((1.0, 1.0), (0.0, 0.0), (2.0, 0.0)) == 1.0
    assert perpendicular_distance((3.0, 4.0), (0.0, 0.0), (0.0, 0.0)) == 5.0


def test_douglas_peucker_removes_straight_points() -> None:
    line = [(0.0, 0.0), (0.0, 1.0), (0.0, 2.0), (0.0, 3.0)]
    assert douglas_peucker(line, epsilon=0.001) == [(0.0, 0.0), (0.0, 3.0)]


def test_douglas_peucker_keeps_corner() -> None:
    corner = [(0.0, 0.0), (0.0, 1.0), (0.0, 2.0), (1.0, 2.0), (2.0, 2.0)]
    assert douglas_peucker(corner, epsilon=0.001) == [
        (0.0, 0.0),
        (0.0, 2.0),
        (2.0, 2.0),
    ]


def test_douglas_peucker_short_input_unchanged() -> None:
    assert douglas_peucker([(0.0, 0.0), (1.0, 1.0)]) == [(0.0, 0.0), (1.0, 1.0)]


# --- keluaran lengkap ---


@pytest.fixture
def built(mini_gtfs: Path, tmp_path: Path) -> tuple[Path, Path]:
    assets, network = tmp_path / "assets", tmp_path / "network.json"
    build(mini_gtfs, assets, network)
    return assets, network


def test_routes_geojson(built: tuple[Path, Path]) -> None:
    assets, _ = built
    content = json.loads((assets / "transit_routes.geojson").read_text("utf-8"))
    features = {f["properties"]["id"]: f for f in content["features"]}
    brt = features["1:0"]
    assert brt["properties"]["color"] == "#D22630"
    assert brt["properties"]["offset_index"] == 0.0
    assert brt["properties"]["group"] == "BUS"
    assert features["JAK.01:0"]["properties"]["group"] == "VAN"
    # Titik ke-2 shape hampir segaris → dibuang; tikungan di titik ke-4 tetap.
    assert len(brt["geometry"]["coordinates"]) == 4
    assert brt["geometry"]["coordinates"][0] == [106.8, -6.2]  # urutan [lon, lat]


def test_stops_geojson(built: tuple[Path, Path]) -> None:
    assets, _ = built
    content = json.loads((assets / "transit_stops.geojson").read_text("utf-8"))
    ids = {f["properties"]["id"] for f in content["features"]}
    assert ids == {"A", "B", "C", "D"}  # B1 dan ST-B tidak dilewati rute mana pun
    stop_c = next(f for f in content["features"] if f["properties"]["id"] == "C")
    assert stop_c["properties"]["route_ids"] == ["1:0", "1:1", "JAK.01:0"]


def test_sqlite_schema_and_rows(built: tuple[Path, Path]) -> None:
    assets, _ = built
    connection = sqlite3.connect(assets / "routein_transit.db")
    try:
        tables = {
            row[0]
            for row in connection.execute(
                "SELECT name FROM sqlite_master WHERE type = 'table'"
            )
        }
        assert {
            "transit_routes",
            "stations_haltes",
            "graph_edges",
            "train_schedules",
        } <= tables

        route = connection.execute(
            "SELECT shortCode, startTerminus, endTerminus, operatingHours, "
            "baseFareIdr, headwayMinutes FROM transit_routes WHERE id = '1:0'"
        ).fetchone()
        assert route == ("1", "Halte A", "Halte C", "05:00-22:00", 3500, 7.5)

        edge = connection.execute(
            "SELECT durationMin, isRailOrBrt, peakCrowdFactor FROM graph_edges "
            "WHERE routeId = '1:0' AND fromStopId = 'A'"
        ).fetchone()
        assert edge == (4.0, 1, 1.8)

        walk_edges = connection.execute(
            "SELECT COUNT(*) FROM graph_edges WHERE routeId IS NULL"
        ).fetchone()[0]
        assert walk_edges == 0  # B1 tidak dilewati rute, jadi tidak ada pasangan
    finally:
        connection.close()


def test_network_json_works_with_routing_engine(built: tuple[Path, Path]) -> None:
    """Hasil skrip bisa langsung dipakai mesin rute Python."""
    _, network = built
    graph = build_graph(*load_network(network))
    trip = TripContext(10, FareConfig(), graph.rail_between)

    # Dari halte ke halte: harus naik BRT 1 arah 0 (A → B → C).
    result = find_path(graph, "A", "C", fastest_step(trip))
    assert result is not None
    assert {edge.route_id for edge in result.edges} == {"1:0"}
    assert result.cost == pytest.approx(7.5 / 2 + 4.0 + 5.0)  # tunggu + 2 segmen

    # Arah sebaliknya memakai varian arah 1.
    back = find_path(graph, "C", "A", fastest_step(trip))
    assert back is not None
    assert {edge.route_id for edge in back.edges} == {"1:1"}


def test_network_json_has_rain_and_night_data(built: tuple[Path, Path]) -> None:
    """network.json membawa simpul beratap (mode hujan) dan jam operasi (mode malam)."""
    _, network = built
    raw = json.loads(network.read_text(encoding="utf-8"))
    assert all("covered_hub" in stop for stop in raw["stops"])
    hours = {seg["route_id"]: seg["operating_hours"] for seg in raw["route_segments"]}
    assert hours["1:0"]  # BRT 1 punya frequencies → jam operasi diketahui
    _, segments = load_network(network)
    assert all(
        seg.service_window is not None for seg in segments if seg.route_id == "1:0"
    )
