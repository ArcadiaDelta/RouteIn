"""Test tarif kereta: MRT, LRT Jabodebek, LRT Jakarta, dan pindah sistem rel."""

import pytest

from backend.routing.fares import (
    FareConfig,
    lrt_jabodebek_fare,
    mrt_fare,
    rail_fare,
)
from backend.routing.graph import RailDistance, build_graph
from backend.routing.itinerary import build_itinerary
from backend.routing.models import WALK, Edge, FareZone, SearchState, Stop
from backend.routing.weights import TripContext, leaves_rail_zone, step_fare

CONFIG = FareConfig()
PEAK, OFF_PEAK = 7, 11


@pytest.mark.parametrize(
    ("stations", "expected"),
    [(1, 4_000), (2, 5_000), (3, 6_000), (11, 14_000), (13, 14_000)],
)
def test_mrt_fare(stations: int, expected: int) -> None:
    assert mrt_fare(stations, CONFIG) == expected


@pytest.mark.parametrize(
    ("km", "hour", "expected"),
    [
        (0.8, OFF_PEAK, 5_000),  # km pertama
        (1.0, OFF_PEAK, 5_000),
        (1.2, OFF_PEAK, 5_700),  # sisa 0,2 km dibulatkan ke atas jadi 1 km
        (8.0, OFF_PEAK, 9_900),
        (20.0, OFF_PEAK, 10_000),  # batas luar jam sibuk
        (20.0, PEAK, 18_300),
        (40.0, PEAK, 20_000),  # batas jam sibuk
    ],
)
def test_lrt_jabodebek_fare(km: float, hour: int, expected: int) -> None:
    assert lrt_jabodebek_fare(km, hour, CONFIG) == expected


def test_rail_fare_dispatch() -> None:
    assert rail_fare("krl", 26.0, 10, OFF_PEAK, CONFIG) == 4_000
    assert rail_fare("mrt", 5.0, 3, OFF_PEAK, CONFIG) == 6_000
    assert rail_fare("lrt", 1.0, 1, OFF_PEAK, CONFIG) == 5_000
    assert rail_fare("lrt_jakarta", 6.0, 5, OFF_PEAK, CONFIG) == 5_000
    with pytest.raises(ValueError):
        rail_fare("monorel", 1.0, 1, OFF_PEAK, CONFIG)


# --- pindah sistem rel = tap-out lalu tap-in lagi ---

KRL_EDGE = Edge("M", "N", "krl", "KRL-B:1", 3.0, 5.0, 10.0)
LRTJ_EDGE = Edge("M", "N", "lrt_jakarta", "LRTJ-S:1", 3.0, 6.0, 10.0)


def test_leaves_rail_zone() -> None:
    in_krl = SearchState("M", "KRL-C:1", FareZone("krl", tap_in_stop="A"))
    assert not leaves_rail_zone(in_krl, KRL_EDGE)  # tetap KRL (ganti jalur)
    assert leaves_rail_zone(in_krl, LRTJ_EDGE)  # pindah ke sistem lain
    assert leaves_rail_zone(in_krl, Edge("M", "N", WALK, None, 0.2, 2.0))
    on_foot = SearchState("M", None, None)
    assert not leaves_rail_zone(on_foot, KRL_EDGE)


def test_switching_rail_system_charges_previous_system() -> None:
    """KRL A → M (25 km, Rp3.000), lalu langsung naik LRT Jakarta di stasiun M."""
    tables = {
        "krl": {"A": {"M": RailDistance(25.0, 4)}},
        "lrt_jakarta": {"M": {"N": RailDistance(3.0, 1)}},
    }
    trip = TripContext(OFF_PEAK, CONFIG, tables)
    in_krl = SearchState("M", "KRL-C:1", FareZone("krl", tap_in_stop="A"))

    rupiah, zone = step_fare(in_krl, LRTJ_EDGE, trip)
    assert rupiah == 3_000  # tarif KRL ditagih saat pindah sistem
    assert zone == FareZone("lrt_jakarta", tap_in_stop="M")


def test_itinerary_mrt_then_krl_fares() -> None:
    """MRT 3 stasiun (Rp6.000), jalan kaki, lalu KRL 10 km (Rp3.000) = Rp9.000.

    MRT ikut batas JakLingko, KRL tidak, tetapi totalnya di bawah batas.
    """
    stops = [Stop(s, s, -6.2 - i * 0.01, 106.8) for i, s in enumerate("ABCDEF")]
    segments = [
        Edge("A", "B", "mrt", "MRT-M:1", 1.5, 2.0, 5.0),
        Edge("B", "C", "mrt", "MRT-M:1", 1.5, 2.0, 5.0),
        Edge("C", "D", "mrt", "MRT-M:1", 1.5, 2.0, 5.0),
        Edge("E", "F", "krl", "KRL-B:1", 10.0, 15.0, 10.0),
    ]
    graph = build_graph(stops, segments, max_walk_km=0.0)
    trip = TripContext(OFF_PEAK, CONFIG, graph.rail_between)
    edges = [*segments[:3], Edge("D", "E", WALK, None, 0.3, 4.0), segments[3]]
    assert build_itinerary(edges, "A", trip).total_fare_idr == 6_000 + 3_000
