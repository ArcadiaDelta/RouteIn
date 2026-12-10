package com.routein.app.data.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class SmartModeDetectorTest {
    @Test
    fun nightWindowIs2230To0430() {
        assertFalse(SmartModeDetector.isNightTime(LocalTime.of(22, 29)))
        assertTrue(SmartModeDetector.isNightTime(LocalTime.of(22, 30)))
        assertTrue(SmartModeDetector.isNightTime(LocalTime.of(0, 0)))
        assertTrue(SmartModeDetector.isNightTime(LocalTime.of(4, 30)))
        assertFalse(SmartModeDetector.isNightTime(LocalTime.of(4, 31)))
        assertFalse(SmartModeDetector.isNightTime(LocalTime.of(12, 0)))
    }

    @Test
    fun rainAboveHalfMillimetre() {
        assertFalse(SmartModeDetector.isRaining(0.5))
        assertTrue(SmartModeDetector.isRaining(0.6))
    }

    @Test
    fun parsesOpenMeteoCurrent() {
        val json = """{"latitude":-6.2,"current":{"time":"2026-12-10T17:00","interval":900,"precipitation":1.2,"rain":0.9}}"""
        assertEquals(1.2, SmartModeDetector.parsePrecipitation(json)!!, 0.0)
        assertEquals(0.4, SmartModeDetector.parsePrecipitation("""{"current":{"rain":0.4}}""")!!, 0.0)
        assertNull(SmartModeDetector.parsePrecipitation("""{"error":true}"""))
        assertNull(SmartModeDetector.parsePrecipitation("bukan json"))
    }

    @Test
    fun manualChoiceWinsOverAuto() {
        assertTrue(SmartModeDetector.resolve(null, auto = true))
        assertFalse(SmartModeDetector.resolve(false, auto = true))
        assertTrue(SmartModeDetector.resolve(true, auto = false))
    }
}
