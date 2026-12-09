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
import com.routein.app.ui.explore.ExploreMapScreen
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

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            RouteInTheme {
                val uiState by viewModel.uiState.collectAsState()
                val pathfinderState by pathfinderViewModel.state.collectAsState()
                val alarmStatus by sleepAlarmViewModel.status.collectAsState()
                val snackbarHostState = remember { SnackbarHostState() }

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
                                onSearchClick = { /* Handled in Phase 2 */ },
                                onNfcClick = { /* Handled in Phase 2 */ },
                                onScheduleClick = { /* Handled in Phase 2 */ },
                                onRegionSelect = { viewModel.selectProvinceRegion(it) },
                                onToggleSmartModeRain = { viewModel.toggleSmartModeRain(it) },
                                onToggleSmartModeNight = { viewModel.toggleSmartModeNight(it) },
                                onToggleSmartModeOffline = { viewModel.toggleSmartModeOffline(it) },
                                onToggleGroup = { viewModel.toggleTransportGroup(it) },
                                onResetFocus = { viewModel.resetFocusedRoute() },
                                onNavigateToSettings = { viewModel.selectTab(MainTab.SETTINGS) }
                            )
                            MainTab.PATHFINDER -> PathfinderScreen(
                                viewModel = pathfinderViewModel,
                                onOpenRoute = { routeId ->
                                    pathfinderViewModel.openRoute(routeId)
                                    viewModel.selectTab(MainTab.EXPLORE)
                                },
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
