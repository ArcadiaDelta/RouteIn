package com.routein.app.routing

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * Mesin Kotlin dibandingkan dengan acuan Python: tests/routing/golden/golden_cases.json
 * (dibuat oleh tests/routing/golden/make_golden_cases.py).
 *
 * Akses ke halte kandidat memakai angka yang tercatat di file; kandidat stasiun
 * kereta tambahan yang tidak tercatat dihitung ulang dengan fallback haversine
 * (sama dengan `FakeTrafficAccess` tanpa macet di sisi Python).
 */
class GoldenCasesTest {
    private val golden: JSONObject by lazy { JSONObject(goldenFile().readText(Charsets.UTF_8)) }
    private val rules: JSONObject get() = golden.getJSONObject("rules")
    private val tolerance: Double get() = rules.getDouble("minutes_tolerance")

    private fun goldenFile(): File {
        val relative = "tests/routing/golden/golden_cases.json"
        return sequenceOf(File(relative), File("../$relative")).firstOrNull { it.exists() }
            ?: error("golden_cases.json tidak ditemukan dari ${File(".").absolutePath}")
    }

    private fun graph(): TransitGraph {
        val raw = golden.getJSONObject("graph")
        val stops = raw.getJSONArray("stops").objects().map {
            Stop(
                it.getString("id"), it.getString("name"), it.getDouble("lat"), it.getDouble("lon"),
                it.optJSONArray("modes")?.strings()?.toSet().orEmpty(),
                coveredHub = if (it.has("covered_hub") && !it.isNull("covered_hub")) it.getString("covered_hub") else null,
            )
        }
        val segments = raw.getJSONArray("route_segments").objects().map {
            Edge(
                fromStop = it.getString("from_stop"),
                toStop = it.getString("to_stop"),
                mode = it.getString("mode"),
                routeId = it.getString("route_id"),
                distanceKm = it.getDouble("distance_km"),
                travelMin = it.getDouble("travel_min"),
                headwayMin = it.getDouble("headway_min"),
                fareIdr = if (it.has("fare_idr") && !it.isNull("fare_idr")) it.getInt("fare_idr") else null,
                serviceWindow = ServiceWindow.parse(it.optString("operating_hours")),
            )
        }
        return TransitGraph.build(stops, segments)
    }

    @Test
    fun rulesMatchKotlinConstants() {
        val r = rules
        assertEquals(r.getDouble("candidate_radius_km"), Geo.CANDIDATE_RADIUS_KM, 0.0)
        assertEquals(r.getInt("candidate_count"), Geo.CANDIDATE_COUNT)
        assertEquals(r.getDouble("max_walk_transfer_km"), TransitGraph.MAX_WALK_TRANSFER_KM, 0.0)
        assertEquals(r.getDouble("walk_speed_kmh"), TransitGraph.WALK_SPEED_KMH, 0.0)
        assertEquals(r.getDouble("walk_access_max_km"), Access.WALK_ACCESS_MAX_KM, 0.0)
        assertEquals(r.getDouble("severe_jam_speed_kmh"), Access.SEVERE_JAM_SPEED_KMH, 0.0)
        assertEquals(r.getDouble("reroute_min_saving_min"), MultiModalDijkstraEngine.REROUTE_MIN_SAVING_MIN, 0.0)
        assertEquals(
            r.getString("reroute_template").replace("{chosen}", "A").replace("{nearest}", "B"),
            MultiModalDijkstraEngine.rerouteText("A", "B"),
        )
        assertEquals(r.getString("reroute_separator"), MultiModalDijkstraEngine.REROUTE_SEPARATOR)
        assertEquals(r.getJSONArray("segregated_modes").strings().toSet(), Weights.SEGREGATED_MODES)
        assertEquals(r.getJSONArray("bus_peak_hours").ints().toSet(), Weights.BUS_PEAK_HOURS)
        assertEquals(r.getDouble("bus_off_peak_multiplier"), Weights.BUS_OFF_PEAK_MULTIPLIER, 0.0)
        assertEquals(r.getDouble("bus_peak_multiplier"), Weights.BUS_PEAK_MULTIPLIER, 0.0)
        assertEquals(r.getDouble("cheapest_time_value_idr_per_min"), Weights.CHEAPEST_TIME_VALUE_IDR_PER_MIN, 0.0)
        assertEquals(r.getDouble("cheapest_boarding_penalty_idr"), Weights.CHEAPEST_BOARDING_PENALTY_IDR, 0.0)
        assertEquals(r.getDouble("transfer_penalty"), Weights.TRANSFER_PENALTY, 0.0)
        assertEquals(
            r.getDouble("least_crowded_transfer_penalty_min"), Weights.LEAST_CROWDED_TRANSFER_PENALTY_MIN, 0.0,
        )
        assertEquals(r.getJSONArray("tj_modes").strings().toSet(), Weights.TJ_MODES)
        assertEquals(r.getJSONArray("integrated_fare_modes").strings().toSet(), Fares.INTEGRATED_FARE_MODES)
        assertEquals(r.getJSONArray("badge_order").strings(), Dedupe.BADGE_ORDER)

        val f = r.getJSONObject("fare_config")
        val c = FareConfig()
        assertEquals(f.getInt("krl_base_idr"), c.krlBaseIdr)
        assertEquals(f.getDouble("krl_base_km"), c.krlBaseKm, 0.0)
        assertEquals(f.getInt("krl_step_idr"), c.krlStepIdr)
        assertEquals(f.getDouble("krl_step_km"), c.krlStepKm, 0.0)
        assertEquals(f.getInt("tj_flat_idr"), c.tjFlatIdr)
        assertEquals(f.getInt("tj_morning_idr"), c.tjMorningIdr)
        assertEquals(f.getInt("tj_morning_start_hour"), c.tjMorningStartHour)
        assertEquals(f.getInt("tj_morning_end_hour"), c.tjMorningEndHour)
        assertEquals(f.getBoolean("tj_free_transfer_same_stop"), c.tjFreeTransferSameStop)
        assertEquals(f.getInt("mikrotrans_idr"), c.mikrotransIdr)
        assertEquals(f.getInt("mrt_base_idr"), c.mrtBaseIdr)
        assertEquals(f.getInt("mrt_per_station_idr"), c.mrtPerStationIdr)
        assertEquals(f.getInt("mrt_max_idr"), c.mrtMaxIdr)
        assertEquals(f.getInt("lrt_first_km_idr"), c.lrtFirstKmIdr)
        assertEquals(f.getInt("lrt_per_km_idr"), c.lrtPerKmIdr)
        assertEquals(f.getInt("lrt_peak_max_idr"), c.lrtPeakMaxIdr)
        assertEquals(f.getInt("lrt_off_peak_max_idr"), c.lrtOffPeakMaxIdr)
        assertEquals(f.getJSONArray("lrt_peak_hours").ints().toSet(), c.lrtPeakHours)
        assertEquals(f.getInt("lrt_jakarta_idr"), c.lrtJakartaIdr)
        assertEquals(f.getInt("integrated_cap_idr"), c.integratedCapIdr)
        assertEquals(f.getDouble("integrated_window_min"), c.integratedWindowMin, 0.0)

        val peak = r.getJSONObject("peak_hour_estimate")
        assertEquals(
            peak.getJSONArray("windows_min").arrays().map { it.getInt(0) until it.getInt(1) },
            Access.PEAK_WINDOWS_MIN,
        )
        assertEquals(peak.getDouble("peak_speed_kmh"), Access.PEAK_ESTIMATED_SPEED_KMH, 0.0)
        assertEquals(peak.getDouble("off_peak_speed_kmh"), Access.OFF_PEAK_ESTIMATED_SPEED_KMH, 0.0)

        val rain = r.getJSONObject("rain")
        assertEquals(rain.getDouble("min_walk_km"), Weights.RAIN_MIN_WALK_KM, 0.0)
        assertEquals(rain.getDouble("walk_penalty_factor"), Weights.RAIN_WALK_PENALTY_FACTOR, 0.0)
        assertEquals(r.getJSONObject("night").getInt("full_day_window_min"), Weights.FULL_DAY_WINDOW_MIN)

        val crowd = r.getJSONObject("crowd")
        val cc = CrowdConfig()
        assertEquals(crowd.getJSONArray("peak_hours").ints().toSet(), cc.peakHours)
        assertEquals(crowd.getJSONObject("peak_by_mode").doubles(), cc.peakByMode)
        assertEquals(crowd.getJSONObject("off_peak_by_mode").doubles(), cc.offPeakByMode)
    }

    @Test
    fun walkTransfersMatch() {
        val expected = golden.getJSONObject("graph").getJSONArray("derived_walk_transfers").arrays().map {
            Triple(it.getString(0), it.getString(1), it.getDouble(2))
        }
        val g = graph()
        val actual = Geo.findClosePairs(g.stops.values.toList(), TransitGraph.MAX_WALK_TRANSFER_KM)
            .map { (a, b, d) -> Triple(a.id, b.id, d) }
            .sortedWith(compareBy({ it.first }, { it.second }))
        assertEquals(expected.map { it.first to it.second }, actual.map { it.first to it.second })
        expected.zip(actual).forEach { (e, a) -> assertEquals(e.third, a.third, 1e-4) }
    }

    @Test
    fun allCasesMatchPythonEngine() {
        val g = graph()
        val engine = MultiModalDijkstraEngine(g)
        val failures = ArrayList<String>()
        val cases = golden.getJSONArray("cases").objects()

        for (case in cases) {
            val id = case.getString("id")
            val origin = case.getJSONObject("origin").let { Point(it.getDouble("lat"), it.getDouble("lon")) }
            val destination = case.getJSONObject("destination").let { Point(it.getDouble("lat"), it.getDouble("lon")) }

            val hour = case.getInt("hour")
            val originCandidates = candidates(engine, origin, case.getJSONArray("origin_access"), hour, id, failures)
            val destinationCandidates =
                candidates(engine, destination, case.getJSONArray("destination_access"), hour, id, failures)

            val actual = engine.planWithCandidates(
                originCandidates,
                destinationCandidates,
                engine.tripContext(
                    hour,
                    minute = case.optInt("minute", 0),
                    rain = case.optBoolean("rain", false),
                    night = case.optBoolean("night", false),
                ),
            )
            compare(id, case.getJSONArray("expected_itineraries").objects(), actual, failures)
        }

        assertTrue(
            "${failures.size} selisih dari ${cases.size} kasus:\n" + failures.joinToString("\n"),
            failures.isEmpty(),
        )
        println("Golden cases: ${cases.size} kasus cocok dengan mesin Python.")
    }

    /**
     * Kandidat dari mesin Kotlin (3 halte terdekat + stasiun tambahan), urut jarak, harus sama
     * persis dengan daftar `*_access` di file. Akses dihitung ulang oleh Kotlin (haversine +
     * perkiraan jam sibuk) dan dibandingkan dengan angka Python; mesin lalu memakai angka file
     * apa adanya (untuk kasus macet, kecepatannya berasal dari data lalu lintas tiruan).
     */
    private fun candidates(
        engine: MultiModalDijkstraEngine,
        point: Point,
        recorded: JSONArray,
        hour: Int,
        caseId: String,
        failures: MutableList<String>,
    ): List<Candidate> {
        val records = recorded.objects()
        val stops = engine.candidateStops(point)

        val kotlinIds = stops.map { it.id }
        val recordedIds = records.map { it.getString("stop_id") }
        if (kotlinIds != recordedIds) failures += "$caseId: kandidat Kotlin $kotlinIds, acuan $recordedIds"

        val byStop = records.associateBy { it.getString("stop_id") }
        return stops.mapNotNull { stop ->
            val raw = byStop[stop.id] ?: return@mapNotNull null
            val own = Access.applyPeakHourEstimate(Access.haversineEstimate(point.lat, point.lon, stop), hour)
            if (own.mode != raw.getString("mode") || abs(own.distanceKm - raw.getDouble("distance_km")) > 1e-3) {
                failures += "$caseId: akses ${stop.id} Kotlin ${own.mode}/${own.distanceKm}, acuan $raw"
            }
            // Kecepatan dari data lalu lintas (kasus macet) tidak dihitung ulang di sini.
            if (!raw.getBoolean("severe_jam") && abs(own.minutes - raw.getDouble("minutes")) > tolerance) {
                failures += "$caseId: menit akses ${stop.id} Kotlin ${own.minutes}, acuan ${raw.getDouble("minutes")}"
            }
            Candidate(
                stop,
                AccessEstimate(
                    stopId = stop.id,
                    mode = raw.getString("mode"),
                    distanceKm = raw.getDouble("distance_km"),
                    minutes = raw.getDouble("minutes"),
                    severeJam = raw.getBoolean("severe_jam"),
                ),
            )
        }
    }

    private fun compare(id: String, expected: List<JSONObject>, actual: List<Itinerary>, failures: MutableList<String>) {
        if (expected.size != actual.size) {
            failures += "$id: ${actual.size} kartu, acuan ${expected.size} " +
                "(Kotlin ${actual.map { it.badges }}, acuan ${expected.map { it.getJSONArray("badges") }})"
            return
        }
        expected.zip(actual).forEachIndexed { index, (e, a) ->
            val where = "$id #$index ${a.badges}"
            val problems = ArrayList<String>()
            if (e.getJSONArray("badges").strings() != a.badges) problems += "badges ${e.getJSONArray("badges")}"
            if (abs(e.getDouble("total_min") - a.totalMin) > tolerance) {
                problems += "total_min ${a.totalMin} ≠ ${e.getDouble("total_min")}"
            }
            if (e.getInt("total_fare_idr") != a.totalFareIdr) {
                problems += "tarif ${a.totalFareIdr} ≠ ${e.getInt("total_fare_idr")}"
            }
            if (e.getInt("transfers") != a.transfers) problems += "transit ${a.transfers} ≠ ${e.getInt("transfers")}"
            val reroute = if (e.isNull("reroute_message")) null else e.getString("reroute_message")
            if (reroute != a.rerouteMessage) problems += "pengalihan '${a.rerouteMessage}' ≠ '$reroute'"

            val legs = e.getJSONArray("legs").objects()
            val expectedLegs = legs.map { listOf(it.getString("mode"), it.optString("route_id", "null"), it.getString("from"), it.getString("to")) }
            val actualLegs = a.legs.map { listOf(it.mode, it.routeId ?: "null", it.fromStop, it.toStop) }
            if (expectedLegs != actualLegs) {
                problems += "leg $actualLegs ≠ $expectedLegs"
            } else {
                legs.zip(a.legs).forEach { (el, al) ->
                    if (abs(el.getDouble("duration_min") - al.durationMin) > tolerance) {
                        problems += "durasi leg ${al.fromStop}→${al.toStop} ${al.durationMin} ≠ ${el.getDouble("duration_min")}"
                    }
                }
            }
            if (problems.isNotEmpty()) failures += "$where: " + problems.joinToString("; ")
        }
    }
}

internal fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
internal fun JSONArray.arrays(): List<JSONArray> = (0 until length()).map { getJSONArray(it) }
internal fun JSONArray.strings(): List<String> = (0 until length()).map { getString(it) }
internal fun JSONArray.ints(): List<Int> = (0 until length()).map { getInt(it) }
internal fun JSONObject.doubles(): Map<String, Double> = keys().asSequence().associateWith { getDouble(it) }
