package com.routein.app.ui.route

import com.routein.app.routing.Itinerary
import com.routein.app.routing.LonLat
import com.routein.app.routing.MultiModalDijkstraEngine
import com.routein.app.routing.PolylineSlicer
import com.routein.app.routing.TransitNetwork

/** Satu garis rute di peta: leg kendaraan (warna jalur) atau akses jalan kaki/berkendara (putih). */
data class RouteLine(val coords: List<LonLat>, val colorHex: String, val isAccess: Boolean)

enum class StopTag { START, TRANSIT, END }

/** Label halte penting (naik, transit, turun) di peta. */
data class StopLabel(val stopId: String, val position: LonLat, val name: String, val tag: StopTag, val colorHex: String)

/** Semua yang perlu digambar untuk satu itinerary. */
data class RouteDisplay(
    val lines: List<RouteLine>,
    val intermediateStops: List<Pair<String, LonLat>>,
    val labels: List<StopLabel>,
    val origin: LonLat,
    val destination: LonLat,
) {
    val allPoints: List<LonLat> get() = lines.flatMap { it.coords } + origin + destination

    companion object {
        const val ACCESS_COLOR = "#FFFFFF"
        const val FALLBACK_COLOR = "#38BDF8"

        /**
         * Ubah itinerary jadi garis & label. Leg kendaraan dipotong dari jalur lengkap
         * varian rutenya ([PolylineSlicer]); leg akses digambar lurus titik → halte.
         */
        fun build(itinerary: Itinerary, network: TransitNetwork, origin: LonLat, destination: LonLat): RouteDisplay {
            fun position(stopId: String): LonLat = when (stopId) {
                MultiModalDijkstraEngine.ORIGIN_ID -> origin
                MultiModalDijkstraEngine.DESTINATION_ID -> destination
                else -> network.stopRows.getValue(stopId).let { LonLat(it.lng, it.lat) }
            }

            val lines = ArrayList<RouteLine>()
            val intermediate = ArrayList<Pair<String, LonLat>>()
            val labels = LinkedHashMap<String, StopLabel>()
            val vehicleLegs = itinerary.legs.filter { it.routeId != null }

            for (leg in itinerary.legs) {
                val routeId = leg.routeId
                if (routeId == null) {
                    val from = position(leg.fromStop)
                    val to = position(leg.toStop)
                    if (PolylineSlicer.distanceKm(from, to) > 0.005) lines += RouteLine(listOf(from, to), ACCESS_COLOR, true)
                    continue
                }
                val route = network.routes[routeId]
                val color = route?.colorHex?.takeIf { it.isNotBlank() } ?: FALLBACK_COLOR
                val stopPoints = leg.stopIds.map(::position)
                val geometry = network.routeGeometries[routeId]
                val coords = if (geometry != null) PolylineSlicer.slice(geometry, stopPoints) else stopPoints
                lines += RouteLine(coords, color, false)
                leg.stopIds.drop(1).dropLast(1).forEach { intermediate += it to position(it) }

                val index = vehicleLegs.indexOf(leg)
                val boardTag = if (index == 0) StopTag.START else StopTag.TRANSIT
                labels.putIfAbsent(leg.fromStop, StopLabel(leg.fromStop, position(leg.fromStop), name(network, leg.fromStop), boardTag, color))
                val alightTag = if (index == vehicleLegs.lastIndex) StopTag.END else StopTag.TRANSIT
                labels[leg.toStop] = StopLabel(leg.toStop, position(leg.toStop), name(network, leg.toStop), alightTag, color)
            }
            return RouteDisplay(lines, intermediate, labels.values.toList(), origin, destination)
        }

        private fun name(network: TransitNetwork, stopId: String) = network.stopRows[stopId]?.name ?: stopId
    }
}
