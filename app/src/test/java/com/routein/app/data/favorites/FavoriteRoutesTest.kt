package com.routein.app.data.favorites

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteRoutesTest {
    private val bogor = FavoritePlace("BOO", "Bogor", -6.5953, 106.7906, "TRAIN_STATION")
    private val sudirman = FavoritePlace("SUD", "Sudirman", -6.2027, 106.8230, "TRAIN_STATION")
    private val monas = FavoritePlace("MON", "Monas 1", -6.1754, 106.8272, "BUS_STOP")

    private fun added(result: Pair<List<FavoriteRoute>, AddResult>) = result.first

    @Test
    fun addAndLatestFirst() {
        var list = added(FavoriteRoutes.add(emptyList(), "Kantor", bogor, sudirman, nowMillis = 1_000))
        list = added(FavoriteRoutes.add(list, "Jalan-jalan", bogor, monas, nowMillis = 2_000))
        assertEquals(listOf("Jalan-jalan", "Kantor"), list.map { it.label })

        list = FavoriteRoutes.markUsed(list, list.last().id, nowMillis = 3_000)
        assertEquals("Kantor", list.first().label)
    }

    @Test
    fun samePairIsNotSavedTwice() {
        val (list, _) = FavoriteRoutes.add(emptyList(), "Kantor", bogor, sudirman, 1_000)
        val nearlySame = bogor.copy(lat = bogor.lat + 5e-6)
        val (after, result) = FavoriteRoutes.add(list, "Lagi", nearlySame, sudirman, 2_000)
        assertTrue(result is AddResult.AlreadySaved)
        assertEquals(1, after.size)
        // Arah sebaliknya adalah favorit lain.
        val (reverse, reverseResult) = FavoriteRoutes.add(list, "Pulang", sudirman, bogor, 2_000)
        assertTrue(reverseResult is AddResult.Added)
        assertEquals(2, reverse.size)
    }

    @Test
    fun labelRules() {
        assertNull(FavoriteRoutes.cleanLabel("   "))
        assertNull(FavoriteRoutes.cleanLabel("x".repeat(61)))
        assertEquals("Rumah", FavoriteRoutes.cleanLabel("  Rumah "))
        val (list, result) = FavoriteRoutes.add(emptyList(), " ", bogor, sudirman, 1_000)
        assertEquals(AddResult.InvalidLabel, result)
        assertTrue(list.isEmpty())
    }

    @Test
    fun limitOfFifty() {
        var list = emptyList<FavoriteRoute>()
        repeat(FavoriteRoutes.MAX_FAVORITES) { i ->
            list = added(FavoriteRoutes.add(list, "F$i", bogor.copy(lat = bogor.lat + i * 0.001), sudirman, i.toLong()))
        }
        val (after, result) = FavoriteRoutes.add(list, "Lebih", monas, sudirman, 99)
        assertEquals(AddResult.LimitReached, result)
        assertEquals(FavoriteRoutes.MAX_FAVORITES, after.size)
    }

    @Test
    fun renameDeleteAndJsonRoundTrip() {
        var list = added(FavoriteRoutes.add(emptyList(), "Kantor", bogor, sudirman, 1_000))
        list = added(FavoriteRoutes.add(list, "Monas", bogor, monas, 2_000))
        list = FavoriteRoutes.rename(list, list.first().id, "Ke Monas")
        list = FavoriteRoutes.markUsed(list, list.last().id, 5_000)

        val restored = FavoriteRoutes.fromJson(FavoriteRoutes.toJson(list))
        assertEquals(list, restored)

        val afterDelete = FavoriteRoutes.delete(restored, restored.first().id)
        assertEquals(listOf("Ke Monas"), afterDelete.map { it.label })
    }

    @Test
    fun brokenJsonGivesEmptyList() {
        assertTrue(FavoriteRoutes.fromJson("{rusak").isEmpty())
        assertTrue(FavoriteRoutes.fromJson(null).isEmpty())
    }
}
