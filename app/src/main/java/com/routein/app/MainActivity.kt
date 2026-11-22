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
import com.routein.app.ui.explore.ExploreMapScreen
import com.routein.app.ui.navigation.BottomNavBar
import com.routein.app.ui.pathfinder.PathfinderScreen
import com.routein.app.ui.settings.SettingsScreen
import com.routein.app.ui.state.MainTab
import com.routein.app.ui.state.MainViewModel
import com.routein.app.ui.theme.RouteInTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            RouteInTheme {
                val uiState by viewModel.uiState.collectAsState()
                val snackbarHostState = remember { SnackbarHostState() }

                Scaffold(
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        BottomNavBar(
                            activeTab = uiState.activeTab,
                            isSleepAlarmActive = uiState.sleepAlarm.isEnabled,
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
                            MainTab.EXPLORE -> ExploreMapScreen(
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
                            MainTab.PATHFINDER -> PathfinderScreen()
                            MainTab.SLEEP_ALARM -> SleepAlarmScreen()
                            MainTab.SETTINGS -> SettingsScreen(
                                uiState = uiState,
                                onToggleTransportGroup = { viewModel.toggleTransportGroup(it) },
                                onToggleShowPois = { viewModel.toggleShowPois(it) },
                                onUpdateParallelSpacing = { viewModel.updateParallelSpacing(it) },
                                onDownloadOfflineMap = { viewModel.downloadOfflineMap() },
                                onDeleteOfflineMap = { viewModel.deleteOfflineMap() }
                            )
                        }
                    }
                }
            }
        }
    }
}