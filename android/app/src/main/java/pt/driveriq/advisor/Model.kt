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
    /** Parish where the next trip ended, when known. */
    val freguesia: String? = null,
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
    /** Lisbon hour (0–23), weekday (0 = Sunday) and month (1–12) of the drop-off. */
    val hour: Int? = null,
    val weekday: Int? = null,
    val month: Int? = null,
    /** Point and parish of the drop-off (street level), when known. */
    val lat: Double? = null,
    val lng: Double? = null,
    val freguesia: String? = null,
    /** What really came in the hour after: earnings, loaded km and trips (null when the driver stopped). */
    val nextHourCents: Int? = null,
    val nextHourKm: Double? = null,
    val nextHourTrips: Int? = null,
    /** Empty km driven back after a long wait at a far place (see afterDropoffs in history.ts). */
    val returnKm: Double? = null,
)

data class Situation(
    val zone: String,
    val zoneLabel: String,
    val band: String,
    val day: String,
    val season: String,
    /** Lisbon clock (minutes after midnight), weekday (0 = Sunday) and month, when known. */
    val minuteOfDay: Int? = null,
    val weekday: Int? = null,
    val month: Int? = null,
    /** Street-level point and parish, when known (searched first). */
    val lat: Double? = null,
    val lng: Double? = null,
    val freguesia: String? = null,
    /** The destination is in one of these parishes (a street in several) and which one is not known; see simulate.ts. */
    val freguesias: List<String> = emptyList(),
)

data class Evidence(val level: String, val samples: Int, val far: Boolean = false)

data class NextShare(val zoneLabel: String, val share: Double)

data class Forecast(
    val runs: Int,
    val p25: Long,
    val p50: Long,
    val p75: Long,
    val km50: Double,
    val net50: Long,
    val pNextWithin10: Double,
    val pNextWithin20: Double,
    /** Probability of waiting more than 30 minutes there for the next trip. */
    val pWaitOver30: Double,
    val firstWait50: Double,
    /** Where the first next trip went, most frequent first (top 3). */
    val nextTop: List<NextShare>,
    /** Probability that the next trip ends where the driver is now (accept only). */
    val pReturn: Double?,
    val evidence: Evidence,
)

data class Offer(
    val earningsCents: Int,
    val pickupMin: Double,
    val tripMin: Double,
    val destination: Situation,
    val pickupKm: Double? = null,
    val tripKm: Double? = null,
    /** The toll the offer shows (Bolt): the toll of the empty way back in a round trip. */
    val returnTollCents: Int? = null,
)

data class Advice(
    val light: String,
    val accept: Forecast,
    val decline: Forecast,
    val stuckRisk: Boolean = false,
    val fewData: Boolean = false,
    val noZone: Boolean = false,
    val roundTrip: Boolean = false,
    /** In a round trip, the toll of the way back counted against the offer (cents), and whether it is an estimate. */
    val returnTollCents: Int = 0,
    val tollEstimated: Boolean = false,
    /** A far destination known from FEW_SAMPLES to THIN_SAMPLES drop-offs: green needs a bigger advantage. */
    val thinData: Boolean = false,
)

data class SimOptions(
    /** Minutes looked at; for an offer, after arriving at the destination. */
    val horizonMin: Double = 60.0,
    val runs: Int = 2000,
    val seed: Int = 1,
    val minSamples: Int = 5,
    val costPerKmCents: Double = 0.0,
    val emptyKmPerTrip: Double = 6.0,
    /** Locality whose "comes back here" probability is reported (pReturn). */
    val returnToLabel: String? = null,
    /** How today compares with the usual: waits are multiplied by this (above 1 on a slow day). */
    val waitFactor: Double = 1.0,
    /** Minutes already waited here for the next trip: the first wait can only be a longer one (see simulate.ts). */
    val waitedMin: Double = 0.0,
    /** The street-level search widens from the radius to 2x and 3x until it has enough drop-offs (see simulate.ts). */
    val widenRadius: Boolean = true,
    /** Radius of the street-level search around a point, in km. */
    val radiusKm: Double = 1.0,
    /** Radius for the destination of an offer only (as in simulate.ts). */
    val acceptRadiusKm: Double? = null,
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
    /** Postal codes seen in the trips, with centroid and parish (street-level places). */
    val places: PlaceIndex = PlaceIndex(emptyList()),
    /** Parish outlines for the plan map. */
    val outlines: List<Outline> = emptyList(),
    /** Parish names, as the street table numbers them. */
    val parishNames: List<String> = emptyList(),
    /** Street key (from [Streets.key]) → its compact entry, decoded when needed (see [StreetTable]). */
    val streetTable: Map<String, String> = emptyMap(),
    /** The driver's typical week (see [WeekPlan]); empty in an older model. */
    val week: List<WeekDay> = emptyList(),
) {
    private val parishLookup by lazy { ParishLookup(outlines) }

    /** Usual minutes per km of a trip, by time band of the day (from the trips after each drop-off); null when there are too few. */
    fun normalMinPerKm(band: String): Double? = minPerKm[band] ?: minPerKm[""]

    private val minPerKm: Map<String, Double> by lazy {
        val rows = after.mapNotNull { a -> a.next.distanceKm?.takeIf { it >= 1.5 }?.let { km -> a.band to a.next.durationMin / km } }
        fun med(xs: List<Double>) = xs.sorted()[xs.size / 2]
        rows.groupBy({ it.first }, { it.second }).filterValues { it.size >= 20 }.mapValues { med(it.value) } + (if (rows.size >= 20) mapOf("" to med(rows.map { it.second })) else emptyMap())
    }

    /** The parish a point is in, from the outlines (null outside all of them). */
    fun parishAt(lat: Double, lng: Double): String? = parishLookup.at(lat, lng)?.name

    companion object {
        fun parse(text: String): AdvisorModel {
            val o = JSONObject(text)
            val z = o.getJSONObject("zones")
            val ranges = z.getJSONArray("cp4Ranges").let { a ->
                (0 until a.length()).map { i -> a.getJSONArray(i).let { Triple(it.getInt(0), it.getInt(1), it.getString(2)) } }
            }
            val d = o.optJSONObject("defaults") ?: JSONObject()
            val dict = o.optJSONObject("dict")
            val parishNames = dict?.optJSONArray("parishes")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
            val concelhoNames = dict?.optJSONArray("concelhos")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
            val rows = o.getJSONArray("after")
            val after = (0 until rows.length()).map { i -> compactRow(rows.getJSONArray(i)) }
            return AdvisorModel(
                generatedAt = o.optString("generatedAt"),
                trips = o.optInt("trips"),
                after = after,
                zones = ZoneTables(ranges, stringMap(z.getJSONObject("overrides")), stringMap(z.getJSONObject("nameAliases"))),
                defaultCostPerKmCents = d.optDouble("costPerKmCents", 13.0),
                emptyKmPerTrip = d.optDouble("emptyKmPerTrip", 6.0),
                places = parsePlaces(o, parishNames, concelhoNames),
                outlines = o.optJSONArray("outlines")?.let { a ->
                    (0 until a.length()).map { i ->
                        val x = a.getJSONObject(i)
                        val rings = x.getJSONArray("rings")
                        Outline(x.optString("name"), x.optString("concelho"), (0 until rings.length()).map { k -> rings.getJSONArray(k).let { r -> DoubleArray(r.length()) { j -> r.getDouble(j) } } })
                    }
                } ?: emptyList(),
                parishNames = parishNames,
                week = o.optJSONArray("week")?.let { a ->
                    (0 until a.length()).map { i ->
                        a.getJSONArray(i).let { r ->
                            WeekDay(
                                r.getInt(0), r.getInt(1), r.getInt(2), r.getInt(3) / 10.0, r.getInt(4), r.getInt(5), r.getInt(6),
                                r.getJSONArray(7).let { h -> (0 until h.length()).map { k -> h.getJSONArray(k).let { x -> HourStat(x.getInt(0), x.getInt(1), x.getInt(2)) } } },
                            )
                        }
                    }
                } ?: emptyList(),
                streetTable = o.optJSONArray("streetsC")?.let { a ->
                    HashMap<String, String>(a.length() * 2).also { m ->
                        for (i in 0 until a.length()) {
                            val s = a.getString(i)
                            val t = s.indexOf('\t')
                            if (t > 0) m[s.substring(0, t)] = s.substring(t + 1)
                        }
                    }
                } ?: emptyMap(),
            )
        }

        /** Every postal code with its point and parish: the compact list ("1350-092|38.71523|-9.16512|12|0") or the old array form. */
        private fun parsePlaces(o: JSONObject, parishes: List<String>, concelhos: List<String>): PlaceIndex {
            o.optJSONArray("placesC")?.let { a ->
                return PlaceIndex(
                    (0 until a.length()).map { i ->
                        val f = a.getString(i).split('|')
                        PostalPlace(f[0], f[1].toDouble(), f[2].toDouble(), f.getOrNull(3)?.toIntOrNull()?.let { parishes.getOrNull(it) }, f.getOrNull(4)?.toIntOrNull()?.let { concelhos.getOrNull(it) })
                    },
                )
            }
            return PlaceIndex(
                o.optJSONArray("places")?.let { a ->
                    (0 until a.length()).map { i ->
                        a.getJSONArray(i).let { p ->
                            PostalPlace(p.getString(0), p.getDouble(1), p.getDouble(2), if (p.isNull(3)) null else p.getString(3), if (p.isNull(4)) null else p.getString(4))
                        }
                    }
                } ?: emptyList(),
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
                freguesia = if (r.length() > 17 && !r.isNull(17)) r.getString(17) else null,
            ),
            hour = if (r.length() > 11 && !r.isNull(11)) r.getInt(11) else null,
            weekday = if (r.length() > 12 && !r.isNull(12)) r.getInt(12) else null,
            month = if (r.length() > 13 && !r.isNull(13)) r.getInt(13) else null,
            lat = if (r.length() > 14 && !r.isNull(14)) r.getDouble(14) else null,
            lng = if (r.length() > 15 && !r.isNull(15)) r.getDouble(15) else null,
            freguesia = if (r.length() > 16 && !r.isNull(16)) r.getString(16) else null,
            nextHourCents = if (r.length() > 18 && !r.isNull(18)) r.getInt(18) else null,
            nextHourKm = if (r.length() > 19 && !r.isNull(19)) r.getDouble(19) else null,
            nextHourTrips = if (r.length() > 20 && !r.isNull(20)) r.getInt(20) else null,
            returnKm = if (r.length() > 21 && !r.isNull(21)) r.getDouble(21) else null,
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
                    freguesia = if (n.has("freguesia") && !n.isNull("freguesia")) n.getString("freguesia") else null,
                ),
                hour = if (a.has("hour")) a.getInt("hour") else null,
                weekday = if (a.has("weekday")) a.getInt("weekday") else null,
                month = if (a.has("month")) a.getInt("month") else null,
                lat = if (a.has("lat")) a.getDouble("lat") else null,
                lng = if (a.has("lng")) a.getDouble("lng") else null,
                freguesia = if (a.has("freguesia") && !a.isNull("freguesia")) a.getString("freguesia") else null,
                returnKm = if (a.has("returnKm") && !a.isNull("returnKm")) a.getDouble("returnKm") else null,
            )
        }
    }
}
