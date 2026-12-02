package com.routein.app.data.favorites

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/** Satu ujung rute favorit (stasiun/halte/titik) yang disimpan. */
data class FavoritePlace(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    /** Nama enum [com.routein.app.ui.state.PlaceType]: TRAIN_STATION, BUS_STOP, RANDOM_POI. */
    val type: String,
)

/**
 * Rute favorit = pasangan titik awal & tujuan (bukan hasil rutenya).
 * Lalu lintas, tarif pagi, dan kepadatan berubah tiap jam, jadi rute selalu
 * dihitung ulang oleh mesin rute saat favorit dibuka.
 */
data class FavoriteRoute(
    val id: Long,
    val label: String,
    val origin: FavoritePlace,
    val destination: FavoritePlace,
    val createdAtMillis: Long,
    val lastUsedAtMillis: Long? = null,
)

sealed interface AddResult {
    data class Added(val favorite: FavoriteRoute) : AddResult
    /** Pasangan titik yang sama sudah tersimpan; favorit lama dikembalikan tanpa diubah. */
    data class AlreadySaved(val favorite: FavoriteRoute) : AddResult
    data object LimitReached : AddResult
    data object InvalidLabel : AddResult
}

/**
 * Aturan daftar favorit, sama dengan versi backend Python (`backend/favorites/store.py`
 * di riwayat AwasLewat): maks. 50 favorit, pasangan titik sama (±1e-5°) tidak
 * disimpan dua kali, label 1–60 karakter, urutan = terakhir dipakai/dibuat di atas.
 * Murni Kotlin (tanpa Android) supaya bisa diuji di JVM.
 */
object FavoriteRoutes {
    const val MAX_FAVORITES = 50
    const val SAME_POINT_TOLERANCE_DEG = 1e-5
    const val MAX_LABEL_LENGTH = 60

    /** Label dirapikan; null bila kosong atau terlalu panjang. */
    fun cleanLabel(label: String): String? =
        label.trim().takeIf { it.isNotEmpty() && it.length <= MAX_LABEL_LENGTH }

    fun samePoint(a: FavoritePlace, b: FavoritePlace): Boolean =
        abs(a.lat - b.lat) < SAME_POINT_TOLERANCE_DEG && abs(a.lon - b.lon) < SAME_POINT_TOLERANCE_DEG

    fun find(list: List<FavoriteRoute>, origin: FavoritePlace, destination: FavoritePlace): FavoriteRoute? =
        list.firstOrNull { samePoint(it.origin, origin) && samePoint(it.destination, destination) }

    /** Tambah favorit; mengembalikan daftar baru (atau daftar lama bila tidak berubah). */
    fun add(
        list: List<FavoriteRoute>,
        label: String,
        origin: FavoritePlace,
        destination: FavoritePlace,
        nowMillis: Long,
    ): Pair<List<FavoriteRoute>, AddResult> {
        val clean = cleanLabel(label) ?: return list to AddResult.InvalidLabel
        find(list, origin, destination)?.let { return list to AddResult.AlreadySaved(it) }
        if (list.size >= MAX_FAVORITES) return list to AddResult.LimitReached
        val id = (list.maxOfOrNull { it.id } ?: 0L) + 1
        val favorite = FavoriteRoute(id, clean, origin, destination, nowMillis)
        return sorted(list + favorite) to AddResult.Added(favorite)
    }

    fun rename(list: List<FavoriteRoute>, id: Long, label: String): List<FavoriteRoute> {
        val clean = cleanLabel(label) ?: return list
        return list.map { if (it.id == id) it.copy(label = clean) else it }
    }

    fun markUsed(list: List<FavoriteRoute>, id: Long, nowMillis: Long): List<FavoriteRoute> =
        sorted(list.map { if (it.id == id) it.copy(lastUsedAtMillis = nowMillis) else it })

    fun delete(list: List<FavoriteRoute>, id: Long): List<FavoriteRoute> = list.filterNot { it.id == id }

    /** Terakhir dipakai (atau dibuat) di paling atas; seri diputus id terbesar dulu. */
    fun sorted(list: List<FavoriteRoute>): List<FavoriteRoute> =
        list.sortedWith(
            compareByDescending<FavoriteRoute> { it.lastUsedAtMillis ?: it.createdAtMillis }.thenByDescending { it.id },
        )

    // --- Simpan sebagai JSON (DataStore) ---

    fun toJson(list: List<FavoriteRoute>): String {
        val array = JSONArray()
        for (favorite in list) {
            array.put(
                JSONObject()
                    .put("id", favorite.id)
                    .put("label", favorite.label)
                    .put("origin", placeToJson(favorite.origin))
                    .put("destination", placeToJson(favorite.destination))
                    .put("created_at", favorite.createdAtMillis)
                    .put("last_used_at", favorite.lastUsedAtMillis ?: JSONObject.NULL),
            )
        }
        return JSONObject().put("version", 1).put("favorites", array).toString()
    }

    /** Baca JSON; data rusak atau kosong menghasilkan daftar kosong (bukan crash). */
    fun fromJson(text: String?): List<FavoriteRoute> {
        if (text.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONObject(text).getJSONArray("favorites")
            val list = (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                FavoriteRoute(
                    id = item.getLong("id"),
                    label = item.getString("label"),
                    origin = placeFromJson(item.getJSONObject("origin")),
                    destination = placeFromJson(item.getJSONObject("destination")),
                    createdAtMillis = item.getLong("created_at"),
                    lastUsedAtMillis = if (item.isNull("last_used_at")) null else item.getLong("last_used_at"),
                )
            }
            sorted(list)
        } catch (e: org.json.JSONException) {
            emptyList()
        }
    }

    private fun placeToJson(place: FavoritePlace) = JSONObject()
        .put("id", place.id)
        .put("name", place.name)
        .put("lat", place.lat)
        .put("lon", place.lon)
        .put("type", place.type)

    private fun placeFromJson(json: JSONObject) = FavoritePlace(
        id = json.getString("id"),
        name = json.getString("name"),
        lat = json.getDouble("lat"),
        lon = json.getDouble("lon"),
        type = json.optString("type", "RANDOM_POI"),
    )
}
