package pt.driveriq.advisor

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.temporal.IsoFields
import kotlin.math.roundToInt

/** Running costs of the car (settings), used to turn the day's km into money. */
data class CarCosts(
    /** Consumption in kWh per 100 km (Tesla Model 3: ~14) and charging losses (~10%). */
    val kwhPer100: Double = 14.0,
    val chargeLoss: Double = 0.10,
    /** Price of a kWh in cents (PowerDot via Uber: 41). */
    val centsPerKwh: Double = 44.0,
    /** Everything else per km in cents: tyres 1.0, cleaning and small repairs 0.4, depreciation ~5. */
    val otherCentsPerKm: Double = 6.4,
)

/** One working day: km by GPS, gross earnings from the apps, and what is left after costs. Cents. */
data class DaySummary(
    val date: LocalDate,
    val startedAt: Long,
    val endedAt: Long?,
    val km: Double,
    val grossCents: Int,
    val chargingCents: Int,
    /** Gross minus charging and tolls. */
    val netCents: Int,
    /** Gross minus charging, tolls and every expense of the day ([costs]): the real net. */
    val realNetCents: Int,
    /** Tolls paid by the driver (the daily commute plus extra ones; trip tolls are reimbursed). */
    val tollsCents: Int = 0,
    /** Time on pause (lunch, rest), left out of the hours worked. */
    val pausedMs: Long = 0,
    /** What the day cost besides the energy and the tolls: wear, insurance, other expenses, social security and IRS. */
    val costs: DayCosts = DayCosts(),
) {
    val hours: Double get() = ((endedAt ?: System.currentTimeMillis()) - startedAt - pausedMs) / 3_600_000.0

    companion object {
        /** With [plan] the day carries all its expenses; without it, only the km costs of [CarCosts.otherCentsPerKm]. */
        fun of(date: LocalDate, startedAt: Long, endedAt: Long?, km: Double, grossCents: Int, car: CarCosts, tollsCents: Int = 0, plan: ExpensePlan? = null): DaySummary {
            val charging = (km * car.kwhPer100 / 100 * (1 + car.chargeLoss) * car.centsPerKwh).roundToInt()
            val net = grossCents - charging - tollsCents
            val costs = plan?.dayCosts(km, grossCents) ?: DayCosts(wearCents = (km * car.otherCentsPerKm).roundToInt())
            return DaySummary(date, startedAt, endedAt, km, grossCents, charging, net, net - costs.totalCents, tollsCents, costs = costs)
        }
    }

    /** The day with what was really paid for charging in place of the estimate: the net follows. */
    fun withCharging(cents: Int): DaySummary {
        val delta = chargingCents - cents
        return copy(chargingCents = cents, netCents = netCents + delta, realNetCents = realNetCents + delta)
    }

    /** The day with another invoiced amount: the taxes set aside and the net follow it. */
    fun withGross(gross: Int, plan: ExpensePlan): DaySummary {
        val newCosts = costs.copy(socialCents = Math.round(gross * plan.socialShare).toInt(), irsCents = Math.round(gross * plan.irsPct / 100).toInt())
        val net = gross - chargingCents - tollsCents
        return copy(grossCents = gross, netCents = net, realNetCents = net - newCosts.totalCents, costs = newCosts)
    }

    fun toJson(): JSONObject = JSONObject()
        .put("date", date.toString()).put("start", startedAt).put("end", endedAt).put("km", km)
        .put("gross", grossCents).put("charging", chargingCents).put("net", netCents).put("realNet", realNetCents).put("tolls", tollsCents).put("paused", pausedMs)
        .put("wear", costs.wearCents).put("insurance", costs.insuranceCents).put("other", costs.otherCents).put("social", costs.socialCents).put("irs", costs.irsCents)
}

/** Totals over several days (a week, a month). */
data class Totals(
    val days: Int, val km: Double, val grossCents: Int, val chargingCents: Int, val netCents: Int, val realNetCents: Int, val hours: Double, val tollsCents: Int = 0,
    val costs: DayCosts = DayCosts(),
    /** The charging is what the driver paid in the month (from the charging reports), not the estimate from the km. */
    val chargingReal: Boolean = false,
    /** Tolls the driver put in for the month (from the Via Verde statement): taken off the net on top of the bridges counted by the GPS. */
    val viaVerdeCents: Int = 0,
    /** The km are what the driver put in (from the odometer), not what the GPS counted. */
    val kmReal: Boolean = false,
    /** What the GPS counted, when the km were replaced by the driver's ([kmReal]). */
    val gpsKm: Double = 0.0,
)

/**
 * The working day: started and ended in the app; while it runs, WorkdayService adds the km from GPS.
 * Finished days are kept on the phone (files/days.jsonl) for the earnings history.
 */
object Workday {
    private const val PREFS = "driveriq-day"
    private const val HISTORY = "days.jsonl"

    private fun p(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isRunning(context: Context) = p(context).getLong("start", 0L) > 0

    fun start(context: Context, now: Long = System.currentTimeMillis()) {
        p(context).edit().putLong("start", now).putFloat("km", 0f).putInt("extraTolls", 0).putLong("paused", 0L).putLong("pauseStart", 0L).putString("date", LocalDate.now(Zones.LISBON).toString()).apply()
    }

    fun addKm(context: Context, km: Double) {
        val pr = p(context)
        pr.edit().putFloat("km", (pr.getFloat("km", 0f) + km).toFloat()).apply()
    }

    fun car(context: Context): CarCosts {
        val pr = context.getSharedPreferences("driveriq", Context.MODE_PRIVATE)
        return CarCosts(
            kwhPer100 = pr.getFloat("kwhPer100", 14f).toDouble(),
            centsPerKwh = pr.getFloat("centsPerKwh", 44f).toDouble(),
        )
    }

    /** The day so far (or null when no day is running). Gross comes from the apps' home screens. */
    fun current(context: Context): DaySummary? {
        val pr = p(context)
        val start = pr.getLong("start", 0L)
        if (start == 0L) return null
        val date = LocalDate.parse(pr.getString("date", LocalDate.now(Zones.LISBON).toString()))
        val daily = context.getSharedPreferences("driveriq", Context.MODE_PRIVATE).getInt("dailyToll", 0)
        val tolls = daily + pr.getInt("extraTolls", 0)
        val paused = pr.getLong("paused", 0L) + pr.getLong("pauseStart", 0L).let { if (it > 0) System.currentTimeMillis() - it else 0L }
        return DaySummary.of(date, start, null, pr.getFloat("km", 0f).toDouble(), TodayEarnings.today(context, date) ?: 0, car(context), tolls, ExpensePlan.load(context)).copy(pausedMs = paused)
            .let { d -> ChargingDay.get(context, date)?.let { d.withCharging(it) } ?: d }
    }

    fun isPaused(context: Context) = p(context).getLong("pauseStart", 0L) > 0

    /** Stops the clock (lunch, rest); km keep counting while driving. */
    fun pause(context: Context, now: Long = System.currentTimeMillis()) {
        if (isRunning(context) && !isPaused(context)) p(context).edit().putLong("pauseStart", now).apply()
    }

    fun resume(context: Context, now: Long = System.currentTimeMillis()) {
        val pr = p(context)
        val since = pr.getLong("pauseStart", 0L)
        if (since > 0) pr.edit().putLong("paused", pr.getLong("paused", 0L) + (now - since)).putLong("pauseStart", 0L).apply()
    }

    /** Adds a toll paid today besides the daily commute one. */
    fun addToll(context: Context, cents: Int) {
        val pr = p(context)
        pr.edit().putInt("extraTolls", pr.getInt("extraTolls", 0) + cents).apply()
    }

    /** Ends the day and keeps its summary; [kmByHand] (from the odometer) replaces the GPS km when given. */
    fun end(context: Context, now: Long = System.currentTimeMillis(), kmByHand: Double? = null): DaySummary? {
        val running = current(context) ?: return null
        val day = (if (kmByHand != null && kmByHand > 0) DaySummary.of(running.date, running.startedAt, now, kmByHand, running.grossCents, car(context), running.tollsCents, ExpensePlan.load(context)).copy(pausedMs = running.pausedMs) else running.copy(endedAt = now)).let { d -> ChargingDay.get(context, d.date)?.let { d.withCharging(it) } ?: d }
        runCatching { File(context.filesDir, HISTORY).appendText(day.toJson().toString() + "\n") }
        CarStore.addKm(context, day.km)
        p(context).edit().remove("start").remove("km").remove("date").remove("extraTolls").remove("paused").remove("pauseStart").apply()
        return day
    }

    fun history(context: Context): List<DaySummary> {
        val f = File(context.filesDir, HISTORY)
        if (!f.exists()) return emptyList()
        return f.readLines().mapNotNull { l ->
            runCatching {
                val o = JSONObject(l)
                DaySummary(
                    LocalDate.parse(o.getString("date")), o.getLong("start"), if (o.isNull("end")) null else o.getLong("end"),
                    o.getDouble("km"), o.getInt("gross"), o.getInt("charging"), o.getInt("net"), o.getInt("realNet"), o.optInt("tolls", 0), o.optLong("paused", 0L),
                    DayCosts(o.optInt("wear", 0), o.optInt("insurance", 0), o.optInt("other", 0), o.optInt("social", 0), o.optInt("irs", 0)),
                )
            }.getOrNull()
        }
    }

    fun totals(days: List<DaySummary>) = Totals(
        days.size, days.sumOf { it.km }, days.sumOf { it.grossCents }, days.sumOf { it.chargingCents },
        days.sumOf { it.netCents }, days.sumOf { it.realNetCents }, days.sumOf { it.hours }, days.sumOf { it.tollsCents },
        DayCosts(days.sumOf { it.costs.wearCents }, days.sumOf { it.costs.insuranceCents }, days.sumOf { it.costs.otherCents }, days.sumOf { it.costs.socialCents }, days.sumOf { it.costs.irsCents }),
    )

    /** The ISO week of a day, "2026-S43". */
    fun weekKey(date: LocalDate) = "${date.get(IsoFields.WEEK_BASED_YEAR)}-S${String.format("%02d", date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))}"

    /**
     * The days with the weekly totals the driver put in ([entries], by week): each week's invoiced amount is the total he gave (Uber plus
     * Bolt), shared over the week's days in proportion to what they had (equally if they had none). The taxes and the net follow. Weeks
     * without an entry, and entries for weeks with no day, are left as they are.
     */
    fun applyWeekly(days: List<DaySummary>, entries: Map<String, WeekEntry>, plan: ExpensePlan): List<DaySummary> {
        if (entries.isEmpty()) return days
        val adjusted = HashMap<LocalDate, DaySummary>()
        for ((key, list) in days.groupBy { weekKey(it.date) }) {
            val target = entries[key]?.takeIf { it.any }?.total ?: continue
            val current = list.sumOf { it.grossCents }
            var given = 0
            list.sortedBy { it.date }.forEachIndexed { i, d ->
                val share = if (current > 0) d.grossCents.toDouble() / current else 1.0 / list.size
                val gross = if (i == list.lastIndex) target - given else Math.round(target * share).toInt()
                given += gross
                adjusted[d.date] = d.withGross(gross, plan)
            }
        }
        return days.map { adjusted[it.date] ?: it }
    }

    /** Totals per ISO week ("2026-W43") and per month ("2026-10"), most recent first. */
    fun byWeek(days: List<DaySummary>): List<Pair<String, Totals>> =
        days.groupBy { weekKey(it.date) }
            .map { (k, v) -> k to totals(v) }.sortedByDescending { it.first }

    /** A month's totals with the charging the driver really paid ([cents]) in place of the estimate from the km; the net follows. */
    fun withActualCharging(t: Totals, cents: Int?): Totals =
        if (cents == null) t else t.copy(chargingCents = cents, netCents = t.netCents + t.chargingCents - cents, realNetCents = t.realNetCents + t.chargingCents - cents, chargingReal = true)

    /**
     * A month's totals with the km the driver put in ([km], from the odometer) in place of the GPS ones: what depends on the km (the
     * estimated charging and the wear of tyres, depreciation and cleaning) follows them, and so does the net.
     */
    fun withActualKm(t: Totals, km: Double?): Totals {
        if (km == null || km <= 0 || t.km <= 0) return t
        val k = km / t.km
        val charging = Math.round(t.chargingCents * k).toInt()
        val wear = Math.round(t.costs.wearCents * k).toInt()
        val extra = (charging - t.chargingCents) + (wear - t.costs.wearCents)
        return t.copy(km = km, chargingCents = charging, netCents = t.netCents - (charging - t.chargingCents), realNetCents = t.realNetCents - extra, costs = t.costs.copy(wearCents = wear), kmReal = true, gpsKm = t.km)
    }

    /** A month's totals with the tolls the driver paid on top of the bridges ([cents], from the Via Verde statement) taken off the net. */
    fun withExtraTolls(t: Totals, cents: Int?): Totals =
        if (cents == null || cents <= 0) t else t.copy(netCents = t.netCents - cents, realNetCents = t.realNetCents - cents, viaVerdeCents = cents)

    /**
     * The months, newest first; [actualCharging] (month "2026-10" → cents paid) replaces the estimated charging of those months, and
     * [extraTolls] (month → cents) is what was paid in tolls besides the bridges.
     */
    fun byMonth(days: List<DaySummary>, actualCharging: Map<String, Int> = emptyMap(), extraTolls: Map<String, Int> = emptyMap(), actualKm: Map<String, Double> = emptyMap()): List<Pair<String, Totals>> =
        days.groupBy { it.date.toString().take(7) }.map { (k, v) -> k to withExtraTolls(withActualCharging(withActualKm(totals(v), actualKm[k]), actualCharging[k]), extraTolls[k]) }.sortedByDescending { it.first }
}

/**
 * Tolls the driver pays on the way (trip tolls are reimbursed by the platforms): crossing the Tagus
 * into Lisbon on the 25 de Abril or the Vasco da Gama bridge, detected from two consecutive GPS
 * fixes. Prices are class 1 and editable in the app.
 */
object Tolls {
    data class Bridge(val id: String, val name: String, val defaultCents: Int)

    val PONTE_25_ABRIL = Bridge("p25", "Ponte 25 de Abril", 205)
    val VASCO_DA_GAMA = Bridge("pvg", "Ponte Vasco da Gama", 325)

    /** Minimum time between two charges on the same bridge (GPS jitter on the line). */
    const val COOLDOWN_MS = 30 * 60_000L

    /**
     * The bridge crossed into Lisbon between two fixes, if any: the 25 de Abril northbound (its deck
     * crosses latitude 38,689 between longitudes −9,185 and −9,165), the Vasco da Gama westbound (its
     * deck crosses longitude −9,03 between latitudes 38,72 and 38,77). The other directions are free.
     */
    fun crossed(fromLat: Double, fromLng: Double, toLat: Double, toLng: Double): Bridge? {
        val lng = (fromLng + toLng) / 2
        if (fromLat < 38.689 && toLat >= 38.689 && lng in -9.185..-9.165) return PONTE_25_ABRIL
        val lat = (fromLat + toLat) / 2
        if (fromLng > -9.03 && toLng <= -9.03 && lat in 38.72..38.77) return VASCO_DA_GAMA
        return null
    }

    fun price(context: Context, b: Bridge) = context.getSharedPreferences("driveriq", Context.MODE_PRIVATE).getInt("toll_${b.id}", b.defaultCents)

    /** Adds the toll of the bridge just crossed to the day, once per crossing. */
    fun onMove(context: Context, fromLat: Double, fromLng: Double, toLat: Double, toLng: Double, now: Long = System.currentTimeMillis()): Bridge? {
        val b = crossed(fromLat, fromLng, toLat, toLng) ?: return null
        val pr = context.getSharedPreferences("driveriq-day", Context.MODE_PRIVATE)
        if (now - pr.getLong("lastToll_${b.id}", 0L) < COOLDOWN_MS) return null
        pr.edit().putLong("lastToll_${b.id}", now).apply()
        Workday.addToll(context, price(context, b))
        return b
    }
}
