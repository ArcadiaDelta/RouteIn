package com.routein.app.routing

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Semua angka tarif (port dari backend/routing/fares.py). Default = aturan November 2026. */
data class FareConfig(
    val krlBaseIdr: Int = 3_000,
    val krlBaseKm: Double = 25.0,
    val krlStepIdr: Int = 1_000,
    val krlStepKm: Double = 10.0,

    val tjFlatIdr: Int = 3_500,
    val tjMorningIdr: Int = 2_000,
    val tjMorningStartHour: Int = 5, // inklusif
    val tjMorningEndHour: Int = 7, // eksklusif
    val tjFreeTransferSameStop: Boolean = true,

    val mikrotransIdr: Int = 0,

    val mrtBaseIdr: Int = 3_000,
    val mrtPerStationIdr: Int = 1_000,
    val mrtMaxIdr: Int = 14_000,

    val lrtFirstKmIdr: Int = 5_000,
    val lrtPerKmIdr: Int = 700,
    val lrtPeakMaxIdr: Int = 20_000,
    val lrtOffPeakMaxIdr: Int = 10_000,
    val lrtPeakHours: Set<Int> = setOf(6, 7, 8, 16, 17, 18, 19),

    val lrtJakartaIdr: Int = 5_000,

    /** Tarif integrasi JakLingko: total moda terintegrasi dalam ≤ 3 jam dibatasi Rp10.000. */
    val integratedCapIdr: Int = 10_000,
    val integratedWindowMin: Double = 180.0,
)

object Fares {
    /** Moda yang ikut tarif integrasi JakLingko. KRL dan LRT Jabodebek tidak ikut. */
    val INTEGRATED_FARE_MODES = setOf(Modes.BRT, Modes.METROTRANS, Modes.MIKROTRANS, Modes.MRT, Modes.LRT_JAKARTA)

    fun capIntegratedFare(integratedIdr: Int, tripMin: Double, config: FareConfig): Int {
        if (tripMin > config.integratedWindowMin) return integratedIdr
        return min(integratedIdr, config.integratedCapIdr)
    }

    /** Rp3.000 untuk 25 km pertama, lalu Rp1.000 tiap 10 km berikutnya (dibulatkan ke atas). */
    fun krlFare(distanceKm: Double, config: FareConfig): Int {
        val extraKm = max(0.0, distanceKm - config.krlBaseKm)
        val extraSteps = ceil(extraKm / config.krlStepKm).toInt()
        return config.krlBaseIdr + extraSteps * config.krlStepIdr
    }

    fun mrtFare(stationsTraveled: Int, config: FareConfig): Int =
        min(config.mrtBaseIdr + config.mrtPerStationIdr * stationsTraveled, config.mrtMaxIdr)

    fun lrtJabodebekFare(distanceKm: Double, hour: Int, config: FareConfig): Int {
        val extraKm = ceil(max(0.0, distanceKm - 1.0)).toInt()
        val fare = config.lrtFirstKmIdr + config.lrtPerKmIdr * extraKm
        val cap = if (hour in config.lrtPeakHours) config.lrtPeakMaxIdr else config.lrtOffPeakMaxIdr
        return min(fare, cap)
    }

    fun railFare(system: String, distanceKm: Double, stationsTraveled: Int, hour: Int, config: FareConfig): Int =
        when (system) {
            Modes.KRL -> krlFare(distanceKm, config)
            Modes.MRT -> mrtFare(stationsTraveled, config)
            Modes.LRT -> lrtJabodebekFare(distanceKm, hour, config)
            Modes.LRT_JAKARTA -> config.lrtJakartaIdr
            else -> throw IllegalArgumentException("Sistem rel tidak dikenal: '$system'")
        }

    /** Tarif sekali naik Transjakarta bertarif standar pada jam `hour`. */
    fun tjFare(hour: Int, config: FareConfig): Int =
        if (hour >= config.tjMorningStartHour && hour < config.tjMorningEndHour) config.tjMorningIdr
        else config.tjFlatIdr

    /** Layanan di atas tarif standar (mis. Royaltrans): tanpa potongan pagi, tanpa batas integrasi. */
    fun isPremiumFare(baseFareIdr: Int, config: FareConfig): Boolean = baseFareIdr > config.tjFlatIdr

    /** Tarif sekali naik satu rute TJ: null/standar → tarif standar (ikut potongan pagi); lainnya apa adanya. */
    fun tjBoardingFare(baseFareIdr: Int?, hour: Int, config: FareConfig): Int {
        if (baseFareIdr == null || baseFareIdr == config.tjFlatIdr) return tjFare(hour, config)
        return baseFareIdr
    }
}
