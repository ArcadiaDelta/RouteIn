package com.routein.app.alarm

import com.routein.app.ui.state.AlarmMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepAlarmRulesTest {
    // Stasiun Manggarai (perkiraan) sebagai tujuan.
    private val manggarai = SleepAlarmConfig(targetId = "MRI", targetName = "Manggarai", targetLat = -6.2099, targetLon = 106.8502)

    @Test
    fun radiusIsSteppedAndClamped() {
        assertEquals(250, SleepAlarmRules.clampRadius(100))
        assertEquals(2000, SleepAlarmRules.clampRadius(5000))
        assertEquals(750, SleepAlarmRules.clampRadius(760))
        assertEquals(800, SleepAlarmRules.clampRadius(780))
    }

    @Test
    fun ringsOnlyInsideRadius() {
        // ±1,1 km di selatan Manggarai (0,01° lintang).
        val far = SleepAlarmRules.distanceMeters(-6.2199, 106.8502, manggarai)
        assertEquals(1112.0, far, 5.0)
        assertFalse(SleepAlarmRules.shouldRing(far, 750))
        assertTrue(SleepAlarmRules.shouldRing(far, 1200))
        // Tepat di stasiun.
        assertTrue(SleepAlarmRules.shouldRing(SleepAlarmRules.distanceMeters(-6.2099, 106.8502, manggarai), 250))
    }

    @Test
    fun modeAndVolume() {
        assertTrue(SleepAlarmRules.playsSound(AlarmMode.BOTH) && SleepAlarmRules.vibrates(AlarmMode.BOTH))
        assertFalse(SleepAlarmRules.vibrates(AlarmMode.SOUND_ONLY))
        assertFalse(SleepAlarmRules.playsSound(AlarmMode.VIBRATE_ONLY))
        assertEquals(6, SleepAlarmRules.streamVolume(7, 90))
        assertEquals(1, SleepAlarmRules.streamVolume(7, 10))
        assertEquals(7, SleepAlarmRules.streamVolume(7, 100))
    }

    @Test
    fun distanceLabels() {
        assertEquals("450 m", SleepAlarmRules.formatDistance(447.0))
        assertEquals("3,2 km", SleepAlarmRules.formatDistance(3240.0))
        assertEquals("13984 km", SleepAlarmRules.formatDistance(13_983_900.0))
    }
}
