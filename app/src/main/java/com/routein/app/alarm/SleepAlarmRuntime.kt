package com.routein.app.alarm

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Status alarm yang sedang berjalan, dibagi antara layanan latar dan layar (satu proses). */
data class SleepAlarmStatus(
    /** Layanan latar sedang memantau GPS. */
    val monitoring: Boolean = false,
    /** Alarm sedang berbunyi/bergetar. */
    val ringing: Boolean = false,
    /** Jarak terakhir ke halte tujuan, null bila belum ada posisi GPS. */
    val distanceMeters: Double? = null,
    val targetName: String? = null,
)

object SleepAlarmRuntime {
    private val _status = MutableStateFlow(SleepAlarmStatus())
    val status: StateFlow<SleepAlarmStatus> = _status.asStateFlow()

    fun update(transform: (SleepAlarmStatus) -> SleepAlarmStatus) = _status.update(transform)
    fun reset() { _status.value = SleepAlarmStatus() }
}
