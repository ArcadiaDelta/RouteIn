"""Test pemilihan halte kandidat dan batas tarif integrasi untuk satu kali naik."""

from backend.routing.fares import FareConfig
from backend.routing.graph import build_graph
from backend.routing.itinerary import build_itinerary
from backend.routing.models import Edge, Stop
from backend.routing.planner import Point, candidate_stops
from backend.routing.weights import TripContext


def _bus_stop(stop_id: str, lat: float, lon: float) -> Stop:
    return Stop(stop_id, stop_id, lat, lon, modes=("brt",))


def test_rail_station_added_even_when_bus_stops_are_closer() -> None:
    """Empat halte bus lebih dekat dari stasiun, tetapi stasiun tetap ikut."""
    bus_stops = [_bus_stop(f"B{i}", -6.2000, 106.8000 + i * 0.001) for i in range(4)]
    station = Stop("KRL-X", "Stasiun X", -6.2000, 106.8100, modes=("krl",))
    far_station = Stop("KRL-JAUH", "Jauh", -6.3000, 106.8000, modes=("krl",))
    graph = build_graph([*bus_stops, station, far_station], [], max_walk_km=0.0)

    # 3 halte terdekat + stasiun dalam 2,5 km; stasiun yang lebih jauh tidak ikut.
    ids = [stop.id for stop in candidate_stops(graph, Point(-6.2000, 106.8000))]
    assert ids == ["B0", "B1", "B2", "KRL-X"]


def test_candidates_without_duplicates() -> None:
    station = Stop("KRL-X", "Stasiun X", -6.2000, 106.8001, modes=("krl",))
    graph = build_graph([station], [], max_walk_km=0.0)
    assert [s.id for s in candidate_stops(graph, Point(-6.2, 106.8))] == ["KRL-X"]


def test_single_mrt_ride_not_capped() -> None:
    """Satu kali naik MRT 12 stasiun = Rp14.000, bukan dibatasi jadi Rp10.000."""
    stops = [Stop(f"S{i}", f"S{i}", -6.2 - i * 0.01, 106.8) for i in range(13)]
    segments = [
        Edge(f"S{i}", f"S{i + 1}", "mrt", "MRT-M:1", 1.2, 2.0, 5.0) for i in range(12)
    ]
    graph = build_graph(stops, segments, max_walk_km=0.0)
    trip = TripContext(11, FareConfig(), graph.rail_between)
    assert build_itinerary(segments, "S0", trip).total_fare_idr == 14_000
