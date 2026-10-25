package pt.driveriq.advisor

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import kotlin.math.roundToInt

/** A trip for the driver's own use: its km are not work km, and its cost is kept apart from the earnings. */
data class PersonalTrip(val date: LocalDate, val startedAt: Long, val endedAt: Long, val km: Double, val note: String? = null, val manual: Boolean = false) {
    fun toJson(): JSONObject = JSONObject().put("date", date.toString()).put("start", startedAt).put("end", endedAt).put("km", km).put("note", note ?: JSONObject.NULL).put("manual", manual)

    companion object {
        fun fromJson(o: JSONObject) = PersonalTrip(
            LocalDate.parse(o.getString("date")), o.getLong("start"), o.getLong("end"), o.getDouble("km"),
            if (o.isNull("note")) null else o.getString("note"), o.optBoolean("manual", false),
        )
    }
}

/** What the car costs for a number of personal km: the energy, the depreciation and the tyres and cleaning, in cents. */
data class PersonalCosts(val energyCents: Int, val depreciationCents: Int, val wearCents: Int) {
    val totalCents: Int get() = energyCents + depreciationCents + wearCents
}

/**
 * The trips the driver makes for himself with the car, apart from the work. A trip is started and stopped in the app (the GPS counts its
 * km, not the working day's), or added by hand. Their km come off the odometer km of the month to give the work km, and their cost is shown
 * on its own page: it never goes into the earnings of the month.
 */
object Personal {
    private const val PREFS = "driveriq-personal"
    private const val FILE = "personal.jsonl"

    private fun p(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun running(context: Context) = p(context).getLong("start", 0L) > 0

    fun startedAt(context: Context) = p(context).getLong("start", 0L)

    fun currentKm(context: Context) = p(context).getFloat("km", 0f).toDouble()

    /** Starts a trip; a working day that is running is paused until the trip ends, so the two never count the same km. */
    fun start(context: Context, now: Long = System.currentTimeMillis()) {
        if (running(context)) return
        val resume = Workday.isRunning(context) && !Workday.isPaused(context)
        p(context).edit().putLong("start", now).putFloat("km", 0f).putBoolean("resumeDay", resume).apply()
        if (resume) Workday.pause(context, now)
    }

    /** Adds km from the GPS to the trip that is running. */
    fun addKm(context: Context, km: Double) {
        val pr = p(context)
        pr.edit().putFloat("km", (pr.getFloat("km", 0f) + km).toFloat()).apply()
    }

    /** Ends the trip and keeps it; [kmByHand] (from the odometer) replaces the GPS km when given. The km go on the car's odometer. */
    fun stop(context: Context, kmByHand: Double? = null, note: String? = null, now: Long = System.currentTimeMillis()): PersonalTrip? {
        val pr = p(context)
        val start = pr.getLong("start", 0L)
        if (start == 0L) return null
        val km = kmByHand?.takeIf { it > 0 } ?: currentKm(context)
        val trip = PersonalTrip(Instant.ofEpochMilli(start).atZone(Zones.LISBON).toLocalDate(), start, now, km, note?.trim()?.ifBlank { null })
        val resume = pr.getBoolean("resumeDay", false)
        pr.edit().clear().apply()
        append(context, trip)
        CarStore.addKm(context, km)
        if (resume) Workday.resume(context, now)
        return trip
    }

    /** A trip put in by hand (one that was not started in the app). */
    fun add(context: Context, date: LocalDate, km: Double, note: String?) {
        val at = date.atTime(12, 0).atZone(Zones.LISBON).toInstant().toEpochMilli()
        val trip = PersonalTrip(date, at, at, km, note?.trim()?.ifBlank { null }, manual = true)
        append(context, trip)
        CarStore.addKm(context, km)
    }

    private fun append(context: Context, trip: PersonalTrip) {
        runCatching { File(context.filesDir, FILE).appendText(trip.toJson().toString() + "\n") }
    }

    fun load(context: Context): List<PersonalTrip> {
        val f = File(context.filesDir, FILE)
        if (!f.exists()) return emptyList()
        return f.readLines().mapNotNull { l -> runCatching { PersonalTrip.fromJson(JSONObject(l)) }.getOrNull() }.sortedBy { it.startedAt }
    }

    /** Removes a trip (a mistake); the odometer is not changed. */
    fun delete(context: Context, startedAt: Long) {
        val f = File(context.filesDir, FILE)
        val kept = load(context).filter { it.startedAt != startedAt }
        runCatching { f.writeText(kept.joinToString("") { it.toJson().toString() + "\n" }) }
    }

    /** The personal km of each month, by month "2026-10". */
    fun monthKm(trips: List<PersonalTrip>): Map<String, Double> = trips.groupBy { it.date.toString().take(7) }.mapValues { (_, v) -> v.sumOf { it.km } }

    /**
     * The cost of [km] personal km: the energy (from the km, or [realCharging] when the driver knows what he paid that month), the
     * depreciation, and the tyres and cleaning. No insurance and no taxes: those are not the personal use's.
     */
    fun costs(km: Double, plan: ExpensePlan, car: CarCosts, realCharging: Int? = null): PersonalCosts = PersonalCosts(
        energyCents = realCharging ?: (km * car.kwhPer100 / 100 * (1 + car.chargeLoss) * car.centsPerKwh).roundToInt(),
        depreciationCents = (km * plan.depreciationCentsPerKm).roundToInt(),
        wearCents = (km * (plan.tyreCentsPerKm + plan.cleaningCentsPerKm)).roundToInt(),
    )

    /** The work km of each month: the odometer km minus the personal ones (never below zero). */
    fun workKms(odometerKms: Map<String, Double>, personalKms: Map<String, Double>): Map<String, Double> =
        odometerKms.mapValues { (m, v) -> (v - (personalKms[m] ?: 0.0)).coerceAtLeast(0.0) }
}

/** What the driver really paid for the personal charging in a month, by month "2026-10", in cents. */
object PersonalCharging {
    private fun p(context: Context) = context.getSharedPreferences("driveriq", Context.MODE_PRIVATE)

    fun load(context: Context): Map<String, Int> =
        p(context).all.filterKeys { it.startsWith("personalcharge_") }.mapNotNull { (k, v) -> (v as? Int)?.let { k.removePrefix("personalcharge_") to it } }.toMap()

    fun set(context: Context, month: String, cents: Int?) {
        val e = p(context).edit()
        if (cents == null) e.remove("personalcharge_$month") else e.putInt("personalcharge_$month", cents)
        e.apply()
    }
}
