"""Test tarif per rute dari data GTFS (`Edge.fare_idr`)."""

import json
from pathlib import Path

import pytest

from backend.routing.fares import FareConfig, is_premium_fare, tj_boarding_fare
from backend.routing.graph import load_network
from backend.routing.itinerary import build_itinerary
from backend.routing.models import WALK, Edge, FareZone, SearchState
from backend.routing.weights import TripContext, step_fare

CONFIG = FareConfig()
MORNING, MIDDAY = 6, 10

BRT = Edge("A", "B", "brt", "1:0", 2.0, 5.0, 5.0, fare_idr=3_500)
ROYALTRANS = Edge("A", "B", "metrotrans", "1T:0", 10.0, 30.0, 30.0, fare_idr=20_000)
RUSUN = Edge("A", "B", "metrotrans", "11B:0", 3.0, 10.0, 20.0, fare_idr=0)
MIKROTRANS = Edge("A", "B", "mikrotrans", "JAK.01:0", 2.0, 8.0, 15.0, fare_idr=0)

ON_FOOT = SearchState("A", route_id=None, fare_zone=None)


def _trip(hour: int = MIDDAY) -> TripContext:
    return TripContext(hour, CONFIG, {})


@pytest.mark.parametrize(
    ("base", "hour", "expected"),
    [
        (None, MIDDAY, 3_500),  # tidak ada data → tarif standar
        (None, MORNING, 2_000),
        (3_500, MORNING, 2_000),  # tarif standar ikut potongan pagi
        (20_000, MORNING, 20_000),  # premium tidak dapat potongan pagi
        (0, MIDDAY, 0),  # Rusun / Bus Wisata gratis
    ],
)
def test_tj_boarding_fare(base: int | None, hour: int, expected: int) -> None:
    assert tj_boarding_fare(base, hour, CONFIG) == expected


def test_is_premium_fare() -> None:
    assert is_premium_fare(20_000, CONFIG)
    assert not is_premium_fare(3_500, CONFIG)
    assert not is_premium_fare(0, CONFIG)


def test_premium_route_pays_its_own_fare() -> None:
    assert step_fare(ON_FOOT, ROYALTRANS, _trip()) == (
        20_000,
        FareZone("tj", paid_idr=20_000),
    )


def test_free_route_costs_nothing() -> None:
    assert step_fare(ON_FOOT, RUSUN, _trip())[0] == 0
    assert step_fare(ON_FOOT, MIKROTRANS, _trip()) == (0, None)


def test_transfer_to_more_expensive_route_pays_full() -> None:
    on_brt = SearchState("A", route_id="1:0", fare_zone=FareZone("tj", paid_idr=3_500))
    assert step_fare(on_brt, ROYALTRANS, _trip()) == (
        20_000,
        FareZone("tj", paid_idr=20_000),
    )


def test_transfer_to_cheaper_route_is_free() -> None:
    on_premium = SearchState(
        "A", route_id="1T:0", fare_zone=FareZone("tj", paid_idr=20_000)
    )
    assert step_fare(on_premium, BRT, _trip()) == (
        0,
        FareZone("tj", paid_idr=20_000),
    )


def test_transfer_from_free_route_to_brt_pays() -> None:
    on_rusun = SearchState("A", route_id="11B:0", fare_zone=FareZone("tj", paid_idr=0))
    assert step_fare(on_rusun, BRT, _trip())[0] == 3_500


def test_premium_fare_not_capped_by_jaklingko() -> None:
    """Royaltrans Rp20.000 + BRT terpisah (jalan kaki di antaranya) = Rp23.500.

    Batas Rp10.000 hanya untuk tarif terintegrasi, jadi tidak memotong Royaltrans.
    """
    edges = [
        Edge("A", "B", "metrotrans", "1T:0", 10.0, 30.0, 0.0, fare_idr=20_000),
        Edge("B", "C", WALK, None, 0.3, 4.0),
        Edge("C", "D", "brt", "1:0", 2.0, 5.0, 0.0, fare_idr=3_500),
    ]
    assert build_itinerary(edges, "A", _trip()).total_fare_idr == 23_500


def test_load_network_reads_optional_fare(tmp_path: Path) -> None:
    network = {
        "stops": [
            {"id": "A", "name": "A", "lat": -6.2, "lon": 106.8},
            {"id": "B", "name": "B", "lat": -6.21, "lon": 106.8},
        ],
        "route_segments": [
            {
                "route_id": "1T:0",
                "mode": "metrotrans",
                "from_stop": "A",
                "to_stop": "B",
                "distance_km": 1.0,
                "travel_min": 3.0,
                "headway_min": 30.0,
                "fare_idr": 20_000,
            },
            {
                "route_id": "1:0",
                "mode": "brt",
                "from_stop": "A",
                "to_stop": "B",
                "distance_km": 1.0,
                "travel_min": 3.0,
                "headway_min": 5.0,
            },
        ],
    }
    path = tmp_path / "network.json"
    path.write_text(json.dumps(network), encoding="utf-8")
    _, segments = load_network(path)
    assert [segment.fare_idr for segment in segments] == [20_000, None]
