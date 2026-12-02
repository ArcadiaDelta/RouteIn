package com.routein.app.map

import android.content.Context
import android.util.Log
import org.maplibre.android.style.expressions.Expression.*
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.maps.Style
import com.routein.app.ui.theme.ThemeState
import java.io.IOException

class MapLayerBinder(private val context: Context) {

    fun attachAllTransitLayers(
        style: Style,
        parallelRibbonSpacingDp: Float = 4.5f,
        anchorLabelLayerId: String = "road-labels"
    ) {
        val geoJsonString = try {
            context.assets.open("transit/transit_routes.geojson")
                .bufferedReader().use { it.readText() }
        } catch (e: IOException) {
            Log.d("RouteInMap", "No transit_routes.geojson asset found yet; fallback to empty FeatureCollection")
            "{\"type\": \"FeatureCollection\", \"features\": []}"
        }

        val sourceId = "transit-routes-source"
        val existingSource = style.getSourceAs<GeoJsonSource>(sourceId)
        if (existingSource != null) {
            existingSource.setGeoJson(geoJsonString)
        } else {
            style.addSource(GeoJsonSource(sourceId, geoJsonString))
        }

        val targetAnchor = if (style.getLayer(anchorLabelLayerId) != null) anchorLabelLayerId else null

        val casingLayerId = "transit-routes-casing"
        if (style.getLayer(casingLayerId) == null) {
            val casingLayer = LineLayer(casingLayerId, sourceId).apply {
                setProperties(
                    lineColor(if (ThemeState.isDark) "#0F0B08" else "#FFFFFF"),
                    lineWidth(5.4f),
                    lineCap(Property.LINE_CAP_ROUND),
                    lineJoin(Property.LINE_JOIN_ROUND),
                    lineOffset(product(get("offset_index"), literal(parallelRibbonSpacingDp)))
                )
            }
            if (targetAnchor != null) {
                style.addLayerBelow(casingLayer, targetAnchor)
            } else {
                style.addLayer(casingLayer)
            }
        }

        val fillLayerId = "transit-routes-fill"
        if (style.getLayer(fillLayerId) == null) {
            val fillLayer = LineLayer(fillLayerId, sourceId).apply {
                setProperties(
                    lineColor(get("color")),
                    lineWidth(3.0f),
                    lineCap(Property.LINE_CAP_ROUND),
                    lineJoin(Property.LINE_JOIN_ROUND),
                    lineOffset(product(get("offset_index"), literal(parallelRibbonSpacingDp)))
                )
            }
            if (targetAnchor != null) {
                style.addLayerBelow(fillLayer, targetAnchor)
            } else {
                style.addLayer(fillLayer)
            }
        }
    }
}