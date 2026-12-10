package com.routein.app.search

import org.json.JSONArray
import org.json.JSONObject

/**
 * Pencarian lokal stasiun, halte, dan jalur dari `assets/transit/search_index.json`.
 *
 * Port dari acuan Python `scripts/transit/search_index.py`; skor dan urutannya harus
 * sama persis:
 * - tidak peduli huruf besar/kecil dan tanda baca;
 * - kata umum ("stasiun", "halte", "koridor", …) boleh ada atau tidak;
 * - toleran salah ketik lewat jarak Levenshtein ("Stasun Mangarai" → Manggarai).
 */

enum class SearchEntryType(val priority: Int) {
    // Saat skor sama: stasiun dulu, lalu jalur, lalu halte.
    TRAIN_STATION(0),
    LINE(1),
    BUS_STOP(2),
}

/** Satu hasil yang bisa dicari: stasiun, halte, atau jalur. */
data class SearchEntry(
    val id: String,
    val type: SearchEntryType,
    val name: String,
    val aliases: List<String>,
    /** TRAIN / BUS / VAN. */
    val group: String,
    /** krl, mrt, lrt, lrt_jakarta, brt, metrotrans, mikrotrans; null untuk halte. */
    val mode: String? = null,
    /** Stasiun/halte: id jalur yang lewat. Jalur: id varian arah (`1:0`, `1:1`). */
    val routeIds: List<String> = emptyList(),
    val lat: Double? = null,
    val lon: Double? = null,
    val stopIds: List<String> = emptyList(),
    val colorHex: String? = null,
)

class PlaceSearch(entries: List<SearchEntry>, stopwords: Set<String> = DEFAULT_STOPWORDS) {
    private val stopwords = stopwords
    private val longStopwords = stopwords.filter { it.length > 4 }

    /** Kata penting tiap nama/alias, diolah sekali supaya tiap ketikan tidak mengulanginya. */
    private val prepared: List<Pair<SearchEntry, List<List<String>>>> =
        entries.map { entry -> entry to (listOf(entry.name) + entry.aliases).map(::keyWords) }

    val entries: List<SearchEntry> get() = prepared.map { it.first }

    /**
     * Hasil terurut: skor tertinggi, lalu stasiun > jalur > halte, lalu nama.
     * [types] membatasi jenis hasil (kosong/null = semua jenis).
     */
    fun search(
        query: String,
        limit: Int = DEFAULT_LIMIT,
        types: Set<SearchEntryType>? = null,
    ): List<SearchEntry> {
        val words = queryWords(query)
        if (words.isEmpty()) return emptyList()
        val matches = ArrayList<Pair<Int, SearchEntry>>()
        for ((entry, keys) in prepared) {
            if (!types.isNullOrEmpty() && entry.type !in types) continue
            var best = 0
            for (key in keys) {
                val s = score(words, key)
                if (s > best) best = s
            }
            if (best > 0) matches.add(best to entry)
        }
        matches.sortWith(
            compareBy<Pair<Int, SearchEntry>>({ -it.first }, { it.second.type.priority }, { it.second.name }),
        )
        return matches.take(limit).map { it.second }
    }

    /** Kata penting sebuah nama/alias (kata umum dibuang; nama dianggap tidak salah ketik). */
    fun keyWords(text: String): List<String> = normalize(text).split(' ').filter { it.isNotEmpty() && it !in stopwords }

    /** Kata penting kueri (kata umum dibuang, termasuk yang salah ketik sedikit). */
    fun queryWords(query: String): List<String> =
        normalize(query).split(' ').filter { it.isNotEmpty() && !isQueryStopword(it) }

    private fun isQueryStopword(word: String): Boolean =
        word in stopwords || longStopwords.any { editsWithin(word, it, 1) != null }

    companion object {
        const val DEFAULT_LIMIT = 10
        val DEFAULT_STOPWORDS = setOf("stasiun", "st", "halte", "hlt", "koridor", "lin", "jalur")

        const val SCORE_EXACT = 100
        const val SCORE_PREFIX = 90
        const val SCORE_SUBSTRING = 80
        const val SCORE_FUZZY_BASE = 70
        const val SCORE_FUZZY_PENALTY_PER_EDIT = 10

        private val NON_ALNUM = Regex("[^0-9a-z]+")

        /** "Stasiun  Tanah-Abang!" → "stasiun tanah abang". */
        fun normalize(text: String): String =
            NON_ALNUM.replace(text.lowercase(), " ").trim().split(Regex(" +")).filter { it.isNotEmpty() }.joinToString(" ")

        /** Jarak Levenshtein, pemrograman dinamis dua baris. */
        fun levenshtein(first: String, second: String): Int {
            val (a, b) = if (first.length < second.length) second to first else first to second
            var previous = IntArray(b.length + 1) { it }
            var current = IntArray(b.length + 1)
            for (i in 1..a.length) {
                current[0] = i
                for (j in 1..b.length) {
                    val insert = current[j - 1] + 1
                    val delete = previous[j] + 1
                    val replace = previous[j - 1] + if (a[i - 1] != b[j - 1]) 1 else 0
                    current[j] = minOf(insert, delete, replace)
                }
                val swap = previous
                previous = current
                current = swap
            }
            return previous[b.length]
        }

        /** Salah ketik yang masih ditoleransi: kata ≤ 3 huruf 0, ≤ 8 huruf 1, lebih 2. */
        fun maxTypos(word: String): Int = when {
            word.length <= 3 -> 0
            word.length <= 8 -> 1
            else -> 2
        }

        /** Jarak Levenshtein bila ≤ [limit], selain itu null (beda panjang besar dilewati). */
        fun editsWithin(a: String, b: String, limit: Int): Int? {
            if (kotlin.math.abs(a.length - b.length) > limit) return null
            val distance = levenshtein(a, b)
            return if (distance <= limit) distance else null
        }

        /**
         * Salah ketik terkecil agar [queryWord] cocok dengan salah satu kata kunci.
         * Kata kunci boleh lebih panjang (kueri dianggap awalan). Huruf pertama dianggap benar.
         */
        private fun wordEdits(queryWord: String, words: List<String>): Int? {
            val limit = maxTypos(queryWord)
            var best: Int? = null
            for (word in words) {
                if (word.isEmpty() || word[0] != queryWord[0]) continue
                for (candidate in listOf(word, word.take(queryWord.length))) {
                    val edits = editsWithin(queryWord, candidate, limit)
                    if (edits != null && (best == null || edits < best)) best = edits
                }
            }
            return best
        }

        /** Seberapa cocok kata-kata kueri dengan satu nama/alias (0 = tidak cocok). */
        fun score(query: List<String>, key: List<String>): Int {
            if (query.isEmpty() || key.isEmpty()) return 0
            val queryText = query.joinToString(" ")
            val keyText = key.joinToString(" ")
            if (queryText == keyText) return SCORE_EXACT
            if (keyText.startsWith(queryText)) return SCORE_PREFIX
            if (queryText in keyText) return SCORE_SUBSTRING
            var totalEdits = 0
            for (word in query) {
                totalEdits += wordEdits(word, key) ?: return 0
            }
            return SCORE_FUZZY_BASE - SCORE_FUZZY_PENALTY_PER_EDIT * totalEdits
        }

        /** Baca isi `search_index.json`. */
        fun fromJson(text: String): PlaceSearch {
            val root = JSONObject(text)
            val stopwords = root.optJSONArray("stopwords")?.strings()?.toSet() ?: DEFAULT_STOPWORDS
            val items = root.getJSONArray("entries")
            val entries = List(items.length()) { i ->
                val item = items.getJSONObject(i)
                SearchEntry(
                    id = item.getString("id"),
                    type = SearchEntryType.valueOf(item.getString("type")),
                    name = item.getString("name"),
                    aliases = item.optJSONArray("aliases")?.strings().orEmpty(),
                    group = item.getString("group"),
                    mode = item.optStringOrNull("mode"),
                    routeIds = item.optJSONArray("route_ids")?.strings().orEmpty(),
                    lat = if (item.has("lat")) item.getDouble("lat") else null,
                    lon = if (item.has("lon")) item.getDouble("lon") else null,
                    stopIds = item.optJSONArray("stop_ids")?.strings().orEmpty(),
                    colorHex = item.optStringOrNull("color"),
                )
            }
            return PlaceSearch(entries, stopwords)
        }

        private fun JSONArray.strings(): List<String> = List(length()) { getString(it) }

        private fun JSONObject.optStringOrNull(name: String): String? =
            if (isNull(name)) null else optString(name)
    }
}
