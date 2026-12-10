package com.routein.app.routing

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.sql.DriverManager
import kotlin.math.abs

/**
 * Mesin Kotlin di atas data asli `app/src/main/assets/transit/` (dibaca lewat JDBC,
 * pemetaan sama dengan [com.routein.app.data.transit.TransitAssetRepository]).
 *
 * Bila env `ROUTEIN_PY_EXPECTED` menunjuk ke hasil mesin Python pada network.json
 * (format sama dengan golden_cases), hasilnya juga dibandingkan satu per satu.
 */
class RealNetworkTest {
    private val network: TransitNetwork by lazy { loadNetwork() }

    private fun asset(name: String): File {
        val relative = "src/main/assets/transit/$name"
        return sequenceOf(File(relative), File("app/$relative")).firstOrNull { it.exists() }
            ?: error("Aset $name tidak ditemukan")
    }

    private fun loadNetwork(): TransitNetwork {
        val modes = TransitNetwork.modesFromGeoJson(asset("transit_routes.geojson").readText(Charsets.UTF_8))
        DriverManager.getConnection("jdbc:sqlite:${asset("routein_transit.db").path}").use { conn ->
            val st = conn.createStatement()
            val routes = st.executeQuery(
                "SELECT id, shortCode, name, \"group\", subType, colorHex, startTerminus, endTerminus, " +
                    "baseFareIdr, headwayMinutes, operatingHours FROM transit_routes",
            ).use { rs ->
                buildList {
                    while (rs.next()) {
                        val id = rs.getString(1)
                        add(
                            RouteInfo(
                                id, rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                                rs.getString(6), rs.getString(7), rs.getString(8), rs.getInt(9), rs.getDouble(10),
                                modes[id] ?: TransitNetwork.modeFromSubType(rs.getString(5), rs.getString(4)),
                                rs.getString(11).orEmpty(),
                            ),
                        )
                    }
                }
            }
            val hubs = st.executeQuery(
                "SELECT fromStopId, toStopId FROM graph_edges WHERE routeId IS NULL AND isCovered = 1",
            ).use { rs ->
                val pairs = buildList { while (rs.next()) add(rs.getString(1) to rs.getString(2)) }
                TransitNetwork.coveredHubs(pairs)
            }
            val stops = st.executeQuery("SELECT id, name, type, lat, lng, servingRouteIdsJson FROM stations_haltes").use { rs ->
                buildList {
                    while (rs.next()) {
                        add(
                            StopRow(
                                rs.getString(1), rs.getString(2), rs.getString(3), rs.getDouble(4), rs.getDouble(5),
                                TransitNetwork.parseIdList(rs.getString(6)),
                                hubs[rs.getString(1)],
                            ),
                        )
                    }
                }
            }
            val edges = st.executeQuery(
                "SELECT fromStopId, toStopId, routeId, durationMin, distanceMeters FROM graph_edges " +
                    "WHERE routeId IS NOT NULL ORDER BY id",
            ).use { rs ->
                buildList {
                    while (rs.next()) {
                        add(EdgeRow(rs.getString(1), rs.getString(2), rs.getString(3), rs.getDouble(4), rs.getInt(5)))
                    }
                }
            }
            return TransitNetwork.build(routes, stops, edges)
        }
    }

    @Test
    fun everyRouteHasKnownMode() {
        val known = Modes.RAIL + setOf(Modes.BRT, Modes.METROTRANS, Modes.MIKROTRANS)
        network.routes.values.forEach { assertTrue("${it.id} → ${it.mode}", it.mode in known) }
        assertTrue(network.graph.railStations.isNotEmpty())
    }

    @Test
    fun realTripsAreValidAndFast() = runBlocking {
        val engine = MultiModalDijkstraEngine(network.graph)
        for ((name, origin, destination) in SAMPLE_TRIPS) {
            for (hour in listOf(6, 10, 17)) {
                val started = System.nanoTime()
                val itineraries = engine.plan(origin, destination, hour, HaversineAccessProvider())
                val seconds = (System.nanoTime() - started) / 1e9
                assertTrue("$name @$hour: tidak ada rute", itineraries.isNotEmpty())
                assertTrue("$name @$hour: ${"%.2f".format(seconds)} s", seconds < MAX_PLAN_SECONDS)
                assertEquals(
                    "$name @$hour", Dedupe.BADGE_ORDER.sorted(), itineraries.flatMap { it.badges }.sorted(),
                )
                for (it in itineraries) {
                    assertEquals(MultiModalDijkstraEngine.ORIGIN_ID, it.legs.first().fromStop)
                    assertEquals(MultiModalDijkstraEngine.DESTINATION_ID, it.legs.last().toStop)
                    it.legs.zipWithNext().forEach { (a, b) -> assertEquals(a.toStop, b.fromStop) }
                    assertEquals(it.legs.count { leg -> leg.routeId != null } - 1, it.transfers)
                }
            }
        }
    }

    @Test
    fun rainAndNightDataLoaded() {
        val covered = network.graph.stops.values.count { it.coveredHub != null }
        assertTrue("halte beratap: $covered", covered in 40..61)
        val windows = network.routes.values.count { ServiceWindow.parse(it.operatingHours) != null }
        assertTrue("rute dengan jam operasi: $windows", windows > network.routes.size / 2)
    }

    @Test
    fun nightModeUsesOnlyRunningRoutes() = runBlocking {
        val engine = MultiModalDijkstraEngine(network.graph)
        val (name, origin, destination) = SAMPLE_TRIPS[1] // Bekasi → Blok M
        val itineraries = engine.plan(origin, destination, 23, HaversineAccessProvider(), minute = 30, night = true)
        assertTrue("$name @23:30: tidak ada rute malam", itineraries.isNotEmpty())
        val minute = 23 * 60 + 30
        for (it in itineraries) {
            for (leg in it.legs) {
                val route = leg.routeId?.let { id -> network.routes.getValue(id) } ?: continue
                assertTrue(
                    "${route.id} (${route.operatingHours}) tutup pukul 23.30",
                    Weights.isInWindow(ServiceWindow.parse(route.operatingHours), minute),
                )
            }
        }
    }

    @Test
    fun matchesPythonEngineOnRealData() {
        val path = System.getenv("ROUTEIN_PY_EXPECTED") ?: return // opsional
        val engine = MultiModalDijkstraEngine(network.graph)
        val failures = ArrayList<String>()
        val cases = JSONObject(File(path).readText(Charsets.UTF_8)).getJSONArray("cases").objects()
        for (case in cases) {
            val o = case.getJSONArray("origin")
            val d = case.getJSONArray("destination")
            val actual = runBlocking {
                engine.plan(
                    Point(o.getDouble(0), o.getDouble(1)), Point(d.getDouble(0), d.getDouble(1)),
                    case.getInt("hour"), HaversineAccessProvider(),
                )
            }
            val expected = case.getJSONArray("expected_itineraries").objects()
            val id = case.getString("id")
            if (expected.size != actual.size) {
                failures += "$id: ${actual.size} kartu ≠ ${expected.size}"
                continue
            }
            expected.zip(actual).forEach { (e, a) ->
                val legsE = e.getJSONArray("legs").objects().map { listOf(it.getString("mode"), it.optString("route_id", "null"), it.getString("from"), it.getString("to")) }
                val legsA = a.legs.map { listOf(it.mode, it.routeId ?: "null", it.fromStop, it.toStop) }
                when {
                    e.getJSONArray("badges").strings() != a.badges -> failures += "$id: badge ${a.badges}"
                    legsE != legsA -> failures += "$id ${a.badges}: leg $legsA ≠ $legsE"
                    abs(e.getDouble("total_min") - a.totalMin) > 0.01 -> failures += "$id ${a.badges}: menit ${a.totalMin} ≠ ${e.getDouble("total_min")}"
                    e.getInt("total_fare_idr") != a.totalFareIdr -> failures += "$id ${a.badges}: tarif ${a.totalFareIdr} ≠ ${e.getInt("total_fare_idr")}"
                    e.getInt("transfers") != a.transfers -> failures += "$id ${a.badges}: transit"
                }
            }
        }
        assertTrue("${failures.size} selisih:\n" + failures.joinToString("\n"), failures.isEmpty())
        println("Data asli: ${cases.size} kasus cocok dengan mesin Python.")
    }

    companion object {
        const val MAX_PLAN_SECONDS = 2.0

        val SAMPLE_TRIPS = listOf(
            Triple("Bogor → Sudirman", Point(-6.5953, 106.7906), Point(-6.2027, 106.8230)),
            Triple("Bekasi → Blok M", Point(-6.2361, 106.9993), Point(-6.2443, 106.7983)),
            Triple("Lebak Bulus → Bundaran HI", Point(-6.2894, 106.7745), Point(-6.1935, 106.8230)),
            Triple("Pulogadung → Grogol", Point(-6.1831, 106.9095), Point(-6.1672, 106.7897)),
        )
    }
}
