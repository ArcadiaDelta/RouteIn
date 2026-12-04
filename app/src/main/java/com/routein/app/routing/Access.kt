package com.routein.app.routing

/**
 * Akses dari titik sembarang ke halte kandidat (port dari backend/routing/access.py).
 *
 * Baru ada [HaversineAccessProvider] (fallback wajib tanpa jaringan). Versi
 * OSRM + proxy lalu lintas cukup mengimplementasikan [AccessProvider] yang sama.
 */
data class AccessEstimate(
    val stopId: String,
    val mode: String,
    val distanceKm: Double,
    val minutes: Double,
    val severeJam: Boolean = false,
    val trafficUnknown: Boolean = false,
    val geometry: List<LonLat>? = null,
)

/** `toStop = true`: dari titik ke halte (sisi awal); false: dari halte ke titik (sisi tujuan). */
fun interface AccessProvider {
    suspend fun estimate(lat: Double, lon: Double, stop: Stop, toStop: Boolean): AccessEstimate
}

object Access {
    /** Lebih dekat dari ini → jalan kaki; lebih jauh → berkendara (ojek/mobil). */
    const val WALK_ACCESS_MAX_KM = 1.0
    const val ROAD_DETOUR_FACTOR = 1.3
    const val DRIVE_FALLBACK_SPEED_KMH = 20.0
    const val SEVERE_JAM_SPEED_KMH = 10.0
    const val MIN_TRAFFIC_SPEED_KMH = 1.0

    fun chooseAccessMode(straightKm: Double): String =
        if (straightKm <= WALK_ACCESS_MAX_KM) Modes.WALK else Modes.DRIVE

    fun minutesAtSpeed(distanceKm: Double, speedKmh: Double): Double =
        distanceKm / speedKmh * TransitGraph.MINUTES_PER_HOUR

    /** Perkiraan tanpa jaringan: jarak haversine × 1,3, kecepatan tetap. */
    fun haversineEstimate(lat: Double, lon: Double, stop: Stop): AccessEstimate {
        val straightKm = Geo.haversineKm(lat, lon, stop.lat, stop.lon)
        val roadKm = straightKm * ROAD_DETOUR_FACTOR
        return if (chooseAccessMode(straightKm) == Modes.WALK) {
            AccessEstimate(stop.id, Modes.WALK, roadKm, minutesAtSpeed(roadKm, TransitGraph.WALK_SPEED_KMH))
        } else {
            AccessEstimate(
                stop.id, Modes.DRIVE, roadKm, minutesAtSpeed(roadKm, DRIVE_FALLBACK_SPEED_KMH),
                trafficUnknown = true,
            )
        }
    }

    /** Hitung ulang durasi akses berkendara dengan kecepatan lalu lintas saat ini. */
    fun applyTraffic(estimate: AccessEstimate, currentSpeedKmh: Double?): AccessEstimate {
        if (estimate.mode != Modes.DRIVE) return estimate
        if (currentSpeedKmh == null) return estimate.copy(trafficUnknown = true)
        val speed = maxOf(currentSpeedKmh, MIN_TRAFFIC_SPEED_KMH)
        return estimate.copy(
            minutes = minutesAtSpeed(estimate.distanceKm, speed),
            severeJam = currentSpeedKmh < SEVERE_JAM_SPEED_KMH,
            trafficUnknown = false,
        )
    }
}

/** Fallback tanpa jaringan; arah tidak berpengaruh. */
class HaversineAccessProvider : AccessProvider {
    override suspend fun estimate(lat: Double, lon: Double, stop: Stop, toStop: Boolean): AccessEstimate =
        Access.haversineEstimate(lat, lon, stop)
}
