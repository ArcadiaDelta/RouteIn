"""Test kategori termurah: tarif + nilai waktu + penalti tiap naik kendaraan."""

from backend.routing.dijkstra import find_path
from backend.routing.fares import FareConfig
from backend.routing.graph import TransitGraph, build_graph
from backend.routing.models import Edge, Stop
from backend.routing.weights import TripContext, cheapest_step

OFF_PEAK = 11
STOPS = [Stop(s, s, -6.2 - i * 0.05, 106.8) for i, s in enumerate("ABCDE")]


def _routes(graph: TransitGraph) -> list[str | None]:
    trip = TripContext(OFF_PEAK, FareConfig(), graph.rail_between)
    result = find_path(graph, "A", "E", cheapest_step(trip))
    assert result is not None
    return sorted({edge.route_id for edge in result.edges})


def test_cheaper_route_wins_when_time_difference_is_reasonable() -> None:
    """BRT Rp3.500 / 60 menit vs Royaltrans Rp20.000 / 40 menit → pilih BRT."""
    segments = [
        Edge("A", "E", "brt", "BRT:0", 10.0, 60.0, 0.0, fare_idr=3_500),
        Edge("A", "E", "metrotrans", "ROYAL:0", 10.0, 40.0 / 1.5, 0.0, fare_idr=20_000),
    ]
    graph = build_graph(STOPS, segments, max_walk_km=0.0)
    assert _routes(graph) == ["BRT:0"]


def test_long_free_chain_loses_to_short_paid_trip() -> None:
    """Empat Mikrotrans gratis (4 × 60 menit) vs satu BRT Rp3.500 / 30 menit.

    Dulu (rupiah × 1.000 + menit) rantai gratis selalu menang. Sekarang:
    rantai = 240 menit × Rp50 + 4 × Rp1.000 = Rp16.000 (+ tunggu),
    BRT    = Rp3.500 + 30 × Rp50 + Rp1.000 = Rp6.000 → BRT menang.
    """
    chain = [
        Edge(a, b, "mikrotrans", f"JAK.{i}:0", 5.0, 60.0 / 1.5, 0.0, fare_idr=0)
        for i, (a, b) in enumerate(["AB", "BC", "CD", "DE"])
    ]
    brt = Edge("A", "E", "brt", "BRT:0", 15.0, 30.0, 0.0, fare_idr=3_500)
    graph = build_graph(STOPS, [*chain, brt], max_walk_km=0.0)
    assert _routes(graph) == ["BRT:0"]


def test_free_route_still_wins_when_only_slightly_slower() -> None:
    """Mikrotrans gratis 40 menit vs BRT Rp3.500 / 30 menit → tetap Mikrotrans."""
    segments = [
        Edge("A", "E", "mikrotrans", "JAK.1:0", 5.0, 40.0 / 1.5, 0.0, fare_idr=0),
        Edge("A", "E", "brt", "BRT:0", 5.0, 30.0, 0.0, fare_idr=3_500),
    ]
    graph = build_graph(STOPS, segments, max_walk_km=0.0)
    assert _routes(graph) == ["JAK.1:0"]
