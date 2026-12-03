"""Test perkiraan akses ke halte: pilihan moda, fallback, dan efek macet."""

import pytest

from backend.routing.access import (
    DRIVE_FALLBACK_SPEED_KMH,
    MIN_TRAFFIC_SPEED_KMH,
    OFF_PEAK_ESTIMATED_SPEED_KMH,
    PEAK_ESTIMATED_SPEED_KMH,
    ROAD_DETOUR_FACTOR,
    SEVERE_JAM_SPEED_KMH,
    AccessEstimate,
    apply_peak_hour_estimate,
    apply_traffic,
    choose_access_mode,
    haversine_estimate,
    is_peak_hour,
    minutes_at_speed,
)
from backend.routing.geo import haversine_km
from backend.routing.graph import WALK_SPEED_KMH
from backend.routing.models import DRIVE, WALK, Stop

STOP = Stop("S", "Halte S", -6.2000, 106.8000)
DRIVE_ESTIMATE = AccessEstimate("S", DRIVE, distance_km=2.0, minutes=6.0)


def test_choose_access_mode_by_distance() -> None:
    assert choose_access_mode(0.5) == WALK
    assert choose_access_mode(1.0) == WALK
    assert choose_access_mode(1.01) == DRIVE


def test_fallback_walk_access() -> None:
    lat, lon = -6.2000, 106.8050  # ~0,55 km dari STOP
    estimate = haversine_estimate(lat, lon, STOP)

    road_km = haversine_km(lat, lon, STOP.lat, STOP.lon) * ROAD_DETOUR_FACTOR
    assert estimate.mode == WALK
    assert estimate.distance_km == pytest.approx(road_km)
    assert estimate.minutes == pytest.approx(minutes_at_speed(road_km, WALK_SPEED_KMH))
    assert not estimate.traffic_unknown


def test_fallback_drive_access_marks_traffic_unknown() -> None:
    lat, lon = -6.2000, 106.8150  # ~1,7 km dari STOP
    estimate = haversine_estimate(lat, lon, STOP)

    assert estimate.mode == DRIVE
    assert estimate.minutes == pytest.approx(
        minutes_at_speed(estimate.distance_km, DRIVE_FALLBACK_SPEED_KMH)
    )
    assert estimate.traffic_unknown


def test_apply_traffic_ignores_walking() -> None:
    walk = AccessEstimate("S", WALK, 0.5, 6.7)
    assert apply_traffic(walk, current_speed_kmh=3.0) == walk


def test_apply_traffic_unknown_speed() -> None:
    result = apply_traffic(DRIVE_ESTIMATE, current_speed_kmh=None)
    assert result.minutes == DRIVE_ESTIMATE.minutes
    assert result.traffic_unknown
    assert not result.severe_jam


def test_apply_traffic_severe_jam() -> None:
    result = apply_traffic(DRIVE_ESTIMATE, current_speed_kmh=5.0)
    assert result.minutes == pytest.approx(24.0)  # 2 km / 5 km/jam
    assert result.severe_jam
    assert not result.traffic_unknown


def test_apply_traffic_smooth_road() -> None:
    result = apply_traffic(DRIVE_ESTIMATE, current_speed_kmh=30.0)
    assert result.minutes == pytest.approx(4.0)
    assert not result.severe_jam


def test_apply_traffic_zero_speed_does_not_crash() -> None:
    result = apply_traffic(DRIVE_ESTIMATE, current_speed_kmh=0.0)
    assert result.minutes == pytest.approx(minutes_at_speed(2.0, MIN_TRAFFIC_SPEED_KMH))
    assert result.severe_jam


# --- Perkiraan jam sibuk (bila kecepatan lalu lintas tidak diketahui) ---


@pytest.mark.parametrize(
    ("hour", "minute", "peak"),
    [
        (6, 59, False),
        (7, 0, True),
        (9, 29, True),
        (9, 30, False),
        (17, 0, True),
        (19, 59, True),
        (20, 0, False),
    ],
)
def test_is_peak_hour(hour: int, minute: int, peak: bool) -> None:
    assert is_peak_hour(hour, minute) == peak


def test_peak_hour_estimate_replaces_unknown_drive_speed() -> None:
    unknown = AccessEstimate("S", DRIVE, 2.0, 6.0, traffic_unknown=True)
    peak = apply_peak_hour_estimate(unknown, hour=8)
    assert peak.minutes == pytest.approx(
        minutes_at_speed(2.0, PEAK_ESTIMATED_SPEED_KMH)
    )
    assert peak.traffic_estimated
    assert not peak.severe_jam  # tebakan tidak memicu pesan pengalihan
    off_peak = apply_peak_hour_estimate(unknown, hour=11)
    assert off_peak.minutes == pytest.approx(
        minutes_at_speed(2.0, OFF_PEAK_ESTIMATED_SPEED_KMH)
    )


def test_peak_hour_estimate_keeps_known_or_walking() -> None:
    known = AccessEstimate("S", DRIVE, 2.0, 4.0)  # kecepatan dari proxy
    walk = AccessEstimate("S", WALK, 0.5, 6.7)
    assert apply_peak_hour_estimate(known, hour=8) == known
    assert apply_peak_hour_estimate(walk, hour=8) == walk


def test_peak_estimate_never_counts_as_severe_jam() -> None:
    assert PEAK_ESTIMATED_SPEED_KMH >= SEVERE_JAM_SPEED_KMH
