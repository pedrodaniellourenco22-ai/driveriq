package pt.driveriq.advisor

import org.json.JSONArray
import org.json.JSONObject

// Data of the advisor, mirroring app/domain/advisor/{history,simulate}.ts.

data class Next(
    val earningsCents: Int,
    val durationMin: Int,
    val distanceKm: Double?,
    val zone: String?,
    val zoneLabel: String?,
)

/** What happened after one past drop-off: how long until the next trip and what that trip was. */
data class AfterDropoff(
    val zone: String,
    val zoneLabel: String,
    val band: String,
    val day: String,
    val season: String,
    val waitMin: Double,
    val next: Next,
)

data class Situation(val zone: String, val zoneLabel: String, val band: String, val day: String, val season: String)

data class Evidence(val level: String, val samples: Int)

data class Forecast(
    val runs: Int,
    val p25: Long,
    val p50: Long,
    val p75: Long,
    val km50: Double,
    val net50: Long,
    val pNextWithin10: Double,
    val evidence: Evidence,
)

data class Offer(
    val earningsCents: Int,
    val pickupMin: Double,
    val tripMin: Double,
    val destination: Situation,
    val pickupKm: Double? = null,
    val tripKm: Double? = null,
)

data class Advice(val light: String, val accept: Forecast, val decline: Forecast)

data class SimOptions(
    val horizonMin: Double = 120.0,
    val runs: Int = 2000,
    val seed: Int = 1,
    val minSamples: Int = 5,
    val costPerKmCents: Double = 0.0,
    val emptyKmPerTrip: Double = 1.9,
)

/** Zone tables exported from app/domain/advisor/concelhos.ts. */
data class ZoneTables(
    val cp4Ranges: List<Triple<Int, Int, String>>,
    val overrides: Map<String, String>,
    val nameAliases: Map<String, String>,
)

/** The model file written by app/scripts/export-advisor-model.ts. */
class AdvisorModel(
    val generatedAt: String,
    val trips: Int,
    val after: List<AfterDropoff>,
    val zones: ZoneTables,
    val defaultCostPerKmCents: Double,
    val emptyKmPerTrip: Double,
) {
    companion object {
        fun parse(text: String): AdvisorModel {
            val o = JSONObject(text)
            val z = o.getJSONObject("zones")
            val ranges = z.getJSONArray("cp4Ranges").let { a ->
                (0 until a.length()).map { i -> a.getJSONArray(i).let { Triple(it.getInt(0), it.getInt(1), it.getString(2)) } }
            }
            val d = o.optJSONObject("defaults") ?: JSONObject()
            val rows = o.getJSONArray("after")
            val after = (0 until rows.length()).map { i -> compactRow(rows.getJSONArray(i)) }
            return AdvisorModel(
                generatedAt = o.optString("generatedAt"),
                trips = o.optInt("trips"),
                after = after,
                zones = ZoneTables(ranges, stringMap(z.getJSONObject("overrides")), stringMap(z.getJSONObject("nameAliases"))),
                defaultCostPerKmCents = d.optDouble("costPerKmCents", 10.0),
                emptyKmPerTrip = d.optDouble("emptyKmPerTrip", 1.9),
            )
        }

        private fun compactRow(r: JSONArray) = AfterDropoff(
            zone = r.getString(0),
            zoneLabel = r.getString(1),
            band = r.getString(2),
            day = r.getString(3),
            season = r.getString(4),
            waitMin = r.getDouble(5),
            next = Next(
                earningsCents = r.getInt(6),
                durationMin = r.getInt(7),
                distanceKm = if (r.isNull(8)) null else r.getDouble(8),
                zone = if (r.isNull(9)) null else r.getString(9),
                zoneLabel = if (r.isNull(10)) null else r.getString(10),
            ),
        )

        private fun stringMap(o: JSONObject): Map<String, String> = o.keys().asSequence().associateWith { o.getString(it) }

        /** Reads an AfterDropoff written as a plain object (golden test files). */
        fun afterFromObject(a: JSONObject): AfterDropoff {
            val n = a.getJSONObject("next")
            return AfterDropoff(
                zone = a.getString("zone"),
                zoneLabel = a.getString("zoneLabel"),
                band = a.getString("band"),
                day = a.getString("day"),
                season = a.getString("season"),
                waitMin = a.getDouble("waitMin"),
                next = Next(
                    earningsCents = n.getInt("earningsCents"),
                    durationMin = n.getInt("durationMin"),
                    distanceKm = if (n.isNull("distanceKm")) null else n.getDouble("distanceKm"),
                    zone = if (n.isNull("zone")) null else n.getString("zone"),
                    zoneLabel = if (n.isNull("zoneLabel")) null else n.getString("zoneLabel"),
                ),
            )
        }
    }
}
