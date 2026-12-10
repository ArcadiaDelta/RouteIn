package com.routein.app.ui.pathfinder

import org.junit.Assert.assertEquals
import org.junit.Test

class SmartModeMessageTest {
    @Test
    fun describesOnlyChangedModes() {
        assertEquals(
            "🌧️ Mode hujan aktif: jalan kaki terbuka > 150 m dihindari.",
            PathfinderViewModel.smartModeChangeText(false, false, true, false),
        )
        assertEquals("Mode malam mati.", PathfinderViewModel.smartModeChangeText(true, true, true, false))
    }
}
