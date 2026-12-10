"""Fungsi biaya untuk Dijkstra.

Setiap kategori dibungkus sebagai *step function*: fungsi yang menerima
(state sekarang, edge yang akan dilewati) dan mengembalikan
(biaya langkah ini, area berbayar setelah melewati edge).
Dijkstra tidak perlu tahu kategori apa yang sedang dicari; ia hanya memanggil
step function ini.
"""

from collections.abc import Callable
from dataclasses import dataclass, field

from backend.routing.crowd import CrowdConfig, crowd_multiplier
from backend.routing.fares import FareConfig, rail_fare, tj_boarding_fare
from backend.routing.graph import RailTables
from backend.routing.models import (
    ACCESS_START,
    DRIVE,
    NON_TRANSIT_MODES,
    RAIL_MODES,
    WALK,
    Edge,
    FareZone,
    SearchState,
)

# --- Pengali macet (asumsi sementara; nanti dibaca dari tabel Anggota 1) ---
# Kereta (KRL/MRT/LRT) dan BRT punya jalur sendiri (steril), jadi tidak terpengaruh
# macet. Jalan kaki tidak terpengaruh macet; durasi akses berkendara sudah
# memperhitungkan macet di access.py, jadi tidak dikali lagi di sini.
SEGREGATED_MODES = RAIL_MODES | {"brt", WALK, DRIVE}
BUS_PEAK_HOURS = frozenset({6, 7, 8, 16, 17, 18, 19})
BUS_OFF_PEAK_MULTIPLIER = 1.5
BUS_PEAK_MULTIPLIER = 3.0

# --- Tarif ---
TJ_MODES = frozenset({"brt", "metrotrans"})
# Biaya termurah (dalam rupiah) = tarif + nilai waktu + penalti tiap naik kendaraan.
# Dulu: rupiah × 1.000 + menit, sehingga hemat Rp1 selalu menang berapa pun
# tambahan waktunya → di data asli muncul rute 4–7 jam dengan 8 kali transit
# Mikrotrans gratis demi hemat Rp3.000, dan pencariannya lambat.
# Rp50/menit (= Rp3.000/jam) sengaja kecil: tarif tetap yang paling menentukan,
# tetapi memutar 1 jam lebih lama hanya sepadan bila hemat > Rp3.000.
CHEAPEST_TIME_VALUE_IDR_PER_MIN = 50
# Setiap naik kendaraan "dihargai" Rp1.000 (repot menunggu, pindah halte).
CHEAPEST_BOARDING_PENALTY_IDR = 1_000

# --- Paling sedikit transit & paling lengang ---
# Penalti diberikan setiap kali NAIK kendaraan (lihat `boarding_penalty`).
# Paling sedikit transit: 10.000 jauh lebih besar dari durasi perjalanan mana pun,
# jadi satu transit lebih sedikit selalu menang; waktu hanya tie-break.
TRANSFER_PENALTY = 10_000
# Paling lengang: penalti kecil agar rute tidak berputar-putar lewat jalur sepi.
LEAST_CROWDED_TRANSFER_PENALTY_MIN = 5.0

# --- Mode hujan (Blueprint §7.1) ---
# Jalan kaki di luar ruangan lebih dari 150 m tanpa atap diberi penalti
# 3,5 × waktu jalannya. Penalti hanya memengaruhi pilihan rute; durasi yang
# ditampilkan tetap waktu jalan sebenarnya.
RAIN_MIN_WALK_KM = 0.15
RAIN_WALK_PENALTY_FACTOR = 3.5

# --- Mode malam (Blueprint §7.1, Kereta Terakhir & AMARI) ---
# Rute yang tidak beroperasi pada jam berangkat tidak boleh dinaiki, sehingga
# pencarian beralih ke layanan 24 jam (AMARI).
MINUTES_PER_DAY = 24 * 60
# Jendela sepanjang ini (mis. '00:00-23:59') dianggap beroperasi 24 jam.
FULL_DAY_WINDOW_MIN = MINUTES_PER_DAY - 1

StepFunction = Callable[[SearchState, Edge], tuple[float, FareZone | None]]


@dataclass(frozen=True)
class TripContext:
    """Informasi perjalanan yang sama untuk semua langkah pencarian.

    `hour` = jam keberangkatan (0–23, WIB). Asumsi penyederhanaan: jam ini
    dipakai untuk seluruh perjalanan (tarif pagi TJ, pengali macet bus).
    `rail_between` = tabel jarak terpendek per sistem rel dari graf
    (`TransitGraph.rail_between`), dipakai untuk tarif kereta saat tap-out.
    `crowd` = tabel kepadatan untuk kategori paling lengang.
    `minute` = menit jam keberangkatan (0–59), untuk jam operasi mode malam.
    `rain` / `night` = mode hujan / mode malam aktif.
    """

    hour: int
    fare_config: FareConfig
    rail_between: RailTables
    crowd: CrowdConfig = field(default_factory=CrowdConfig)
    minute: int = 0
    rain: bool = False
    night: bool = False

    @property
    def minute_of_day(self) -> int:
        """Jam berangkat dalam menit sejak 00.00."""
        return self.hour * 60 + self.minute


def is_in_window(window: tuple[int, int] | None, minute_of_day: int) -> bool:
    """True bila `minute_of_day` di dalam jam operasi `window` (None = selalu)."""
    if window is None:
        return True
    start, end = window
    if (end - start) % MINUTES_PER_DAY >= FULL_DAY_WINDOW_MIN:
        return True
    if start <= end:
        return start <= minute_of_day <= end
    return minute_of_day >= start or minute_of_day <= end  # melewati tengah malam


def is_edge_running(edge: Edge, trip: TripContext) -> bool:
    """Mode malam: edge kendaraan hanya boleh bila rutenya beroperasi saat berangkat.

    Asumsi penyederhanaan (sama seperti tarif): jam berangkat dipakai untuk
    seluruh perjalanan. Tanpa mode malam semua edge boleh.
    """
    if not trip.night or edge.route_id is None:
        return True
    return is_in_window(edge.service_window, trip.minute_of_day)


def rain_penalty_minutes(edge: Edge, trip: TripContext) -> float:
    """Penalti mode hujan (menit) untuk jalan kaki terbuka lebih dari 150 m."""
    if not trip.rain or edge.mode != WALK or edge.covered:
        return 0.0
    if edge.distance_km <= RAIN_MIN_WALK_KM:
        return 0.0
    return RAIN_WALK_PENALTY_FACTOR * edge.travel_min


def is_edge_allowed(state: SearchState, edge: Edge) -> bool:
    """Aturan jalan kaki: kapan edge tanpa kendaraan boleh dilewati.

    - Akses dari titik awal ke halte kandidat: selalu boleh.
    - Transfer jalan kaki antarhalte dan keluar ke titik tujuan: hanya boleh
      **tepat setelah turun kendaraan** (`state.route_id` tidak kosong).

    Akibatnya: jalan kaki tidak bisa disambung terus (dulu muncul rute "jalan
    kaki 198 menit" di data asli), dan setiap rute minimal naik satu kendaraan.
    Edge kendaraan selalu boleh.
    """
    if edge.route_id is not None or edge.access_role == ACCESS_START:
        return True
    return state.route_id is not None


def is_boarding(state: SearchState, edge: Edge) -> bool:
    """True bila edge ini berarti naik kendaraan baru (naik pertama atau ganti rute)."""
    return edge.route_id is not None and state.route_id != edge.route_id


def traffic_multiplier(mode: str, hour: int) -> float:
    """Pengali waktu tempuh akibat macet untuk moda `mode` pada jam `hour`."""
    if mode in SEGREGATED_MODES:
        return 1.0
    if hour in BUS_PEAK_HOURS:
        return BUS_PEAK_MULTIPLIER
    return BUS_OFF_PEAK_MULTIPLIER


def wait_minutes(state: SearchState, edge: Edge) -> float:
    """Waktu tunggu rata-rata = setengah headway, hanya saat naik kendaraan baru."""
    if is_boarding(state, edge):
        return edge.headway_min / 2
    return 0.0


def ride_minutes(edge: Edge, trip: TripContext) -> float:
    """Waktu di perjalanan untuk satu edge, sudah dikali pengali macet."""
    return edge.travel_min * traffic_multiplier(edge.mode, trip.hour)


def step_minutes(state: SearchState, edge: Edge, trip: TripContext) -> float:
    """Total menit untuk melewati satu edge: tunggu (bila naik) + perjalanan."""
    return wait_minutes(state, edge) + ride_minutes(edge, trip)


def weighted_minutes(state: SearchState, edge: Edge, trip: TripContext) -> float:
    """`step_minutes` ditambah penalti mode hujan (dipakai sebagai biaya, bukan durasi)."""
    return step_minutes(state, edge, trip) + rain_penalty_minutes(edge, trip)


def pending_rail_fare(state: SearchState, trip: TripContext) -> int:
    """Tarif kereta yang harus dibayar bila penumpang tap-out di stasiun `state`.

    Rp0 bila penumpang tidak sedang di dalam area berbayar kereta. Tarif dihitung
    dari jarak / jumlah stasiun terpendek tap-in → stasiun ini (seperti cara
    operator menghitung tarif), bukan dari jalur yang benar-benar ditempuh.
    """
    zone = state.fare_zone
    if zone is None or zone.system not in RAIL_MODES or zone.tap_in_stop is None:
        return 0
    distance = trip.rail_between[zone.system][zone.tap_in_stop][state.stop_id]
    return rail_fare(
        zone.system, distance.km, distance.stations, trip.hour, trip.fare_config
    )


def leaves_rail_zone(state: SearchState, edge: Edge) -> bool:
    """True bila melewati `edge` berarti tap-out dari sistem kereta saat ini.

    Tetap di sistem yang sama (termasuk ganti jalur di stasiun yang sama) bukan
    tap-out; naik moda lain, jalan kaki, atau pindah ke sistem kereta lain = tap-out.
    """
    zone = state.fare_zone
    if zone is None or zone.system not in RAIL_MODES:
        return False
    return edge.mode != zone.system


def _tj_step_fare(
    state: SearchState, edge: Edge, trip: TripContext
) -> tuple[int, FareZone]:
    """Tarif tambahan Transjakarta untuk satu edge.

    Tarif naik = tarif rute itu (`edge.fare_idr`, dari GTFS), lihat
    `tj_boarding_fare`. Di dalam area berbayar TJ:
    - tetap di bus yang sama → Rp0;
    - transfer di halte yang sama ke rute bertarif ≤ yang sudah dibayar → Rp0;
    - transfer ke rute yang lebih mahal (mis. Royaltrans) → bayar penuh (asumsi).
    """
    config = trip.fare_config
    zone = state.fare_zone
    price = tj_boarding_fare(edge.fare_idr, trip.hour, config)
    in_tj = zone is not None and zone.system == "tj"

    if in_tj and state.route_id == edge.route_id:
        return 0, zone
    if in_tj and config.tj_free_transfer_same_stop and price <= zone.paid_idr:
        return 0, zone

    already_paid = zone.paid_idr if in_tj else 0
    return price, FareZone("tj", paid_idr=max(price, already_paid))


def step_fare(
    state: SearchState, edge: Edge, trip: TripContext
) -> tuple[int, FareZone | None]:
    """Rupiah yang dibayar saat melewati `edge`, dan area berbayar sesudahnya.

    Kereta (KRL/MRT/LRT): naik = tap-in (Rp0 dulu); selama tetap di sistem yang
    sama, termasuk ganti jalur di stasiun yang sama, Rp0. Tarifnya baru ditagih
    saat tap-out (lihat `leaves_rail_zone`). Dengan begitu biaya per langkah
    tidak pernah negatif.
    """
    exit_fare = pending_rail_fare(state, trip) if leaves_rail_zone(state, edge) else 0

    if edge.mode in RAIL_MODES:
        zone = state.fare_zone
        if zone is not None and zone.system == edge.mode:
            return 0, zone
        return exit_fare, FareZone(edge.mode, tap_in_stop=state.stop_id)

    rupiah, next_zone = _non_rail_step_fare(state, edge, trip)
    return exit_fare + rupiah, next_zone


def _non_rail_step_fare(
    state: SearchState, edge: Edge, trip: TripContext
) -> tuple[int, FareZone | None]:
    """Tarif untuk edge jalan kaki, berkendara, Transjakarta, atau Mikrotrans."""
    if edge.mode in NON_TRANSIT_MODES:
        # Jalan kaki atau berkendara berarti keluar dari stasiun/halte.
        return 0, None
    if edge.mode in TJ_MODES:
        return _tj_step_fare(state, edge, trip)
    # Mikrotrans: bayar hanya saat naik (tarif dari data, default Rp0);
    # tidak membuka area berbayar.
    if is_boarding(state, edge):
        if edge.fare_idr is not None:
            return edge.fare_idr, None
        return trip.fare_config.mikrotrans_idr, None
    return 0, None


def fastest_step(trip: TripContext) -> StepFunction:
    """Step function kategori tercepat: biaya = menit."""

    def step(state: SearchState, edge: Edge) -> tuple[float, FareZone | None]:
        return weighted_minutes(state, edge, trip), None

    return step


def cheapest_step(trip: TripContext) -> StepFunction:
    """Step function kategori termurah, semua dalam rupiah:

        tarif + Rp50 × menit + Rp1.000 setiap naik kendaraan

    Contoh: Rp3.500 / 60 menit (= Rp7.500 + penalti) tetap mengalahkan
    Rp14.000 / 40 menit (= Rp16.000 + penalti), tetapi rute gratis 276 menit
    dengan 9 kali naik (= Rp22.800) kalah dari MRT Rp14.000 / 36 menit.

    Catatan: tarif kereta ditagih saat tap-out, jadi pencarian harus berakhir
    dengan edge non-kereta. Planner selalu begitu (edge terakhir ke tujuan).
    """

    def step(state: SearchState, edge: Edge) -> tuple[float, FareZone | None]:
        rupiah, zone = step_fare(state, edge, trip)
        time_cost = CHEAPEST_TIME_VALUE_IDR_PER_MIN * weighted_minutes(
            state, edge, trip
        )
        penalty = boarding_penalty(state, edge, CHEAPEST_BOARDING_PENALTY_IDR)
        return rupiah + time_cost + penalty, zone

    return step


def boarding_penalty(state: SearchState, edge: Edge, penalty: float) -> float:
    """`penalty` bila edge ini berarti naik kendaraan, selain itu 0.

    Kenapa per NAIK, bukan per GANTI? State hanya tahu rute yang sedang dinaiki;
    setelah jalan kaki `route_id` kembali None, sehingga KRL → jalan → BRT tidak
    terdeteksi sebagai ganti rute. Karena transit = jumlah naik − 1, memberi
    penalti per naik sama dengan penalti per transit ditambah satu penalti
    konstan untuk semua rute yang naik kendaraan. Urutan rute tidak berubah,
    dan state tidak perlu ditambah.
    """
    if is_boarding(state, edge):
        return penalty
    return 0.0


def fewest_transfers_step(trip: TripContext) -> StepFunction:
    """Step function paling sedikit transit: biaya = penalti per naik + menit."""

    def step(state: SearchState, edge: Edge) -> tuple[float, FareZone | None]:
        penalty = boarding_penalty(state, edge, TRANSFER_PENALTY)
        return penalty + weighted_minutes(state, edge, trip), None

    return step


def crowded_ride_minutes(edge: Edge, trip: TripContext) -> float:
    """Waktu di perjalanan (sudah termasuk macet) dikali pengali kepadatan."""
    multiplier = crowd_multiplier(trip.crowd, edge.route_id, edge.mode, trip.hour)
    return ride_minutes(edge, trip) * multiplier


def least_crowded_step(trip: TripContext) -> StepFunction:
    """Step function paling lengang.

    Biaya = waktu tunggu + waktu perjalanan × pengali kepadatan + penalti per naik.
    """

    def step(state: SearchState, edge: Edge) -> tuple[float, FareZone | None]:
        cost = (
            wait_minutes(state, edge)
            + crowded_ride_minutes(edge, trip)
            + boarding_penalty(state, edge, LEAST_CROWDED_TRANSFER_PENALTY_MIN)
            + rain_penalty_minutes(edge, trip)
        )
        return cost, None

    return step
