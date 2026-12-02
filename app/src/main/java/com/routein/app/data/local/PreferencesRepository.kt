package com.routein.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "routein_settings")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val OFFLINE_MODE = booleanPreferencesKey("offline_mode_enabled")
        val PARALLEL_SPACING = floatPreferencesKey("parallel_ribbon_spacing_dp")
        val SHOW_TRAINS = booleanPreferencesKey("show_trains")
        val SHOW_BUSES = booleanPreferencesKey("show_buses")
        val SHOW_VANS = booleanPreferencesKey("show_vans")
        val SHOW_POIS = booleanPreferencesKey("show_pois")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }

    val offlineModeFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.OFFLINE_MODE] ?: false
    }

    suspend fun setOfflineMode(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.OFFLINE_MODE] = enabled
        }
    }

    val parallelSpacingFlow: Flow<Float> = context.dataStore.data.map { prefs ->
        prefs[Keys.PARALLEL_SPACING] ?: 4.5f
    }

    suspend fun setParallelSpacing(dp: Float) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PARALLEL_SPACING] = dp
        }
    }

    /** Pilihan tampilan: "SYSTEM", "LIGHT", atau "DARK" (nama enum ThemeMode). */
    val themeModeFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.THEME_MODE] ?: "SYSTEM"
    }

    suspend fun setThemeMode(mode: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode
        }
    }
}
