package com.routein.app.map

import android.content.Context
import android.util.Log
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import com.routein.app.ui.theme.ThemeState
import java.io.File

class MapStyleManager(private val context: Context) {

    fun loadStyle(
        map: MapLibreMap,
        isOfflineMode: Boolean,
        offlineMapFile: File?,
        onStyleLoaded: (Style) -> Unit
    ) {
        val useOffline = isOfflineMode && offlineMapFile != null && offlineMapFile.exists() && offlineMapFile.length() > 1_000_000L
        val styleJson = if (useOffline) {
            val template = context.assets.open("styles/style_offline_protomaps.json")
                .bufferedReader().use { it.readText() }
            val path = offlineMapFile!!.absolutePath
            val pmtilesUri = if (path.startsWith("/")) "pmtiles://file://$path" else "pmtiles://file:///$path"
            Log.d("RouteInMap", "Loading OFFLINE style with PMTiles URI: $pmtilesUri (file size: ${offlineMapFile.length()} bytes)")
            template.replace("__PMTILES_URI__", pmtilesUri)
        } else {
            Log.d("RouteInMap", "Loading ONLINE OpenFreeMap style")
            context.assets.open("styles/style_online_openfreemap.json")
                .bufferedReader().use { it.readText() }
        }

        map.setStyle(Style.Builder().fromJson(styleJson)) { style ->
            val sourceIds = style.sources.map { it.id }
            Log.d("RouteInMap", "Map style loaded successfully (isOffline=$useOffline, sources=$sourceIds, layerCount=${style.layers.size})")
            WarmMapPalette.apply(style, ThemeState.isDark)
            onStyleLoaded(style)
        }
    }
}