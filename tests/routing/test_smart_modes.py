"""Test mode hujan (penalti jalan kaki terbuka) dan mode malam (jam operasi rute)."""

import pytest

from backend.routing.dijkstra import find_path
from backend.routing.fares import FareConfig
from backend.routing.graph import (
    TransitGraph,
    build_graph,
    build_walk_edges,
    parse_operating_hours,
)
from backend.routing.models import DRIVE, WALK, Edge, Stop
from backend.routing.planner import build_request_graph
from backend.routing.weights import (
    RAIN_WALK_PENALTY_FACTOR,
    TripContext,
    cheapest_step,
    fastest_step,
    fewest_transfers_step,
    is_edge_running,
    is_in_window,
    least_crowded_step,
    rain_penalty_minutes,
)


def trip(**kwargs: object) -> TripContext:
    return TripContext(kwargs.pop("hour", 10), FareConfig(), {}, **kwargs)  # type: ignore[arg-type]


# --- Jam operasi ---


@pytest.mark.parametrize(
    ("text", "window"),
    [
        ("05:00-22:00", (300, 1320)),
        ("05:00-00:30", (300, 30)),
        ("00:00-23:59", (0, 1439)),
        ("", None),
        (None, None),
    ],
)
def test_parse_operating_hours(
    text: str | None, window: tuple[int, int] | None
) -> None:
    assert parse_operating_hours(text) == window


@pytest.mark.parametrize(
    ("window", "minute", "running"),
    [
        ((300, 1320), 299, False),
        ((300, 1320), 300, True),
        ((300, 1320), 1320, True),
        ((300, 1320), 1321, False),
        ((300, 30), 1430, True),  # melewati tengah malam
        ((300, 30), 20, True),
        ((300, 30), 100, False),
        ((0, 1439), 1439, True),  # 24 jam
        (None, 200, True),  # tidak diketahui = selalu
    ],
)
def test_is_in_window(
    window: tuple[int, int] | None, minute: int, running: bool
) -> None:
    assert is_in_window(window, minute) is running


def test_is_edge_running_only_matters_in_night_mode() -> None:
    krl = Edge("A", "B", "krl", "K", 5.0, 8.0, 10.0, service_window=(300, 1320))
    walk = Edge("A", "B", WALK, None, 0.3, 4.0)
    assert is_edge_running(krl, trip(hour=23)) is True
    assert is_edge_running(krl, trip(hour=23, night=True)) is False
    assert is_edge_running(krl, trip(hour=21, minute=59, night=True)) is True
    assert is_edge_running(walk, trip(hour=23, night=True)) is True


# --- Penalti hujan ---


def test_rain_penalty_only_for_long_uncovered_walks() -> None:
    rainy = trip(rain=True)
    long_walk = Edge("A", "B", WALK, None, 0.3, 4.0)
    assert rain_penalty_minutes(long_walk, rainy) == RAIN_WALK_PENALTY_FACTOR * 4.0
    assert rain_penalty_minutes(long_walk, trip()) == 0.0  # tidak hujan
    covered = Edge("A", "B", WALK, None, 0.3, 4.0, covered=True)
    assert rain_penalty_minutes(covered, rainy) == 0.0
    short = Edge("A", "B", WALK, None, 0.15, 2.0)
    assert rain_penalty_minutes(short, rainy) == 0.0  # tepat 150 m belum kena
    drive = Edge("A", "B", DRIVE, None, 2.0, 6.0)
    assert rain_penalty_minutes(drive, rainy) == 0.0
    bus = Edge("A", "B", "brt", "1", 2.0, 6.0, 6.0)
    assert rain_penalty_minutes(bus, rainy) == 0.0


def test_rain_penalty_added_in_every_category() -> None:
    from backend.routing.models import SearchState

    state = SearchState("A", "1", None)  # baru turun bus
    walk = Edge("A", "B", WALK, None, 0.3, 4.0)
    penalty = RAIN_WALK_PENALTY_FACTOR * 4.0
    for make, per_minute in (
        (fastest_step, 1.0),
        (fewest_transfers_step, 1.0),
        (least_crowded_step, 1.0),
        (cheapest_step, 50.0),
    ):
        dry, _ = make(trip())(state, walk)
        wet, _ = make(trip(rain=True))(state, walk)
        assert wet - dry == pytest.approx(penalty * per_minute)


def test_walk_edges_covered_only_within_same_hub() -> None:
    stops = [
        Stop("S1", "Sudirman", -6.2023, 106.8233, ("krl",), covered_hub="Dukuh Atas"),
        Stop("S2", "Dukuh Atas", -6.2048, 106.8226, ("brt",), covered_hub="Dukuh Atas"),
        Stop("S3", "Jl. Sudirman", -6.2030, 106.8250, ("brt",)),
    ]
    edges = {(e.from_stop, e.to_stop): e.covered for e in build_walk_edges(stops, 0.4)}
    assert edges[("S1", "S2")] is True
    assert edges[("S2", "S1")] is True
    assert edges[("S1", "S3")] is False


# --- Pencarian lengkap ---


def _rain_graph() -> TransitGraph:
    """Dua pilihan A → D.

    Cepat: L1 A→B1, jalan 0,3 km terbuka B1→B2, L2 B2→D.
    Lambat tapi beratap: L3 A→C1, jalan 0,3 km beratap C1→C2, L4 C2→D.
    """
    stops = [
        Stop("A", "A", -6.30, 106.80),
        Stop("B1", "B1", -6.25, 106.80),
        Stop("B2", "B2", -6.2473, 106.80),  # ±0,3 km dari B1
        Stop("C1", "C1", -6.25, 106.90, covered_hub="Simpul"),
        Stop("C2", "C2", -6.2473, 106.90, covered_hub="Simpul"),
        Stop("D", "D", -6.20, 106.85),
    ]
    segments = [
        Edge("A", "B1", "brt", "L1", 6.0, 5.0),
        Edge("B2", "D", "brt", "L2", 6.0, 5.0),
        Edge("A", "C1", "brt", "L3", 8.0, 8.0),
        Edge("C2", "D", "brt", "L4", 8.0, 8.0),
    ]
    return build_graph(stops, segments)


def _routes(edges: list[Edge]) -> list[str]:
    return [e.route_id for e in edges if e.route_id is not None]


def test_rain_mode_prefers_covered_transfer() -> None:
    graph = _rain_graph()
    dry = find_path(graph, "A", "D", fastest_step(trip()))
    wet = find_path(graph, "A", "D", fastest_step(trip(rain=True)))
    assert dry is not None and wet is not None
    assert _routes(dry.edges) == ["L1", "L2"]
    assert _routes(wet.edges) == ["L3", "L4"]


def _night_graph() -> TransitGraph:
    """A → D lewat KRL (05:00–22:00, cepat) atau bus 24 jam (lambat)."""
    stops = [
        Stop("A", "A", -6.30, 106.80, ("krl", "brt")),
        Stop("D", "D", -6.20, 106.80, ("krl", "brt")),
    ]
    segments = [
        Edge("A", "D", "krl", "KRL", 11.0, 15.0, service_window=(300, 1320)),
        Edge("A", "D", "brt", "AMARI", 11.0, 40.0, service_window=(0, 1439)),
    ]
    return build_graph(stops, segments)


@pytest.mark.parametrize(
    ("hour", "minute", "night", "route"),
    [
        (23, 0, False, "KRL"),  # mode malam mati → jam operasi tidak dicek
        (23, 0, True, "AMARI"),  # KRL sudah tutup
        (21, 30, True, "KRL"),  # KRL masih jalan
        (4, 0, True, "AMARI"),  # KRL belum buka
    ],
)
def test_night_mode_skips_closed_routes(
    hour: int, minute: int, night: bool, route: str
) -> None:
    graph = _night_graph()
    context = trip(hour=hour, minute=minute, night=night)
    request_graph = build_request_graph(graph, [], [], context)
    found = find_path(request_graph, "A", "D", fastest_step(context))
    assert found is not None
    assert _routes(found.edges) == [route]


def test_night_mode_no_route_when_everything_closed() -> None:
    stops = [Stop("A", "A", -6.30, 106.80), Stop("D", "D", -6.20, 106.80)]
    graph = build_graph(
        stops, [Edge("A", "D", "krl", "KRL", 11.0, 15.0, service_window=(300, 1320))]
    )
    context = trip(hour=1, night=True)
    request_graph = build_request_graph(graph, [], [], context)
    assert find_path(request_graph, "A", "D", fastest_step(context)) is None
