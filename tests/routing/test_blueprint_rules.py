"""Test aturan yang diselaraskan dengan Blueprint RouteIn (§7.1–7.3)."""

import pytest

from backend.routing.access import AccessEstimate
from backend.routing.cache import round_point
from backend.routing.fares import FareConfig, cap_integrated_fare
from backend.routing.geo import CANDIDATE_RADIUS_KM, nearest_stops
from backend.routing.graph import RailDistance
from backend.routing.itinerary import build_itinerary
from backend.routing.models import DRIVE, Edge, Stop
from backend.routing.planner import (
    REROUTE_MIN_SAVING_MIN,
    Candidate,
    reroute_note,
)
from backend.routing.weights import TripContext

NEAREST = Stop("S1", "Halte Dekat", -6.20, 106.80)
SECOND = Stop("S2", "Halte Kedua", -6.21, 106.80)


def _candidate(stop: Stop, minutes: float, severe_jam: bool) -> Candidate:
    estimate = AccessEstimate(stop.id, DRIVE, 1.5, minutes, severe_jam=severe_jam)
    return Candidate(stop, estimate)


# --- Radius kandidat 2,5 km ---


def test_candidate_radius_is_2_5_km() -> None:
    assert CANDIDATE_RADIUS_KM == 2.5
    # ~2,2 km: di luar radius lama (2 km), di dalam radius baru (2,5 km).
    stop = Stop("X", "X", -6.2200, 106.80)
    assert [s.id for s, _ in nearest_stops([stop], -6.20, 106.80)] == ["X"]


# --- Pesan pengalihan: macet parah + selisih > 3 menit ---


def test_reroute_message_when_saving_more_than_3_minutes() -> None:
    candidates = [
        _candidate(NEAREST, minutes=20.0, severe_jam=True),
        _candidate(SECOND, minutes=10.0, severe_jam=False),
    ]
    assert reroute_note(candidates, "S2") == (
        "Dialihkan via Halte Kedua untuk menghindari macet di sekitar Halte Dekat"
    )


def test_no_reroute_message_when_saving_small() -> None:
    saving = REROUTE_MIN_SAVING_MIN  # tepat 3 menit: belum cukup
    candidates = [
        _candidate(NEAREST, minutes=10.0 + saving, severe_jam=True),
        _candidate(SECOND, minutes=10.0, severe_jam=False),
    ]
    assert reroute_note(candidates, "S2") is None


def test_no_reroute_message_without_severe_jam() -> None:
    candidates = [
        _candidate(NEAREST, minutes=20.0, severe_jam=False),
        _candidate(SECOND, minutes=10.0, severe_jam=False),
    ]
    assert reroute_note(candidates, "S2") is None


# --- Batas tarif integrasi JakLingko Rp10.000 / 3 jam ---


@pytest.mark.parametrize(
    ("integrated", "trip_min", "expected"),
    [
        (7_000, 60.0, 7_000),  # di bawah batas
        (10_500, 60.0, 10_000),  # 3 × Rp3.500 → dibatasi
        (10_500, 181.0, 10_500),  # lebih dari 3 jam → tidak dibatasi
    ],
)
def test_cap_integrated_fare(integrated: int, trip_min: float, expected: int) -> None:
    assert cap_integrated_fare(integrated, trip_min, FareConfig()) == expected


def test_itinerary_caps_tj_but_not_krl() -> None:
    """KRL Rp3.000 + tiga kali naik TJ terpisah (3 × Rp3.500) → 3.000 + 10.000."""
    edges = [
        Edge("A", "B", "krl", "KRL", 5.0, 5.0, 0.0),
        Edge("B", "C", "walk", None, 0.3, 4.0),
        Edge("C", "D", "brt", "TJ-1", 2.0, 5.0, 0.0),
        Edge("D", "E", "walk", None, 0.3, 4.0),
        Edge("E", "F", "brt", "TJ-2", 2.0, 5.0, 0.0),
        Edge("F", "G", "walk", None, 0.3, 4.0),
        Edge("G", "A", "brt", "TJ-3", 2.0, 5.0, 0.0),
    ]
    krl_table = {"krl": {"A": {"A": RailDistance(0.0, 0), "B": RailDistance(5.0, 1)}}}
    trip = TripContext(10, FareConfig(), krl_table)
    assert build_itinerary(edges, "A", trip).total_fare_idr == 3_000 + 10_000


# --- Cache lalu lintas: kunci 3 desimal (~110 m) ---


def test_traffic_cache_key_uses_3_decimals() -> None:
    assert round_point(-6.20041, 106.80049, decimals=3) == (-6.2, 106.8)
