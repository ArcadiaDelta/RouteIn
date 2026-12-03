"""Test offset garis paralel (offsets.py) dengan garis buatan."""

import pytest

from scripts.transit.offsets import (
    MAX_RIBBON_SLOTS,
    build_cell_index,
    densify,
    offset_for,
    split_by_offset,
)

# Satu derajat bujur di lintang −6,2 ≈ 110,6 km; 0,01° ≈ 1,1 km.
LAT = -6.2


def _east(
    lon_from: float, lon_to: float, lat: float = LAT
) -> list[tuple[float, float]]:
    """Garis lurus ke timur, sudah dipadatkan."""
    return densify([(lat, lon_from), (lat, lon_to)])


def test_densify_step() -> None:
    points = densify([(LAT, 106.80), (LAT, 106.81)])  # ±1,1 km
    assert points[0] == (LAT, 106.80)
    assert points[-1] == (LAT, 106.81)
    assert len(points) >= 1.1 / 0.02  # titik tiap ≤ 20 m


@pytest.mark.parametrize(
    ("group", "sharing", "expected"),
    [
        ("A", ["A"], 0.0),
        ("A", ["A", "B"], -0.5),
        ("B", ["A", "B"], 0.5),
        ("B", ["A", "B", "C"], 0.0),
        ("D", ["A", "B", "C", "D"], 1.5),
    ],
)
def test_offset_for(group: str, sharing: list[str], expected: float) -> None:
    assert offset_for(group, sharing) == expected


def test_offset_for_caps_ribbon_width() -> None:
    sharing = [f"R{i:02d}" for i in range(21)]
    outermost = offset_for("R20", sharing)
    assert outermost == pytest.approx((MAX_RIBBON_SLOTS - 1) / 2)


def test_two_routes_on_same_road_get_opposite_offsets() -> None:
    a, b = _east(106.80, 106.82), _east(106.80, 106.82, lat=LAT + 0.00005)  # ±5 m
    index = build_cell_index([("A", a), ("B", b)])
    assert [p.offset_index for p in split_by_offset("A", a, index)] == [-0.5]
    assert [p.offset_index for p in split_by_offset("B", b, index)] == [0.5]


def test_opposite_direction_keeps_side() -> None:
    """Rute B digambar ke barat: tanda offset dibalik supaya tetap di sisi yang sama."""
    a = _east(106.80, 106.82)
    b = list(reversed(_east(106.80, 106.82)))
    index = build_cell_index([("A", a), ("B", b)])
    assert split_by_offset("B", b, index)[0].offset_index == -0.5


def test_route_splits_where_roads_diverge() -> None:
    """A dan B berbagi 1,1 km, lalu A lanjut sendirian 1,1 km."""
    shared = _east(106.80, 106.81)
    a = shared + _east(106.81, 106.82)[1:]
    b = shared
    index = build_cell_index([("A", a), ("B", b)])
    pieces = split_by_offset("A", a, index)
    assert [p.offset_index for p in pieces] == [-0.5, 0.0]
    assert pieces[0].points[-1] == pieces[1].points[0]  # potongan tetap tersambung


def test_short_touch_is_ignored() -> None:
    """B hanya menyentuh A sepanjang ±100 m: A tetap satu potongan offset 0."""
    a = _east(106.80, 106.82)
    b = _east(106.8100, 106.8109)
    index = build_cell_index([("A", a), ("B", b)])
    assert [p.offset_index for p in split_by_offset("A", a, index)] == [0.0]
