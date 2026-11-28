"""Mengubah urutan edge hasil Dijkstra menjadi itinerary (leg, waktu, tarif)."""

from dataclasses import replace

from backend.routing.fares import cap_integrated_fare, is_premium_fare
from backend.routing.models import Edge, Itinerary, Leg, LonLat, SearchState
from backend.routing.weights import (
    TripContext,
    pending_krl_fare,
    ride_minutes,
    step_fare,
    wait_minutes,
)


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


def _is_premium(edge: Edge, trip: TripContext) -> bool:
    """True bila edge ini milik layanan premium (tidak ikut batas JakLingko)."""
    return edge.fare_idr is not None and is_premium_fare(
        edge.fare_idr, trip.fare_config
    )


def build_itinerary(edges: list[Edge], start_stop: str, trip: TripContext) -> Itinerary:
    """Kelompokkan edge menjadi leg, lalu hitung total menit, tarif, dan transit.

    Waktu dan tarif dihitung ulang dengan fungsi yang sama dengan yang dipakai
    Dijkstra, jadi angka di itinerary selalu konsisten dengan pencarian, apa pun
    kategori yang menghasilkan rute ini.

    Tarif dipisah tiga: KRL, layanan premium (mis. Royaltrans), dan moda
    terintegrasi JakLingko (Transjakarta bertarif standar, Mikrotrans, dll.).
    Batas tarif integrasi baru diterapkan di akhir, hanya pada bagian terakhir.
    """
    legs: list[Leg] = []
    state = SearchState(start_stop, route_id=None, fare_zone=None)
    total_min = 0.0
    krl_fare_total = 0
    premium_fare_total = 0
    integrated_fare_total = 0

    for edge in edges:
        wait = wait_minutes(state, edge)
        ride = ride_minutes(edge, trip)
        # Bila edge ini bukan KRL, tarif KRL yang tertunda ditagih (tap-out) di sini.
        krl_exit = 0 if edge.mode == "krl" else pending_krl_fare(state, trip)
        fare, next_zone = step_fare(state, edge, trip)
        total_min += wait + ride
        krl_fare_total += krl_exit
        if _is_premium(edge, trip):
            premium_fare_total += fare - krl_exit
        else:
            integrated_fare_total += fare - krl_exit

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

    # Rute yang berakhir masih di dalam KRL (tanpa edge keluar) tetap harus tap-out.
    krl_fare_total += pending_krl_fare(state, trip)
    integrated = cap_integrated_fare(integrated_fare_total, total_min, trip.fare_config)

    vehicle_legs = sum(1 for leg in legs if leg.route_id is not None)
    return Itinerary(
        legs=legs,
        total_min=total_min,
        total_fare_idr=krl_fare_total + premium_fare_total + integrated,
        transfers=max(0, vehicle_legs - 1),
    )
