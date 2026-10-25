package pt.driveriq.advisor

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/** What the driver really paid for charging in a month (from the charging reports, PowerDot for instance), by month "2026-10", in cents. */
object ChargingActuals {
    private fun p(context: Context) = context.getSharedPreferences("driveriq", Context.MODE_PRIVATE)

    fun load(context: Context): Map<String, Int> =
        p(context).all.filterKeys { it.startsWith("charging_") }.mapNotNull { (k, v) -> (v as? Int)?.let { k.removePrefix("charging_") to it } }.toMap()

    /** Sets the month's amount; null goes back to the estimate. */
    fun set(context: Context, month: String, cents: Int?) {
        val e = p(context).edit()
        if (cents == null) e.remove("charging_$month") else e.putInt("charging_$month", cents)
        e.apply()
    }
}

/** What a platform paid in a week, as its app shows it (tolls and tips included), for Uber and Bolt; null = not put in. Cents. */
data class WeekEntry(val uberCents: Int? = null, val boltCents: Int? = null) {
    val any: Boolean get() = uberCents != null || boltCents != null
    val total: Int get() = (uberCents ?: 0) + (boltCents ?: 0)
}

/** The weekly totals the driver puts in (the apps show them by week), by week "2026-S43". They replace what the days read from the apps. */
object WeeklyActuals {
    private fun p(context: Context) = context.getSharedPreferences("driveriq", Context.MODE_PRIVATE)

    fun load(context: Context): Map<String, WeekEntry> {
        val all = p(context).all
        val weeks = all.keys.filter { it.startsWith("week_uber_") || it.startsWith("week_bolt_") }.map { it.substringAfter("week_").substringAfter("_") }.toSet()
        return weeks.associateWith { w -> WeekEntry(all["week_uber_$w"] as? Int, all["week_bolt_$w"] as? Int) }.filterValues { it.any }
    }

    fun set(context: Context, week: String, uber: Int?, bolt: Int?) {
        val e = p(context).edit()
        if (uber == null) e.remove("week_uber_$week") else e.putInt("week_uber_$week", uber)
        if (bolt == null) e.remove("week_bolt_$week") else e.putInt("week_bolt_$week", bolt)
        e.apply()
    }
}

/** The km driven for work in a month, from the odometer, by month "2026-10": they replace what the GPS counted (which misses stretches and empty km). */
object KmActuals {
    private fun p(context: Context) = context.getSharedPreferences("driveriq", Context.MODE_PRIVATE)

    fun load(context: Context): Map<String, Double> =
        p(context).all.filterKeys { it.startsWith("kmmonth_") }.mapNotNull { (k, v) -> (v as? Float)?.let { k.removePrefix("kmmonth_") to it.toDouble() } }.toMap()

    /** Sets the month's km; null removes them. */
    fun set(context: Context, month: String, km: Double?) {
        val e = p(context).edit()
        if (km == null) e.remove("kmmonth_$month") else e.putFloat("kmmonth_$month", km.toFloat())
        e.apply()
    }
}

/** The tolls paid in a month besides the bridges (the Via Verde statement), by month "2026-10", in cents. */
object TollActuals {
    private fun p(context: Context) = context.getSharedPreferences("driveriq", Context.MODE_PRIVATE)

    fun load(context: Context): Map<String, Int> =
        p(context).all.filterKeys { it.startsWith("viaverde_") }.mapNotNull { (k, v) -> (v as? Int)?.let { k.removePrefix("viaverde_") to it } }.toMap()

    /** Sets the month's amount; null removes it. */
    fun set(context: Context, month: String, cents: Int?) {
        val e = p(context).edit()
        if (cents == null) e.remove("viaverde_$month") else e.putInt("viaverde_$month", cents)
        e.apply()
    }
}

/** An expense that is not planned in the other fields: a name, an amount in cents, and how often it comes ("dia", "mes" or "ano"). */
data class OtherExpense(val name: String, val cents: Int, val period: String = "mes")

/** What a day of work costs besides the energy and the tolls, in cents. */
data class DayCosts(
    /** Tyres, depreciation and cleaning, by the km of the day. */
    val wearCents: Int = 0,
    /** The day's share of the insurance. */
    val insuranceCents: Int = 0,
    /** The day's share of the other expenses. */
    val otherCents: Int = 0,
    /** Social security to set aside (green receipts), from what was invoiced. */
    val socialCents: Int = 0,
    /** IRS to set aside, from what was invoiced. */
    val irsCents: Int = 0,
) {
    val taxCents: Int get() = socialCents + irsCents
    val totalCents: Int get() = wearCents + insuranceCents + otherCents + socialCents + irsCents
}

/**
 * The expenses of the driver (settings): insurance, tyres, depreciation, other expenses, and what is set aside for the social
 * security and the IRS of the green receipts. Turns a day (km and invoiced) into the costs to take off, so the net of the day is the real one.
 *
 * The insurance and the other expenses are shared over the days worked: the amount of a month is divided by [workDaysPerMonth].
 */
data class ExpensePlan(
    /** The amount of the insurance, in cents, per year or per month ([insurancePerYear]). */
    val insuranceCents: Int = 100_000,
    val insurancePerYear: Boolean = true,
    /** Days worked in a month, to share monthly and yearly amounts over the days. */
    val workDaysPerMonth: Int = 24,
    /** The four tyres, and how many km they last. */
    val tyresCents: Int = 90_000,
    val tyreLifeKm: Int = 80_000,
    /** Depreciation and cleaning, cents per km. */
    val depreciationCentsPerKm: Double = 5.3,
    val cleaningCentsPerKm: Double = 0.08,
    /** Set aside for the social security of the independent (green receipts); off in the first year (exempt). */
    val socialSecurity: Boolean = true,
    val socialRate: Double = SOCIAL_RATE,
    val socialBase: Double = SOCIAL_BASE,
    /** IRS to set aside, in % of what is invoiced. */
    val irsPct: Double = 6.0,
    val other: List<OtherExpense> = emptyList(),
) {
    /** Tyres per km, in cents. */
    val tyreCentsPerKm: Double get() = if (tyreLifeKm > 0) tyresCents.toDouble() / tyreLifeKm else 0.0

    /** Everything per km (tyres, depreciation, cleaning), in cents. */
    val wearCentsPerKm: Double get() = tyreCentsPerKm + depreciationCentsPerKm + cleaningCentsPerKm

    private val days: Double get() = workDaysPerMonth.coerceAtLeast(1).toDouble()

    private fun perDay(cents: Int, period: String): Double = when (period) {
        "dia" -> cents.toDouble()
        "ano" -> cents / (days * 12)
        else -> cents / days
    }

    /** The insurance's share of one day, in cents. */
    val insurancePerDayCents: Double get() = perDay(insuranceCents, if (insurancePerYear) "ano" else "mes")

    /** The other expenses' share of one day, in cents. */
    val otherPerDayCents: Double get() = other.sumOf { perDay(it.cents, it.period) }

    /** What is set aside of each euro invoiced for the social security, as a share (21,4% of 70% = 14,98%). */
    val socialShare: Double get() = if (socialSecurity) socialRate * socialBase else 0.0

    /** The costs to take off a day of [km] and [grossCents] invoiced. */
    fun dayCosts(km: Double, grossCents: Int): DayCosts = DayCosts(
        wearCents = (km * wearCentsPerKm).roundToInt(),
        insuranceCents = insurancePerDayCents.roundToInt(),
        otherCents = otherPerDayCents.roundToInt(),
        socialCents = (grossCents * socialShare).roundToInt(),
        irsCents = (grossCents * irsPct / 100).roundToInt(),
    )

    fun toJson(list: List<OtherExpense> = other): String = JSONArray().also { a ->
        list.forEach { a.put(JSONObject().put("name", it.name).put("cents", it.cents).put("period", it.period)) }
    }.toString()

    companion object {
        /** Social security of the independent: 21,4% on 70% of the services invoiced (the "relevant income"). */
        const val SOCIAL_RATE = 0.214
        const val SOCIAL_BASE = 0.70

        private const val PREFS = "driveriq"

        fun parseOther(json: String?): List<OtherExpense> = runCatching {
            val a = JSONArray(json ?: "[]")
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                OtherExpense(o.getString("name"), o.getInt("cents"), o.optString("period", "mes"))
            }
        }.getOrDefault(emptyList())

        fun load(context: Context): ExpensePlan {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val d = ExpensePlan()
            return ExpensePlan(
                insuranceCents = p.getInt("insurance", d.insuranceCents),
                insurancePerYear = p.getBoolean("insuranceYear", d.insurancePerYear),
                workDaysPerMonth = p.getInt("workDays", d.workDaysPerMonth),
                tyresCents = p.getInt("tyres", d.tyresCents),
                tyreLifeKm = p.getInt("tyreLife", d.tyreLifeKm),
                depreciationCentsPerKm = p.getFloat("deprec", d.depreciationCentsPerKm.toFloat()).toDouble(),
                cleaningCentsPerKm = p.getFloat("cleaning", d.cleaningCentsPerKm.toFloat()).toDouble(),
                socialSecurity = p.getBoolean("ssOn", d.socialSecurity),
                irsPct = p.getFloat("irsPct", d.irsPct.toFloat()).toDouble(),
                other = parseOther(p.getString("otherExpenses", null)),
            )
        }

        fun save(context: Context, plan: ExpensePlan) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt("insurance", plan.insuranceCents)
                .putBoolean("insuranceYear", plan.insurancePerYear)
                .putInt("workDays", plan.workDaysPerMonth)
                .putInt("tyres", plan.tyresCents)
                .putInt("tyreLife", plan.tyreLifeKm)
                .putFloat("deprec", plan.depreciationCentsPerKm.toFloat())
                .putFloat("cleaning", plan.cleaningCentsPerKm.toFloat())
                .putBoolean("ssOn", plan.socialSecurity)
                .putFloat("irsPct", plan.irsPct.toFloat())
                .putString("otherExpenses", plan.toJson())
                .apply()
        }
    }
}
