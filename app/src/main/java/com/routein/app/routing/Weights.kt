package com.routein.app.routing

import kotlin.math.max

/** Hasil satu langkah: biaya (satuan kategori) dan area berbayar sesudahnya. */
data class StepResult(val cost: Double, val zone: FareZone?)

/** Fungsi biaya per kategori: (state sekarang, edge) → biaya langkah. */
fun interface StepFunction {
    fun step(state: SearchState, edge: Edge): StepResult
}

/**
 * Informasi perjalanan yang sama untuk semua langkah pencarian.
 * `hour` = jam keberangkatan WIB (0–23), dipakai untuk seluruh perjalanan.
 */
data class TripContext(
    val hour: Int,
    val fareConfig: FareConfig,
    val railBetween: RailTables,
    val crowd: CrowdConfig = CrowdConfig(),
)

/** Fungsi biaya untuk Dijkstra (port dari backend/routing/weights.py). */
object Weights {
    /** Kereta, BRT, jalan kaki, dan akses berkendara tidak dikali macet. */
    val SEGREGATED_MODES = Modes.RAIL + setOf(Modes.BRT, Modes.WALK, Modes.DRIVE)
    val BUS_PEAK_HOURS = setOf(6, 7, 8, 16, 17, 18, 19)
    const val BUS_OFF_PEAK_MULTIPLIER = 1.5
    const val BUS_PEAK_MULTIPLIER = 3.0

    val TJ_MODES = setOf(Modes.BRT, Modes.METROTRANS)

    /** Termurah = tarif + Rp50/menit + Rp1.000 tiap naik kendaraan. */
    const val CHEAPEST_TIME_VALUE_IDR_PER_MIN = 50.0
    const val CHEAPEST_BOARDING_PENALTY_IDR = 1_000.0

    const val TRANSFER_PENALTY = 10_000.0
    const val LEAST_CROWDED_TRANSFER_PENALTY_MIN = 5.0

    /**
     * Aturan jalan kaki: akses dari titik awal selalu boleh; transfer jalan kaki dan
     * keluar ke tujuan hanya boleh tepat setelah turun kendaraan.
     */
    fun isEdgeAllowed(state: SearchState, edge: Edge): Boolean {
        if (edge.routeId != null || edge.accessRole == AccessRole.START) return true
        return state.routeId != null
    }

    fun isBoarding(state: SearchState, edge: Edge): Boolean =
        edge.routeId != null && state.routeId != edge.routeId

    fun trafficMultiplier(mode: String, hour: Int): Double = when {
        mode in SEGREGATED_MODES -> 1.0
        hour in BUS_PEAK_HOURS -> BUS_PEAK_MULTIPLIER
        else -> BUS_OFF_PEAK_MULTIPLIER
    }

    /** Setengah headway, hanya saat naik kendaraan baru. */
    fun waitMinutes(state: SearchState, edge: Edge): Double =
        if (isBoarding(state, edge)) edge.headwayMin / 2 else 0.0

    fun rideMinutes(edge: Edge, trip: TripContext): Double =
        edge.travelMin * trafficMultiplier(edge.mode, trip.hour)

    fun stepMinutes(state: SearchState, edge: Edge, trip: TripContext): Double =
        waitMinutes(state, edge) + rideMinutes(edge, trip)

    /** Tarif kereta bila tap-out di stasiun `state` (Rp0 bila tidak di area berbayar kereta). */
    fun pendingRailFare(state: SearchState, trip: TripContext): Int {
        val zone = state.fareZone ?: return 0
        if (zone.system !in Modes.RAIL || zone.tapInStop == null) return 0
        val distance = trip.railBetween.getValue(zone.system).getValue(zone.tapInStop).getValue(state.stopId)
        return Fares.railFare(zone.system, distance.km, distance.stations, trip.hour, trip.fareConfig)
    }

    /** True bila melewati `edge` berarti tap-out dari sistem kereta saat ini. */
    fun leavesRailZone(state: SearchState, edge: Edge): Boolean {
        val zone = state.fareZone ?: return false
        if (zone.system !in Modes.RAIL) return false
        return edge.mode != zone.system
    }

    private fun tjStepFare(state: SearchState, edge: Edge, trip: TripContext): Pair<Int, FareZone> {
        val config = trip.fareConfig
        val zone = state.fareZone
        val price = Fares.tjBoardingFare(edge.fareIdr, trip.hour, config)
        val inTj = zone != null && zone.system == FareZone.TJ

        if (inTj && state.routeId == edge.routeId) return 0 to zone!!
        if (inTj && config.tjFreeTransferSameStop && price <= zone!!.paidIdr) return 0 to zone

        val alreadyPaid = if (inTj) zone!!.paidIdr else 0
        return price to FareZone(FareZone.TJ, paidIdr = max(price, alreadyPaid))
    }

    /** Rupiah yang dibayar saat melewati `edge`, dan area berbayar sesudahnya. */
    fun stepFare(state: SearchState, edge: Edge, trip: TripContext): Pair<Int, FareZone?> {
        val exitFare = if (leavesRailZone(state, edge)) pendingRailFare(state, trip) else 0

        if (edge.mode in Modes.RAIL) {
            val zone = state.fareZone
            if (zone != null && zone.system == edge.mode) return 0 to zone
            return exitFare to FareZone(edge.mode, tapInStop = state.stopId)
        }

        val (rupiah, nextZone) = nonRailStepFare(state, edge, trip)
        return (exitFare + rupiah) to nextZone
    }

    private fun nonRailStepFare(state: SearchState, edge: Edge, trip: TripContext): Pair<Int, FareZone?> {
        if (edge.mode in Modes.NON_TRANSIT) return 0 to null
        if (edge.mode in TJ_MODES) return tjStepFare(state, edge, trip)
        // Mikrotrans: bayar hanya saat naik, tidak membuka area berbayar.
        if (isBoarding(state, edge)) return (edge.fareIdr ?: trip.fareConfig.mikrotransIdr) to null
        return 0 to null
    }

    fun boardingPenalty(state: SearchState, edge: Edge, penalty: Double): Double =
        if (isBoarding(state, edge)) penalty else 0.0

    fun crowdedRideMinutes(edge: Edge, trip: TripContext): Double =
        rideMinutes(edge, trip) * trip.crowd.multiplier(edge.routeId, edge.mode, trip.hour)

    /** Tercepat: biaya = menit. */
    fun fastest(trip: TripContext) = StepFunction { state, edge ->
        StepResult(stepMinutes(state, edge, trip), null)
    }

    /** Termurah (rupiah): tarif + Rp50 × menit + Rp1.000 tiap naik. */
    fun cheapest(trip: TripContext) = StepFunction { state, edge ->
        val (rupiah, zone) = stepFare(state, edge, trip)
        val timeCost = CHEAPEST_TIME_VALUE_IDR_PER_MIN * stepMinutes(state, edge, trip)
        val penalty = boardingPenalty(state, edge, CHEAPEST_BOARDING_PENALTY_IDR)
        StepResult(rupiah + timeCost + penalty, zone)
    }

    /** Paling sedikit transit: penalti 10.000 per naik + menit. */
    fun fewestTransfers(trip: TripContext) = StepFunction { state, edge ->
        StepResult(boardingPenalty(state, edge, TRANSFER_PENALTY) + stepMinutes(state, edge, trip), null)
    }

    /** Paling lengang: tunggu + perjalanan × kepadatan + 5 menit per naik. */
    fun leastCrowded(trip: TripContext) = StepFunction { state, edge ->
        val cost = waitMinutes(state, edge) +
            crowdedRideMinutes(edge, trip) +
            boardingPenalty(state, edge, LEAST_CROWDED_TRANSFER_PENALTY_MIN)
        StepResult(cost, null)
    }
}
