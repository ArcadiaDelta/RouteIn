package com.routein.app.data.transit

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.routein.app.routing.EdgeRow
import com.routein.app.routing.RouteInfo
import com.routein.app.routing.StopRow
import com.routein.app.routing.TransitNetwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Memuat `assets/transit/routein_transit.db` + `transit_routes.geojson` menjadi
 * [TransitNetwork] (graf mesin rute). Dimuat sekali, lalu disimpan di memori.
 *
 * SQLite tidak bisa membuka file langsung dari assets, jadi database disalin dulu
 * ke `noBackupFilesDir` (disalin ulang setiap kali aplikasi dipasang/diperbarui).
 */
class TransitAssetRepository(context: Context) {
    private val context: Context = context.applicationContext

    suspend fun network(): TransitNetwork {
        cached?.let { return it }
        return mutex.withLock {
            cached ?: withContext(Dispatchers.IO) { load() }.also { cached = it }
        }
    }

    private fun load(): TransitNetwork {
        val features = context.assets.open(ROUTES_GEOJSON).bufferedReader().use {
            TransitNetwork.routeFeaturesFromGeoJson(it.readText())
        }
        val modes = features.mapValues { it.value.mode }
        val db = SQLiteDatabase.openDatabase(databaseFile().path, null, SQLiteDatabase.OPEN_READONLY)
        try {
            val routes = db.rawQuery(
                "SELECT id, shortCode, name, \"group\", subType, colorHex, startTerminus, endTerminus, " +
                    "baseFareIdr, headwayMinutes, operatingHours FROM transit_routes",
                null,
            ).use { c ->
                buildList {
                    while (c.moveToNext()) {
                        val id = c.getString(0)
                        val group = c.getString(3)
                        val subType = c.getString(4)
                        add(
                            RouteInfo(
                                id = id,
                                shortCode = c.getString(1),
                                name = c.getString(2),
                                group = group,
                                subType = subType,
                                colorHex = c.getString(5),
                                startTerminus = c.getString(6),
                                endTerminus = c.getString(7),
                                baseFareIdr = c.getInt(8),
                                headwayMinutes = c.getDouble(9),
                                mode = modes[id] ?: TransitNetwork.modeFromSubType(subType, group),
                                operatingHours = c.getString(10).orEmpty(),
                            ),
                        )
                    }
                }
            }
            // Mode hujan: simpul beratap dari pasangan transfer jalan kaki beratap.
            val hubs = db.rawQuery(
                "SELECT fromStopId, toStopId FROM graph_edges WHERE routeId IS NULL AND isCovered = 1",
                null,
            ).use { c ->
                val pairs = buildList { while (c.moveToNext()) add(c.getString(0) to c.getString(1)) }
                TransitNetwork.coveredHubs(pairs)
            }
            val stops = db.rawQuery(
                "SELECT id, name, type, lat, lng, servingRouteIdsJson FROM stations_haltes",
                null,
            ).use { c ->
                buildList {
                    while (c.moveToNext()) {
                        add(
                            StopRow(
                                id = c.getString(0),
                                name = c.getString(1),
                                type = c.getString(2),
                                lat = c.getDouble(3),
                                lng = c.getDouble(4),
                                servingRouteIds = TransitNetwork.parseIdList(c.getString(5)),
                                coveredHub = hubs[c.getString(0)],
                            ),
                        )
                    }
                }
            }
            val edges = db.rawQuery(
                "SELECT fromStopId, toStopId, routeId, durationMin, distanceMeters FROM graph_edges " +
                    "WHERE routeId IS NOT NULL ORDER BY id",
                null,
            ).use { c ->
                buildList {
                    while (c.moveToNext()) {
                        add(EdgeRow(c.getString(0), c.getString(1), c.getString(2), c.getDouble(3), c.getInt(4)))
                    }
                }
            }
            return TransitNetwork.build(routes, stops, edges, features.mapValues { it.value.coords })
        } finally {
            db.close()
        }
    }

    private fun databaseFile(): File {
        // lastUpdateTime berubah setiap kali APK dipasang ulang, jadi aset baru selalu terpakai.
        val installedAt = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val dir = File(context.noBackupFilesDir, "transit").apply { mkdirs() }
        val target = File(dir, "routein_transit_$installedAt.db")
        if (!target.exists() || target.length() == 0L) {
            dir.listFiles()?.forEach { it.delete() } // versi lama
            val temp = File(dir, "${target.name}.tmp")
            context.assets.open(TRANSIT_DB).use { input -> temp.outputStream().use { input.copyTo(it) } }
            check(temp.renameTo(target)) { "Gagal menyalin database transit" }
        }
        return target
    }

    companion object {
        // Satu salinan untuk seluruh aplikasi (Pathfinder, Sleep Alarm): graf dibangun sekali.
        private val mutex = Mutex()
        @Volatile private var cached: TransitNetwork? = null

        const val TRANSIT_DB = "transit/routein_transit.db"
        const val ROUTES_GEOJSON = "transit/transit_routes.geojson"
    }
}
