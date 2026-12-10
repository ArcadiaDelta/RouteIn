package com.routein.app.data.transit

import org.junit.Assert.assertEquals
import org.junit.Test

class TrainSchedulesTest {
    private fun dep(no: String, time: String, line: String = "KRL-B", station: String = "KRL-MANGGARAI") =
        TrainDeparture(no, line, "Commuter Line", "#000000", station, "Manggarai", "Bogor", time, false)

    private val all = listOf(
        dep("a", "05:00"), dep("b", "21:30"), dep("c", "23:50"), dep("d", "00:15"),
        dep("e", "22:00", line = "KRL-C"), dep("f", "22:00", station = "KRL-BOGOR"),
    )

    @Test
    fun upcomingIsSortedAcrossMidnight() {
        val list = TrainSchedules.upcoming(all, "KRL-MANGGARAI", null, 21 * 60 + 40)
        assertEquals(listOf("e", "c", "d"), list.map { it.trainNo })
    }

    @Test
    fun lineFilterAndAfterMidnight() {
        assertEquals(listOf("c", "d"), TrainSchedules.upcoming(all, "KRL-MANGGARAI", "KRL-B", 22 * 60).map { it.trainNo })
        // 00.10 masih malam yang sama: kereta 00.15 berikutnya.
        assertEquals(listOf("d"), TrainSchedules.upcoming(all, "KRL-MANGGARAI", null, 10).map { it.trainNo })
        // 04.00: hari layanan baru dimulai.
        assertEquals("a", TrainSchedules.upcoming(all, "KRL-MANGGARAI", null, 4 * 60).first().trainNo)
    }

    @Test
    fun minutesUntil() {
        assertEquals(25, TrainSchedules.minutesUntil(dep("d", "00:15"), 23 * 60 + 50))
    }
}
