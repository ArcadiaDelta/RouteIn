package com.routein.app.ui.schedule

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.routein.app.data.transit.TrainDeparture
import com.routein.app.data.transit.TrainScheduleData
import com.routein.app.data.transit.TransitAssetRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.ZoneId

data class ScheduleStation(val id: String, val name: String)

data class ScheduleLine(val id: String, val name: String, val colorHex: String)

data class TrainScheduleState(
    val isOpen: Boolean = false,
    val data: TrainScheduleData? = null,
    val stations: List<ScheduleStation> = emptyList(),
    val stationId: String? = null,
    val lineId: String? = null,
    val nowMinute: Int = 0,
)

class TrainScheduleViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = TransitAssetRepository(application)
    private val _state = MutableStateFlow(TrainScheduleState(nowMinute = nowMinute()))
    val state: StateFlow<TrainScheduleState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val data = repository.trainSchedules()
            val stations = data.departures.distinctBy { it.stationId }
                .map { ScheduleStation(it.stationId, it.stationName) }
                .sortedBy { it.name }
            _state.update { it.copy(data = data, stations = stations, stationId = it.stationId ?: DEFAULT_STATION) }
        }
        viewModelScope.launch {
            while (true) {
                delay(30_000)
                _state.update { it.copy(nowMinute = nowMinute()) }
            }
        }
    }

    /** Buka layar; `stationId` = stasiun pilihan (mis. dari pencarian Explore) bila ada jadwalnya. */
    fun open(stationId: String? = null) {
        _state.update { s ->
            val known = stationId?.takeIf { id -> s.stations.isEmpty() || s.stations.any { it.id == id } }
            s.copy(isOpen = true, stationId = known ?: s.stationId, lineId = null, nowMinute = nowMinute())
        }
    }

    fun close() = _state.update { it.copy(isOpen = false) }

    fun selectStation(id: String) = _state.update { it.copy(stationId = id, lineId = null) }

    fun selectLine(id: String?) = _state.update { it.copy(lineId = id) }

    fun linesAt(state: TrainScheduleState): List<ScheduleLine> =
        state.data?.departures.orEmpty().filter { it.stationId == state.stationId }
            .distinctBy { it.lineId }.map { ScheduleLine(it.lineId, it.lineName, it.colorHex) }.sortedBy { it.name }

    fun upcoming(state: TrainScheduleState): List<TrainDeparture> {
        val station = state.stationId ?: return emptyList()
        return com.routein.app.data.transit.TrainSchedules.upcoming(
            state.data?.departures.orEmpty(), station, state.lineId, state.nowMinute,
        )
    }

    private fun nowMinute(): Int = LocalTime.now(WIB).let { it.hour * 60 + it.minute }

    private companion object {
        val WIB: ZoneId = ZoneId.of("Asia/Jakarta")
        const val DEFAULT_STATION = "KRL-MANGGARAI"
    }
}
