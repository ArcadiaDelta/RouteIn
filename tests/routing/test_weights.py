"""Test fungsi biaya per langkah (tanpa Dijkstra)."""

import pytest

from backend.routing.fares import FareConfig
from backend.routing.graph import RailDistance
from backend.routing.models import (
    ACCESS_END,
    ACCESS_START,
    DRIVE,
    WALK,
    Edge,
    FareZone,
    SearchState,
)
from backend.routing.weights import (
    BUS_OFF_PEAK_MULTIPLIER,
    BUS_PEAK_MULTIPLIER,
    CHEAPEST_BOARDING_PENALTY_IDR,
    CHEAPEST_TIME_VALUE_IDR_PER_MIN,
    TripContext,
    boarding_penalty,
    cheapest_step,
    fastest_step,
    fewest_transfers_step,
    is_edge_allowed,
    least_crowded_step,
    pending_rail_fare,
    step_fare,
    traffic_multiplier,
    wait_minutes,
)

KRL_EDGE = Edge(
    "A", "B", "krl", "KRL-L1", distance_km=20.0, travel_min=25.0, headway_min=10.0
)
BRT_EDGE = Edge("A", "B", "brt", "BRT-1", 2.0, 6.0, 6.0)
METROTRANS_EDGE = Edge("A", "B", "metrotrans", "MT-1", 3.0, 15.0, 15.0)
WALK_EDGE = Edge("A", "B", WALK, None, 0.3, 4.0)
DRIVE_EDGE = Edge("A", "B", DRIVE, None, 2.0, 6.0)

# Penumpang tap-in di X; jarak KRL terpendek X → A = 40 km (tarif Rp5.000).
KRL_TABLE = {"krl": {"X": {"X": RailDistance(0.0, 0), "A": RailDistance(40.0, 3)}}}
IN_KRL_FROM_X = FareZone("krl", tap_in_stop="X")

AT_A_ON_FOOT = SearchState("A", route_id=None, fare_zone=None)
AT_A_ON_KRL_L1 = SearchState("A", route_id="KRL-L1", fare_zone=IN_KRL_FROM_X)
AT_A_ON_KRL_L2 = SearchState("A", route_id="KRL-L2", fare_zone=IN_KRL_FROM_X)


@pytest.fixture
def trip() -> TripContext:
    return TripContext(hour=10, fare_config=FareConfig(), rail_between=KRL_TABLE)


def test_wait_only_when_boarding() -> None:
    assert wait_minutes(AT_A_ON_FOOT, KRL_EDGE) == 5.0  # naik pertama: headway / 2
    assert wait_minutes(AT_A_ON_KRL_L1, KRL_EDGE) == 0.0  # tetap di kereta yang sama
    assert wait_minutes(AT_A_ON_KRL_L2, KRL_EDGE) == 5.0  # ganti jalur = tunggu lagi
    assert wait_minutes(AT_A_ON_KRL_L1, WALK_EDGE) == 0.0  # jalan kaki tidak menunggu
    assert wait_minutes(AT_A_ON_FOOT, DRIVE_EDGE) == 0.0  # akses ojek tidak menunggu


@pytest.mark.parametrize("hour", [0, 7, 17])
def test_segregated_modes_ignore_traffic(hour: int) -> None:
    for mode in ("krl", "brt", WALK, DRIVE):
        assert traffic_multiplier(mode, hour) == 1.0


def test_bus_traffic_multiplier_by_hour() -> None:
    assert traffic_multiplier("metrotrans", 10) == BUS_OFF_PEAK_MULTIPLIER
    assert traffic_multiplier("mikrotrans", 17) == BUS_PEAK_MULTIPLIER


def test_fastest_step_cost(trip: TripContext) -> None:
    step = fastest_step(trip)
    cost, zone = step(AT_A_ON_FOOT, METROTRANS_EDGE)
    assert cost == 7.5 + 15.0 * BUS_OFF_PEAK_MULTIPLIER
    assert zone is None


def test_boarding_krl_is_tap_in(trip: TripContext) -> None:
    rupiah, zone = step_fare(AT_A_ON_FOOT, KRL_EDGE, trip)
    assert rupiah == 0
    assert zone == FareZone("krl", tap_in_stop="A")


def test_riding_krl_costs_nothing_until_tap_out(trip: TripContext) -> None:
    assert step_fare(AT_A_ON_KRL_L1, KRL_EDGE, trip) == (0, IN_KRL_FROM_X)
    # Ganti jalur KRL di stasiun yang sama: tetap satu perjalanan.
    assert step_fare(AT_A_ON_KRL_L2, KRL_EDGE, trip) == (0, IN_KRL_FROM_X)


def test_walking_out_of_krl_pays_by_distance(trip: TripContext) -> None:
    # Tap-out di A: X → A = 40 km → Rp3.000 + 2 × Rp1.000.
    assert step_fare(AT_A_ON_KRL_L1, WALK_EDGE, trip) == (5_000, None)


def test_krl_to_tj_pays_both(trip: TripContext) -> None:
    rupiah, zone = step_fare(AT_A_ON_KRL_L1, BRT_EDGE, trip)
    assert rupiah == 5_000 + 3_500
    assert zone == FareZone("tj", paid_idr=3_500)


def test_pending_rail_fare(trip: TripContext) -> None:
    assert pending_rail_fare(AT_A_ON_KRL_L1, trip) == 5_000
    assert pending_rail_fare(AT_A_ON_FOOT, trip) == 0


def test_walking_then_tj_pays_again(trip: TripContext) -> None:
    rupiah, zone = step_fare(AT_A_ON_FOOT, BRT_EDGE, trip)
    assert rupiah == 3_500
    assert zone == FareZone("tj", paid_idr=3_500)


def test_drive_access_is_free_and_outside_paid_area(trip: TripContext) -> None:
    assert step_fare(AT_A_ON_FOOT, DRIVE_EDGE, trip) == (0, None)


def test_cheapest_step_cost_in_rupiah(trip: TripContext) -> None:
    step = cheapest_step(trip)
    # Turun KRL lalu jalan kaki 4 menit: tarif KRL Rp5.000 + 4 menit × Rp50.
    cost, _ = step(AT_A_ON_KRL_L1, WALK_EDGE)
    assert cost == 5_000 + 4.0 * CHEAPEST_TIME_VALUE_IDR_PER_MIN
    # Naik KRL (tap-in Rp0): tunggu 5 + jalan 25 menit, ditambah penalti naik.
    cost, _ = step(AT_A_ON_FOOT, KRL_EDGE)
    assert (
        cost == 30.0 * CHEAPEST_TIME_VALUE_IDR_PER_MIN + CHEAPEST_BOARDING_PENALTY_IDR
    )


def test_walk_transfer_only_right_after_alighting() -> None:
    assert is_edge_allowed(AT_A_ON_KRL_L1, WALK_EDGE)  # baru turun KRL → boleh
    assert not is_edge_allowed(AT_A_ON_FOOT, WALK_EDGE)  # sudah jalan kaki → tidak
    assert is_edge_allowed(AT_A_ON_FOOT, KRL_EDGE)  # naik kendaraan selalu boleh


def test_access_edges_rule() -> None:
    start = Edge("O", "A", WALK, None, 0.5, 6.0, access_role=ACCESS_START)
    end = Edge("A", "D", DRIVE, None, 2.0, 6.0, access_role=ACCESS_END)
    assert is_edge_allowed(AT_A_ON_FOOT, start)  # dari titik awal selalu boleh
    assert not is_edge_allowed(AT_A_ON_FOOT, end)  # ke tujuan tanpa naik → tidak
    assert is_edge_allowed(AT_A_ON_KRL_L1, end)  # ke tujuan setelah turun → boleh


def test_boarding_penalty_only_when_boarding() -> None:
    assert boarding_penalty(AT_A_ON_FOOT, KRL_EDGE, 10.0) == 10.0  # naik pertama
    assert boarding_penalty(AT_A_ON_KRL_L2, KRL_EDGE, 10.0) == 10.0  # ganti jalur
    assert boarding_penalty(AT_A_ON_KRL_L1, KRL_EDGE, 10.0) == 0.0  # tetap di kereta
    assert boarding_penalty(AT_A_ON_KRL_L1, WALK_EDGE, 10.0) == 0.0  # turun, jalan


def test_all_step_costs_non_negative(trip: TripContext) -> None:
    edges = [KRL_EDGE, BRT_EDGE, METROTRANS_EDGE, WALK_EDGE, DRIVE_EDGE]
    states = [AT_A_ON_FOOT, AT_A_ON_KRL_L1, AT_A_ON_KRL_L2]
    all_steps = (fastest_step, cheapest_step, fewest_transfers_step, least_crowded_step)
    for make_step in all_steps:
        step = make_step(trip)
        for state in states:
            for edge in edges:
                cost, _ = step(state, edge)
                assert cost >= 0
