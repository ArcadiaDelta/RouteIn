package com.routein.app.routing

import org.json.JSONArray
import org.json.JSONObject

/** Satu baris tabel `transit_routes` (hanya kolom yang dipakai mesin rute & tampilan). */
data class RouteInfo(
    val id: String,
    val shortCode: String,
    val name: String,
    val group: String, // TRAIN | BUS | VAN
    val subType: String,
    val colorHex: String,
    val startTerminus: String,
    val endTerminus: String,
    val baseFareIdr: Int,
    val headwayMinutes: Double,
    val mode: String,
    /** "HH:MM-HH:MM" dari `transit_routes.operatingHours`; kosong = tidak diketahui. */
    val operatingHours: String = "",
)

/** Satu baris tabel `stations_haltes`. */
data class StopRow(
    val id: String,
    val name: String,
    val type: String, // TRAIN_STATION | BUS_STOP
    val lat: Double,
    val lng: Double,
    val servingRouteIds: List<String>,
    /** Simpul beratap (lihat [TransitNetwork.coveredHubs]); null = tidak beratap. */
    val coveredHub: String? = null,
)

/** Satu baris `graph_edges` yang punya `routeId` (segmen kendaraan). */
data class EdgeRow(
    val fromStopId: String,
    val toStopId: String,
    val routeId: String,
    val durationMin: Double,
    val distanceMeters: Int,
)

/**
 * Data transit dari `assets/transit/` yang sudah jadi graf mesin rute.
 *
 * Pemetaan sama dengan `network.json` milik backend (scripts/transit/writers.py):
 * moda per rute dari `transit_routes.geojson`, headway & tarif dari `transit_routes`,
 * segmen dari `graph_edges` (urut `id`). Transfer jalan kaki dihitung ulang oleh
 * [TransitGraph.build] dengan aturan yang sama dengan backend (≤ 400 m).
 */
class TransitNetwork(
    val routes: Map<String, RouteInfo>,
    val stopRows: Map<String, StopRow>,
    val graph: TransitGraph,
    /** Jalur lengkap tiap varian rute (lon, lat) dari GeoJSON, untuk menggambar rute aktif. */
    val routeGeometries: Map<String, List<LonLat>> = emptyMap(),
) {
    companion object {
        /** Cadangan bila GeoJSON tidak memuat suatu rute: tebak moda dari subType/group. */
        fun modeFromSubType(subType: String, group: String): String = when (subType) {
            "KRL Commuter Line" -> Modes.KRL
            "MRT Jakarta" -> Modes.MRT
            "LRT Jabodebek" -> Modes.LRT
            "LRT Jakarta" -> Modes.LRT_JAKARTA
            "BRT" -> Modes.BRT
            "Mikrotrans" -> Modes.MIKROTRANS
            else -> if (group == "VAN") Modes.MIKROTRANS else Modes.METROTRANS
        }

        /** Satu fitur `transit_routes.geojson`: moda dan jalurnya. */
        data class RouteFeature(val mode: String, val coords: List<LonLat>)

        /** Peta `id varian → (mode, jalur)` dari isi `transit_routes.geojson`. */
        fun routeFeaturesFromGeoJson(text: String): Map<String, RouteFeature> {
            val features = JSONObject(text).getJSONArray("features")
            val result = HashMap<String, RouteFeature>(features.length() * 2)
            for (i in 0 until features.length()) {
                val feature = features.getJSONObject(i)
                val properties = feature.getJSONObject("properties")
                val coordinates = feature.getJSONObject("geometry").getJSONArray("coordinates")
                val coords = (0 until coordinates.length()).map {
                    val pair = coordinates.getJSONArray(it)
                    LonLat(pair.getDouble(0), pair.getDouble(1))
                }
                result[properties.getString("id")] = RouteFeature(properties.getString("mode"), coords)
            }
            return result
        }

        /** Peta `id varian → mode` dari isi `transit_routes.geojson`. */
        fun modesFromGeoJson(text: String): Map<String, String> =
            routeFeaturesFromGeoJson(text).mapValues { it.value.mode }

        /**
         * Simpul beratap per halte dari pasangan transfer jalan kaki beratap di
         * `graph_edges` (`routeId IS NULL AND isCovered = 1`). Pasangan beratap selalu
         * berada di simpul yang sama, jadi komponen terhubungnya = simpul. Nama simpul
         * = id halte terkecil di komponen (yang penting hanya sama/tidak).
         */
        fun coveredHubs(coveredPairs: List<Pair<String, String>>): Map<String, String> {
            val parent = HashMap<String, String>()
            fun find(id: String): String {
                var root = id
                while (parent.getOrPut(root) { root } != root) root = parent.getValue(root)
                return root
            }
            for ((a, b) in coveredPairs) {
                val ra = find(a)
                val rb = find(b)
                if (ra != rb) {
                    if (ra < rb) parent[rb] = ra else parent[ra] = rb
                }
            }
            return parent.keys.associateWith { find(it) }
        }

        fun parseIdList(json: String): List<String> {
            val array = JSONArray(json)
            return (0 until array.length()).map { array.getString(it) }
        }

        fun build(
            routes: List<RouteInfo>,
            stops: List<StopRow>,
            edges: List<EdgeRow>,
            routeGeometries: Map<String, List<LonLat>> = emptyMap(),
        ): TransitNetwork {
            val routesById = routes.associateBy { it.id }
            val engineStops = stops.map { row ->
                Stop(
                    id = row.id,
                    name = row.name,
                    lat = row.lat,
                    lon = row.lng,
                    modes = row.servingRouteIds.mapNotNullTo(LinkedHashSet()) { routesById[it]?.mode },
                    coveredHub = row.coveredHub,
                )
            }
            val segments = edges.map { row ->
                val route = routesById.getValue(row.routeId)
                Edge(
                    fromStop = row.fromStopId,
                    toStop = row.toStopId,
                    mode = route.mode,
                    routeId = row.routeId,
                    distanceKm = row.distanceMeters / 1000.0,
                    travelMin = row.durationMin,
                    headwayMin = route.headwayMinutes,
                    fareIdr = route.baseFareIdr,
                    serviceWindow = ServiceWindow.parse(route.operatingHours),
                )
            }
            return TransitNetwork(
                routes = routesById,
                stopRows = stops.associateBy { it.id },
                graph = TransitGraph.build(engineStops, segments),
                routeGeometries = routeGeometries,
            )
        }
    }
}
