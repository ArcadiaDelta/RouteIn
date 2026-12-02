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
import java.io.File

@Composable
fun ExploreMapContainer(
    modifier: Modifier = Modifier,
    isOfflineMode: Boolean = false,
    offlineMapFile: File? = null,
    parallelRibbonSpacingDp: Float = 4.5f,
    onCameraMove: ((bearing: Float) -> Unit)? = null,
    onMapReady: ((MapView, resetBearing: () -> Unit) -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val mapStyleManager = remember { MapStyleManager(context) }
    val mapLayerBinder = remember { MapLayerBinder(context) }

    var mapInstance by remember { mutableStateOf<MapLibreMap?>(null) }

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
        }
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