package pt.driveriq.advisor

import android.content.Context
import kotlin.math.roundToInt

/**
 * The car: what it is worth at a reference point ([buyPriceCents] at [buyKm]: today's value, or the purchase), how far it has gone, and the
 * value the driver expects at the km where he plans to sell it (the end of the warranty, say). Money in cents, distances in km. What the car
 * loses per km is the fall between the two points in a straight line: only the way forward counts, so the reference should be what it is
 * worth now.
 */
data class CarProfile(
    val odometerKm: Double = 72_000.0,
    val buyPriceCents: Int = 2_800_000,
    val buyKm: Int = 72_000,
    val sellValueCents: Int = 2_330_000,
    val sellKm: Int = 160_000,
) {
    /** What the car loses per km between the purchase and the planned sale, in cents. */
    val depreciationCentsPerKm: Double get() = if (sellKm > buyKm) (buyPriceCents - sellValueCents).toDouble() / (sellKm - buyKm) else 0.0

    /** The estimated value at [km], in cents (a straight line; never below zero). */
    fun valueAt(km: Double): Int = (buyPriceCents - depreciationCentsPerKm * (km - buyKm)).coerceAtLeast(0.0).roundToInt()

    val valueNowCents: Int get() = valueAt(odometerKm)

    /** Km left before the planned sale (negative: already past it). */
    val kmLeft: Int get() = (sellKm - odometerKm).roundToInt()
}

/** What the app says about the car: a level ("ok", "atencao", "vender" or "passou") and the words. */
data class CarAdvice(val level: String, val text: String)

/** One month's real net against what the driver would earn in another job. */
data class MonthBalance(val key: String, val netCents: Int, val days: Int, val hours: Double, val verdict: String, val current: Boolean)

object Balance {
    /** From this many km to the sale, the driver is told to start looking for buyers. */
    const val NEAR_KM = 15_000

    /** From this many km to the sale, it is time to sell. */
    const val AT_KM = 3_000

    /** A month with fewer days than this (holidays, illness) does not count for the trend. */
    const val MIN_DAYS = 10

    /** Below this share of the reference the month is clearly short ("vermelho"); between it and the reference it is close ("amarelo"). */
    const val CLOSE_SHARE = 0.9

    fun verdict(netCents: Int, jobCents: Int): String = when {
        jobCents <= 0 -> "sem-referencia"
        netCents >= jobCents -> "verde"
        netCents >= jobCents * CLOSE_SHARE -> "amarelo"
        else -> "vermelho"
    }

    /** Every month with days worked, newest first; [currentKey] ("2026-10") is the month still running. */
    fun months(days: List<DaySummary>, jobCents: Int, currentKey: String, actualCharging: Map<String, Int> = emptyMap(), extraTolls: Map<String, Int> = emptyMap(), actualKm: Map<String, Double> = emptyMap()): List<MonthBalance> =
        Workday.byMonth(days, actualCharging, extraTolls, actualKm).map { (key, t) -> MonthBalance(key, t.realNetCents, t.days, t.hours, verdict(t.realNetCents, jobCents), key == currentKey) }

    /** How many of the latest finished months in a row (with enough days) fell short of the reference. */
    fun belowStreak(months: List<MonthBalance>, jobCents: Int): Int =
        months.filter { !it.current && it.days >= MIN_DAYS }.takeWhile { jobCents > 0 && it.netCents < jobCents }.size

    fun carAdvice(car: CarProfile): CarAdvice {
        val left = car.kmLeft
        val sale = String.format(java.util.Locale("pt", "PT"), "%,d", car.sellKm).replace(',', ' ').replace(' ', ' ')
        val km = String.format(java.util.Locale("pt", "PT"), "%,d", Math.abs(left)).replace(',', ' ').replace(' ', ' ')
        return when {
            left <= 0 -> CarAdvice("passou", "Passaste os $sale km: o valor cai mais depressa daqui para a frente. Vê compradores.")
            left <= AT_KM -> CarAdvice("vender", "Faltam só $km km para os $sale km: é o momento de vender.")
            left <= NEAR_KM -> CarAdvice("atencao", "Faltam $km km para os $sale km: começa a ver compradores.")
            else -> CarAdvice("ok", "Faltam $km km para os $sale km.")
        }
    }
}

/** The car and the job reference, kept in the settings; the km of every finished working day are added to the odometer. */
object CarStore {
    private const val PREFS = "driveriq"

    private fun p(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): CarProfile {
        val d = CarProfile()
        val p = p(context)
        return CarProfile(
            odometerKm = p.getFloat("odoKm", d.odometerKm.toFloat()).toDouble(),
            buyPriceCents = p.getInt("carBuy", d.buyPriceCents),
            buyKm = p.getInt("carBuyKm", d.buyKm),
            sellValueCents = p.getInt("carSell", d.sellValueCents),
            sellKm = p.getInt("carSellKm", d.sellKm),
        )
    }

    fun save(context: Context, car: CarProfile) {
        p(context).edit()
            .putFloat("odoKm", car.odometerKm.toFloat())
            .putInt("carBuy", car.buyPriceCents)
            .putInt("carBuyKm", car.buyKm)
            .putInt("carSell", car.sellValueCents)
            .putInt("carSellKm", car.sellKm)
            .apply()
    }

    /** Adds the km of a finished working day to the odometer. */
    fun addKm(context: Context, km: Double) {
        if (km <= 0) return
        save(context, load(context).let { it.copy(odometerKm = it.odometerKm + km) })
    }
}
