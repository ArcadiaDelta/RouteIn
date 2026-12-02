package com.routein.app.data.favorites

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.favoritesStore: DataStore<Preferences> by preferencesDataStore(name = "routein_favorites")

/**
 * Rute favorit disimpan di HP (DataStore), tanpa akun dan tanpa server
 * (Blueprint §1.5: tanpa login). Aturannya ada di [FavoriteRoutes].
 */
class FavoritesRepository(private val context: Context) {
    private val key = stringPreferencesKey("favorite_routes_json")

    val favorites: Flow<List<FavoriteRoute>> =
        context.favoritesStore.data.map { FavoriteRoutes.fromJson(it[key]) }

    suspend fun add(label: String, origin: FavoritePlace, destination: FavoritePlace): AddResult {
        var result: AddResult = AddResult.InvalidLabel
        update { list ->
            val (updated, outcome) = FavoriteRoutes.add(list, label, origin, destination, System.currentTimeMillis())
            result = outcome
            updated
        }
        return result
    }

    suspend fun rename(id: Long, label: String) = update { FavoriteRoutes.rename(it, id, label) }

    suspend fun markUsed(id: Long) = update { FavoriteRoutes.markUsed(it, id, System.currentTimeMillis()) }

    suspend fun delete(id: Long) = update { FavoriteRoutes.delete(it, id) }

    private suspend fun update(transform: (List<FavoriteRoute>) -> List<FavoriteRoute>) {
        context.favoritesStore.edit { prefs ->
            prefs[key] = FavoriteRoutes.toJson(transform(FavoriteRoutes.fromJson(prefs[key])))
        }
    }
}
