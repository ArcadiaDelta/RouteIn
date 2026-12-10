package com.routein.app.ui.explore

import android.util.Log
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.routein.app.config.RouteInConfig
import com.routein.app.map.MapLayerBinder
import com.routein.app.map.MapStyleManager
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import androidx.compose.ui.graphics.toArgb
import java.io.File

/** Sorotan hasil pencarian di peta Explore. */
sealed interface MapFocus {
    /** Stasiun/halte: kamera mendekat dan titiknya ditandai. */
    data class Place(val lat: Double, val lon: Double) : MapFocus

    /** Jalur: garis jalur lain diredupkan dan kamera memuat seluruh jalurnya. */
    data class Line(
        val routeId: String,
        val minLat: Double,
        val minLon: Double,
        val maxLat: Double,
        val maxLon: Double,
    ) : MapFocus
}

@Composable
fun ExploreMapContainer(
    modifier: Modifier = Modifier,
    isOfflineMode: Boolean = false,
    offlineMapFile: File? = null,
    parallelRibbonSpacingDp: Float = 4.5f,
    focus: MapFocus? = null,
    bottomInsetDp: Float = 0f,
    onCameraMove: ((bearing: Float) -> Unit)? = null,
    onMapReady: ((MapView, resetBearing: () -> Unit) -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val mapStyleManager = remember { MapStyleManager(context) }
    val mapLayerBinder = remember { MapLayerBinder(context) }

    var mapInstance by remember { mutableStateOf<MapLibreMap?>(null) }
    // Naik setiap kali gaya peta selesai dimuat ulang, supaya sorotan dipasang lagi.
    var styleVersion by remember { mutableIntStateOf(0) }
    val density = context.resources.displayMetrics.density

    val mapView = remember {
        val options = MapLibreMapOptions.createFromAttributes(context)
            .textureMode(true)

        MapView(context, options).apply {
            onCreate(null)
            addOnDidFinishLoadingMapListener {
                Log.d("RouteInMap", "Map finished loading tiles successfully")
            }
            addOnDidFailLoadingMapListener { error ->
                Log.e("RouteInMap", "Map failed loading error: $error")
            }
            getMapAsync { mapLibreMap ->
                Log.d("RouteInMap", "getMapAsync callback fired")
                mapInstance = mapLibreMap

                // Disable stock compass overlay
                mapLibreMap.uiSettings.isCompassEnabled = false

                // Track camera movement/bearing
                mapLibreMap.addOnCameraMoveListener {
                    val currentBearing = mapLibreMap.cameraPosition.bearing.toFloat()
                    onCameraMove?.invoke(currentBearing)
                }

                // Set Jabodetabek Camera Bounds & Limits
                val bounds = LatLngBounds.from(
                    RouteInConfig.JABODETABEK_MAX_LAT,
                    RouteInConfig.JABODETABEK_MAX_LON,
                    RouteInConfig.JABODETABEK_MIN_LAT,
                    RouteInConfig.JABODETABEK_MIN_LON
                )
                try {
                    mapLibreMap.setLatLngBoundsForCameraTarget(bounds)
                } catch (e: Exception) {
                    Log.w("RouteInMap", "Could not set camera bounds: ${e.message}")
                }
                mapLibreMap.setMinZoomPreference(RouteInConfig.MIN_ZOOM)
                mapLibreMap.setMaxZoomPreference(RouteInConfig.MAX_ZOOM)

                mapLibreMap.cameraPosition = CameraPosition.Builder()
                    .target(LatLng(RouteInConfig.JABODETABEK_CENTER_LAT, RouteInConfig.JABODETABEK_CENTER_LON))
                    .zoom(RouteInConfig.DEFAULT_ZOOM)
                    .build()

                mapStyleManager.loadStyle(
                    map = mapLibreMap,
                    isOfflineMode = isOfflineMode,
                    offlineMapFile = offlineMapFile
                ) { style ->
                    val anchorId = if (isOfflineMode) "roads-labels" else "road-labels"
                    mapLayerBinder.attachAllTransitLayers(
                        style = style,
                        parallelRibbonSpacingDp = parallelRibbonSpacingDp,
                        anchorLabelLayerId = anchorId
                    )
                    styleVersion++
                }

                val resetBearingAction = {
                    val currentPos = mapLibreMap.cameraPosition
                    val targetPos = CameraPosition.Builder(currentPos)
                        .bearing(0.0)
                        .tilt(0.0)
                        .build()
                    mapLibreMap.animateCamera(CameraUpdateFactory.newCameraPosition(targetPos), 300)
                }

                onMapReady?.invoke(this, resetBearingAction)
            }
        }
    }

    // Ganti tema terang/gelap → muat ulang gaya supaya warna peta ikut.
    val isDark = com.routein.app.ui.theme.ThemeState.isDark
    LaunchedEffect(isOfflineMode, offlineMapFile, mapInstance, isDark) {
        val map = mapInstance ?: return@LaunchedEffect
        Log.d("RouteInMap", "LaunchedEffect style update triggered: isOffline=$isOfflineMode")
        mapStyleManager.loadStyle(
            map = map,
            isOfflineMode = isOfflineMode,
            offlineMapFile = offlineMapFile
        ) { style ->
            val anchorId = if (isOfflineMode) "roads-labels" else "road-labels"
            mapLayerBinder.attachAllTransitLayers(
                style = style,
                parallelRibbonSpacingDp = parallelRibbonSpacingDp,
                anchorLabelLayerId = anchorId
            )
            styleVersion++
        }
    }

    // Sorotan hasil pencarian: tanda titik atau jalur yang ditonjolkan.
    LaunchedEffect(mapInstance, styleVersion, focus) {
        val map = mapInstance ?: return@LaunchedEffect
        val style = map.style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
        applyFocus(map, style, focus, density, bottomInsetDp)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> {}
            }
        }
        val currentLifecycleState = lifecycleOwner.lifecycle.currentState
        if (currentLifecycleState.isAtLeast(Lifecycle.State.STARTED)) {
            mapView.onStart()
        }
        if (currentLifecycleState.isAtLeast(Lifecycle.State.RESUMED)) {
            mapView.onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier
    )
}

private const val FOCUS_SOURCE = "explore-focus-src"
private const val FOCUS_HALO = "explore-focus-halo"
private const val FOCUS_DOT = "explore-focus-dot"
private const val CASING_LAYER = "transit-routes-casing"
private const val FILL_LAYER = "transit-routes-fill"
private const val PLACE_ZOOM = 15.5
private const val DIMMED_OPACITY = 0.07f

private fun applyFocus(map: MapLibreMap, style: Style, focus: MapFocus?, density: Float, bottomInsetDp: Float) {
    // Warna aksen tema (bukan biru) supaya tidak tertukar dengan titik lokasi GPS.
    val accent = String.format("#%06X", 0xFFFFFF and com.routein.app.ui.theme.AccentPrimary.toArgb())
    style.getLayer(FOCUS_HALO)?.setProperties(circleColor(accent))
    style.getLayer(FOCUS_DOT)?.setProperties(circleColor(accent))
    if (style.getSource(FOCUS_SOURCE) == null) {
        style.addSource(GeoJsonSource(FOCUS_SOURCE, FeatureCollection.fromFeatures(emptyList())))
        style.addLayer(
            CircleLayer(FOCUS_HALO, FOCUS_SOURCE).withProperties(
                circleRadius(18f),
                circleColor(accent),
                org.maplibre.android.style.layers.PropertyFactory.circleOpacity(0.22f),
            ),
        )
        style.addLayer(
            CircleLayer(FOCUS_DOT, FOCUS_SOURCE).withProperties(
                circleRadius(7f),
                circleColor(accent),
                circleStrokeColor("#FFFFFF"),
                circleStrokeWidth(3f),
            ),
        )
    }
    val marker = style.getSourceAs<GeoJsonSource>(FOCUS_SOURCE)
    val bottomPx = (bottomInsetDp * density).toInt()

    // Garis jalur: sorot satu jalur atau kembalikan semuanya.
    fun opacity(dimmed: Float): Expression = if (focus is MapFocus.Line) {
        Expression.switchCase(
            Expression.eq(Expression.get("route_id"), Expression.literal(focus.routeId)),
            Expression.literal(1f),
            Expression.literal(dimmed),
        )
    } else {
        Expression.literal(1f)
    }
    style.getLayer(CASING_LAYER)?.setProperties(lineOpacity(opacity(0f)))
    style.getLayer(FILL_LAYER)?.setProperties(lineOpacity(opacity(DIMMED_OPACITY)))

    when (focus) {
        null -> marker?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        is MapFocus.Place -> {
            marker?.setGeoJson(Feature.fromGeometry(Point.fromLngLat(focus.lon, focus.lat)))
            map.animateCamera(
                CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder()
                        .target(LatLng(focus.lat, focus.lon))
                        .zoom(PLACE_ZOOM)
                        .padding(0.0, 0.0, 0.0, bottomPx.toDouble())
                        .build(),
                ),
                700,
            )
        }
        is MapFocus.Line -> {
            marker?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
            val bounds = LatLngBounds.Builder()
                .include(LatLng(focus.minLat, focus.minLon))
                .include(LatLng(focus.maxLat, focus.maxLon))
                .build()
            val side = (40 * density).toInt()
            map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, side, side * 3, side, bottomPx + side), 700)
        }
    }
}
