"""Simpul transit beratap (skybridge/terowongan) untuk mode hujan di aplikasi.

Blueprint §2.3/§7.1: transfer jalan kaki di simpul yang terhubung jembatan atau
terowongan beratap tidak dikenai penalti hujan. Data ini **tidak ada** di GTFS
maupun OSM dalam bentuk yang siap pakai, jadi daftarnya ditulis manual dari
Blueprint (asumsi; koordinat pusat simpul adalah perkiraan).

Sebuah halte/stasiun dianggap bagian dari simpul bila **namanya** mengandung
salah satu kata kunci simpul **dan** letaknya ≤ `HUB_RADIUS_KM` dari pusat
simpul. Syarat jarak mencegah halte lain bernama "Sudirman" yang jauh ikut.
"""

from dataclasses import dataclass

from backend.routing.geo import haversine_km
from scripts.transit.search_index import normalize

HUB_RADIUS_KM = 0.6
# Halte pinggir jalan ("Jln. Lebak Bulus Raya") bukan bagian simpul beratap,
# walau namanya mengandung nama simpul.
STREET_PREFIXES = frozenset({"jl", "jln", "jalan", "gg", "gang"})


@dataclass(frozen=True)
class CoveredHub:
    name: str
    lat: float
    lon: float
    keywords: tuple[str, ...]  # dalam bentuk `normalize`


COVERED_HUBS = (
    CoveredHub("Dukuh Atas", -6.2010, 106.8230, ("dukuh atas", "sudirman", "tosari")),
    CoveredHub("CSW / ASEAN", -6.2385, 106.7985, ("csw", "asean", "kejaksaan agung")),
    CoveredHub("Bundaran HI", -6.1935, 106.8230, ("bundaran hi",)),
    CoveredHub("Lebak Bulus", -6.2895, 106.7745, ("lebak bulus",)),
    CoveredHub("Cawang / Cikoko", -6.2430, 106.8600, ("cawang", "cikoko")),
    CoveredHub("Manggarai", -6.2100, 106.8500, ("manggarai",)),
)


def hub_of(name: str, lat: float, lon: float) -> str | None:
    """Nama simpul beratap tempat halte ini berada, atau None."""
    text = normalize(name)
    if text.split(" ", 1)[0] in STREET_PREFIXES:
        return None
    for hub in COVERED_HUBS:
        named = any(keyword in text for keyword in hub.keywords)
        if named and haversine_km(hub.lat, hub.lon, lat, lon) <= HUB_RADIUS_KM:
            return hub.name
    return None


def is_covered_transfer(hub_a: str | None, hub_b: str | None) -> bool:
    """Transfer jalan kaki beratap bila kedua ujungnya di simpul beratap yang sama."""
    return hub_a is not None and hub_a == hub_b
