package com.routein.app.data.transit

/** Satu keberangkatan kereta dari satu stasiun (baris `train_schedules`). */
data class TrainDeparture(
    val trainNo: String,
    val lineId: String,
    val lineName: String,
    val colorHex: String,
    val stationId: String,
    val stationName: String,
    val destination: String,
    /** "HH:MM" WIB. */
    val time: String,
    val isLastTrain: Boolean,
) {
    /** Menit dalam hari layanan: kereta 00.00–02.59 dihitung setelah 23.59. */
    val serviceMinute: Int get() = TrainSchedules.serviceMinute(time)
}

/** Keterangan sumber jadwal (atribusi lisensi & tanggal snapshot). */
data class ScheduleSource(val attribution: String, val snapshotDate: String)

data class TrainScheduleData(val departures: List<TrainDeparture>, val source: ScheduleSource?)

object TrainSchedules {
    /** Hari layanan KRL dianggap mulai pukul 03.00. */
    const val SERVICE_DAY_START_MIN = 3 * 60

    fun serviceMinute(time: String): Int {
        val (hours, minutes) = time.split(":").map { it.toInt() }
        val minute = hours * 60 + minutes
        return if (minute < SERVICE_DAY_START_MIN) minute + 24 * 60 else minute
    }

    /**
     * Keberangkatan berikutnya di `stationId` mulai `nowMinute` (menit sejak 00.00), urut waktu.
     * `lineId` null = semua jalur. Setelah kereta terakhir, daftar kosong (tidak ada kereta lagi malam ini).
     */
    fun upcoming(
        departures: List<TrainDeparture>,
        stationId: String,
        lineId: String?,
        nowMinute: Int,
    ): List<TrainDeparture> {
        val now = if (nowMinute < SERVICE_DAY_START_MIN) nowMinute + 24 * 60 else nowMinute
        return departures
            .filter { it.stationId == stationId && (lineId == null || it.lineId == lineId) && it.serviceMinute >= now }
            .sortedBy { it.serviceMinute }
    }

    /** Menit lagi sampai keberangkatan (untuk label "5 mnt lagi"). */
    fun minutesUntil(departure: TrainDeparture, nowMinute: Int): Int {
        val now = if (nowMinute < SERVICE_DAY_START_MIN) nowMinute + 24 * 60 else nowMinute
        return departure.serviceMinute - now
    }
}
