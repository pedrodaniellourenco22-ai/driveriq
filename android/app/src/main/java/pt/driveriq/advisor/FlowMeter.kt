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
    /** Offers per hour over the last [FlowMeter.RATE_MIN] minutes. */
    val perHour: Double,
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
    const val WINDOW_MIN = 30
    const val RATE_MIN = 10
    const val MIN_OFFERS = 4
    /** Falling at least this fast (offers/h) counts as "dropping one after another". */
    const val BUSY_PER_HOUR = 6.0
    const val SLOW_TRAFFIC = 1.4

    private fun eurH(cents: Int, min: Double?): Double? = if (min != null && min > 0) cents / 100.0 / (min / 60) else null

    /**
     * [recent]: every offer seen on the phone; [offer]: the one on screen now (left out of the comparison);
     * [normalMinPerKm]: usual minutes per km of a trip at this time of day.
     */
    fun read(recent: List<DayMeter.Seen>, offer: ParsedOffer, nowMs: Long, normalMinPerKm: Double?): Flow {
        val thisCents = offer.earningsCents
        val thisMin = listOfNotNull(offer.tripMin, offer.pickupMin).takeIf { it.isNotEmpty() }?.sum()
        val window = recent.filter { it.at in (nowMs - WINDOW_MIN * 60_000L)..nowMs }
        // The offer itself was recorded a moment ago: drop the latest identical one.
        val self = window.filter { it.platform == offer.platform && it.cents == thisCents }.maxByOrNull { it.at }
        val others = window.filter { it !== self }
        val rate = others.count { it.at >= nowMs - RATE_MIN * 60_000L } * 60.0 / RATE_MIN
        val values = others.mapNotNull { eurH(it.cents, it.min) }
        val thisEurH = eurH(thisCents, thisMin)
        val median = values.takeIf { it.isNotEmpty() }?.sorted()?.let { it[it.size / 2] }
        val better = if (thisEurH == null) 0 else values.count { it > thisEurH }
        val traffic = if (normalMinPerKm != null && offer.tripKm != null && offer.tripKm >= 1.5 && offer.tripMin != null) (offer.tripMin / offer.tripKm) / normalMinPerKm else null
        val hint = if (values.size < MIN_OFFERS || thisEurH == null) null else {
            val share = better.toDouble() / values.size
            when {
                share <= 0.25 -> "avancar"
                share >= 0.75 && rate >= BUSY_PER_HOUR -> "esperar"
                else -> null
            }
        }
        return Flow(values.size, rate, thisEurH, median, better, traffic, hint)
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
