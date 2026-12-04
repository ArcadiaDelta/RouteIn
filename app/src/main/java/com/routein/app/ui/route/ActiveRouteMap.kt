package com.routein.app.ui.route

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.routein.app.config.RouteInConfig
import com.routein.app.map.MapLayerBinder
import com.routein.app.map.MapStyleManager
import com.routein.app.routing.LonLat
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.iconTextFit
import org.maplibre.android.style.layers.PropertyFactory.iconTextFitPadding
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.PropertyFactory.textAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.textAnchor
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textField
import org.maplibre.android.style.layers.PropertyFactory.textMaxWidth
import org.maplibre.android.style.layers.PropertyFactory.symbolSortKey
import org.maplibre.android.style.layers.PropertyFactory.textFont
import org.maplibre.android.style.layers.PropertyFactory.textOffset
import org.maplibre.android.style.layers.PropertyFactory.textSize
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import com.routein.app.ui.theme.ThemeState
import java.io.File

/** Rute alternatif (kartu lain) yang digambar redup dan bisa diketuk. */
data class AlternativeRoute(val cardId: String, val lines: List<List<LonLat>>)

/**
 * Peta Rute Aktif (Blueprint §6.3, mode normal ala Transjakarta):
 * jaringan dasar diredupkan 0,34; rute terpilih digambar penuh dengan warna jalurnya;
 * akses jalan kaki/berkendara putih; halte antara berupa titik; halte naik/transit/turun
 * diberi label putih; alternatif abu-abu redup dan bisa diketuk (area sentuh lebar).
 */
@Composable
fun ActiveRouteMap(
    display: RouteDisplay?,
    alternatives: List<AlternativeRoute>,
    isOfflineMode: Boolean,
    offlineMapFile: File?,
    topPadding: Dp,
    bottomPadding: Dp,
    onAlternativeTap: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val styleManager = remember { MapStyleManager(context) }
    val layerBinder = remember { MapLayerBinder(context) }
    val currentOnAlternativeTap by rememberUpdatedState(onAlternativeTap)

    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }

    val mapView = remember {
        MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)).apply {
            onCreate(null)
            getMapAsync { mapLibreMap ->
                mapLibreMap.uiSettings.isCompassEnabled = false
                mapLibreMap.uiSettings.isRotateGesturesEnabled = false
                mapLibreMap.setMinZoomPreference(RouteInConfig.MIN_ZOOM)
                mapLibreMap.setMaxZoomPreference(RouteInConfig.MAX_ZOOM)
                mapLibreMap.addOnMapClickListener { latLng ->
                    val point = mapLibreMap.projection.toScreenLocation(latLng)
                    val radius = with(density) { ALT_HIT_DP.toPx() } / 2
                    val hits = mapLibreMap.queryRenderedFeatures(
                        RectF(point.x - radius, point.y - radius, point.x + radius, point.y + radius),
                        ALT_HIT_LAYER,
                    )
                    val cardId = hits.firstOrNull()?.getStringProperty("card_id") ?: return@addOnMapClickListener false
                    currentOnAlternativeTap(cardId)
                    true
                }
                map = mapLibreMap
            }
        }
    }

    // Muat gaya peta (online/offline), jaringan dasar yang diredupkan, lalu lapisan rute.
    // Ganti tema terang/gelap → muat ulang gaya supaya warna peta ikut.
    val isDark = ThemeState.isDark
    LaunchedEffect(map, isOfflineMode, offlineMapFile, isDark) {
        val mapLibreMap = map ?: return@LaunchedEffect
        style = null
        styleManager.loadStyle(mapLibreMap, isOfflineMode, offlineMapFile) { loaded ->
            val anchor = if (isOfflineMode) "roads-labels" else "road-labels"
            layerBinder.attachAllTransitLayers(loaded, anchorLabelLayerId = anchor)
            listOf("transit-routes-fill", "transit-routes-casing").forEach {
                loaded.getLayer(it)?.setProperties(lineOpacity(RouteInConfig.OPACITY_DIMMED_ROUTE_NORMAL))
            }
            addRouteLayers(loaded, isDark)
            style = loaded
        }
    }

    // Perbarui isi rute & kamera setiap kali rute terpilih berubah.
    LaunchedEffect(style, display, alternatives) {
        val loaded = style ?: return@LaunchedEffect
        val mapLibreMap = map ?: return@LaunchedEffect
        updateRouteSources(loaded, display, alternatives)
        val points = display?.allPoints.orEmpty()
        if (points.size >= 2) {
            val bounds = LatLngBounds.Builder().includes(points.map { LatLng(it.lat, it.lon) }).build()
            val side = with(density) { 36.dp.toPx() }.toInt()
            val top = with(density) { topPadding.toPx() }.toInt()
            val bottom = with(density) { bottomPadding.toPx() }.toInt()
            mapLibreMap.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, side, top, side, bottom), 600)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        val state = lifecycleOwner.lifecycle.currentState
        if (state.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
        if (state.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    AndroidView(factory = { mapView }, modifier = modifier)
}

private val ALT_HIT_DP = 26.dp

private const val ALT_SOURCE = "alt-routes-src"
private const val ALT_LAYER = "alt-routes"
private const val ALT_HIT_LAYER = "alt-routes-hit"
private const val ROUTE_SOURCE = "active-route-src"
private const val ROUTE_CASING = "active-route-casing"
private const val ROUTE_LINE = "active-route-line"
private const val STOPS_SOURCE = "active-route-stops-src"
private const val STOPS_LAYER = "active-route-stops"
private const val ENDPOINTS_SOURCE = "active-route-endpoints-src"
private const val ENDPOINTS_LAYER = "active-route-endpoints"
private const val LABELS_SOURCE = "active-route-labels-src"
private const val LABELS_LAYER = "active-route-labels"
private const val PILL_IMAGE = "route-pill-bg"
private val LABEL_FONT = arrayOf("Noto Sans Regular")

private fun emptyCollection() = FeatureCollection.fromFeatures(emptyList())

private fun addRouteLayers(style: Style, isDark: Boolean) {
    style.addImage(PILL_IMAGE, pillBitmap())
    listOf(ALT_SOURCE, ROUTE_SOURCE, STOPS_SOURCE, ENDPOINTS_SOURCE, LABELS_SOURCE).forEach {
        if (style.getSource(it) == null) style.addSource(GeoJsonSource(it, emptyCollection()))
    }

    style.addLayer(
        LineLayer(ALT_LAYER, ALT_SOURCE).withProperties(
            lineColor("#8A7A6E"), lineOpacity(0.65f), lineWidth(5f),
            lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
        ),
    )
    // Lapisan sentuh: garis lebar hampir transparan di sepanjang alternatif.
    style.addLayer(
        LineLayer(ALT_HIT_LAYER, ALT_SOURCE).withProperties(
            lineColor("#000000"), lineOpacity(0.01f), lineWidth(26f),
        ),
    )
    style.addLayer(
        LineLayer(ROUTE_CASING, ROUTE_SOURCE).withProperties(
            lineColor(if (isDark) "#0F0B08" else "#FFFFFF"), lineWidth(10f),
            lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
        ),
    )
    style.addLayer(
        LineLayer(ROUTE_LINE, ROUTE_SOURCE).withProperties(
            lineColor(get("color")), lineWidth(6f),
            lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
        ),
    )
    style.addLayer(
        CircleLayer(STOPS_LAYER, STOPS_SOURCE).withProperties(
            circleRadius(4f), circleColor("#FFFFFF"), circleStrokeColor("#FF7A2E"), circleStrokeWidth(2f),
        ),
    )
    style.addLayer(
        CircleLayer(ENDPOINTS_LAYER, ENDPOINTS_SOURCE).withProperties(
            circleRadius(8f), circleColor(get("color")), circleStrokeColor("#FFFFFF"), circleStrokeWidth(3f),
        ),
    )
    style.addLayer(
        SymbolLayer(LABELS_LAYER, LABELS_SOURCE).withProperties(
            textField(get("label")),
            textFont(LABEL_FONT),
            textSize(12f),
            textColor("#1C1612"),
            textAnchor(Property.TEXT_ANCHOR_BOTTOM),
            textOffset(arrayOf(0f, -1.1f)),
            textMaxWidth(30f),
            // Label yang bertabrakan disembunyikan; START & END didahulukan (sort key kecil).
            symbolSortKey(get("priority")),
            textAllowOverlap(false),
            iconImage(PILL_IMAGE),
            iconTextFit(Property.ICON_TEXT_FIT_BOTH),
            iconTextFitPadding(arrayOf(4f, 8f, 4f, 8f)),
            iconAllowOverlap(false),
        ),
    )
}

private fun updateRouteSources(style: Style, display: RouteDisplay?, alternatives: List<AlternativeRoute>) {
    fun line(coords: List<LonLat>) = LineString.fromLngLats(coords.map { Point.fromLngLat(it.lon, it.lat) })
    fun point(p: LonLat) = Point.fromLngLat(p.lon, p.lat)

    val altFeatures = alternatives.flatMap { alt ->
        alt.lines.filter { it.size >= 2 }.map { coords ->
            Feature.fromGeometry(line(coords)).apply { addStringProperty("card_id", alt.cardId) }
        }
    }
    style.getSourceAs<GeoJsonSource>(ALT_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(altFeatures))

    val routeFeatures = display?.lines.orEmpty().filter { it.coords.size >= 2 }
        // Akses (putih) digambar dulu supaya garis jalur berwarna ada di atasnya.
        .sortedBy { if (it.isAccess) 0 else 1 }
        .map { Feature.fromGeometry(line(it.coords)).apply { addStringProperty("color", it.colorHex) } }
    style.getSourceAs<GeoJsonSource>(ROUTE_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(routeFeatures))

    val stopFeatures = display?.intermediateStops.orEmpty().map { Feature.fromGeometry(point(it.second)) }
    style.getSourceAs<GeoJsonSource>(STOPS_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(stopFeatures))

    val endpointFeatures = display?.let {
        listOf(
            Feature.fromGeometry(point(it.origin)).apply { addStringProperty("color", "#3B82F6") },
            Feature.fromGeometry(point(it.destination)).apply { addStringProperty("color", "#EF4444") },
        )
    }.orEmpty()
    style.getSourceAs<GeoJsonSource>(ENDPOINTS_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(endpointFeatures))

    val labelFeatures = display?.labels.orEmpty().map { label ->
        Feature.fromGeometry(point(label.position)).apply {
            addStringProperty("label", "${label.tag.name}  ${label.name}")
            addNumberProperty("priority", if (label.tag == StopTag.TRANSIT) 1 else 0)
        }
    }
    style.getSourceAs<GeoJsonSource>(LABELS_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(labelFeatures))
}

/** Latar label putih bersudut bulat (diregangkan mengikuti teks lewat icon-text-fit). */
private fun pillBitmap(): Bitmap {
    val size = 48
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
    canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), 14f, 14f, paint)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 2f
    paint.color = android.graphics.Color.parseColor("#1C1612")
    canvas.drawRoundRect(RectF(1f, 1f, size - 1f, size - 1f), 13f, 13f, paint)
    return bitmap
}
