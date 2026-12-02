package com.routein.app.routing

/**
 * Tabel kepadatan untuk kategori "paling lengang" (port dari backend/routing/crowd.py).
 * Angka default = heuristik sementara, bukan data survei.
 */
data class CrowdConfig(
    val peakHours: Set<Int> = setOf(6, 7, 8, 16, 17, 18, 19),
    val peakByMode: Map<String, Double> = mapOf(
        Modes.KRL to 2.0,
        Modes.MRT to 1.6,
        Modes.LRT to 1.2,
        Modes.LRT_JAKARTA to 1.1,
        Modes.BRT to 1.8,
        Modes.METROTRANS to 1.3,
        Modes.MIKROTRANS to 1.3,
    ),
    val offPeakByMode: Map<String, Double> = mapOf(
        Modes.KRL to 1.0,
        Modes.MRT to 1.0,
        Modes.LRT to 1.0,
        Modes.LRT_JAKARTA to 1.0,
        Modes.BRT to 1.0,
        Modes.METROTRANS to 1.0,
        Modes.MIKROTRANS to 1.0,
    ),
    /** routeOverrides[routeId] = (pengali jam sibuk, pengali di luar jam sibuk). */
    val routeOverrides: Map<String, Pair<Double, Double>> = emptyMap(),
) {
    /** Urutan: pengganti per routeId, lalu per moda, lalu 1,0. */
    fun multiplier(routeId: String?, mode: String, hour: Int): Double {
        val isPeak = hour in peakHours
        if (routeId != null) {
            routeOverrides[routeId]?.let { (peak, offPeak) -> return if (isPeak) peak else offPeak }
        }
        val table = if (isPeak) peakByMode else offPeakByMode
        return table[mode] ?: NEUTRAL_MULTIPLIER
    }

    companion object {
        const val NEUTRAL_MULTIPLIER = 1.0
    }
}
