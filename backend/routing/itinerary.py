"""Mengubah urutan edge hasil Dijkstra menjadi itinerary (leg, waktu, tarif)."""

from dataclasses import dataclass, replace

from backend.routing.fares import (
    INTEGRATED_FARE_MODES,
    cap_integrated_fare,
    is_premium_fare,
)
from backend.routing.models import Edge, Itinerary, Leg, LonLat, SearchState
from backend.routing.weights import (
    TripContext,
    leaves_rail_zone,
    pending_rail_fare,
    ride_minutes,
    step_fare,
    wait_minutes,
)

# Tarif integrasi baru berlaku bila minimal dua kali bayar di moda terintegrasi.
MIN_RIDES_FOR_INTEGRATION = 2


def _continues_last_leg(legs: list[Leg], edge: Edge) -> bool:
    """True bila edge ini lanjutan leg terakhir (rute sama, atau sama-sama jalan kaki)."""
    if not legs:
        return False
    last = legs[-1]
    return last.mode == edge.mode and last.route_id == edge.route_id


def _join_geometry(
    first: tuple[LonLat, ...] | None, second: tuple[LonLat, ...] | None
) -> tuple[LonLat, ...] | None:
    """Sambung dua jalur. Bila salah satu tidak punya jalur asli, hasilnya None
    (klien lalu menggambar garis lewat halte-halte di `stop_ids`)."""
    if first is None or second is None:
        return None
    return first + second


@dataclass
class _FareTotals:
    """Total tarif, dipisah menurut ikut / tidak ikut batas integrasi JakLingko."""

    integrated: int = 0  # Transjakarta standar, Mikrotrans, MRT, LRT Jakarta
    integrated_rides: int = 0  # berapa kali bayar di moda terintegrasi
    not_integrated: int = 0  # KRL, LRT Jabodebek, layanan premium (Royaltrans)

    def add(
        self, amount: int, mode: str, fare_idr: int | None, trip: TripContext
    ) -> None:
        premium = fare_idr is not None and is_premium_fare(fare_idr, trip.fare_config)
        if mode in INTEGRATED_FARE_MODES and not premium:
            self.integrated += amount
            if amount > 0:
                self.integrated_rides += 1
        else:
            self.not_integrated += amount

    def integrated_after_cap(self, trip_min: float, trip: TripContext) -> int:
        """Batas JakLingko hanya untuk perjalanan **gabungan** (≥ 2 kali bayar).

        Satu kali naik MRT Rp14.000 tetap Rp14.000.
        """
        if self.integrated_rides < MIN_RIDES_FOR_INTEGRATION:
            return self.integrated
        return cap_integrated_fare(self.integrated, trip_min, trip.fare_config)


def build_itinerary(edges: list[Edge], start_stop: str, trip: TripContext) -> Itinerary:
    """Kelompokkan edge menjadi leg, lalu hitung total menit, tarif, dan transit.

    Waktu dan tarif dihitung ulang dengan fungsi yang sama dengan yang dipakai
    Dijkstra, jadi angka di itinerary selalu konsisten dengan pencarian, apa pun
    kategori yang menghasilkan rute ini.

    Tarif dipisah dua (`_FareTotals`): yang ikut batas integrasi JakLingko dan
    yang tidak. Batas integrasi baru diterapkan di akhir, pada bagian pertama saja.
    """
    legs: list[Leg] = []
    state = SearchState(start_stop, route_id=None, fare_zone=None)
    total_min = 0.0
    totals = _FareTotals()

    for edge in edges:
        wait = wait_minutes(state, edge)
        ride = ride_minutes(edge, trip)
        # Bila edge ini berarti tap-out dari kereta, tarif keretanya ditagih di sini.
        rail_exit = 0
        if leaves_rail_zone(state, edge):
            rail_exit = pending_rail_fare(state, trip)
            totals.add(rail_exit, state.fare_zone.system, None, trip)
        fare, next_zone = step_fare(state, edge, trip)
        totals.add(fare - rail_exit, edge.mode, edge.fare_idr, trip)
        total_min += wait + ride

        if _continues_last_leg(legs, edge):
            last = legs[-1]
            legs[-1] = replace(
                last,
                to_stop=edge.to_stop,
                distance_km=last.distance_km + edge.distance_km,
                ride_min=last.ride_min + ride,
                stop_ids=(*last.stop_ids, edge.to_stop),
                geometry=_join_geometry(last.geometry, edge.geometry),
            )
        else:
            legs.append(
                Leg(
                    mode=edge.mode,
                    route_id=edge.route_id,
                    from_stop=edge.from_stop,
                    to_stop=edge.to_stop,
                    distance_km=edge.distance_km,
                    wait_min=wait,
                    ride_min=ride,
                    stop_ids=(edge.from_stop, edge.to_stop),
                    geometry=edge.geometry,
                )
            )

        state = SearchState(edge.to_stop, edge.route_id, next_zone)

    # Rute yang berakhir masih di dalam kereta (tanpa edge keluar) tetap tap-out.
    if state.fare_zone is not None:
        totals.add(pending_rail_fare(state, trip), state.fare_zone.system, None, trip)
    integrated = totals.integrated_after_cap(total_min, trip)

    vehicle_legs = sum(1 for leg in legs if leg.route_id is not None)
    return Itinerary(
        legs=legs,
        total_min=total_min,
        total_fare_idr=totals.not_integrated + integrated,
        transfers=max(0, vehicle_legs - 1),
    )
