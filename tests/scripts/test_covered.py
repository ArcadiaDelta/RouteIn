"""Test simpul transit beratap (covered.py)."""

import pytest

from scripts.transit.covered import hub_of, is_covered_transfer


@pytest.mark.parametrize(
    ("name", "lat", "lon", "hub"),
    [
        ("Dukuh Atas BNI", -6.2010, 106.8228, "Dukuh Atas"),
        ("Sudirman", -6.2023, 106.8233, "Dukuh Atas"),  # KRL Sudirman: satu simpul
        ("Sudirman", -6.2600, 106.8100, None),  # nama sama tetapi jauh
        ("CSW 1", -6.2384, 106.7982, "CSW / ASEAN"),
        ("Jln. Lebak Bulus Raya", -6.2895, 106.7745, None),  # halte pinggir jalan
        ("Blok M", -6.2433, 106.8007, None),
    ],
)
def test_hub_of(name: str, lat: float, lon: float, hub: str | None) -> None:
    assert hub_of(name, lat, lon) == hub


def test_covered_transfer_needs_same_hub() -> None:
    assert is_covered_transfer("Dukuh Atas", "Dukuh Atas")
    assert not is_covered_transfer("Dukuh Atas", "Manggarai")
    assert not is_covered_transfer(None, None)
