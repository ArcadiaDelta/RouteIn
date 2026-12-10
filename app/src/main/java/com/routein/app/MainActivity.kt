package com.routein.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.routein.app.ui.alarm.SleepAlarmScreen
import com.routein.app.ui.alarm.SleepAlarmViewModel
import androidx.activity.compose.BackHandler
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.routein.app.nfc.NfcBalanceScreen
import com.routein.app.nfc.NfcBalanceViewModel
import com.routein.app.ui.schedule.TrainScheduleScreen
import com.routein.app.ui.schedule.TrainScheduleViewModel
import com.routein.app.search.SearchEntry
import com.routein.app.search.SearchEntryType
import com.routein.app.ui.explore.ExploreMapScreen
import com.routein.app.ui.explore.ExploreSearchScreen
import com.routein.app.ui.explore.ExploreSearchViewModel
import com.routein.app.ui.pathfinder.EndpointSide
import com.routein.app.ui.pathfinder.formatRupiah
import com.routein.app.ui.state.GeoPoint
import com.routein.app.ui.state.PlaceType
import com.routein.app.ui.state.RouteEndpoint
import kotlin.math.roundToInt
import com.routein.app.ui.navigation.BottomNavBar
import com.routein.app.ui.pathfinder.PathfinderScreen
import com.routein.app.ui.pathfinder.PathfinderViewModel
import com.routein.app.ui.pathfinder.FavoriteDialogView
import androidx.compose.runtime.LaunchedEffect
import com.routein.app.ui.route.ActiveRouteScreen
import com.routein.app.ui.splash.RouteInSplash
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.routein.app.ui.settings.SettingsScreen
import com.routein.app.ui.state.MainTab
import com.routein.app.ui.state.MainViewModel
import com.routein.app.ui.theme.RouteInTheme
import com.routein.app.ui.theme.SurfaceChip
import com.routein.app.ui.theme.TextPrimary
import androidx.compose.material3.Snackbar

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    // Dibuat saat aplikasi dibuka supaya data transit sudah dimuat sebelum tab Pathfinder dibuka.
    private val pathfinderViewModel: PathfinderViewModel by viewModels()
    private val sleepAlarmViewModel: SleepAlarmViewModel by viewModels()
    private val exploreSearchViewModel: ExploreSearchViewModel by viewModels()
    private val nfcViewModel: NfcBalanceViewModel by viewModels()
    private val scheduleViewModel: TrainScheduleViewModel by viewModels()

    /** Hasil pencarian Explore → asal/tujuan Pathfinder, lalu buka tab Pathfinder. */
    private fun routeWith(side: EndpointSide, entry: SearchEntry) {
        val lat = entry.lat ?: return
        val lon = entry.lon ?: return
        val endpoint = RouteEndpoint(
            id = entry.stopIds.firstOrNull() ?: entry.id,
            name = entry.name,
            coords = GeoPoint(lat, lon),
            type = if (entry.type == SearchEntryType.TRAIN_STATION) PlaceType.TRAIN_STATION else PlaceType.BUS_STOP,
        )
        pathfinderViewModel.setEndpoint(side, endpoint)
        viewModel.selectTab(MainTab.PATHFINDER)
    }

    /** Info singkat jalur dari data rute: tarif dan perkiraan selang kedatangan. */
    private fun lineDetail(entry: SearchEntry): String? {
        if (entry.type != SearchEntryType.LINE) return null
        val route = entry.routeIds.firstNotNullOfOrNull { pathfinderViewModel.network?.routes?.get(it) } ?: return null
        val headway = route.headwayMinutes.roundToInt()
        return if (headway > 0) "${formatRupiah(route.baseFareIdr)} · tiap ±$headway mnt" else formatRupiah(route.baseFareIdr)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            RouteInTheme {
                val uiState by viewModel.uiState.collectAsState()
                val pathfinderState by pathfinderViewModel.state.collectAsState()
                val alarmStatus by sleepAlarmViewModel.status.collectAsState()
                val searchState by exploreSearchViewModel.state.collectAsState()
                val nfcState by nfcViewModel.state.collectAsState()
                val scheduleState by scheduleViewModel.state.collectAsState()
                val snackbarHostState = remember { SnackbarHostState() }

                // Saldo kartu terakhir tampil di pill NFC peta Explore.
                LaunchedEffect(nfcState.lastReading) {
                    nfcState.lastReading?.let { viewModel.setNfcCard(it.balanceIdr, it.type.displayName) }
                }
                // Mode hujan/malam (manual atau otomatis) ikut ke pencarian rute.
                LaunchedEffect(uiState.smartModes.rainEnabled, uiState.smartModes.nightAmariEnabled) {
                    pathfinderViewModel.setSmartModes(
                        rain = uiState.smartModes.rainEnabled,
                        night = uiState.smartModes.nightAmariEnabled,
                    )
                }
                // Pesan favorit ("Disimpan ke favorit", dll.) sebagai snackbar.
                LaunchedEffect(pathfinderState.message) {
                    val message = pathfinderState.message ?: return@LaunchedEffect
                    // Reset setelah snackbar selesai; reset lebih awal akan membatalkan efek ini.
                    snackbarHostState.showSnackbar(message)
                    pathfinderViewModel.messageShown()
                }
                // Layar utama (peta) baru dipasang saat splash mulai memudar, supaya animasi
                // splash tidak berebut thread utama dengan pemuatan peta. Data transit tetap
                // dimuat di latar sejak awal oleh PathfinderViewModel.
                var showSplash by rememberSaveable { mutableStateOf(true) }
                var showMain by rememberSaveable { mutableStateOf(false) }

                pathfinderState.favoriteDialog?.let { dialog ->
                    FavoriteDialogView(
                        dialog = dialog,
                        onConfirm = pathfinderViewModel::confirmFavoriteDialog,
                        onDismiss = pathfinderViewModel::dismissFavoriteDialog,
                    )
                }

                if (showMain || !showSplash) Scaffold(
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = {
                        SnackbarHost(snackbarHostState) { data ->
                            Snackbar(
                                snackbarData = data,
                                containerColor = SurfaceChip,
                                contentColor = TextPrimary,
                            )
                        }
                    },
                    bottomBar = {
                        BottomNavBar(
                            activeTab = uiState.activeTab,
                            isSleepAlarmActive = alarmStatus.monitoring || alarmStatus.ringing,
                            onTabSelected = { viewModel.selectTab(it) }
                        )
                    }
                ) { paddingValues ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                    ) {
                        when (uiState.activeTab) {
                            // Rute Aktif (Blueprint §6.3) menggantikan mode Explore selama terbuka.
                            MainTab.EXPLORE -> if (pathfinderState.isRouteViewActive) {
                                ActiveRouteScreen(
                                    state = pathfinderState,
                                    routeInfo = { id -> pathfinderViewModel.network?.routes?.get(id) },
                                    isOfflineMode = uiState.smartModes.offlineModeEnabled,
                                    offlineMapFile = viewModel.getOfflineMapFile(),
                                    onToggleRain = { viewModel.toggleSmartModeRain(it) },
                                    onToggleNight = { viewModel.toggleSmartModeNight(it) },
                                    onBack = { pathfinderViewModel.closeRouteView() },
                                    onEdit = { side ->
                                        viewModel.selectTab(MainTab.PATHFINDER)
                                        pathfinderViewModel.startEditing(side)
                                    },
                                    onSwap = { pathfinderViewModel.swap() },
                                    onSelectRoute = { pathfinderViewModel.select(it) },
                                    onOpenSteps = { viewModel.selectTab(MainTab.PATHFINDER) },
                                    onFavorite = {
                                        val favorite = pathfinderState.currentFavorite
                                        if (favorite == null) pathfinderViewModel.requestSaveFavorite()
                                        else pathfinderViewModel.requestRenameFavorite(favorite)
                                    },
                                    onSleepAlarm = { stopId ->
                                        pathfinderViewModel.network?.stopRows?.get(stopId)?.let { stop ->
                                            sleepAlarmViewModel.setTarget(stop.id, stop.name, stop.lat, stop.lng)
                                            viewModel.selectTab(MainTab.SLEEP_ALARM)
                                        }
                                    },
                                )
                            } else ExploreMapScreen(
                                uiState = uiState,
                                offlineMapFile = viewModel.getOfflineMapFile(),
                                onSearchClick = { exploreSearchViewModel.open() },
                                onNfcClick = { nfcViewModel.open() },
                                onScheduleClick = {
                                    // Stasiun yang sedang dipilih di pencarian Explore ikut terpilih.
                                    val selected = searchState.selected
                                    scheduleViewModel.open(
                                        selected?.takeIf { it.type == SearchEntryType.TRAIN_STATION }?.stopIds?.firstOrNull(),
                                    )
                                },
                                onRegionSelect = { viewModel.selectProvinceRegion(it) },
                                onToggleSmartModeRain = { viewModel.toggleSmartModeRain(it) },
                                onToggleSmartModeNight = { viewModel.toggleSmartModeNight(it) },
                                onToggleSmartModeOffline = { viewModel.toggleSmartModeOffline(it) },
                                onToggleGroup = { viewModel.toggleTransportGroup(it) },
                                onResetFocus = { viewModel.resetFocusedRoute() },
                                onNavigateToSettings = { viewModel.selectTab(MainTab.SETTINGS) },
                                searchSelection = searchState.selected,
                                selectionLines = searchState.selected?.let(exploreSearchViewModel::servingLines).orEmpty(),
                                selectionDetail = searchState.selected?.let(::lineDetail),
                                mapFocus = exploreSearchViewModel.mapFocus(searchState.selected),
                                onClearSelection = { exploreSearchViewModel.clearSelection() },
                                onRouteFrom = { routeWith(EndpointSide.ORIGIN, it) },
                                onRouteTo = { routeWith(EndpointSide.DESTINATION, it) },
                            )
                            MainTab.PATHFINDER -> PathfinderScreen(
                                viewModel = pathfinderViewModel,
                                onOpenRoute = { routeId ->
                                    pathfinderViewModel.openRoute(routeId)
                                    viewModel.selectTab(MainTab.EXPLORE)
                                },
                                onToggleRain = { viewModel.toggleSmartModeRain(it) },
                                onToggleNight = { viewModel.toggleSmartModeNight(it) },
                            )
                            MainTab.SLEEP_ALARM -> SleepAlarmScreen(viewModel = sleepAlarmViewModel)
                            MainTab.SETTINGS -> SettingsScreen(
                                uiState = uiState,
                                onToggleTransportGroup = { viewModel.toggleTransportGroup(it) },
                                onToggleShowPois = { viewModel.toggleShowPois(it) },
                                onUpdateParallelSpacing = { viewModel.updateParallelSpacing(it) },
                                onDownloadOfflineMap = { viewModel.downloadOfflineMap() },
                                onDeleteOfflineMap = { viewModel.deleteOfflineMap() },
                                onSetThemeMode = { viewModel.setThemeMode(it) }
                            )
                        }
                    }
                }

                // Pencarian Explore menutupi seluruh layar (termasuk bar bawah).
                val exploreVisible = uiState.activeTab == MainTab.EXPLORE && !pathfinderState.isRouteViewActive
                if (searchState.isOpen && exploreVisible) {
                    BackHandler { exploreSearchViewModel.close() }
                    ExploreSearchScreen(
                        state = searchState,
                        servingLines = exploreSearchViewModel::servingLines,
                        onQuery = exploreSearchViewModel::updateQuery,
                        onFilter = exploreSearchViewModel::setFilter,
                        onSelect = exploreSearchViewModel::select,
                        onClose = exploreSearchViewModel::close,
                    )
                } else if (searchState.selected != null && exploreVisible) {
                    BackHandler { exploreSearchViewModel.clearSelection() }
                }

                if (scheduleState.isOpen) {
                    BackHandler { scheduleViewModel.close() }
                    TrainScheduleScreen(
                        state = scheduleState,
                        lines = scheduleViewModel.linesAt(scheduleState),
                        departures = scheduleViewModel.upcoming(scheduleState),
                        onClose = scheduleViewModel::close,
                        onStation = scheduleViewModel::selectStation,
                        onLine = scheduleViewModel::selectLine,
                    )
                }

                // Cek saldo kartu NFC (layar penuh). Mode pembaca aktif hanya selama layar ini
                // terbuka dan aplikasi di depan.
                if (nfcState.isOpen) {
                    BackHandler { nfcViewModel.close() }
                    val lifecycleOwner = LocalLifecycleOwner.current
                    DisposableEffect(lifecycleOwner) {
                        val activity = this@MainActivity
                        val observer = LifecycleEventObserver { _, event ->
                            when (event) {
                                Lifecycle.Event.ON_RESUME -> {
                                    nfcViewModel.refresh()
                                    nfcViewModel.enableReader(activity)
                                }
                                Lifecycle.Event.ON_PAUSE -> nfcViewModel.disableReader(activity)
                                else -> Unit
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose {
                            lifecycleOwner.lifecycle.removeObserver(observer)
                            nfcViewModel.disableReader(activity)
                        }
                    }
                    val selectedFare = pathfinderState.routes
                        .firstOrNull { it.id == pathfinderState.selectedRouteId }
                        ?.itinerary?.totalFareIdr
                    NfcBalanceScreen(
                        state = nfcState,
                        routeFareIdr = selectedFare,
                        onClose = nfcViewModel::close,
                        onOpenSettings = { startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) },
                        onScanAgain = nfcViewModel::scanAgain,
                    )
                }

                // Splash "adegan kota" saat aplikasi dibuka; tetap tampil sebagai layar memuat
                // sampai data transit siap (minimal ±3,7 detik, ketuk untuk melewati).
                if (showSplash) {
                    RouteInSplash(
                        isAppReady = !pathfinderState.isNetworkLoading,
                        onExitStarted = { showMain = true },
                        onFinished = { showSplash = false },
                    )
                }
            }
        }
    }
}
