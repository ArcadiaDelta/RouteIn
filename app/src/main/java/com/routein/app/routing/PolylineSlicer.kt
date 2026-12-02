package com.routein.app.routing

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Memotong jalur lengkap satu varian rute menjadi bagian yang benar-benar dilewati
 * satu leg (Blueprint §3.4).
 *
 * Berbeda dari versi "vertex terdekat ke halte naik & turun" di Blueprint, setiap halte
 * di leg dicocokkan berurutan ke jalur (tidak boleh mundur). Dengan begitu rute
 * melingkar (terminus awal = akhir, mis. TJ 1 Blok M–Kota) dan jalan yang dilewati dua
 * kali tidak terpotong salah. Bila hasilnya janggal (jauh lebih panjang dari garis antar
 * halte, atau ada halte yang jauh dari jalur), dipakai garis lurus antarhalte.
 */
object PolylineSlicer {
    /** Halte yang lebih jauh dari ini dari jalur dianggap tidak cocok dengan jalur. */
    const val MAX_STOP_OFFSET_KM = 0.5
    const val MAX_DETOUR_FACTOR = 2.0
    const val MAX_DETOUR_EXTRA_KM = 1.5

    private class Match(val segment: Int, val t: Double, val point: LonLat)

    fun slice(routeCoords: List<LonLat>, stops: List<LonLat>): List<LonLat> {
        if (stops.size < 2) return stops
        if (routeCoords.size < 2) return stops
        val sliced = sliceDirected(routeCoords, stops)
            ?: sliceDirected(routeCoords.asReversed(), stops)
            ?: return stops
        val direct = pathLengthKm(stops)
        val limit = max(direct * MAX_DETOUR_FACTOR, direct + MAX_DETOUR_EXTRA_KM)
        return if (pathLengthKm(sliced) <= limit) sliced else stops
    }

    private fun sliceDirected(coords: List<LonLat>, stops: List<LonLat>): List<LonLat>? {
        val segmentKm = DoubleArray(coords.size - 1) { distanceKm(coords[it], coords[it + 1]) }
        val matches = ArrayList<Match>(stops.size)
        var cursor = Match(0, 0.0, coords.first())

        stops.forEachIndexed { index, stop ->
            // Halte berikutnya dicari ke depan saja, dan tidak terlalu jauh (supaya rute
            // melingkar tidak "melompat" ke lintasan pulang).
            val budgetKm = if (index == 0) Double.MAX_VALUE else distanceKm(stops[index - 1], stop) * 4 + 3.0
            var travelled = 0.0
            var best: Match? = null
            var bestDistance = Double.MAX_VALUE
            for (segment in cursor.segment until coords.size - 1) {
                val minT = if (segment == cursor.segment) cursor.t else 0.0
                val (t, point) = project(coords[segment], coords[segment + 1], stop, minT)
                val distance = distanceKm(point, stop)
                if (distance < bestDistance) {
                    bestDistance = distance
                    best = Match(segment, t, point)
                }
                travelled += segmentKm[segment] * (1 - minT)
                if (travelled > budgetKm) break
            }
            if (best == null || bestDistance > MAX_STOP_OFFSET_KM) return null
            matches.add(best)
            cursor = best
        }

        val first = matches.first()
        val last = matches.last()
        val result = ArrayList<LonLat>()
        result.add(first.point)
        for (vertex in first.segment + 1..last.segment) result.add(coords[vertex])
        result.add(last.point)
        return result
    }

    /** Proyeksi `p` ke ruas a–b (bidang datar lokal), dengan parameter t ≥ minT. */
    private fun project(a: LonLat, b: LonLat, p: LonLat, minT: Double): Pair<Double, LonLat> {
        val k = cos(Math.toRadians(p.lat))
        val ax = a.lon * k
        val bx = b.lon * k
        val px = p.lon * k
        val dx = bx - ax
        val dy = b.lat - a.lat
        val lengthSq = dx * dx + dy * dy
        val raw = if (lengthSq == 0.0) 0.0 else ((px - ax) * dx + (p.lat - a.lat) * dy) / lengthSq
        val t = raw.coerceIn(minT, 1.0)
        return t to LonLat(a.lon + (b.lon - a.lon) * t, a.lat + (b.lat - a.lat) * t)
    }

    /** Jarak (km) pendekatan equirectangular; cukup untuk jarak pendek di Jabodetabek. */
    fun distanceKm(a: LonLat, b: LonLat): Double {
        val k = cos(Math.toRadians((a.lat + b.lat) / 2))
        val dx = (b.lon - a.lon) * k
        val dy = b.lat - a.lat
        return sqrt(dx * dx + dy * dy) * Geo.KM_PER_DEGREE_LAT
    }

    fun pathLengthKm(points: List<LonLat>): Double =
        points.zipWithNext().sumOf { (a, b) -> distanceKm(a, b) }
}
