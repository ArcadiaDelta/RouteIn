package com.routein.app.routing

/*
 * Struktur data dasar mesin rute (port dari backend/routing/models.py).
 *
 * Paket `com.routein.app.routing` sengaja murni Kotlin (tanpa import Android)
 * supaya bisa diuji di JVM terhadap tests/routing/golden/golden_cases.json.
 * Moda ditulis sebagai String yang sama persis dengan data ("krl", "brt", ...).
 */

object Modes {
    const val KRL = "krl"
    const val MRT = "mrt"
    const val LRT = "lrt" // LRT Jabodebek (KAI)
    const val LRT_JAKARTA = "lrt_jakarta"
    const val BRT = "brt"
    const val METROTRANS = "metrotrans"
    const val MIKROTRANS = "mikrotrans"
    const val WALK = "walk"

    /** Akses berkendara (ojek/mobil) dari titik awal ke halte, atau dari halte ke tujuan. */
    const val DRIVE = "drive"

    /** Sistem rel: tarif dihitung saat tap-out dari stasiun tap-in (bukan per naik). */
    val RAIL = setOf(KRL, MRT, LRT, LRT_JAKARTA)

    /** Moda tanpa kendaraan umum: tidak ada tarif, tidak ada waktu tunggu, routeId null. */
    val NON_TRANSIT = setOf(WALK, DRIVE)
}

/** Peran edge akses virtual: dari titik awal ke halte (START), dari halte ke tujuan (END). */
enum class AccessRole { START, END }

/** Koordinat dalam urutan GeoJSON: (lon, lat). */
data class LonLat(val lon: Double, val lat: Double)

/**
 * Satu stasiun atau halte. `modes` = moda yang melayani halte ini.
 * `coveredHub` = simpul beratap tempat halte ini berada (mode hujan); transfer jalan
 * kaki antara dua halte dengan `coveredHub` yang sama dianggap beratap.
 */
data class Stop(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val modes: Set<String> = emptySet(),
    val coveredHub: String? = null,
)

/** Jam operasi rute dalam menit sejak 00.00 (selesai < mulai = melewati tengah malam). */
data class ServiceWindow(val startMin: Int, val endMin: Int) {
    companion object {
        /** "05:00-22:00" → ServiceWindow(300, 1320); kosong/null → null. */
        fun parse(text: String?): ServiceWindow? {
            if (text.isNullOrBlank()) return null
            val (start, end) = text.split("-")
            return ServiceWindow(minuteOfDay(start), minuteOfDay(end))
        }

        private fun minuteOfDay(text: String): Int {
            val (hours, minutes) = text.trim().split(":")
            return hours.toInt() * 60 + minutes.toInt()
        }
    }
}

/**
 * Satu sisi berarah di graf: segmen kendaraan, jalan kaki, atau akses berkendara.
 *
 * Jalan kaki / akses: `routeId == null`, `headwayMin == 0`.
 * `fareIdr` = tarif sekali naik rute ini dari data (GTFS), null = pakai default
 * dari [FareConfig]. Tidak dipakai untuk KRL.
 */
data class Edge(
    val fromStop: String,
    val toStop: String,
    val mode: String,
    val routeId: String?,
    val distanceKm: Double,
    val travelMin: Double,
    val headwayMin: Double = 0.0,
    val geometry: List<LonLat>? = null,
    val accessRole: AccessRole? = null,
    val fareIdr: Int? = null,
    /** Jalan kaki beratap: mode hujan tidak memberi penalti. */
    val covered: Boolean = false,
    /** Jam operasi rute untuk mode malam; null = tidak diketahui (selalu beroperasi). */
    val serviceWindow: ServiceWindow? = null,
)

/**
 * Area berbayar tempat penumpang sedang berada (hanya untuk kategori termurah).
 *
 * - `system` salah satu [Modes.RAIL]: sudah tap-in di `tapInStop`, tarif ditagih saat tap-out.
 * - `system == "tj"`: sudah bayar Transjakarta; `paidIdr` = tarif tertinggi yang sudah dibayar.
 */
data class FareZone(
    val system: String,
    val tapInStop: String? = null,
    val paidIdr: Int = 0,
) {
    companion object {
        const val TJ = "tj"
    }
}

/** State Dijkstra: di halte mana, sedang naik rute apa, di area berbayar apa. */
data class SearchState(
    val stopId: String,
    val routeId: String?,
    val fareZone: FareZone?,
)

/** Satu bagian perjalanan: satu kali naik kendaraan, atau satu kali jalan kaki/berkendara. */
data class Leg(
    val mode: String,
    val routeId: String?,
    val fromStop: String,
    val toStop: String,
    val distanceKm: Double,
    val waitMin: Double,
    val rideMin: Double,
    val stopIds: List<String> = emptyList(),
    val geometry: List<LonLat>? = null,
) {
    /** Total waktu leg = waktu tunggu + waktu di perjalanan. */
    val durationMin: Double get() = waitMin + rideMin
}

/** Satu hasil rute lengkap. */
data class Itinerary(
    val legs: List<Leg>,
    val totalMin: Double,
    val totalFareIdr: Int,
    val transfers: Int,
    val badges: List<String> = emptyList(),
    val rerouteMessage: String? = null,
)
