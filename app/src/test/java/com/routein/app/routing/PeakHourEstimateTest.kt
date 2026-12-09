package com.routein.app.routing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Perkiraan jam sibuk, sama dengan backend/routing/access.py (`apply_peak_hour_estimate`). */
class PeakHourEstimateTest {
    private val drive = AccessEstimate("X", Modes.DRIVE, distanceKm = 3.0, minutes = 9.0, trafficUnknown = true)

    @Test
    fun peakWindows() {
        assertFalse(Access.isPeakHour(6, 59))
        assertTrue(Access.isPeakHour(7, 0))
        assertTrue(Access.isPeakHour(9, 29))
        assertFalse(Access.isPeakHour(9, 30))
        assertTrue(Access.isPeakHour(17))
        assertTrue(Access.isPeakHour(19, 59))
        assertFalse(Access.isPeakHour(20))
    }

    @Test
    fun unknownDriveSpeedIsEstimated() {
        val peak = Access.applyPeakHourEstimate(drive, 8)
        assertEquals(3.0 / 12.0 * 60, peak.minutes, 1e-9)
        assertTrue(peak.trafficEstimated)
        // Tebakan tidak boleh memicu pesan pengalihan macet.
        assertFalse(peak.severeJam)
        assertEquals(3.0 / 25.0 * 60, Access.applyPeakHourEstimate(drive, 22).minutes, 1e-9)
    }

    @Test
    fun walkAndKnownSpeedUnchanged() {
        val walk = AccessEstimate("W", Modes.WALK, 0.5, 6.7)
        assertEquals(walk, Access.applyPeakHourEstimate(walk, 8))
        val known = drive.copy(trafficUnknown = false, minutes = 4.0)
        assertEquals(known, Access.applyPeakHourEstimate(known, 8))
    }
}
