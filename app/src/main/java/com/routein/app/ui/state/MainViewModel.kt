package com.routein.app.ui.state

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.routein.app.data.local.PreferencesRepository
import com.routein.app.data.offline.OfflineMapManager
import com.routein.app.data.weather.SmartModeDetector
import com.routein.app.ui.theme.ThemeMode
import com.routein.app.ui.theme.ThemeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalTime
import java.time.ZoneId

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val preferencesRepository = PreferencesRepository(application)
    val offlineMapManager = OfflineMapManager(application)

    private val _uiState = MutableStateFlow(RouteInUiState())
    val uiState: StateFlow<RouteInUiState> = _uiState.asStateFlow()

    /**
     * Pilihan manual pengguna untuk mode hujan/malam (null = ikuti deteksi otomatis).
     * Pilihan manual dilepas lagi saat hasil deteksi berubah (mis. hujan berhenti),
     * supaya mode tidak tertahan selamanya.
     */
    private var rainOverride: Boolean? = null
    private var nightOverride: Boolean? = null

    init {
        offlineMapManager.updateStatus()
        viewModelScope.launch {
            offlineMapManager.status.collect { status ->
                _uiState.update { it.copy(offlineMapStatus = status) }
            }
        }
        viewModelScope.launch {
            preferencesRepository.themeModeFlow.collect { name ->
                ThemeState.mode = ThemeMode.entries.firstOrNull { it.name == name } ?: ThemeMode.SYSTEM
            }
        }
        viewModelScope.launch {
            preferencesRepository.parallelSpacingFlow.collect { spacing ->
                _uiState.update { it.copy(parallelRibbonSpacingDp = spacing) }
            }
        }
        viewModelScope.launch {
            while (true) {
                updateNightAuto(SmartModeDetector.isNightTime(LocalTime.now(WIB)))
                delay(60_000)
            }
        }
        viewModelScope.launch {
            while (true) {
                SmartModeDetector.fetchPrecipitationMm()?.let { mm ->
                    updateRainAuto(SmartModeDetector.isRaining(mm))
                }
                delay(SmartModeDetector.RAIN_POLL_MINUTES * 60_000)
            }
        }
    }

    private fun updateRainAuto(raining: Boolean) {
        if (raining != _uiState.value.smartModes.rainAutoDetected) rainOverride = null
        _uiState.update { state ->
            state.copy(
                smartModes = state.smartModes.copy(
                    rainAutoDetected = raining,
                    rainEnabled = SmartModeDetector.resolve(rainOverride, raining),
                ),
            )
        }
    }

    private fun updateNightAuto(night: Boolean) {
        if (night != _uiState.value.smartModes.nightAutoDetected) nightOverride = null
        _uiState.update { state ->
            state.copy(
                smartModes = state.smartModes.copy(
                    nightAutoDetected = night,
                    nightAmariEnabled = SmartModeDetector.resolve(nightOverride, night),
                ),
            )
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

    /** Pilihan tampilan (ikuti sistem / terang / gelap); langsung berlaku dan disimpan. */
    fun setThemeMode(mode: ThemeMode) {
        ThemeState.mode = mode
        viewModelScope.launch { preferencesRepository.setThemeMode(mode.name) }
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
        rainOverride = enabled
        _uiState.update { state ->
            state.copy(smartModes = state.smartModes.copy(rainEnabled = enabled))
        }
    }

    fun toggleSmartModeNight(enabled: Boolean) {
        nightOverride = enabled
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

    /** Saldo kartu terakhir yang terbaca lewat NFC (untuk pill NFC di peta). */
    fun setNfcCard(balanceIdr: Long?, name: String) {
        _uiState.update { it.copy(nfcCardBalanceIdr = balanceIdr?.toInt(), nfcCardName = name) }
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

    private companion object {
        val WIB: ZoneId = ZoneId.of("Asia/Jakarta")
    }
}