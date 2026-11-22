package com.routein.app.ui.state

enum class MainTab { EXPLORE, PATHFINDER, SLEEP_ALARM, SETTINGS }
enum class DedicatedScreen { SEARCH, NFC, SCHEDULE }
enum class ProvinceRegion { JABODETABEK, YOGYA_SOLO }
enum class TransportGroup { TRAIN, BUS, VAN }
enum class PlaceType { TRAIN_STATION, BUS_STOP, RANDOM_POI }
enum class SearchCategory { ALL, TRAIN_LINE, BUS_CORRIDOR, TRAIN_STATION, BUS_STOP, POI }
enum class TrainOperator { ALL, KRL, MRT, LRT }
enum class AlarmMode { SOUND_ONLY, VIBRATE_ONLY, BOTH }

data class GeoPoint(
    val lat: Double,
    val lon: Double
)

sealed class OfflineMapStatus {
    data object NotDownloaded : OfflineMapStatus()
    data class Downloading(val progress: Float, val downloadedMb: Float, val totalMb: Float) : OfflineMapStatus()
    data class Downloaded(val sizeMb: Float, val updatedAtLabel: String) : OfflineMapStatus()
    data class Error(val message: String) : OfflineMapStatus()
}

data class SmartModesState(
    val rainEnabled: Boolean = false,
    val rainAutoDetected: Boolean = false,
    val nightAmariEnabled: Boolean = false,
    val nightAutoDetected: Boolean = false,
    val offlineModeEnabled: Boolean = false,
    val offlineAutoDetected: Boolean = false
)

data class RouteEndpoint(
    val id: String = "",
    val name: String = "",
    val coords: GeoPoint = GeoPoint(0.0, 0.0),
    val type: PlaceType = PlaceType.RANDOM_POI
)

data class TransitRouteSummary(
    val id: String,
    val code: String,
    val name: String,
    val group: TransportGroup,
    val subType: String,
    val colorHex: String,
    val startTerminus: String,
    val endTerminus: String,
    val operatingHours: String = "05:00 - 22:00 WIB",
    val fareLabel: String = "Rp 3.500"
)

data class MapPlace(
    val id: String,
    val name: String,
    val subTitle: String = "",
    val type: PlaceType,
    val coords: GeoPoint,
    val servingLines: List<TransitRouteSummary> = emptyList(),
    val isCoveredSkybridge: Boolean = false,
    val wagonBestCars: List<String> = emptyList(),
    val wagonWomenCars: List<String> = emptyList(),
    val wagonTipText: String? = null
)

data class CorridorBundle(
    val roadTitle: String,
    val coords: GeoPoint,
    val routes: List<TransitRouteSummary>
)

data class RecommendedRoute(
    val id: String,
    val durationMin: Int,
    val fareIdr: Int,
    val categoryTags: List<String>,
    val crowdLevel: String = "Medium",
    val stepCount: Int = 2
)

data class RouteViewState(
    val isActive: Boolean = false,
    val isTrafficDensityMode: Boolean = false,
    val isUsingPeakHourFallback: Boolean = false,
    val origin: RouteEndpoint = RouteEndpoint(),
    val destination: RouteEndpoint = RouteEndpoint(),
    val recommendedRoutes: List<RecommendedRoute> = emptyList(),
    val selectedRouteId: String? = null,
    val accessJamWarning: String? = null
)

data class SleepAlarmState(
    val isEnabled: Boolean = false,
    val targetPlaceId: String = "st_manggarai",
    val targetName: String = "Stasiun Manggarai",
    val targetLatLng: GeoPoint = GeoPoint(-6.2099, 106.8502),
    val radiusMeters: Int = 750,
    val mode: AlarmMode = AlarmMode.BOTH,
    val customVolumePercent: Int = 90,
    val customRingtoneUri: String? = null,
    val dndPermissionGranted: Boolean = false,
    val isRinging: Boolean = false
)

data class RouteInUiState(
    val activeTab: MainTab = MainTab.EXPLORE,
    val activeDedicatedScreen: DedicatedScreen? = null,
    val provinceRegion: ProvinceRegion = ProvinceRegion.JABODETABEK,
    val visibleGroups: Set<TransportGroup> = setOf(TransportGroup.TRAIN, TransportGroup.BUS, TransportGroup.VAN),
    val showPois: Boolean = true,
    val parallelRibbonSpacingDp: Float = 4.5f,
    val offlineMapStatus: OfflineMapStatus = OfflineMapStatus.NotDownloaded,
    val focusedRoute: TransitRouteSummary? = null,
    val activePlaceDetail: MapPlace? = null,
    val activeCorridorBundle: CorridorBundle? = null,
    val smartModes: SmartModesState = SmartModesState(),
    val routeView: RouteViewState = RouteViewState(),
    val nfcCardBalanceIdr: Int? = null,
    val nfcCardName: String? = null,
    val sleepAlarm: SleepAlarmState = SleepAlarmState()
)