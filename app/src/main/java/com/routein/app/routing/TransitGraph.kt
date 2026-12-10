package com.routein.app.routing

import java.util.PriorityQueue

/** Jarak terpendek antara dua stasiun dalam satu sistem rel. */
data class RailDistance(val km: Double, val stations: Int)

/** railBetween[sistem][tapIn][tapOut] = jarak terpendek (untuk tarif saat tap-out). */
typealias RailTables = Map<String, Map<String, Map<String, RailDistance>>>

/** Apa pun yang bisa ditelusuri Dijkstra. */
interface SearchGraph {
    fun hasStop(stopId: String): Boolean
    fun outgoing(stopId: String): List<Edge>
}

/**
 * Graf transit berarah (port dari backend/routing/graph.py).
 * Dibangun sekali lalu dipakai ulang untuk semua pencarian.
 */
class TransitGraph(
    val stops: Map<String, Stop>,
    private val edgesFrom: Map<String, List<Edge>>,
    val railBetween: RailTables,
) : SearchGraph {
    override fun hasStop(stopId: String): Boolean = stopId in stops
    override fun outgoing(stopId: String): List<Edge> = edgesFrom[stopId].orEmpty()

    /** Stasiun kereta (halte yang dilayani moda rel), untuk kandidat tambahan. */
    val railStations: List<Stop> by lazy {
        stops.values.filter { stop -> stop.modes.any { it in Modes.RAIL } }
    }

    companion object {
        const val MAX_WALK_TRANSFER_KM = 0.4
        const val WALK_SPEED_KMH = 4.5
        const val MINUTES_PER_HOUR = 60.0

        fun walkMinutes(distanceKm: Double, speedKmh: Double = WALK_SPEED_KMH): Double =
            distanceKm / speedKmh * MINUTES_PER_HOUR

        /**
         * Gabungkan halte, segmen kendaraan, dan transfer jalan kaki (dihitung sendiri,
         * ≤ 400 m) menjadi satu graf. Segmen dianggap satu arah.
         */
        fun build(
            stops: List<Stop>,
            segments: List<Edge>,
            maxWalkKm: Double = MAX_WALK_TRANSFER_KM,
        ): TransitGraph {
            val stopsById = LinkedHashMap<String, Stop>()
            for (stop in stops) stopsById[stop.id] = stop
            for (segment in segments) {
                for (stopId in listOf(segment.fromStop, segment.toStop)) {
                    require(stopId in stopsById) {
                        "Segmen ${segment.routeId} memakai halte '$stopId' yang tidak ada"
                    }
                }
            }

            val edgesFrom = HashMap<String, MutableList<Edge>>()
            for (edge in segments + buildWalkEdges(stops, maxWalkKm)) {
                edgesFrom.getOrPut(edge.fromStop) { ArrayList() }.add(edge)
            }
            return TransitGraph(stopsById, edgesFrom, buildRailTables(segments))
        }

        /** Jalan kaki beratap bila kedua halte di simpul beratap yang sama. */
        fun isCoveredWalk(a: Stop, b: Stop): Boolean = a.coveredHub != null && a.coveredHub == b.coveredHub

        /** Edge jalan kaki dua arah untuk setiap pasangan halte berjarak <= `maxKm`. */
        fun buildWalkEdges(stops: List<Stop>, maxKm: Double): List<Edge> {
            val edges = ArrayList<Edge>()
            for ((a, b, distance) in Geo.findClosePairs(stops, maxKm)) {
                val minutes = walkMinutes(distance)
                val covered = isCoveredWalk(a, b)
                edges.add(Edge(a.id, b.id, Modes.WALK, null, distance, minutes, covered = covered))
                edges.add(Edge(b.id, a.id, Modes.WALK, null, distance, minutes, covered = covered))
            }
            return edges
        }

        /** Tabel jarak terpendek per sistem rel, dari setiap stasiun tempat orang naik. */
        fun buildRailTables(segments: List<Edge>): RailTables {
            val adjacency = LinkedHashMap<String, LinkedHashMap<String, MutableList<Pair<String, Double>>>>()
            for (segment in segments) {
                if (segment.mode !in Modes.RAIL) continue
                adjacency.getOrPut(segment.mode) { LinkedHashMap() }
                    .getOrPut(segment.fromStop) { ArrayList() }
                    .add(segment.toStop to segment.distanceKm)
            }
            return adjacency.mapValues { (_, links) ->
                links.keys.associateWith { source -> railDistancesFrom(source, links) }
            }
        }

        /**
         * Dijkstra sederhana: state = stasiun, bobot = km. Seri diputus dengan id stasiun,
         * sama seperti tuple (jarak, id) di heapq Python.
         */
        private fun railDistancesFrom(
            source: String,
            adjacency: Map<String, List<Pair<String, Double>>>,
        ): Map<String, RailDistance> {
            val best = HashMap<String, RailDistance>()
            best[source] = RailDistance(0.0, 0)
            val queue = PriorityQueue<Pair<Double, String>>(
                compareBy<Pair<Double, String>> { it.first }.thenBy { it.second },
            )
            queue.add(0.0 to source)
            while (queue.isNotEmpty()) {
                val (distance, stopId) = queue.poll()!!
                val current = best.getValue(stopId)
                if (distance > current.km) continue
                for ((nextStop, km) in adjacency[stopId].orEmpty()) {
                    val newDistance = distance + km
                    val known = best[nextStop]
                    if (known == null || newDistance < known.km) {
                        best[nextStop] = RailDistance(newDistance, current.stations + 1)
                        queue.add(newDistance to nextStop)
                    }
                }
            }
            return best
        }
    }
}
