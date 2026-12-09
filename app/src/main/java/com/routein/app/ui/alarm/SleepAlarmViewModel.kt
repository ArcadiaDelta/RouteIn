package com.routein.app.ui.alarm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.routein.app.alarm.SleepAlarmConfig
import com.routein.app.alarm.SleepAlarmRepository
import com.routein.app.alarm.SleepAlarmRuntime
import com.routein.app.alarm.SleepAlarmService
import com.routein.app.alarm.SleepAlarmStatus
import com.routein.app.data.transit.TransitAssetRepository
import com.routein.app.ui.state.AlarmMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Satu stasiun/halte yang bisa dipilih sebagai tujuan alarm. */
data class AlarmPlace(val id: String, val name: String, val lat: Double, val lon: Double, val isStation: Boolean)

data class AlarmPickerState(
    val open: Boolean = false,
    val query: String = "",
    val suggestions: List<AlarmPlace> = emptyList(),
    val loading: Boolean = true,
)

/**
 * Sleep Alarm: pengaturan tersimpan ([SleepAlarmRepository]), status langsung dari layanan
 * latar ([SleepAlarmRuntime]), dan daftar halte dari `assets/transit/routein_transit.db`.
 */
class SleepAlarmViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = SleepAlarmRepository(application)
    private val transit = TransitAssetRepository(application)

    val config: StateFlow<SleepAlarmConfig> =
        repository.config.stateIn(viewModelScope, SharingStarted.Eagerly, SleepAlarmConfig())
    val status: StateFlow<SleepAlarmStatus> = SleepAlarmRuntime.status

    private val _picker = MutableStateFlow(AlarmPickerState())
    val picker: StateFlow<AlarmPickerState> = _picker.asStateFlow()

    private var places: List<Pair<String, AlarmPlace>> = emptyList()

    init {
        viewModelScope.launch {
            val network = transit.network()
            places = withContext(Dispatchers.Default) {
                val seen = HashSet<String>()
                network.stopRows.values
                    .sortedWith(compareBy({ it.type != "TRAIN_STATION" }, { it.name }))
                    .filter { seen.add(it.type + "|" + it.name.lowercase()) }
                    .map { it.name.lowercase() to AlarmPlace(it.id, it.name, it.lat, it.lng, it.type == "TRAIN_STATION") }
            }
            _picker.update { it.copy(loading = false) }
        }
        // Aplikasi dibuka lagi dengan alarm masih menyala (mis. setelah proses dimatikan sistem).
        viewModelScope.launch {
            val saved = repository.config.first()
            if (saved.enabled && saved.hasTarget && !SleepAlarmRuntime.status.value.monitoring) {
                SleepAlarmService.start(getApplication())
            }
        }
    }

    // --- Saklar & tes ---

    /** Dipanggil setelah izin lokasi diberikan. */
    fun turnOn() {
        viewModelScope.launch {
            if (!repository.current().hasTarget) return@launch
            repository.setEnabled(true)
            SleepAlarmService.start(getApplication())
        }
    }

    fun turnOff() {
        viewModelScope.launch {
            repository.setEnabled(false)
            SleepAlarmService.stop(getApplication())
        }
    }

    fun testAlarm() = SleepAlarmService.test(getApplication())

    fun stopRinging() = SleepAlarmService.stop(getApplication())

    // --- Pengaturan ---

    fun setTarget(id: String, name: String, lat: Double, lon: Double) = edit { repository.setTarget(id, name, lat, lon) }
    fun setRadius(meters: Int) = edit { repository.setRadius(meters) }
    fun setMode(mode: AlarmMode) = edit { repository.setMode(mode) }
    fun setVolume(percent: Int) = edit { repository.setVolume(percent) }
    fun setRingtone(uri: String?) = edit { repository.setRingtone(uri) }

    /** Simpan, lalu muat ulang pengaturan di layanan bila alarm sedang memantau. */
    private fun edit(block: suspend () -> Unit) {
        viewModelScope.launch {
            block()
            if (SleepAlarmRuntime.status.value.monitoring && !SleepAlarmRuntime.status.value.ringing) {
                SleepAlarmService.start(getApplication())
            }
        }
    }

    // --- Pilih halte tujuan ---

    fun openPicker() = _picker.update { it.copy(open = true, query = "", suggestions = emptyList()) }
    fun closePicker() = _picker.update { it.copy(open = false, query = "", suggestions = emptyList()) }

    fun updateQuery(query: String) {
        val needle = query.trim().lowercase()
        val suggestions = if (needle.length < 2) {
            emptyList()
        } else {
            val starts = places.filter { it.first.startsWith(needle) }
            val contains = places.filter { !it.first.startsWith(needle) && needle in it.first }
            (starts + contains).take(MAX_SUGGESTIONS).map { it.second }
        }
        _picker.update { it.copy(query = query, suggestions = suggestions) }
    }

    fun choose(place: AlarmPlace) {
        setTarget(place.id, place.name, place.lat, place.lon)
        closePicker()
    }

    companion object {
        const val MAX_SUGGESTIONS = 8
    }
}
