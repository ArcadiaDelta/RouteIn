package com.routein.app.ui.pathfinder

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.routein.app.data.favorites.AddResult
import com.routein.app.data.favorites.FavoritePlace
import com.routein.app.data.favorites.FavoriteRoute
import com.routein.app.data.favorites.FavoriteRoutes
import com.routein.app.data.favorites.FavoritesRepository
import com.routein.app.data.transit.TransitAssetRepository
import com.routein.app.routing.HaversineAccessProvider
import com.routein.app.routing.Itinerary
import com.routein.app.routing.MultiModalDijkstraEngine
import com.routein.app.routing.Point
import com.routein.app.routing.TransitNetwork
import com.routein.app.ui.state.GeoPoint
import com.routein.app.ui.state.PlaceType
import com.routein.app.ui.state.RouteEndpoint
import com.routein.app.ui.route.RouteDisplay
import com.routein.app.routing.LonLat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.ZoneId

enum class EndpointSide { ORIGIN, DESTINATION }

/** Satu kartu rekomendasi (rute yang sudah di-dedupe, badge bisa lebih dari satu). */
data class RouteCard(val id: String, val itinerary: Itinerary)

data class PathfinderUiState(
    val isNetworkLoading: Boolean = true,
    val networkError: String? = null,
    val origin: RouteEndpoint? = null,
    val destination: RouteEndpoint? = null,
    val departureHour: Int = currentWibHour(),
    val departureMinute: Int = currentWibMinute(),
    val isDepartNow: Boolean = true,
    val editing: EndpointSide? = null,
    val query: String = "",
    val suggestions: List<RouteEndpoint> = emptyList(),
    val isSearching: Boolean = false,
    val searchedOnce: Boolean = false,
    val routes: List<RouteCard> = emptyList(),
    val selectedRouteId: String? = null,
    val searchMillis: Long? = null,
    /** Tampilan Rute Aktif di peta (Blueprint §6.3) sedang dibuka. */
    val isRouteViewActive: Boolean = false,
    /** Garis & label peta per kartu rute (id kartu → tampilan). */
    val displays: Map<String, RouteDisplay> = emptyMap(),
    /** Rute favorit tersimpan di HP, terakhir dipakai di atas. */
    val favorites: List<FavoriteRoute> = emptyList(),
    /** Halaman kelola favorit (daftar lengkap) sedang dibuka. */
    val isManagingFavorites: Boolean = false,
    /** Dialog simpan/ubah nama favorit yang sedang terbuka. */
    val favoriteDialog: FavoriteDialog? = null,
    /** Pesan singkat (mis. "Disimpan ke favorit"); dihapus setelah ditampilkan. */
    val message: String? = null,
    /** Mode hujan: hindari jalan kaki terbuka > 150 m (Blueprint §7.1). */
    val rainMode: Boolean = false,
    /** Mode malam: hanya layanan yang masih beroperasi saat berangkat (AMARI). */
    val nightMode: Boolean = false,
    /** Mode hujan/malam yang dipakai pencarian terakhir (untuk catatan di hasil). */
    val searchedRain: Boolean = false,
    val searchedNight: Boolean = false,
) {
    /** Favorit untuk pasangan asal–tujuan yang sedang dipilih, bila ada. */
    val currentFavorite: FavoriteRoute?
        get() {
            val origin = origin ?: return null
            val destination = destination ?: return null
            return FavoriteRoutes.find(favorites, origin.toFavoritePlace(), destination.toFavoritePlace())
        }
}

/** Dialog favorit: simpan pasangan asal–tujuan sekarang, atau ganti nama favorit lama. */
sealed interface FavoriteDialog {
    val suggestedLabel: String

    data class Save(override val suggestedLabel: String) : FavoriteDialog
    data class Rename(val favoriteId: Long, override val suggestedLabel: String) : FavoriteDialog
}

fun RouteEndpoint.toFavoritePlace() = FavoritePlace(id, name, coords.lat, coords.lon, type.name)

fun FavoritePlace.toEndpoint() = RouteEndpoint(
    id = id,
    name = name,
    coords = GeoPoint(lat, lon),
    type = PlaceType.entries.firstOrNull { it.name == type } ?: PlaceType.RANDOM_POI,
)

private val WIB: ZoneId = ZoneId.of("Asia/Jakarta")

fun currentWibHour(): Int = LocalTime.now(WIB).hour

fun currentWibMinute(): Int = LocalTime.now(WIB).minute

/**
 * Pathfinder: memuat data transit dari assets sekali, lalu menjalankan
 * [MultiModalDijkstraEngine] (port mesin Python backend/routing) di HP.
 */
class PathfinderViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = TransitAssetRepository(application)
    private val favoritesRepository = FavoritesRepository(application)
    private val access = HaversineAccessProvider()

    private val _state = MutableStateFlow(PathfinderUiState())
    val state: StateFlow<PathfinderUiState> = _state.asStateFlow()

    var network: TransitNetwork? = null
        private set
    private var engine: MultiModalDijkstraEngine? = null
    private var searchIndex: List<Pair<String, RouteEndpoint>> = emptyList()
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            favoritesRepository.favorites.collect { list -> _state.update { it.copy(favorites = list) } }
        }
        viewModelScope.launch {
            try {
                val loaded = repository.network()
                network = loaded
                engine = MultiModalDijkstraEngine(loaded.graph)
                searchIndex = withContext(Dispatchers.Default) { buildSearchIndex(loaded) }
                _state.update { it.copy(isNetworkLoading = false) }
                maybeSearch()
            } catch (e: Exception) {
                _state.update { it.copy(isNetworkLoading = false, networkError = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    /** Satu entri per nama + jenis (halte dua arah dengan nama sama cukup sekali). */
    private fun buildSearchIndex(network: TransitNetwork): List<Pair<String, RouteEndpoint>> {
        val seen = HashSet<String>()
        return network.stopRows.values
            .sortedWith(compareBy({ it.type != "TRAIN_STATION" }, { it.name }))
            .filter { seen.add(it.type + "|" + it.name.lowercase()) }
            .map { row ->
                row.name.lowercase() to RouteEndpoint(
                    id = row.id,
                    name = row.name,
                    coords = GeoPoint(row.lat, row.lng),
                    type = if (row.type == "TRAIN_STATION") PlaceType.TRAIN_STATION else PlaceType.BUS_STOP,
                )
            }
    }

    fun startEditing(side: EndpointSide) {
        _state.update { it.copy(editing = side, query = "", suggestions = emptyList()) }
    }

    fun cancelEditing() {
        _state.update { it.copy(editing = null, query = "", suggestions = emptyList()) }
    }

    fun updateQuery(query: String) {
        val needle = query.trim().lowercase()
        val suggestions = if (needle.length < 2) {
            emptyList()
        } else {
            val starts = searchIndex.filter { it.first.startsWith(needle) }
            val contains = searchIndex.filter { !it.first.startsWith(needle) && needle in it.first }
            (starts + contains).take(MAX_SUGGESTIONS).map { it.second }
        }
        _state.update { it.copy(query = query, suggestions = suggestions) }
    }

    fun choose(endpoint: RouteEndpoint) {
        _state.update {
            when (it.editing) {
                EndpointSide.ORIGIN -> it.copy(origin = endpoint)
                EndpointSide.DESTINATION -> it.copy(destination = endpoint)
                null -> it
            }.copy(editing = null, query = "", suggestions = emptyList())
        }
        maybeSearch()
    }

    /**
     * Isi asal/tujuan dari luar Pathfinder (mis. hasil pencarian di Explore).
     * Bila sisi lainnya masih kosong, pemilihnya langsung dibuka.
     */
    fun setEndpoint(side: EndpointSide, endpoint: RouteEndpoint) {
        _state.update {
            val updated = when (side) {
                EndpointSide.ORIGIN -> it.copy(origin = endpoint)
                EndpointSide.DESTINATION -> it.copy(destination = endpoint)
            }
            val missing = when {
                updated.origin == null -> EndpointSide.ORIGIN
                updated.destination == null -> EndpointSide.DESTINATION
                else -> null
            }
            updated.copy(editing = missing, query = "", suggestions = emptyList(), isRouteViewActive = false)
        }
        maybeSearch()
    }

    fun swap() {
        _state.update { it.copy(origin = it.destination, destination = it.origin) }
        maybeSearch()
    }

    fun setDepartNow() {
        val now = LocalTime.now(WIB)
        _state.update { it.copy(isDepartNow = true, departureHour = now.hour, departureMinute = now.minute) }
        maybeSearch()
    }

    /**
     * Jam berangkat pilihan pengguna (format 24 jam). Mesin rute memakai jamnya saja
     * (tarif pagi TJ, jam sibuk), jadi rute hanya dihitung ulang bila jamnya berubah.
     */
    fun setTime(hour: Int, minute: Int) {
        val current = _state.value
        if (!current.isDepartNow && current.departureHour == hour && current.departureMinute == minute) return
        val hourChanged = hour != current.departureHour
        _state.update { it.copy(isDepartNow = false, departureHour = hour, departureMinute = minute) }
        if (hourChanged) maybeSearch()
    }

    fun select(routeId: String) {
        _state.update { it.copy(selectedRouteId = routeId) }
    }

    /** Kartu rute diketuk: pilih rute itu dan buka tampilan Rute Aktif di peta. */
    fun openRoute(routeId: String) {
        _state.update { it.copy(selectedRouteId = routeId, isRouteViewActive = true) }
    }

    fun closeRouteView() {
        _state.update { it.copy(isRouteViewActive = false) }
    }

    // --- Rute favorit ---

    /** Buka dialog simpan untuk asal–tujuan sekarang (label awal "Asal → Tujuan"). */
    fun requestSaveFavorite() {
        val current = _state.value
        val origin = current.origin ?: return
        val destination = current.destination ?: return
        val label = "${origin.name} → ${destination.name}".take(FavoriteRoutes.MAX_LABEL_LENGTH)
        _state.update { it.copy(favoriteDialog = FavoriteDialog.Save(label)) }
    }

    fun requestRenameFavorite(favorite: FavoriteRoute) {
        _state.update { it.copy(favoriteDialog = FavoriteDialog.Rename(favorite.id, favorite.label)) }
    }

    fun dismissFavoriteDialog() {
        _state.update { it.copy(favoriteDialog = null) }
    }

    /** Tombol "Simpan" di dialog. */
    fun confirmFavoriteDialog(label: String) {
        val current = _state.value
        when (val dialog = current.favoriteDialog ?: return) {
            is FavoriteDialog.Rename -> viewModelScope.launch {
                favoritesRepository.rename(dialog.favoriteId, label)
                _state.update { it.copy(favoriteDialog = null, message = "Nama favorit diubah") }
            }
            is FavoriteDialog.Save -> {
                val origin = current.origin ?: return
                val destination = current.destination ?: return
                viewModelScope.launch {
                    val message = when (
                        favoritesRepository.add(label, origin.toFavoritePlace(), destination.toFavoritePlace())
                    ) {
                        is AddResult.Added -> "⭐ Disimpan ke favorit"
                        is AddResult.AlreadySaved -> "Rute ini sudah ada di favorit"
                        AddResult.LimitReached -> "Favorit penuh (maks. ${FavoriteRoutes.MAX_FAVORITES}). Hapus salah satu dulu."
                        AddResult.InvalidLabel -> "Nama favorit 1–${FavoriteRoutes.MAX_LABEL_LENGTH} karakter"
                    }
                    _state.update { it.copy(favoriteDialog = null, message = message) }
                }
            }
        }
    }

    fun deleteFavorite(favorite: FavoriteRoute) {
        viewModelScope.launch {
            favoritesRepository.delete(favorite.id)
            _state.update { it.copy(message = "\"${favorite.label}\" dihapus dari favorit") }
        }
    }

    /** Favorit diketuk: isi asal–tujuan lalu hitung ulang rutenya (rute tidak disimpan). */
    fun openFavorite(favorite: FavoriteRoute) {
        _state.update {
            it.copy(
                origin = favorite.origin.toEndpoint(),
                destination = favorite.destination.toEndpoint(),
                editing = null,
                query = "",
                suggestions = emptyList(),
                isManagingFavorites = false,
            )
        }
        viewModelScope.launch { favoritesRepository.markUsed(favorite.id) }
        maybeSearch()
    }

    fun openFavoritesManager() {
        _state.update { it.copy(isManagingFavorites = true, editing = null, query = "", suggestions = emptyList()) }
    }

    fun closeFavoritesManager() {
        _state.update { it.copy(isManagingFavorites = false) }
    }

    fun messageShown() {
        _state.update { it.copy(message = null) }
    }

    fun stopName(stopId: String): String = when (stopId) {
        MultiModalDijkstraEngine.ORIGIN_ID -> _state.value.origin?.name ?: "Titik awal"
        MultiModalDijkstraEngine.DESTINATION_ID -> _state.value.destination?.name ?: "Tujuan"
        else -> network?.stopRows?.get(stopId)?.name ?: stopId
    }

    /** Mode hujan/malam dari MainViewModel; pencarian diulang bila berubah. */
    fun setSmartModes(rain: Boolean, night: Boolean) {
        val current = _state.value
        if (current.rainMode == rain && current.nightMode == night) return
        val change = smartModeChangeText(current.rainMode, current.nightMode, rain, night)
        _state.update { it.copy(rainMode = rain, nightMode = night) }
        if (current.origin != null && current.destination != null && (current.routes.isNotEmpty() || current.searchedOnce)) {
            // Beri tahu apakah rute benar-benar berubah setelah dihitung ulang.
            pendingModeChange = change to routeSignature(current.routes)
            maybeSearch()
        } else {
            _state.update { it.copy(message = "$change Berlaku saat mencari rute di Pathfinder.") }
        }
    }

    /** (teks perubahan mode, tanda rute sebelum dihitung ulang). */
    private var pendingModeChange: Pair<String, List<String>>? = null

    private fun routeSignature(routes: List<RouteCard>): List<String> = routes.map { card ->
        card.itinerary.legs.joinToString(">") { "${it.mode}:${it.routeId}:${it.fromStop}:${it.toStop}" }
    }

    private fun maybeSearch() {
        val current = _state.value
        val origin = current.origin ?: return
        val destination = current.destination ?: return
        val engine = engine ?: return
        val now = LocalTime.now(WIB)
        val hour = if (current.isDepartNow) now.hour else current.departureHour
        val minute = if (current.isDepartNow) now.minute else current.departureMinute

        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _state.update { it.copy(isSearching = true, departureHour = hour, departureMinute = minute) }
            val started = System.currentTimeMillis()
            val itineraries = withContext(Dispatchers.Default) {
                engine.plan(
                    Point(origin.coords.lat, origin.coords.lon),
                    Point(destination.coords.lat, destination.coords.lon),
                    hour,
                    access,
                    minute = minute,
                    rain = current.rainMode,
                    night = current.nightMode,
                )
            }
            val cards = itineraries.mapIndexed { index, itinerary -> RouteCard("route-$index", itinerary) }
            val displays = withContext(Dispatchers.Default) {
                val network = network ?: return@withContext emptyMap()
                val from = LonLat(origin.coords.lon, origin.coords.lat)
                val to = LonLat(destination.coords.lon, destination.coords.lat)
                cards.associate { it.id to RouteDisplay.build(it.itinerary, network, from, to) }
            }
            _state.update {
                it.copy(
                    isSearching = false,
                    searchedOnce = true,
                    routes = cards,
                    displays = displays,
                    selectedRouteId = cards.firstOrNull()?.id,
                    searchMillis = System.currentTimeMillis() - started,
                    searchedRain = current.rainMode,
                    searchedNight = current.nightMode,
                )
            }
            pendingModeChange?.let { (change, before) ->
                pendingModeChange = null
                val result = if (routeSignature(cards) == before) {
                    "Rute tetap sama (sudah pilihan terbaik untuk mode ini)."
                } else {
                    "Rute diperbarui."
                }
                _state.update { it.copy(message = "$change $result") }
            }
        }
    }

    companion object {
        const val MAX_SUGGESTIONS = 8

        /** Kalimat singkat mode apa yang baru dinyalakan/dimatikan. */
        fun smartModeChangeText(oldRain: Boolean, oldNight: Boolean, rain: Boolean, night: Boolean): String = buildList {
            if (oldRain != rain) add(if (rain) "🌧️ Mode hujan aktif: jalan kaki terbuka > 150 m dihindari." else "Mode hujan mati.")
            if (oldNight != night) add(if (night) "🌙 Mode malam aktif: hanya layanan yang masih beroperasi." else "Mode malam mati.")
        }.joinToString(" ")
    }
}
