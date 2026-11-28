"""Aturan tarif KRL, Transjakarta, dan Mikrotrans.

Angka tarif tidak ditulis di tengah kode: semuanya ada di `FareConfig` dan bisa
dibaca dari file JSON (`load_fare_config`). Sumber angka: PRD AwasLewat
(Bisnis.com, Januari 2026; RRI, Juli 2026).
"""

import json
import math
from dataclasses import dataclass
from pathlib import Path


@dataclass(frozen=True)
class FareConfig:
    """Semua angka tarif. Nilai default = aturan per November 2026."""

    krl_base_idr: int = 3_000
    krl_base_km: float = 25.0
    krl_step_idr: int = 1_000
    krl_step_km: float = 10.0

    tj_flat_idr: int = 3_500
    tj_morning_idr: int = 2_000
    tj_morning_start_hour: int = 5  # inklusif: mulai 05.00
    tj_morning_end_hour: int = 7  # eksklusif: sampai 06.59
    # Aturan transfer gratis antarkoridor belum pasti; default = gratis di halte sama.
    tj_free_transfer_same_stop: bool = True

    mikrotrans_idr: int = 0

    # Tarif integrasi JakLingko (Blueprint RouteIn §7.1): total tarif moda
    # terintegrasi dalam satu perjalanan ≤ 3 jam dibatasi Rp10.000. KRL tidak ikut.
    integrated_cap_idr: int = 10_000
    integrated_window_min: float = 180.0


# Moda yang ikut tarif integrasi JakLingko. MRT/LRT menyusul saat datanya ada.
INTEGRATED_FARE_MODES = frozenset({"brt", "metrotrans", "mikrotrans", "mrt", "lrt"})


def cap_integrated_fare(
    integrated_idr: int, trip_min: float, config: FareConfig
) -> int:
    """Terapkan batas tarif integrasi JakLingko pada total tarif moda terintegrasi.

    Batas hanya berlaku bila seluruh perjalanan selesai dalam jendela waktunya
    (default 3 jam). Diterapkan pada total itinerary, bukan di dalam Dijkstra.
    """
    if trip_min > config.integrated_window_min:
        return integrated_idr
    return min(integrated_idr, config.integrated_cap_idr)


def load_fare_config(path: Path) -> FareConfig:
    """Baca konfigurasi tarif dari file JSON. Kunci yang tidak ada memakai default."""
    with path.open(encoding="utf-8") as file:
        raw = json.load(file)
    return FareConfig(**raw)


def krl_fare(distance_km: float, config: FareConfig) -> int:
    """Tarif KRL untuk satu perjalanan (tap-in sampai tap-out) sejauh `distance_km`.

    Rp3.000 untuk 25 km pertama, lalu Rp1.000 untuk setiap 10 km berikutnya.
    Sisa jarak dibulatkan ke atas: 26 km dan 35 km sama-sama Rp4.000.
    """
    extra_km = max(0.0, distance_km - config.krl_base_km)
    extra_steps = math.ceil(extra_km / config.krl_step_km)
    return config.krl_base_idr + extra_steps * config.krl_step_idr


def tj_fare(hour: int, config: FareConfig) -> int:
    """Tarif sekali naik Transjakarta bertarif standar pada jam `hour` (0–23)."""
    if config.tj_morning_start_hour <= hour < config.tj_morning_end_hour:
        return config.tj_morning_idr
    return config.tj_flat_idr


def is_premium_fare(base_fare_idr: int, config: FareConfig) -> bool:
    """True untuk layanan bertarif di atas tarif standar (mis. Royaltrans).

    Layanan premium tidak mendapat potongan pagi dan tidak ikut batas tarif
    integrasi JakLingko.
    """
    return base_fare_idr > config.tj_flat_idr


def tj_boarding_fare(base_fare_idr: int | None, hour: int, config: FareConfig) -> int:
    """Tarif sekali naik satu rute Transjakarta.

    - Tarif rute tidak diketahui (None) → tarif standar (dengan potongan pagi).
    - Tarif rute = tarif standar → ikut potongan pagi 05.00–06.59.
    - Tarif lain (Rp0 untuk Rusun/Wisata, Rp15.000+ untuk premium) → apa adanya.
    """
    if base_fare_idr is None or base_fare_idr == config.tj_flat_idr:
        return tj_fare(hour, config)
    return base_fare_idr
