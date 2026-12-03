"""Offset garis paralel: rute yang berbagi jalan digambar berdampingan.

Masalah: di ruas seperti Sudirman–Thamrin, belasan rute lewat jalan yang sama,
sehingga garisnya menumpuk jadi satu. Aplikasi menggeser setiap garis sejauh
`offset_index × 4,5 dp` (MapLibre `lineOffset`), jadi tugas skrip ini adalah
memberi `offset_index` yang tepat pada setiap potongan garis.

Cara kerja (sederhana dan bisa dijelaskan):
1. **Sampel**: setiap garis rute dipecah menjadi titik-titik berjarak ≤ 20 m.
2. **Grid**: setiap titik dimasukkan ke sel grid ±25 m. Sel mencatat rute mana
   saja yang lewat.
3. **Berbagi jalan**: di setiap titik, rute-rute yang lewat sel itu atau 8 sel
   tetangganya dianggap berbagi jalan. Bila ada N rute, urutkan ID-nya; rute ke-k
   mendapat `offset_index = k − (N − 1) / 2` (mis. N = 4 → −1,5, −0,5, 0,5, 1,5).
4. **Potongan**: titik berurutan dengan offset sama digabung menjadi satu
   potongan. Potongan yang lebih pendek dari 250 m ikut offset potongan
   sebelumnya (Blueprint §2.3: berbagi jalan baru dihitung bila ≥ 250 m).
   Lebar pita dibatasi `MAX_RIBBON_SLOTS` jalur.
5. **Arah**: `lineOffset` bergeser ke kanan arah gambar garis. Supaya dua rute
   yang arahnya berlawanan tetap berdampingan (tidak bertukar sisi), offset
   dibalik tandanya bila potongan mengarah ke barat (atau ke selatan, untuk
   ruas yang lebih banyak utara–selatan).
"""

import itertools
import math
from collections import defaultdict
from dataclasses import dataclass

from backend.routing.geo import haversine_km

LatLon = tuple[float, float]

SAMPLE_STEP_KM = 0.02  # jarak antartitik sampel
CELL_DEG = 0.000225  # ±25 m per sel grid
MIN_SHARED_RUN_KM = 0.25  # potongan bersama minimal 250 m (Blueprint §2.3)
# Pita garis paling lebar ±8 jalur. Di ruas tersibuk (Sudirman) bisa >20 rute;
# tanpa batas, pitanya lebih lebar dari jalannya. Bila lebih, jaraknya dirapatkan.
MAX_RIBBON_SLOTS = 8
NEIGHBOUR_OFFSETS = [(dr, dc) for dr in (-1, 0, 1) for dc in (-1, 0, 1)]


@dataclass(frozen=True)
class OffsetPiece:
    """Satu potongan garis dengan offset yang sama."""

    points: list[LatLon]
    offset_index: float


def densify(points: list[LatLon], step_km: float = SAMPLE_STEP_KM) -> list[LatLon]:
    """Tambahkan titik di antara titik garis sehingga jaraknya ≤ `step_km`."""
    if len(points) < 2:
        return list(points)
    result = [points[0]]
    for (lat1, lon1), (lat2, lon2) in itertools.pairwise(points):
        length = haversine_km(lat1, lon1, lat2, lon2)
        pieces = max(1, math.ceil(length / step_km))
        for i in range(1, pieces + 1):
            t = i / pieces
            result.append((lat1 + (lat2 - lat1) * t, lon1 + (lon2 - lon1) * t))
    return result


def cell_of(point: LatLon) -> tuple[int, int]:
    """Sel grid tempat titik berada."""
    return math.floor(point[0] / CELL_DEG), math.floor(point[1] / CELL_DEG)


def build_cell_index(
    lines: list[tuple[str, list[LatLon]]],
) -> dict[tuple[int, int], set[str]]:
    """Untuk setiap sel grid: kelompok rute yang lewat sel itu.

    `lines` berisi pasangan (kelompok, titik). Satu kelompok (mis. satu nomor
    koridor) boleh punya beberapa garis, misalnya untuk dua arahnya.
    """
    index: dict[tuple[int, int], set[str]] = defaultdict(set)
    for group, points in lines:
        for point in points:
            index[cell_of(point)].add(group)
    return index


def sharing_groups(point: LatLon, index: dict[tuple[int, int], set[str]]) -> list[str]:
    """Kelompok rute yang lewat di sekitar titik (sel sendiri + 8 tetangga), terurut."""
    row, col = cell_of(point)
    groups: set[str] = set()
    for d_row, d_col in NEIGHBOUR_OFFSETS:
        groups |= index.get((row + d_row, col + d_col), set())
    return sorted(groups)


def offset_for(group: str, sharing: list[str]) -> float:
    """`offset_index` simetris: rute ke-k dari N → k − (N − 1) / 2.

    Bila N > `MAX_RIBBON_SLOTS`, jaraknya dirapatkan supaya lebar total pita
    tetap selebar `MAX_RIBBON_SLOTS` jalur.
    """
    count = len(sharing)
    if count <= 1:
        return 0.0
    offset = sharing.index(group) - (count - 1) / 2
    if count > MAX_RIBBON_SLOTS:
        offset *= (MAX_RIBBON_SLOTS - 1) / (count - 1)
    return round(offset, 2)


def _runs(points: list[LatLon], offsets: list[float]) -> list[tuple[int, int, float]]:
    """Kelompokkan titik berurutan dengan offset sama: (awal, akhir_inklusif, offset)."""
    runs = []
    start = 0
    for i in range(1, len(points) + 1):
        if i == len(points) or offsets[i] != offsets[start]:
            runs.append((start, i - 1, offsets[start]))
            start = i
    return runs


def _run_length_km(points: list[LatLon]) -> float:
    return sum(
        haversine_km(a[0], a[1], b[0], b[1]) for a, b in itertools.pairwise(points)
    )


def _merge_short_runs(points: list[LatLon], offsets: list[float]) -> list[float]:
    """Potongan < 250 m ikut offset potongan sebelumnya (atau sesudahnya, bila pertama).

    Rute yang hanya bersinggungan sebentar (mis. di persimpangan) tidak membuat
    garis bergeser-geser, dan jumlah potongan garis tetap sedikit.
    """
    result = list(offsets)
    runs = _runs(points, result)
    for number, (start, end, _) in enumerate(runs):
        if _run_length_km(points[start : end + 1]) >= MIN_SHARED_RUN_KM:
            continue
        if number > 0:
            replacement = result[runs[number - 1][0]]
        elif len(runs) > 1:
            replacement = runs[1][2]
        else:
            continue
        for i in range(start, end + 1):
            result[i] = replacement
    return result


def _direction_sign(points: list[LatLon]) -> float:
    """+1 bila potongan mengarah ke "arah baku" (timur, atau utara), selain itu −1."""
    (lat1, lon1), (lat2, lon2) = points[0], points[-1]
    d_lon = (lon2 - lon1) * math.cos(math.radians((lat1 + lat2) / 2))
    d_lat = lat2 - lat1
    if abs(d_lon) >= abs(d_lat):
        return 1.0 if d_lon >= 0 else -1.0
    return 1.0 if d_lat >= 0 else -1.0


def split_by_offset(
    group: str, points: list[LatLon], index: dict[tuple[int, int], set[str]]
) -> list[OffsetPiece]:
    """Potong satu garis rute menjadi potongan-potongan dengan `offset_index`.

    `points` harus sudah dipadatkan dengan `densify`. Potongan berurutan
    berbagi satu titik ujung supaya garisnya tetap tersambung.
    """
    if len(points) < 2:
        return []
    raw = [offset_for(group, sharing_groups(p, index)) for p in points]
    offsets = _merge_short_runs(points, raw)

    pieces = []
    for start, end, offset in _runs(points, offsets):
        piece = points[start : min(end + 2, len(points))]  # +1 titik penyambung
        if len(piece) < 2:
            continue
        signed = offset * _direction_sign(piece) if offset else 0.0
        pieces.append(OffsetPiece(piece, signed))
    return pieces
