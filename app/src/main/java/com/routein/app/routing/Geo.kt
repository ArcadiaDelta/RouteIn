package com.routein.app.routing

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/** Perhitungan jarak dan pencarian halte berdekatan (port dari backend/routing/geo.py). */
object Geo {
    const val EARTH_RADIUS_KM = 6371.0
    const val KM_PER_DEGREE_LAT = 111.32

    /** Blueprint §7.2: 3 halte terdekat dalam 2,5 km. */
    const val CANDIDATE_RADIUS_KM = 2.5
    const val CANDIDATE_COUNT = 3

    /** Jarak great-circle antara dua koordinat, dalam km. */
    fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dPhi = Math.toRadians(lat2 - lat1)
        val dLambda = Math.toRadians(lon2 - lon1)
        val sinPhi = sin(dPhi / 2)
        val sinLambda = sin(dLambda / 2)
        val a = sinPhi * sinPhi + cos(phi1) * cos(phi2) * sinLambda * sinLambda
        return 2 * EARTH_RADIUS_KM * asin(sqrt(a))
    }

    fun stopDistanceKm(a: Stop, b: Stop): Double = haversineKm(a.lat, a.lon, b.lat, b.lon)

    /**
     * `count` halte terdekat dalam radius `radiusKm`, terurut dari yang paling dekat.
     * Urutan stabil (halte berjarak sama mengikuti urutan masukan), sama seperti Python.
     */
    fun nearestStops(
        stops: Iterable<Stop>,
        lat: Double,
        lon: Double,
        count: Int = CANDIDATE_COUNT,
        radiusKm: Double = CANDIDATE_RADIUS_KM,
    ): List<Pair<Stop, Double>> {
        val inRadius = ArrayList<Pair<Stop, Double>>()
        for (stop in stops) {
            val distance = haversineKm(lat, lon, stop.lat, stop.lon)
            if (distance <= radiusKm) inRadius.add(stop to distance)
        }
        return inRadius.sortedBy { it.second }.take(count)
    }

    private fun gridCellSizeDeg(stops: List<Stop>, maxKm: Double): Double {
        val maxAbsLat = stops.maxOf { kotlin.math.abs(it.lat) }
        val kmPerDegreeLon = KM_PER_DEGREE_LAT * cos(Math.toRadians(maxAbsLat))
        return maxKm / kmPerDegreeLon
    }

    /**
     * Semua pasangan halte berjarak <= `maxKm`, lewat grid seukuran `maxKm`.
     * Setiap pasangan sekali saja sebagai (a, b, jarak) dengan a.id < b.id.
     * Urutan hasil sama dengan versi Python (urutan sel = urutan kemunculan pertama).
     */
    fun findClosePairs(stops: List<Stop>, maxKm: Double): List<Triple<Stop, Stop, Double>> {
        if (stops.isEmpty() || maxKm <= 0) return emptyList()

        val cellSize = gridCellSizeDeg(stops, maxKm)
        val grid = LinkedHashMap<Long, MutableList<Stop>>()
        val cells = LinkedHashMap<Long, Pair<Int, Int>>()
        for (stop in stops) {
            val row = floor(stop.lat / cellSize).toInt()
            val col = floor(stop.lon / cellSize).toInt()
            val key = cellKey(row, col)
            grid.getOrPut(key) { cells[key] = row to col; ArrayList() }.add(stop)
        }

        val pairs = ArrayList<Triple<Stop, Stop, Double>>()
        for ((key, cellStops) in grid) {
            val (row, col) = cells.getValue(key)
            for (dRow in -1..1) {
                for (dCol in -1..1) {
                    val neighbours = grid[cellKey(row + dRow, col + dCol)] ?: continue
                    for (a in cellStops) {
                        for (b in neighbours) {
                            if (a.id >= b.id) continue
                            val distance = stopDistanceKm(a, b)
                            if (distance <= maxKm) pairs.add(Triple(a, b, distance))
                        }
                    }
                }
            }
        }
        return pairs
    }

    private fun cellKey(row: Int, col: Int): Long = (row.toLong() shl 32) or (col.toLong() and 0xffffffffL)
}
