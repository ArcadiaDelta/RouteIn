package com.routein.app.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONObject
import java.io.File

/** Kasus sama dengan `tests/scripts/test_search_index.py`, ditambah data asli aset. */
class PlaceSearchTest {

    @Test
    fun levenshtein() {
        listOf(
            Triple("manggarai", "manggarai", 0),
            Triple("mangarai", "manggarai", 1),
            Triple("abng", "abang", 1),
            Triple("kota", "kita", 1),
            Triple("", "abc", 3),
            Triple("abc", "xyz", 3),
        ).forEach { (a, b, d) ->
            assertEquals(d, PlaceSearch.levenshtein(a, b))
            assertEquals(d, PlaceSearch.levenshtein(b, a))
        }
    }

    @Test
    fun editsWithinSkipsVeryDifferentLengths() {
        assertNull(PlaceSearch.editsWithin("ab", "abcdef", 1))
        assertEquals(1, PlaceSearch.editsWithin("mangarai", "manggarai", 1))
    }

    @Test
    fun normalizeAndQueryWords() {
        val search = PlaceSearch(emptyList())
        assertEquals("stasiun tanah abang", PlaceSearch.normalize("  Stasiun Tanah-Abang! "))
        assertEquals(listOf("mangarai"), search.queryWords("Stasun Mangarai"))
        assertEquals(listOf("13"), search.queryWords("Koridor 13"))
        assertEquals(emptyList<String>(), search.queryWords("  halte "))
    }

    private val sample = PlaceSearch(
        listOf(
            SearchEntry("KRL-MRI", SearchEntryType.TRAIN_STATION, "Manggarai", listOf("Stasiun Manggarai"), "TRAIN", "krl"),
            SearchEntry("B1", SearchEntryType.BUS_STOP, "Manggarai Utara", listOf("Halte Manggarai Utara"), "BUS"),
            SearchEntry("13", SearchEntryType.LINE, "Ciledug - Tegal Mampang", listOf("13", "Koridor 13"), "BUS", "brt"),
            SearchEntry("13B", SearchEntryType.LINE, "Puri Beta - Pancoran", listOf("13B", "Koridor 13B"), "BUS", "brt"),
            SearchEntry("KRL-THB", SearchEntryType.TRAIN_STATION, "Tanah Abang", listOf("Stasiun Tanah Abang"), "TRAIN", "krl"),
        ),
    )

    @Test
    fun firstResult() {
        mapOf(
            "Stasun Mangarai" to "KRL-MRI", // salah ketik + kata umum salah ketik
            "manggarai" to "KRL-MRI", // stasiun didahulukan dari halte
            "koridor 13" to "13", // cocok persis mengalahkan awalan 13B
            "Tanah Abng" to "KRL-THB",
            "ciledug" to "13", // cari jalur lewat nama
        ).forEach { (query, id) -> assertEquals(query, id, sample.search(query).first().id) }
    }

    @Test
    fun noMatchAndEmptyQuery() {
        assertEquals(emptyList<SearchEntry>(), sample.search("xyzzy"))
        assertEquals(emptyList<SearchEntry>(), sample.search("   "))
    }

    @Test
    fun typeFilter() {
        val stops = sample.search("manggarai", types = setOf(SearchEntryType.BUS_STOP))
        assertEquals(listOf("B1"), stops.map { it.id })
    }

    // --- Data asli app/src/main/assets/transit/search_index.json ---

    private val real: PlaceSearch by lazy {
        val relative = "src/main/assets/transit/search_index.json"
        val file = sequenceOf(File(relative), File("app/$relative")).first { it.exists() }
        PlaceSearch.fromJson(file.readText(Charsets.UTF_8))
    }

    @Test
    fun realIndexLoads() {
        val entries = real.entries
        assertTrue(entries.size > 7000)
        assertTrue(entries.any { it.type == SearchEntryType.LINE && it.colorHex != null })
        assertTrue(entries.filter { it.type != SearchEntryType.LINE }.all { it.lat != null && it.stopIds.isNotEmpty() })
    }

    /** Urutan hasil harus sama persis dengan acuan Python (tests/scripts/golden/search_golden.json). */
    @Test
    fun matchesPythonGolden() {
        val relative = "tests/scripts/golden/search_golden.json"
        val file = sequenceOf(File(relative), File("../$relative")).first { it.exists() }
        val golden = JSONObject(file.readText(Charsets.UTF_8))
        val limit = golden.getInt("limit")
        val cases = golden.getJSONArray("cases")
        assertTrue(cases.length() > 0)
        for (i in 0 until cases.length()) {
            val case = cases.getJSONObject(i)
            val query = case.getString("query")
            val expected = case.getJSONArray("expected_ids").let { ids -> List(ids.length()) { ids.getString(it) } }
            assertEquals(query, expected, real.search(query, limit).map { it.id })
        }
    }
}
