package pt.driveriq.advisor

import kotlin.math.max

/** A better place to wait than here: the parish, what it should add over staying, and how far it is. */
data class MoveSuggestion(
    val parish: String,
    val zoneLabel: String,
    /** The middle of the parish's drop-offs. */
    val lat: Double,
    val lng: Double,
    /** What going there is expected to add over staying, in cents, after the drive (time and km). */
    val gainCents: Long,
    val km: Double,
    val minutes: Int,
    val hereNet: Long,
    val thereNet: Long,
    /** Chance of a trip within 10 minutes here and there. */
    val pHere10: Double,
    val pThere10: Double,
)

/**
 * When the driver is parked and waiting, is another parish worth driving to? Each parish with enough history is judged like an offer's
 * destination: the simulated net of the next hour starting there, at this time and weekday, against staying where the car is. The
 * drive takes time (the hour shrinks by it) and km (at the cost per km). Only a clear gain is suggested: the simulation has noise of
 * a few tens of cents, so a small difference means nothing.
 */
/**
 * When the parked driver is told again: still parked after [IdleAdvisor.IDLE_MIN] minutes, no offer on screen (nor in the last
 * [OFFER_GRACE_MS]), no trip under way, and [REMIND_MIN] minutes since the last notice. An offer that is declined does not reset
 * anything: the driver is still where he was, so the notice comes back by itself.
 */
object IdleGate {
    const val REMIND_MIN = 5
    const val OFFER_GRACE_MS = 20_000L
    const val TRIP_QUIET_MS = 3 * 60_000L

    fun due(now: Long, idleMin: Int?, offerOnScreen: Boolean, offerGoneAt: Long, tripSeenAt: Long, lastShownAt: Long): Boolean =
        idleMin != null && idleMin >= IdleAdvisor.IDLE_MIN && !offerOnScreen &&
            now - offerGoneAt >= OFFER_GRACE_MS && now - tripSeenAt >= TRIP_QUIET_MS && now - lastShownAt >= REMIND_MIN * 60_000L
}

object IdleAdvisor {
    /** Minutes parked before a suggestion is considered. */
    const val IDLE_MIN = 5
    /** The drive to the better place may take at most this long. */
    const val MAX_TRAVEL_MIN = 10
    const val MIN_GAIN_CENTS = 200L
    /** And at least this share of what staying is worth. */
    const val MIN_GAIN_SHARE = 0.15
    const val MIN_PARISH_ROWS = 15
    const val RUNS = 600
    /** Closer than this is "the same place". */
    const val MIN_KM = 0.8
    private const val HORIZON_MIN = 60.0
    private val FALLBACK_MIN_PER_KM = 2.4

    private class Candidate(val parish: String, val label: String, val lat: Double, val lng: Double)

    private fun candidates(history: List<AfterDropoff>): List<Candidate> =
        history.filter { !it.freguesia.isNullOrEmpty() }.groupBy { it.freguesia!! }.mapNotNull { (parish, rows) ->
            val points = rows.filter { it.lat != null && it.lng != null }
            if (rows.size < MIN_PARISH_ROWS || points.size < 5) null
            else Candidate(parish, rows.groupingBy { it.zoneLabel }.eachCount().maxByOrNull { it.value }!!.key, points.map { it.lat!! }.average(), points.map { it.lng!! }.average())
        }

    /**
     * [here]: the situation where the car is now (zone, parish, point, clock). [minPerKm]: the usual minutes per km at this hour
     * (null = a default). Null when staying is as good as anywhere nearby.
     */
    /** Every parish within reach with what it is worth against staying (for [suggest] and for looking at why nothing was suggested). */
    fun options(history: List<AfterDropoff>, here: Situation, costPerKmCents: Double, emptyKmPerTrip: Double, minPerKm: Double?, waitFactor: Double = 1.0): Pair<Forecast, List<MoveSuggestion>>? {
        val lat = here.lat ?: return null
        val lng = here.lng ?: return null
        val opts = SimOptions(horizonMin = HORIZON_MIN, runs = RUNS, costPerKmCents = costPerKmCents, emptyKmPerTrip = emptyKmPerTrip, waitFactor = waitFactor)
        val stay = Advisor.forecast(history, here, opts = opts)
        if (stay.evidence.level == "sem-dados") return null
        val out = ArrayList<MoveSuggestion>()
        for (c in candidates(history)) {
            if (c.parish == here.freguesia) continue
            val km = Places.distanceKm(lat, lng, c.lat, c.lng) * Rules.ROAD_FACTOR
            if (km < MIN_KM) continue
            val minutes = Math.round(km * (minPerKm ?: FALLBACK_MIN_PER_KM)).toInt()
            if (minutes > MAX_TRAVEL_MIN) continue
            val there = Advisor.forecast(history, here.copy(zone = "", zoneLabel = c.label, freguesia = c.parish, lat = null, lng = null, freguesias = emptyList()), opts = opts)
            // Only places judged on their own history (parish or street level), not borrowed from the whole municipality.
            if (there.evidence.level != "freguesia" && there.evidence.level != "rua") continue
            val left = max(0.0, (HORIZON_MIN - minutes) / HORIZON_MIN)
            val gain = Math.round(there.net50 * left - km * costPerKmCents - stay.net50)
            out += MoveSuggestion(c.parish, c.label, c.lat, c.lng, gain, km, minutes, stay.net50, there.net50, stay.pNextWithin10, there.pNextWithin10)
        }
        return stay to out
    }

    /** The best parish to go to, or null when staying is as good (a clear gain is needed, see the constants). */
    fun suggest(history: List<AfterDropoff>, here: Situation, costPerKmCents: Double, emptyKmPerTrip: Double, minPerKm: Double?, waitFactor: Double = 1.0): MoveSuggestion? {
        val (stay, options) = options(history, here, costPerKmCents, emptyKmPerTrip, minPerKm, waitFactor) ?: return null
        return options.filter { it.gainCents >= MIN_GAIN_CENTS && it.gainCents >= MIN_GAIN_SHARE * max(1L, stay.net50) }.maxByOrNull { it.gainCents }
    }
}
