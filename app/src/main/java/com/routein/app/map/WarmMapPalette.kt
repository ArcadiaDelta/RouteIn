package com.routein.app.map

import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.BackgroundLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.backgroundColor
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textHaloColor
import org.maplibre.android.style.layers.SymbolLayer

/**
 * Warna peta dasar untuk tema RouteIn v2: coklat gelap (mode gelap) atau krem hangat
 * (mode terang), dengan aksen oranye.
 *
 * Hanya mengubah tampilan saat gaya dimuat; file gaya di `assets/styles/` dan semua
 * data transit tidak disentuh. Berlaku untuk gaya online (OpenFreeMap) maupun offline
 * (Protomaps) karena nama lapisan keduanya dipetakan di sini.
 */
object WarmMapPalette {
    private class Colors(
        val background: String,
        val fills: Map<String, String>,
        val lines: Map<String, String>,
        val labels: Map<String, String>,
        val labelHalo: String,
    )

    private val dark = Colors(
        background = "#17110D",
        fills = mapOf(
            "earth" to "#1E1712", "landuse" to "#1E1712", "water" to "#13212A",
            "park" to "#1E2A1C", "landuse-park" to "#1E2A1C", "buildings" to "#2A2019",
        ),
        lines = mapOf(
            "water-lines" to "#13212A", "roads-path" to "#2A2119", "roads-minor" to "#2E241B",
            "roads-tertiary" to "#3A2D22", "roads-medium" to "#3A2D22", "roads-primary" to "#4A392B",
            "roads-major" to "#4A392B", "roads-motorway-casing" to "#120D0A", "roads-highway-casing" to "#120D0A",
            "roads-motorway" to "#6B4A30", "roads-highway" to "#6B4A30",
        ),
        labels = mapOf("road-labels" to "#B5A99F", "roads-labels" to "#B5A99F", "place-labels" to "#E3D7CD"),
        labelHalo = "#120E0B",
    )

    private val light = Colors(
        background = "#F6EFE8",
        fills = mapOf(
            "earth" to "#F3ECE4", "landuse" to "#F1E9E0", "water" to "#CFE3EA",
            "park" to "#DCE8CF", "landuse-park" to "#DCE8CF", "buildings" to "#E8DDD3",
        ),
        lines = mapOf(
            "water-lines" to "#CFE3EA", "roads-path" to "#FFFFFF", "roads-minor" to "#FFFFFF",
            "roads-tertiary" to "#FFF7EF", "roads-medium" to "#FFF7EF", "roads-primary" to "#FFE9D6",
            "roads-major" to "#FFE9D6", "roads-motorway-casing" to "#E0C9B5", "roads-highway-casing" to "#E0C9B5",
            "roads-motorway" to "#FFD3AE", "roads-highway" to "#FFD3AE",
        ),
        labels = mapOf("road-labels" to "#6B625B", "roads-labels" to "#6B625B", "place-labels" to "#3B3430"),
        labelHalo = "#FFFFFF",
    )

    fun apply(style: Style, isDark: Boolean) {
        val c = if (isDark) dark else light
        style.layers.forEach { layer ->
            when (layer) {
                is BackgroundLayer -> layer.setProperties(backgroundColor(c.background))
                is FillLayer -> c.fills[layer.id]?.let { layer.setProperties(fillColor(it)) }
                is LineLayer -> c.lines[layer.id]?.let { layer.setProperties(lineColor(it)) }
                is SymbolLayer -> c.labels[layer.id]?.let {
                    layer.setProperties(textColor(it), textHaloColor(c.labelHalo))
                }
            }
        }
    }
}
