package com.routein.app.routing

import kotlin.math.max

/** Mengubah urutan edge hasil Dijkstra menjadi itinerary (port dari backend/routing/itinerary.py). */
object ItineraryBuilder {
    /** Tarif integrasi baru berlaku bila minimal dua kali bayar di moda terintegrasi. */
    const val MIN_RIDES_FOR_INTEGRATION = 2

    /** Total tarif, dipisah menurut ikut / tidak ikut batas integrasi JakLingko. */
    private class FareTotals {
        var integrated = 0
        var integratedRides = 0
        var notIntegrated = 0

        fun add(amount: Int, mode: String, fareIdr: Int?, trip: TripContext) {
            val premium = fareIdr != null && Fares.isPremiumFare(fareIdr, trip.fareConfig)
            if (mode in Fares.INTEGRATED_FARE_MODES && !premium) {
                integrated += amount
                if (amount > 0) integratedRides += 1
            } else {
                notIntegrated += amount
            }
        }

        fun integratedAfterCap(tripMin: Double, trip: TripContext): Int {
            if (integratedRides < MIN_RIDES_FOR_INTEGRATION) return integrated
            return Fares.capIntegratedFare(integrated, tripMin, trip.fareConfig)
        }
    }

    private fun joinGeometry(first: List<LonLat>?, second: List<LonLat>?): List<LonLat>? =
        if (first == null || second == null) null else first + second

    fun build(edges: List<Edge>, startStop: String, trip: TripContext): Itinerary {
        val legs = ArrayList<Leg>()
        var state = SearchState(startStop, routeId = null, fareZone = null)
        var totalMin = 0.0
        val totals = FareTotals()

        for (edge in edges) {
            val wait = Weights.waitMinutes(state, edge)
            val ride = Weights.rideMinutes(edge, trip)
            var railExit = 0
            if (Weights.leavesRailZone(state, edge)) {
                railExit = Weights.pendingRailFare(state, trip)
                totals.add(railExit, state.fareZone!!.system, null, trip)
            }
            val (fare, nextZone) = Weights.stepFare(state, edge, trip)
            totals.add(fare - railExit, edge.mode, edge.fareIdr, trip)
            totalMin += wait + ride

            val last = legs.lastOrNull()
            if (last != null && last.mode == edge.mode && last.routeId == edge.routeId) {
                legs[legs.size - 1] = last.copy(
                    toStop = edge.toStop,
                    distanceKm = last.distanceKm + edge.distanceKm,
                    rideMin = last.rideMin + ride,
                    stopIds = last.stopIds + edge.toStop,
                    geometry = joinGeometry(last.geometry, edge.geometry),
                )
            } else {
                legs.add(
                    Leg(
                        mode = edge.mode,
                        routeId = edge.routeId,
                        fromStop = edge.fromStop,
                        toStop = edge.toStop,
                        distanceKm = edge.distanceKm,
                        waitMin = wait,
                        rideMin = ride,
                        stopIds = listOf(edge.fromStop, edge.toStop),
                        geometry = edge.geometry,
                    ),
                )
            }
            state = SearchState(edge.toStop, edge.routeId, nextZone)
        }

        // Rute yang berakhir masih di dalam kereta tetap tap-out.
        state.fareZone?.let { zone -> totals.add(Weights.pendingRailFare(state, trip), zone.system, null, trip) }
        val integrated = totals.integratedAfterCap(totalMin, trip)

        val vehicleLegs = legs.count { it.routeId != null }
        return Itinerary(
            legs = legs,
            totalMin = totalMin,
            totalFareIdr = totals.notIntegrated + integrated,
            transfers = max(0, vehicleLegs - 1),
        )
    }
}

/** Penggabungan rute identik menjadi satu kartu dengan beberapa badge (port dari dedupe.py). */
object Dedupe {
    const val FASTEST = "fastest"
    const val CHEAPEST = "cheapest"
    const val FEWEST_TRANSFERS = "fewest_transfers"
    const val LEAST_CROWDED = "least_crowded"

    /** Urutan tetap badge di kartu. */
    val BADGE_ORDER = listOf(FASTEST, CHEAPEST, FEWEST_TRANSFERS, LEAST_CROWDED)

    /** Kunci: urutan (routeId, naik di, turun di) per leg kendaraan. */
    fun itineraryKey(itinerary: Itinerary): List<Triple<String, String, String>> =
        itinerary.legs.filter { it.routeId != null }.map { Triple(it.routeId!!, it.fromStop, it.toStop) }

    fun mergeDuplicates(itineraries: List<Itinerary>): List<Itinerary> {
        val merged = LinkedHashMap<List<Triple<String, String, String>>, Itinerary>()
        for (itinerary in itineraries) {
            val key = itineraryKey(itinerary)
            val existing = merged[key]
            if (existing == null) {
                merged[key] = itinerary
                continue
            }
            val badges = existing.badges + itinerary.badges.filter { it !in existing.badges }
            merged[key] = existing.copy(badges = badges)
        }
        return merged.values.map { it.copy(badges = it.badges.sortedBy { badge -> BADGE_ORDER.indexOf(badge) }) }
    }
}
