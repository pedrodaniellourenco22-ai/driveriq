package pt.driveriq.advisor

import kotlin.math.roundToInt

/**
 * What the offers of the last minutes say about the moment: how fast they fall, where this one stands among them, and how slow
 * the traffic is. Informative for now: [hint] suggests waiting ("esperar") or going ("avancar") but never changes the colour; it is
 * logged with the offer so it can be judged against what the driver did.
 */
data class Flow(
    /** Offers seen in the window (both apps, this one left out). */
    val n: Int,
    /** Offers per hour over the window used ([windowMin] minutes). */
    val perHour: Double,
    val windowMin: Int,
    /** This offer's €/h (pickup and trip) and the median €/h of the recent ones. */
    val thisEurH: Double?,
    val medianEurH: Double?,
    /** How many of the recent offers pay more per hour than this one. */
    val better: Int,
    /** Minutes per km of this trip against the normal for the time of day (1 = normal, 1.6 = 60% slower); null when unknown. */
    val traffic: Double?,
    /** "esperar", "avancar" or null (not enough offers, or in between). */
    val hint: String?,
) {
    val rankText: String? get() = if (n >= FlowMeter.MIN_OFFERS) "${better + 1}.ª de ${n + 1}" else null
}

object FlowMeter {
    /** Windows tried in turn, in minutes: the first with at least [MIN_OFFERS] offers is the one used (3 minutes when they fall fast, up to 20 when slow). */
    val WINDOWS_MIN = listOf(3, 6, 10, 20)
    const val MIN_OFFERS = 4
    /** Falling at least this fast (offers/h) counts as "dropping one after another". */
    const val BUSY_PER_HOUR = 20.0
    const val SLOW_TRAFFIC = 1.4

    private fun eurH(cents: Int, min: Double?): Double? = if (min != null && min > 0) cents / 100.0 / (min / 60) else null

    /**
     * [recent]: every offer seen on the phone; [offer]: the one on screen now (left out of the comparison);
     * [normalMinPerKm]: usual minutes per km of a trip at this time of day.
     */
    fun read(recent: List<DayMeter.Seen>, offer: ParsedOffer, nowMs: Long, normalMinPerKm: Double?): Flow {
        val thisCents = offer.earningsCents
        val thisMin = listOfNotNull(offer.tripMin, offer.pickupMin).takeIf { it.isNotEmpty() }?.sum()
        val last = recent.filter { it.at in (nowMs - WINDOWS_MIN.last() * 60_000L)..nowMs }
        // The offer itself was recorded a moment ago: drop the latest identical one.
        val self = last.filter { it.platform == offer.platform && it.cents == thisCents }.maxByOrNull { it.at }
        val all = last.filter { it !== self }
        // The narrowest window with enough offers: a busy moment is read over minutes, a quiet one over longer.
        val windowMin = WINDOWS_MIN.firstOrNull { w -> all.count { it.at >= nowMs - w * 60_000L } >= MIN_OFFERS } ?: WINDOWS_MIN.last()
        val others = all.filter { it.at >= nowMs - windowMin * 60_000L }
        val rate = others.size * 60.0 / windowMin
        val values = others.mapNotNull { eurH(it.cents, it.min) }
        val thisEurH = eurH(thisCents, thisMin)
        val median = values.takeIf { it.isNotEmpty() }?.sorted()?.let { it[it.size / 2] }
        val better = if (thisEurH == null) 0 else values.count { it > thisEurH }
        val traffic = if (normalMinPerKm != null && offer.tripKm != null && offer.tripKm >= 1.5 && offer.tripMin != null) (offer.tripMin / offer.tripKm) / normalMinPerKm else null
        val hint = if (values.size < MIN_OFFERS || thisEurH == null) null else {
            val share = better.toDouble() / values.size
            when {
                share <= 0.25 -> "avancar"
                share >= 0.75 && rate >= BUSY_PER_HOUR && others.any { it.at >= nowMs - 3 * 60_000L } -> "esperar"
                else -> null
            }
        }
        return Flow(values.size, rate, windowMin, thisEurH, median, better, traffic, hint)
    }

    /** Short remark for the card, or null. */
    fun remark(f: Flow?): String? = when {
        f == null -> null
        f.hint == "esperar" -> "Talvez esperar · ${f.rankText}"
        f.hint == "avancar" -> "Boa entre as últimas · ${f.rankText}"
        f.traffic != null && f.traffic >= SLOW_TRAFFIC -> "Trânsito ${((f.traffic - 1) * 100).roundToInt()}% mais lento"
        else -> null
    }
}
