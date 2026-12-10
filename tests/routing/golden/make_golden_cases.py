"""Generator kasus uji emas (golden cases) untuk mesin rute versi Kotlin.

Mesin Python adalah acuan. Skrip ini menjalankan mesin Python pada graf uji
`jabodetabek_small.json` dan menyimpan hasil yang benar ke `golden_cases.json`.
Test Kotlin (`MultiModalDijkstraEngine`) cukup membaca file itu, menjalankan
mesinnya dengan masukan yang sama, lalu membandingkan hasilnya.

Supaya hasilnya tidak bergantung pada OSRM/TomTom, setiap kasus menyertakan
**perkiraan akses ke halte kandidat yang sudah jadi** (`origin_access`,
`destination_access`). Mesin Kotlin memakai angka itu apa adanya sebagai biaya
edge dari node virtual titik awal, dan ke node virtual tujuan.

Jalankan dari root proyek setiap kali aturan mesin berubah:
    python -m tests.routing.golden.make_golden_cases
"""

import asyncio
import json
import re
from pathlib import Path
from typing import Any

from backend.routing import access, crowd, fares, geo, graph, planner, weights
from backend.routing.access import (
    AccessEstimate,
    AccessProvider,
    apply_peak_hour_estimate,
)
from backend.routing.dedupe import BADGE_ORDER
from backend.routing.fares import FareConfig
from backend.routing.geo import find_close_pairs
from backend.routing.graph import TransitGraph, build_graph, load_network
from backend.routing.models import Itinerary, Stop
from backend.routing.planner import Point, candidate_stops, plan_trip
from backend.routing.weights import TripContext
from tests.routing.test_planner_scenarios import (
    FIXTURE_PATH,
    JAM_DESTINATION,
    JAM_ORIGIN,
    JAMMED_SPEED_KMH,
    SCENARIOS,
    FakeTrafficAccess,
)

GOLDEN_PATH = Path(__file__).parent / "golden_cases.json"
FORMAT_VERSION = 1
# 06.00: tarif TJ pagi + jam sibuk; 10.00: di luar jam sibuk; 17.00: jam sibuk sore.
HOURS = (6, 10, 17)
JAM_CASE_HOUR = 10
# Mode hujan: jam sibuk sore. Mode malam: setelah KRL Cikarang tutup (21.30)
# tetapi KRL Bogor masih jalan, dan setelah semua KRL tutup (22.00).
RAIN_HOUR = 17
NIGHT_TIMES = ((21, 45), (22, 45))
# Kasus malam yang tetap punya rute: koridor TJ-1 saja.
NIGHT_BUS_ORIGIN = Point(-6.2440, 106.7995)
NIGHT_BUS_DESTINATION = Point(-6.1760, 106.8240)
DECIMALS = 4  # angka desimal dibulatkan supaya file stabil dan mudah dibaca
MINUTES_TOLERANCE = 0.01  # selisih menit yang masih dianggap sama di test Kotlin


class RecordingAccess:
    """Membungkus provider akses dan mencatat semua perkiraan yang diberikannya."""

    def __init__(self, inner: AccessProvider) -> None:
        self.inner = inner
        self.recorded: dict[tuple[bool, str], AccessEstimate] = {}

    async def estimate(
        self, lat: float, lon: float, stop: Stop, *, to_stop: bool = True
    ) -> AccessEstimate:
        result = await self.inner.estimate(lat, lon, stop, to_stop=to_stop)
        self.recorded[(to_stop, stop.id)] = result
        return result


def _round(value: float) -> float:
    return round(value, DECIMALS)


def _slug(name: str) -> str:
    """'Depok → Monas' → 'depok-monas'."""
    return re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-")


def rules_section() -> dict[str, Any]:
    """Semua konstanta yang harus dipakai mesin Kotlin agar hasilnya sama."""
    return {
        "candidate_radius_km": geo.CANDIDATE_RADIUS_KM,
        "candidate_count": geo.CANDIDATE_COUNT,
        "max_walk_transfer_km": graph.MAX_WALK_TRANSFER_KM,
        "walk_speed_kmh": graph.WALK_SPEED_KMH,
        "walk_access_max_km": access.WALK_ACCESS_MAX_KM,
        "severe_jam_speed_kmh": access.SEVERE_JAM_SPEED_KMH,
        "reroute_min_saving_min": planner.REROUTE_MIN_SAVING_MIN,
        "reroute_template": planner.REROUTE_TEMPLATE,
        "reroute_separator": planner.REROUTE_SEPARATOR,
        "segregated_modes": sorted(weights.SEGREGATED_MODES),
        "bus_peak_hours": sorted(weights.BUS_PEAK_HOURS),
        "bus_off_peak_multiplier": weights.BUS_OFF_PEAK_MULTIPLIER,
        "bus_peak_multiplier": weights.BUS_PEAK_MULTIPLIER,
        "cheapest_time_value_idr_per_min": weights.CHEAPEST_TIME_VALUE_IDR_PER_MIN,
        "cheapest_boarding_penalty_idr": weights.CHEAPEST_BOARDING_PENALTY_IDR,
        "transfer_penalty": weights.TRANSFER_PENALTY,
        "least_crowded_transfer_penalty_min": weights.LEAST_CROWDED_TRANSFER_PENALTY_MIN,
        "tj_modes": sorted(weights.TJ_MODES),
        "integrated_fare_modes": sorted(fares.INTEGRATED_FARE_MODES),
        "fare_config": vars(FareConfig()),
        "crowd": {
            "peak_hours": sorted(crowd.DEFAULT_PEAK_HOURS),
            "peak_by_mode": crowd.DEFAULT_PEAK_BY_MODE,
            "off_peak_by_mode": crowd.DEFAULT_OFF_PEAK_BY_MODE,
        },
        "badge_order": list(BADGE_ORDER),
        "tj_fare_rule": (
            "Tarif naik TJ = fare_idr segmen (tanpa fare_idr → tarif standar). "
            "Potongan pagi hanya untuk tarif standar. Transfer di halte sama gratis "
            "bila tarif rute baru ≤ tarif tertinggi yang sudah dibayar; lebih mahal "
            "→ bayar penuh. Layanan premium (> tarif standar) tidak ikut batas "
            "integrasi."
        ),
        "peak_hour_estimate": {
            "windows_min": [list(window) for window in access.PEAK_WINDOWS_MIN],
            "peak_speed_kmh": access.PEAK_ESTIMATED_SPEED_KMH,
            "off_peak_speed_kmh": access.OFF_PEAK_ESTIMATED_SPEED_KMH,
            "note": (
                "Hanya untuk akses berkendara yang kecepatannya tidak diketahui. "
                "Angka di origin_access/destination_access sudah memakainya."
            ),
        },
        "walk_rule": (
            "Edge tanpa kendaraan (transfer jalan kaki antarhalte, dan edge ke "
            "titik tujuan) hanya boleh dilewati tepat setelah turun kendaraan "
            "(route_id state tidak kosong). Edge dari titik awal selalu boleh."
        ),
        "rain": {
            "min_walk_km": weights.RAIN_MIN_WALK_KM,
            "walk_penalty_factor": weights.RAIN_WALK_PENALTY_FACTOR,
            "note": (
                "Penalti = faktor × travel_min untuk edge jalan kaki (transfer "
                "maupun akses) yang distance_km > min_walk_km dan tidak beratap. "
                "Transfer beratap = kedua halte punya covered_hub yang sama. "
                "Ditambahkan ke biaya semua kategori (termurah: × nilai waktu); "
                "durasi itinerary tidak berubah."
            ),
        },
        "night": {
            "full_day_window_min": weights.FULL_DAY_WINDOW_MIN,
            "note": (
                "Mode malam: edge kendaraan hanya boleh bila jam berangkat "
                "(hour:minute) ada di operating_hours rutenya (batas inklusif; "
                "selesai < mulai = melewati tengah malam; kosong = selalu)."
            ),
        },
        "minutes_tolerance": MINUTES_TOLERANCE,
    }


def graph_section(transit_graph: TransitGraph) -> dict[str, Any]:
    """Graf uji apa adanya + turunan yang harus sama di Kotlin."""
    raw = json.loads(FIXTURE_PATH.read_text(encoding="utf-8"))
    stops = list(transit_graph.stops.values())
    walk_pairs = find_close_pairs(stops, graph.MAX_WALK_TRANSFER_KM)
    return {
        "stops": raw["stops"],
        "route_segments": raw["route_segments"],
        "derived_walk_transfers": sorted(
            [a.id, b.id, _round(distance)] for a, b, distance in walk_pairs
        ),
    }


def _access_list(
    transit_graph: TransitGraph,
    point: Point,
    recorder: RecordingAccess,
    to_stop: bool,
    hour: int,
) -> list[dict[str, Any]]:
    """Akses ke **semua** halte kandidat (3 terdekat + stasiun tambahan), urut jarak.

    Angkanya sudah termasuk perkiraan jam sibuk, persis seperti yang dipakai
    mesin rute. Kotlin memakai angka ini apa adanya (tidak menghitung ulang).
    """
    result = []
    for stop in candidate_stops(transit_graph, point):
        recorded = recorder.recorded[(to_stop, stop.id)]
        estimate = apply_peak_hour_estimate(recorded, hour)
        result.append(
            {
                "stop_id": stop.id,
                "mode": estimate.mode,
                "distance_km": _round(estimate.distance_km),
                "minutes": _round(estimate.minutes),
                "severe_jam": estimate.severe_jam,
            }
        )
    return result


def _itinerary_json(itinerary: Itinerary) -> dict[str, Any]:
    return {
        "badges": itinerary.badges,
        "total_min": _round(itinerary.total_min),
        "total_fare_idr": itinerary.total_fare_idr,
        "transfers": itinerary.transfers,
        "reroute_message": itinerary.reroute_message,
        "legs": [
            {
                "mode": leg.mode,
                "route_id": leg.route_id,
                "from": leg.from_stop,
                "to": leg.to_stop,
                "duration_min": _round(leg.duration_min),
            }
            for leg in itinerary.legs
        ],
    }


def build_case(
    transit_graph: TransitGraph,
    case_id: str,
    description: str,
    origin: Point,
    destination: Point,
    hour: int,
    inner_access: AccessProvider,
    *,
    minute: int = 0,
    rain: bool = False,
    night: bool = False,
) -> dict[str, Any]:
    """Jalankan mesin Python untuk satu kasus dan susun hasilnya."""
    recorder = RecordingAccess(inner_access)
    trip = TripContext(
        hour,
        FareConfig(),
        transit_graph.rail_between,
        minute=minute,
        rain=rain,
        night=night,
    )
    itineraries = asyncio.run(
        plan_trip(transit_graph, origin, destination, trip, recorder)
    )
    return {
        "id": case_id,
        "description": description,
        "hour": hour,
        "minute": minute,
        "rain": rain,
        "night": night,
        "origin": {"lat": origin.lat, "lon": origin.lon},
        "destination": {"lat": destination.lat, "lon": destination.lon},
        "origin_access": _access_list(transit_graph, origin, recorder, True, hour),
        "destination_access": _access_list(
            transit_graph, destination, recorder, False, hour
        ),
        "expected_itineraries": [_itinerary_json(it) for it in itineraries],
    }


def build_golden_cases() -> dict[str, Any]:
    """Isi lengkap `golden_cases.json`."""
    transit_graph = build_graph(*load_network(FIXTURE_PATH))
    cases = []
    for scenario in SCENARIOS:
        for hour in HOURS:
            cases.append(
                build_case(
                    transit_graph,
                    f"{_slug(scenario.name)}-{hour:02d}",
                    f"{scenario.name}, berangkat pukul {hour:02d}.00",
                    scenario.origin,
                    scenario.destination,
                    hour,
                    FakeTrafficAccess({}),
                )
            )
    for scenario in SCENARIOS:
        cases.append(
            build_case(
                transit_graph,
                f"{_slug(scenario.name)}-hujan-{RAIN_HOUR:02d}",
                f"{scenario.name}, mode hujan, berangkat pukul {RAIN_HOUR:02d}.00",
                scenario.origin,
                scenario.destination,
                RAIN_HOUR,
                FakeTrafficAccess({}),
                rain=True,
            )
        )
        for hour, minute in NIGHT_TIMES:
            cases.append(
                build_case(
                    transit_graph,
                    f"{_slug(scenario.name)}-malam-{hour:02d}{minute:02d}",
                    f"{scenario.name}, mode malam, berangkat pukul {hour:02d}.{minute:02d}",
                    scenario.origin,
                    scenario.destination,
                    hour,
                    FakeTrafficAccess({}),
                    minute=minute,
                    night=True,
                )
            )
    cases.append(
        build_case(
            transit_graph,
            "blok-m-monas-malam-2330",
            "Blok M → Monas, mode malam pukul 23.30: hanya TJ-1 (24 jam) yang jalan",
            NIGHT_BUS_ORIGIN,
            NIGHT_BUS_DESTINATION,
            23,
            FakeTrafficAccess({}),
            minute=30,
            night=True,
        )
    )
    cases.append(
        build_case(
            transit_graph,
            "macet-cakung",
            "Akses ke Cakung macet parah (5 km/jam) → dialihkan via Kranji",
            JAM_ORIGIN,
            JAM_DESTINATION,
            JAM_CASE_HOUR,
            FakeTrafficAccess({"CUK": JAMMED_SPEED_KMH}),
        )
    )
    return {
        "format_version": FORMAT_VERSION,
        "_comment": (
            "Dibuat oleh tests/routing/golden/make_golden_cases.py dari mesin rute "
            "Python (acuan). Jangan diedit manual. Koordinat graf uji adalah "
            "PERKIRAAN, bukan data asli."
        ),
        "rules": rules_section(),
        "graph": graph_section(transit_graph),
        "cases": cases,
    }


def to_json_text(content: dict[str, Any]) -> str:
    """Format JSON yang dipakai untuk file (stabil, mudah di-diff)."""
    return json.dumps(content, ensure_ascii=False, indent=1) + "\n"


if __name__ == "__main__":
    GOLDEN_PATH.write_text(to_json_text(build_golden_cases()), encoding="utf-8")
    print(f"Ditulis: {GOLDEN_PATH}")
