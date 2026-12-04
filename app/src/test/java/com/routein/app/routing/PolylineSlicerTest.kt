package com.routein.app.routing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PolylineSlicerTest {
    // Jalur lurus ke timur di lintang -6,2: tiap 0,01° ≈ 1,1 km.
    private val line = (0..10).map { LonLat(106.80 + it * 0.01, -6.20) }

    @Test
    fun slicesBetweenBoardingAndAlighting() {
        val stops = listOf(LonLat(106.821, -6.2005), LonLat(106.85, -6.2), LonLat(106.874, -6.1995))
        val sliced = PolylineSlicer.slice(line, stops)
        assertEquals(106.821, sliced.first().lon, 1e-6)
        assertEquals(106.874, sliced.last().lon, 1e-6)
        assertTrue(sliced.zipWithNext().all { (a, b) -> b.lon >= a.lon })
    }

    @Test
    fun reverseDirectionUsesReversedLine() {
        val stops = listOf(LonLat(106.874, -6.2), LonLat(106.821, -6.2))
        val sliced = PolylineSlicer.slice(line, stops)
        assertEquals(106.874, sliced.first().lon, 1e-6)
        assertEquals(106.821, sliced.last().lon, 1e-6)
    }

    @Test
    fun loopRouteDoesNotJumpToReturnLeg() {
        // Rute melingkar: ke timur di -6,20 lalu kembali ke barat di -6,201 (jalan paralel).
        val loop = line + line.reversed().map { LonLat(it.lon, -6.201) }
        val stops = listOf(LonLat(106.82, -6.2), LonLat(106.83, -6.2))
        val sliced = PolylineSlicer.slice(loop, stops)
        assertTrue(PolylineSlicer.pathLengthKm(sliced) < 1.5)
    }

    @Test
    fun farFromLineFallsBackToStops() {
        val stops = listOf(LonLat(106.82, -6.30), LonLat(106.85, -6.30))
        assertEquals(stops, PolylineSlicer.slice(line, stops))
    }
}
