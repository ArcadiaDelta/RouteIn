"""Penyederhanaan garis dengan algoritma Douglas-Peucker (ditulis sendiri).

Ide algoritmanya:
1. Tarik garis lurus dari titik pertama ke titik terakhir.
2. Cari titik di antaranya yang paling jauh dari garis lurus itu.
3. Kalau jaraknya ≤ epsilon, semua titik di antaranya boleh dibuang.
   Kalau > epsilon, titik itu dipertahankan, lalu ulangi langkah 1–3 untuk
   dua bagian: (awal → titik itu) dan (titik itu → akhir).

Hasilnya: tikungan dan bundaran tetap ada, tetapi titik-titik di ruas lurus
dibuang, sehingga ukuran file jauh lebih kecil.

Di sini "ulangi untuk dua bagian" ditulis dengan tumpukan (stack) biasa, bukan
rekursi, supaya tidak terkena batas kedalaman rekursi Python pada garis panjang.
"""

import math

# Blueprint RouteIn §2.3: ε = 0,00003° ≈ 3,3 m.
DEFAULT_EPSILON_DEG = 0.00003

Point = tuple[float, float]


def perpendicular_distance(point: Point, start: Point, end: Point) -> float:
    """Jarak tegak lurus `point` ke garis lurus `start`–`end` (dalam derajat).

    Memakai bidang datar biasa: untuk jarak beberapa meter, kelengkungan bumi
    bisa diabaikan.
    """
    (x, y), (x1, y1), (x2, y2) = point, start, end
    dx, dy = x2 - x1, y2 - y1
    length = math.hypot(dx, dy)
    if length == 0:
        return math.hypot(x - x1, y - y1)
    # Luas jajaran genjang dibagi panjang alas = tinggi = jarak tegak lurus.
    return abs(dy * x - dx * y + x2 * y1 - y2 * x1) / length


def douglas_peucker(
    points: list[Point], epsilon: float = DEFAULT_EPSILON_DEG
) -> list[Point]:
    """Sederhanakan garis `points`; titik pertama dan terakhir selalu dipertahankan."""
    if len(points) < 3:
        return list(points)

    keep = [False] * len(points)
    keep[0] = keep[-1] = True
    stack = [(0, len(points) - 1)]  # pasangan indeks (awal, akhir) yang belum diperiksa

    while stack:
        first, last = stack.pop()
        farthest_index, farthest_distance = first, 0.0
        for index in range(first + 1, last):
            distance = perpendicular_distance(
                points[index], points[first], points[last]
            )
            if distance > farthest_distance:
                farthest_index, farthest_distance = index, distance

        if farthest_distance > epsilon:
            keep[farthest_index] = True
            stack.append((first, farthest_index))
            stack.append((farthest_index, last))

    return [point for point, kept in zip(points, keep, strict=True) if kept]
