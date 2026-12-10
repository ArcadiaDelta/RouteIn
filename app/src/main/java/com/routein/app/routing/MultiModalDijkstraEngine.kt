package com.routein.app.routing

/** Koordinat sembarang (titik awal atau tujuan). */
data class Point(val lat: Double, val lon: Double)

/** Halte kandidat di dekat titik awal/tujuan beserta perkiraan aksesnya. */
data class Candidate(val stop: Stop, val access: AccessEstimate)

/**
 * Orkestrasi satu permintaan rute (port dari backend/routing/planner.py):
 * halte kandidat → perkiraan akses → graf request dengan node virtual →
 * Dijkstra per kategori → itinerary → pesan pengalihan → dedupe.
 */
class MultiModalDijkstraEngine(
    private val graph: TransitGraph,
    private val fareConfig: FareConfig = FareConfig(),
    private val crowdConfig: CrowdConfig = CrowdConfig(),
) {
    /** Graf dasar + edge virtual; graf dasar tidak pernah diubah. */
    private class RequestGraph(
        val base: TransitGraph,
        val extraEdgesFrom: Map<String, List<Edge>>,
        val trip: TripContext? = null,
    ) : SearchGraph {
        override fun hasStop(stopId: String): Boolean =
            stopId == ORIGIN_ID || stopId == DESTINATION_ID || base.hasStop(stopId)

        /** Mode malam: edge rute yang tidak beroperasi saat berangkat dibuang. */
        override fun outgoing(stopId: String): List<Edge> {
            val extra = extraEdgesFrom[stopId]
            val edges = if (extra == null) base.outgoing(stopId) else base.outgoing(stopId) + extra
            if (trip == null || !trip.night) return edges
            return edges.filter { Weights.isEdgeRunning(it, trip) }
        }
    }

    fun tripContext(hour: Int, minute: Int = 0, rain: Boolean = false, night: Boolean = false): TripContext =
        TripContext(hour, fareConfig, graph.railBetween, crowdConfig, minute = minute, rain = rain, night = night)

    /**
     * Halte kandidat di sekitar `point`, terurut dari yang terdekat:
     * 3 halte apa pun yang terdekat + maks. 2 stasiun kereta terdekat, dalam 2,5 km.
     */
    fun candidateStops(point: Point): List<Stop> {
        val nearby = Geo.nearestStops(graph.stops.values, point.lat, point.lon) +
            Geo.nearestStops(graph.railStations, point.lat, point.lon, count = RAIL_CANDIDATE_COUNT)
        val unique = LinkedHashMap<String, Pair<Stop, Double>>()
        for (pair in nearby) unique[pair.first.id] = pair
        return unique.values.sortedBy { it.second }.map { it.first }
    }

    /**
     * Halte kandidat beserta aksesnya. Akses berkendara yang kecepatannya tidak diketahui
     * diganti perkiraan jam sibuk ([Access.applyPeakHourEstimate]) memakai jam berangkat.
     */
    private suspend fun findCandidates(point: Point, access: AccessProvider, toStop: Boolean, hour: Int): List<Candidate> =
        candidateStops(point).map { stop ->
            val estimate = access.estimate(point.lat, point.lon, stop, toStop)
            Candidate(stop, Access.applyPeakHourEstimate(estimate, hour))
        }

    /** Cari rute untuk semua kategori. Kosong bila tidak ada halte dalam radius / tidak terjangkau. */
    suspend fun plan(
        origin: Point,
        destination: Point,
        hour: Int,
        access: AccessProvider,
        minute: Int = 0,
        rain: Boolean = false,
        night: Boolean = false,
    ): List<Itinerary> {
        val originCandidates = findCandidates(origin, access, toStop = true, hour = hour)
        val destinationCandidates = findCandidates(destination, access, toStop = false, hour = hour)
        if (originCandidates.isEmpty() || destinationCandidates.isEmpty()) return emptyList()
        return planWithCandidates(originCandidates, destinationCandidates, tripContext(hour, minute, rain, night))
    }

    /** Bagian sinkron dari [plan], setelah perkiraan akses tersedia. */
    fun planWithCandidates(
        originCandidates: List<Candidate>,
        destinationCandidates: List<Candidate>,
        trip: TripContext,
    ): List<Itinerary> {
        val requestGraph = buildRequestGraph(originCandidates, destinationCandidates, trip)
        val results = ArrayList<Itinerary>()
        for ((badge, makeStep) in categories()) {
            val found = Dijkstra.findPath(requestGraph, ORIGIN_ID, DESTINATION_ID, makeStep(trip)) ?: continue
            val itinerary = ItineraryBuilder.build(found.edges, ORIGIN_ID, trip)
            results.add(
                itinerary.copy(
                    badges = listOf(badge),
                    rerouteMessage = buildRerouteMessage(found.edges, originCandidates, destinationCandidates),
                ),
            )
        }
        return Dedupe.mergeDuplicates(results)
    }

    private fun buildRequestGraph(
        origins: List<Candidate>,
        destinations: List<Candidate>,
        trip: TripContext,
    ): RequestGraph {
        val extra = LinkedHashMap<String, MutableList<Edge>>()
        extra[ORIGIN_ID] = origins.mapTo(ArrayList()) { accessEdge(ORIGIN_ID, it.stop.id, it.access, AccessRole.START) }
        for (candidate in destinations) {
            extra.getOrPut(candidate.stop.id) { ArrayList() }
                .add(accessEdge(candidate.stop.id, DESTINATION_ID, candidate.access, AccessRole.END))
        }
        return RequestGraph(graph, extra, trip)
    }

    private fun accessEdge(fromId: String, toId: String, estimate: AccessEstimate, role: AccessRole) = Edge(
        fromStop = fromId,
        toStop = toId,
        mode = estimate.mode,
        routeId = null,
        distanceKm = estimate.distanceKm,
        travelMin = estimate.minutes,
        geometry = estimate.geometry,
        accessRole = role,
    )

    companion object {
        const val ORIGIN_ID = "__origin__"
        const val DESTINATION_ID = "__destination__"

        const val REROUTE_SEPARATOR = "; "
        const val REROUTE_MIN_SAVING_MIN = 3.0
        const val RAIL_CANDIDATE_COUNT = 2

        fun rerouteText(chosen: String, nearest: String) =
            "Dialihkan via $chosen untuk menghindari macet di sekitar $nearest"

        fun categories(): List<Pair<String, (TripContext) -> StepFunction>> = listOf(
            Dedupe.FASTEST to Weights::fastest,
            Dedupe.CHEAPEST to Weights::cheapest,
            Dedupe.FEWEST_TRANSFERS to Weights::fewestTransfers,
            Dedupe.LEAST_CROWDED to Weights::leastCrowded,
        )

        /**
         * Pesan pengalihan untuk satu sisi bila (a) akses ke halte terdekat macet parah,
         * (b) halte terpilih bukan yang terdekat, dan (c) halte terdekat > 3 menit lebih lama.
         */
        fun rerouteNote(candidates: List<Candidate>, chosenStopId: String): String? {
            val nearest = candidates.first()
            if (!nearest.access.severeJam || nearest.stop.id == chosenStopId) return null
            val chosen = candidates.first { it.stop.id == chosenStopId }
            val saving = nearest.access.minutes - chosen.access.minutes
            if (saving <= REROUTE_MIN_SAVING_MIN) return null
            return rerouteText(chosen.stop.name, nearest.stop.name)
        }

        fun buildRerouteMessage(edges: List<Edge>, origins: List<Candidate>, destinations: List<Candidate>): String? {
            val notes = listOfNotNull(
                rerouteNote(origins, edges.first().toStop),
                rerouteNote(destinations, edges.last().fromStop),
            )
            return if (notes.isEmpty()) null else notes.joinToString(REROUTE_SEPARATOR)
        }
    }
}
