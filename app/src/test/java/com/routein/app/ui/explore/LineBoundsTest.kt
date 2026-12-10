package com.routein.app.ui.explore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LineBoundsTest {

    @Test
    fun boundsCoverAllPiecesAndDirections() {
        val text = """
            {"type":"FeatureCollection","features":[
             {"type":"Feature","properties":{"route_id":"1"},"geometry":{"type":"LineString","coordinates":[[106.80,-6.24],[106.82,-6.13]]}},
             {"type":"Feature","properties":{"route_id":"1"},"geometry":{"type":"MultiLineString","coordinates":[[[106.79,-6.20],[106.81,-6.25]]]}},
             {"type":"Feature","properties":{"route_id":"2"},"geometry":{"type":"LineString","coordinates":[[107.0,-6.1],[107.1,-6.0]]}}
            ]}
        """.trimIndent()
        val bounds = lineBoundsFromGeoJson(text)
        assertEquals(MapFocus.Line("1", -6.25, 106.79, -6.13, 106.82), bounds["1"])
        assertEquals(2, bounds.size)
    }

    @Test
    fun everySearchableLineHasBoundsInRealAssets() {
        fun asset(name: String) = sequenceOf(File("src/main/assets/transit/$name"), File("app/src/main/assets/transit/$name"))
            .first { it.exists() }.readText(Charsets.UTF_8)
        val bounds = lineBoundsFromGeoJson(asset("transit_routes.geojson"))
        val lines = com.routein.app.search.PlaceSearch.fromJson(asset("search_index.json")).entries
            .filter { it.type == com.routein.app.search.SearchEntryType.LINE }
        assertTrue(lines.isNotEmpty())
        lines.forEach { assertNotNull(it.id, bounds[it.id]) }
    }
}
