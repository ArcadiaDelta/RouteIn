package com.routein.app.data.weather

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * Deteksi otomatis mode hujan dan mode malam (Blueprint §7.3).
 *
 * - Hujan: curah hujan saat ini dari Open-Meteo (tanpa kunci API) > 0,5 mm.
 *   Lokasi yang dikirim = titik tengah Jabodetabek, bukan lokasi pengguna.
 * - Malam: pukul 22.30–04.30 WIB.
 */
object SmartModeDetector {
    const val RAIN_THRESHOLD_MM = 0.5
    const val RAIN_POLL_MINUTES = 15L

    /** Titik tengah Jabodetabek (sekitar Monas), dibulatkan. */
    const val AREA_LAT = -6.2
    const val AREA_LON = 106.85

    val NIGHT_START: LocalTime = LocalTime.of(22, 30)
    val NIGHT_END: LocalTime = LocalTime.of(4, 30)

    val FORECAST_URL =
        "https://api.open-meteo.com/v1/forecast?latitude=$AREA_LAT&longitude=$AREA_LON&current=precipitation,rain"

    /** True bila `time` (WIB) di jendela malam 22.30–04.30 (inklusif). */
    fun isNightTime(time: LocalTime): Boolean = !time.isBefore(NIGHT_START) || !time.isAfter(NIGHT_END)

    fun isRaining(precipitationMm: Double): Boolean = precipitationMm > RAIN_THRESHOLD_MM

    /** Curah hujan saat ini (mm) dari respons Open-Meteo; null bila formatnya tidak dikenal. */
    fun parsePrecipitation(json: String): Double? {
        val current = runCatching { JSONObject(json).getJSONObject("current") }.getOrNull() ?: return null
        val precipitation = current.optDouble("precipitation", Double.NaN)
        val rain = current.optDouble("rain", Double.NaN)
        return listOf(precipitation, rain).filterNot { it.isNaN() }.maxOrNull()
    }

    /**
     * Nilai akhir sebuah mode: pilihan manual pengguna menang atas deteksi otomatis.
     * `override` null = belum diubah pengguna.
     */
    fun resolve(override: Boolean?, auto: Boolean): Boolean = override ?: auto

    private val client by lazy {
        OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()
    }

    /** Ambil curah hujan saat ini; null bila gagal (offline, server bermasalah). */
    suspend fun fetchPrecipitationMm(): Double? = withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url(FORECAST_URL).build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                response.body?.string()?.let(::parsePrecipitation)
            }
        } catch (e: IOException) {
            null
        }
    }
}
