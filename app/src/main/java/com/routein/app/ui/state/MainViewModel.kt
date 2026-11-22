package com.routein.app.ui.state

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.routein.app.data.local.PreferencesRepository
import com.routein.app.data.offline.OfflineMapManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val preferencesRepository = PreferencesRepository(application)
    val offlineMapManager = OfflineMapManager(application)

    private val _uiState = MutableStateFlow(RouteInUiState())
    val uiState: StateFlow<RouteInUiState> = _uiState.asStateFlow()

    init {
        offlineMapManager.updateStatus()
        viewModelScope.launch {
            offlineMapManager.status.collect { status ->
                _uiState.update { it.copy(offlineMapStatus = status) }
            }
        }
        viewModelScope.launch {
            preferencesRepository.parallelSpacingFlow.collect { spacing ->
                _uiState.update { it.copy(parallelRibbonSpacingDp = spacing) }
            }
        }
    }

    fun selectTab(tab: MainTab) {
        _uiState.update { it.copy(activeTab = tab, activeDedicatedScreen = null) }
    }

    fun selectDedicatedScreen(screen: DedicatedScreen?) {
        _uiState.update { it.copy(activeDedicatedScreen = screen) }
    }

    fun selectProvinceRegion(region: ProvinceRegion) {
        _uiState.update { it.copy(provinceRegion = region) }
    }

    fun toggleTransportGroup(group: TransportGroup) {
        _uiState.update { state ->
            val current = state.visibleGroups.toMutableSet()
            if (current.contains(group)) {
                current.remove(group)
            } else {
                current.add(group)
            }
            state.copy(visibleGroups = current)
        }
    }

    fun toggleShowPois(show: Boolean) {
        _uiState.update { it.copy(showPois = show) }
    }

    fun updateParallelSpacing(spacingDp: Float) {
        _uiState.update { it.copy(parallelRibbonSpacingDp = spacingDp) }
        viewModelScope.launch {
            preferencesRepository.setParallelSpacing(spacingDp)
        }
    }

    fun toggleSmartModeRain(enabled: Boolean) {
        _uiState.update { state ->
            state.copy(smartModes = state.smartModes.copy(rainEnabled = enabled))
        }
    }

    fun toggleSmartModeNight(enabled: Boolean) {
        _uiState.update { state ->
            state.copy(smartModes = state.smartModes.copy(nightAmariEnabled = enabled))
        }
    }

    fun toggleSmartModeOffline(enabled: Boolean) {
        _uiState.update { state ->
            state.copy(smartModes = state.smartModes.copy(offlineModeEnabled = enabled))
        }
        viewModelScope.launch {
            preferencesRepository.setOfflineMode(enabled)
        }
    }

    fun resetFocusedRoute() {
        _uiState.update { it.copy(focusedRoute = null) }
    }

    fun downloadOfflineMap() {
        viewModelScope.launch {
            offlineMapManager.downloadOfflineMap()
        }
    }

    fun deleteOfflineMap() {
        offlineMapManager.deleteOfflineMap()
    }

    fun getOfflineMapFile(): File {
        return offlineMapManager.getOfflineMapFile()
    }
}