package com.routein.app.ui.explore

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.routein.app.search.PlaceSearch
import com.routein.app.search.SearchEntry
import com.routein.app.search.SearchEntryType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Saringan jenis hasil di layar pencarian. */
enum class SearchFilter(val label: String, val types: Set<SearchEntryType>?) {
    ALL("Semua", null),
    STATION("Stasiun", setOf(SearchEntryType.TRAIN_STATION)),
    STOP("Halte", setOf(SearchEntryType.BUS_STOP)),
    LINE("Jalur", setOf(SearchEntryType.LINE)),
}

data class ExploreSearchState(
    val isOpen: Boolean = false,
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val query: String = "",
    val filter: SearchFilter = SearchFilter.ALL,
    val results: List<SearchEntry> = emptyList(),
    /** Hasil yang dipilih dan sedang disorot di peta. */
    val selected: SearchEntry? = null,
    /** Pilihan terakhir (terbaru dulu), ditampilkan sebelum mengetik. */
    val recent: List<SearchEntry> = emptyList(),
)

/**
 * Pencarian di layar Explore: stasiun, halte, dan jalur dari `search_index.json`,
 * dihitung di HP (tanpa internet) dan toleran salah ketik.
 */
class ExploreSearchViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(ExploreSearchState())
    val state: StateFlow<ExploreSearchState> = _state.asStateFlow()

    private var search: PlaceSearch? = null
    private var linesById: Map<String, SearchEntry> = emptyMap()
    private var lineBounds: Map<String, MapFocus.Line> = emptyMap()
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val text = application.assets.open(INDEX_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
                    PlaceSearch.fromJson(text)
                }
                search = loaded
                linesById = loaded.entries.filter { it.type == SearchEntryType.LINE }.associateBy { it.id }
                _state.update { it.copy(isLoading = false) }
                runSearch()
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, loadError = e.message ?: e.javaClass.simpleName) }
            }
            // Batas tiap jalur untuk kamera; tidak menghalangi pencarian bila gagal.
            lineBounds = runCatching {
                withContext(Dispatchers.Default) {
                    val text = application.assets.open(ROUTES_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
                    lineBoundsFromGeoJson(text)
                }
            }.getOrDefault(emptyMap())
        }
    }

    /** Sorotan peta untuk hasil terpilih (null bila datanya tidak ada). */
    fun mapFocus(entry: SearchEntry?): MapFocus? = when {
        entry == null -> null
        entry.type == SearchEntryType.LINE -> lineBounds[entry.id]
        entry.lat != null && entry.lon != null -> MapFocus.Place(entry.lat, entry.lon)
        else -> null
    }

    /** Jalur yang melewati sebuah stasiun/halte (urut: kereta, bus, van). */
    fun servingLines(entry: SearchEntry): List<SearchEntry> =
        entry.routeIds.mapNotNull { linesById[it] }
            .sortedWith(compareBy({ GROUP_ORDER.indexOf(it.group) }, { it.aliases.firstOrNull() ?: it.name }))

    fun open() {
        _state.update { it.copy(isOpen = true) }
    }

    fun close() {
        searchJob?.cancel()
        _state.update { it.copy(isOpen = false) }
    }

    fun updateQuery(query: String) {
        _state.update { it.copy(query = query) }
        runSearch(debounce = true)
    }

    fun setFilter(filter: SearchFilter) {
        _state.update { it.copy(filter = filter) }
        runSearch()
    }

    fun select(entry: SearchEntry) {
        searchJob?.cancel()
        _state.update {
            it.copy(
                isOpen = false,
                selected = entry,
                recent = (listOf(entry) + it.recent.filter { r -> r.id != entry.id }).take(MAX_RECENT),
            )
        }
    }

    fun clearSelection() {
        _state.update { it.copy(selected = null, query = "", results = emptyList()) }
    }

    private fun runSearch(debounce: Boolean = false) {
        val engine = search ?: return
        val current = _state.value
        searchJob?.cancel()
        if (current.query.isBlank()) {
            _state.update { it.copy(results = emptyList()) }
            return
        }
        searchJob = viewModelScope.launch {
            if (debounce) delay(DEBOUNCE_MS)
            val results = withContext(Dispatchers.Default) {
                engine.search(current.query, MAX_RESULTS, current.filter.types)
            }
            _state.update { if (it.query == current.query && it.filter == current.filter) it.copy(results = results) else it }
        }
    }

    companion object {
        private const val INDEX_ASSET = "transit/search_index.json"
        private const val ROUTES_ASSET = "transit/transit_routes.geojson"
        private const val MAX_RESULTS = 30
        private const val MAX_RECENT = 6
        private const val DEBOUNCE_MS = 120L
        private val GROUP_ORDER = listOf("TRAIN", "BUS", "VAN")
    }
}

/** Kotak batas tiap `route_id` dari `transit_routes.geojson` (gabungan semua potongan & arah). */
internal fun lineBoundsFromGeoJson(text: String): Map<String, MapFocus.Line> {
    val bounds = HashMap<String, DoubleArray>() // minLat, minLon, maxLat, maxLon
    val features = org.json.JSONObject(text).getJSONArray("features")
    for (i in 0 until features.length()) {
        val feature = features.getJSONObject(i)
        val routeId = feature.getJSONObject("properties").optString("route_id")
        if (routeId.isEmpty()) continue
        val geometry = feature.optJSONObject("geometry") ?: continue
        val coords = geometry.getJSONArray("coordinates")
        val lines = if (geometry.getString("type") == "MultiLineString") {
            List(coords.length()) { coords.getJSONArray(it) }
        } else {
            listOf(coords)
        }
        val box = bounds.getOrPut(routeId) { doubleArrayOf(90.0, 180.0, -90.0, -180.0) }
        for (line in lines) {
            for (j in 0 until line.length()) {
                val point = line.getJSONArray(j)
                val lon = point.getDouble(0)
                val lat = point.getDouble(1)
                if (lat < box[0]) box[0] = lat
                if (lon < box[1]) box[1] = lon
                if (lat > box[2]) box[2] = lat
                if (lon > box[3]) box[3] = lon
            }
        }
    }
    return bounds.mapValues { (id, b) -> MapFocus.Line(id, b[0], b[1], b[2], b[3]) }
}
