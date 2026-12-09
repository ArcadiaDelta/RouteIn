package com.routein.app.alarm

import com.routein.app.routing.Geo
import com.routein.app.ui.state.AlarmMode
import kotlin.math.roundToInt

/** Pengaturan Sleep Alarm yang disimpan di HP. */
data class SleepAlarmConfig(
    val enabled: Boolean = false,
    val targetId: String? = null,
    val targetName: String? = null,
    val targetLat: Double = 0.0,
    val targetLon: Double = 0.0,
    val radiusMeters: Int = SleepAlarmRules.DEFAULT_RADIUS_M,
    val mode: AlarmMode = AlarmMode.BOTH,
    val volumePercent: Int = SleepAlarmRules.DEFAULT_VOLUME_PERCENT,
    val ringtoneUri: String? = null,
) {
    val hasTarget: Boolean get() = targetId != null
}

/**
 * Aturan Sleep Alarm (Blueprint §6.6 & §8.3A). Murni Kotlin supaya bisa diuji di JVM.
 *
 * Alarm berbunyi saat jarak garis lurus (haversine, rumus yang sama dengan mesin rute)
 * dari posisi GPS ke halte tujuan ≤ radius. GPS dibaca tiap 5 detik, bukan geofence
 * sistem, karena geofence terlalu lambat untuk kereta yang melaju ±70 km/jam.
 */
object SleepAlarmRules {
    const val MIN_RADIUS_M = 250
    const val MAX_RADIUS_M = 2000
    const val RADIUS_STEP_M = 50
    const val DEFAULT_RADIUS_M = 750

    const val MIN_VOLUME_PERCENT = 10
    const val MAX_VOLUME_PERCENT = 100
    const val DEFAULT_VOLUME_PERCENT = 90

    const val LOCATION_INTERVAL_MS = 5_000L

    /** Pola getar: diam 0, getar 500 ms, jeda 250 ms, getar 500 ms, lalu berulang. */
    val VIBRATION_PATTERN_MS = longArrayOf(0, 500, 250, 500)

    fun clampRadius(meters: Int): Int {
        val stepped = (meters.toDouble() / RADIUS_STEP_M).roundToInt() * RADIUS_STEP_M
        return stepped.coerceIn(MIN_RADIUS_M, MAX_RADIUS_M)
    }

    fun clampVolume(percent: Int): Int = percent.coerceIn(MIN_VOLUME_PERCENT, MAX_VOLUME_PERCENT)

    /** Jarak (meter) dari posisi sekarang ke halte tujuan. */
    fun distanceMeters(lat: Double, lon: Double, config: SleepAlarmConfig): Double =
        Geo.haversineKm(lat, lon, config.targetLat, config.targetLon) * 1000.0

    /** True bila alarm harus berbunyi: sudah masuk radius di sekitar halte tujuan. */
    fun shouldRing(distanceMeters: Double, radiusMeters: Int): Boolean = distanceMeters <= radiusMeters

    fun playsSound(mode: AlarmMode): Boolean = mode != AlarmMode.VIBRATE_ONLY
    fun vibrates(mode: AlarmMode): Boolean = mode != AlarmMode.SOUND_ONLY

    /** Volume alarm sistem dari persen pilihan pengguna, minimal 1 supaya tetap terdengar. */
    fun streamVolume(maxVolume: Int, percent: Int): Int =
        (maxVolume * clampVolume(percent) / 100f).toInt().coerceAtLeast(1)

    /** "450 m" atau "3,2 km" untuk notifikasi dan layar. */
    fun formatDistance(meters: Double): String = when {
        meters < 1000 -> "${(meters / 10).roundToInt() * 10} m"
        meters < 100_000 -> "%.1f km".format(java.util.Locale.ROOT, meters / 1000).replace('.', ',')
        else -> "${(meters / 1000).roundToInt()} km"
    }
}
