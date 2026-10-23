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
    val centsPerKwh: Double = 41.0,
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
    /** Gross minus charging, tolls, tyres, cleaning and depreciation. */
    val realNetCents: Int,
    /** Tolls paid by the driver (the daily commute plus extra ones; trip tolls are reimbursed). */
    val tollsCents: Int = 0,
) {
    val hours: Double get() = ((endedAt ?: System.currentTimeMillis()) - startedAt) / 3_600_000.0

    companion object {
        fun of(date: LocalDate, startedAt: Long, endedAt: Long?, km: Double, grossCents: Int, car: CarCosts, tollsCents: Int = 0): DaySummary {
            val charging = (km * car.kwhPer100 / 100 * (1 + car.chargeLoss) * car.centsPerKwh).roundToInt()
            val other = (km * car.otherCentsPerKm).roundToInt()
            val net = grossCents - charging - tollsCents
            return DaySummary(date, startedAt, endedAt, km, grossCents, charging, net, net - other, tollsCents)
        }
    }

    fun toJson(): JSONObject = JSONObject()
        .put("date", date.toString()).put("start", startedAt).put("end", endedAt).put("km", km)
        .put("gross", grossCents).put("charging", chargingCents).put("net", netCents).put("realNet", realNetCents).put("tolls", tollsCents)
}

/** Totals over several days (a week, a month). */
data class Totals(val days: Int, val km: Double, val grossCents: Int, val chargingCents: Int, val netCents: Int, val realNetCents: Int, val hours: Double, val tollsCents: Int = 0)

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
        p(context).edit().putLong("start", now).putFloat("km", 0f).putInt("extraTolls", 0).putString("date", LocalDate.now(Zones.LISBON).toString()).apply()
    }

    fun addKm(context: Context, km: Double) {
        val pr = p(context)
        pr.edit().putFloat("km", (pr.getFloat("km", 0f) + km).toFloat()).apply()
    }

    fun car(context: Context): CarCosts {
        val pr = context.getSharedPreferences("driveriq", Context.MODE_PRIVATE)
        return CarCosts(
            kwhPer100 = pr.getFloat("kwhPer100", 14f).toDouble(),
            centsPerKwh = pr.getFloat("centsPerKwh", 41f).toDouble(),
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
        return DaySummary.of(date, start, null, pr.getFloat("km", 0f).toDouble(), TodayEarnings.today(context, date) ?: 0, car(context), tolls)
    }

    /** Adds a toll paid today besides the daily commute one. */
    fun addToll(context: Context, cents: Int) {
        val pr = p(context)
        pr.edit().putInt("extraTolls", pr.getInt("extraTolls", 0) + cents).apply()
    }

    /** Ends the day and keeps its summary. */
    fun end(context: Context, now: Long = System.currentTimeMillis()): DaySummary? {
        val day = current(context)?.copy(endedAt = now) ?: return null
        runCatching { File(context.filesDir, HISTORY).appendText(day.toJson().toString() + "\n") }
        p(context).edit().clear().apply()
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
                    o.getDouble("km"), o.getInt("gross"), o.getInt("charging"), o.getInt("net"), o.getInt("realNet"), o.optInt("tolls", 0),
                )
            }.getOrNull()
        }
    }

    fun totals(days: List<DaySummary>) = Totals(
        days.size, days.sumOf { it.km }, days.sumOf { it.grossCents }, days.sumOf { it.chargingCents },
        days.sumOf { it.netCents }, days.sumOf { it.realNetCents }, days.sumOf { it.hours }, days.sumOf { it.tollsCents },
    )

    /** Totals per ISO week ("2026-W43") and per month ("2026-10"), most recent first. */
    fun byWeek(days: List<DaySummary>): List<Pair<String, Totals>> =
        days.groupBy { "${it.date.get(IsoFields.WEEK_BASED_YEAR)}-S${String.format("%02d", it.date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))}" }
            .map { (k, v) -> k to totals(v) }.sortedByDescending { it.first }

    fun byMonth(days: List<DaySummary>): List<Pair<String, Totals>> =
        days.groupBy { it.date.toString().take(7) }.map { (k, v) -> k to totals(v) }.sortedByDescending { it.first }
}
