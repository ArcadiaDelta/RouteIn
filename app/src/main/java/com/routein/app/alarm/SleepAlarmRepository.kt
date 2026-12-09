package com.routein.app.alarm

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.routein.app.ui.state.AlarmMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.alarmStore: DataStore<Preferences> by preferencesDataStore(name = "routein_sleep_alarm")

/** Pengaturan Sleep Alarm di HP (DataStore). Tetap ada setelah aplikasi ditutup. */
class SleepAlarmRepository(private val context: Context) {
    private object Keys {
        val ENABLED = booleanPreferencesKey("enabled")
        val TARGET_ID = stringPreferencesKey("target_id")
        val TARGET_NAME = stringPreferencesKey("target_name")
        val TARGET_LAT = doublePreferencesKey("target_lat")
        val TARGET_LON = doublePreferencesKey("target_lon")
        val RADIUS = intPreferencesKey("radius_m")
        val MODE = stringPreferencesKey("mode")
        val VOLUME = intPreferencesKey("volume_percent")
        val RINGTONE = stringPreferencesKey("ringtone_uri")
    }

    val config: Flow<SleepAlarmConfig> = context.alarmStore.data.map { p ->
        SleepAlarmConfig(
            enabled = p[Keys.ENABLED] ?: false,
            targetId = p[Keys.TARGET_ID],
            targetName = p[Keys.TARGET_NAME],
            targetLat = p[Keys.TARGET_LAT] ?: 0.0,
            targetLon = p[Keys.TARGET_LON] ?: 0.0,
            radiusMeters = SleepAlarmRules.clampRadius(p[Keys.RADIUS] ?: SleepAlarmRules.DEFAULT_RADIUS_M),
            mode = AlarmMode.entries.firstOrNull { it.name == p[Keys.MODE] } ?: AlarmMode.BOTH,
            volumePercent = SleepAlarmRules.clampVolume(p[Keys.VOLUME] ?: SleepAlarmRules.DEFAULT_VOLUME_PERCENT),
            ringtoneUri = p[Keys.RINGTONE],
        )
    }

    suspend fun current(): SleepAlarmConfig = config.first()

    suspend fun setEnabled(enabled: Boolean) = context.alarmStore.edit { it[Keys.ENABLED] = enabled }

    suspend fun setTarget(id: String, name: String, lat: Double, lon: Double) = context.alarmStore.edit {
        it[Keys.TARGET_ID] = id
        it[Keys.TARGET_NAME] = name
        it[Keys.TARGET_LAT] = lat
        it[Keys.TARGET_LON] = lon
    }

    suspend fun setRadius(meters: Int) = context.alarmStore.edit { it[Keys.RADIUS] = SleepAlarmRules.clampRadius(meters) }

    suspend fun setMode(mode: AlarmMode) = context.alarmStore.edit { it[Keys.MODE] = mode.name }

    suspend fun setVolume(percent: Int) = context.alarmStore.edit { it[Keys.VOLUME] = SleepAlarmRules.clampVolume(percent) }

    suspend fun setRingtone(uri: String?) = context.alarmStore.edit {
        if (uri == null) it.remove(Keys.RINGTONE) else it[Keys.RINGTONE] = uri
    }
}
