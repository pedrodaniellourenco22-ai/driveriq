package pt.driveriq.advisor

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

// Kotlin copy of app/domain/advisor/simulate.ts. It must give exactly the same numbers
// (checked against reference results from the TypeScript version in AdvisorGoldenTest).

/** mulberry32, identical to the TypeScript PRNG (32-bit integer arithmetic). */
private class Mulberry32(seed: Int) {
    private var a = seed
    fun next(): Double {
        a += 0x6d2b79f5
        var t = a
        t = (t xor (t ushr 15)) * (t or 1)
        t = t xor (t + (t xor (t ushr 7)) * (t or 61))
        val r = (t xor (t ushr 14)).toLong() and 0xffffffffL
        return r.toDouble() / 4294967296.0
    }
}

/** Same rules as weight() in simulate.ts: closer hour, same weekday and same month count more. */
private fun weight(a: AfterDropoff, s: Situation): Int {
    val time = if (s.minuteOfDay != null && a.hour != null) {
        val h = s.minuteOfDay / 60
        val d = min(abs(a.hour - h), 24 - abs(a.hour - h))
        when (d) {
            0 -> 8
            1 -> 4
            2 -> 2
            else -> if (a.band == s.band) 2 else 1
        }
    } else if (a.band == s.band) 3 else 1
    val day = if (s.weekday != null && a.weekday != null) {
        if (a.weekday == s.weekday) 4 else if (a.day == s.day) 2 else 1
    } else if (a.day == s.day) 2 else 1
    val season = if (s.month != null && a.month != null) {
        if (a.month == s.month) 3 else if (a.season == s.season) 2 else 1
    } else if (a.season == s.season) 2 else 1
    return time * day * season
}

private class Pool(val items: List<AfterDropoff>, val cumulative: IntArray, val level: String, val far: Boolean)

/** Fewest past drop-offs needed to trust the street and parish levels (as in simulate.ts). */
private const val MIN_STREET_SAMPLES = 8
private const val MIN_PARISH_SAMPLES = 6
/** Fewest past waits longer than the one already spent for the remaining wait to come from them (as in simulate.ts). */
private const val MIN_WAITED_POOL = 4

/** Far places (as in simulate.ts): fewer own drop-offs than FAR_LOCAL_MIN borrow those of all far places, own ones x3. */
private const val FAR_LOCAL_MIN = 20
private const val LOCAL_WEIGHT = 3
private const val MIN_CENTROID = 3
const val FEW_SAMPLES = 15
/** From FEW_SAMPLES up to this many, a far destination can be green but needs a bigger advantage (as in simulate.ts). */
const val THIN_SAMPLES = 20
const val THIN_GREEN_MARGIN_CENTS = 500.0

/** An offer of at least this many km (pickup + trip) to a place with no history is counted as a round trip (as in simulate.ts). */
const val FAR_TRIP_KM = 40.0

/** Estimate of the toll of the way back when the offer shows none (as in simulate.ts): motorway share x class-1 cents per km. */
private const val MOTORWAY_SHARE = 0.8
private const val TOLL_CENTS_PER_KM = 9
fun estimateTollCents(km: Double): Int = floor(km * MOTORWAY_SHARE * TOLL_CENTS_PER_KM + 0.5).toInt()

/** Localities whose centre (mean of their drop-offs with a point) is more than 25 km from central Lisbon. */
private fun farLabels(history: List<AfterDropoff>): Set<String> {
    val lat = LinkedHashMap<String, Double>()
    val lng = LinkedHashMap<String, Double>()
    val n = LinkedHashMap<String, Int>()
    for (a in history) {
        if (a.lat == null || a.lng == null) continue
        lat[a.zoneLabel] = (lat[a.zoneLabel] ?: 0.0) + a.lat
        lng[a.zoneLabel] = (lng[a.zoneLabel] ?: 0.0) + a.lng
        n[a.zoneLabel] = (n[a.zoneLabel] ?: 0) + 1
    }
    val out = LinkedHashSet<String>()
    for ((label, count) in n) if (count >= MIN_CENTROID && Places.isFar(lat[label]!! / count, lng[label]!! / count)) out.add(label)
    return out
}

/** Finest level with enough past drop-offs: street (within radius), parish, CP4 area, locality, everything. */
private fun buildPool(history: List<AfterDropoff>, s: Situation, minSamples: Int, radiusKm: Double, far: Set<String>, widen: Boolean = true): Pool {
    val levels = mutableListOf<Triple<String, () -> List<AfterDropoff>, Int>>()
    if (s.lat != null && s.lng != null) {
        val min = max(minSamples, MIN_STREET_SAMPLES)
        val within = { r: Double -> history.filter { it.lat != null && it.lng != null && Places.distanceKm(s.lat, s.lng, it.lat, it.lng) <= r } }
        levels += Triple(
            "rua",
            {
                var found: List<AfterDropoff>? = null
                for (r in if (widen) listOf(radiusKm, radiusKm * 2, radiusKm * 3) else listOf(radiusKm)) {
                    val f = within(r)
                    if (f.size >= min) { found = f; break }
                }
                found ?: within(radiusKm)
            },
            min,
        )
    }
    if (!s.freguesia.isNullOrEmpty()) levels += Triple("freguesia", { history.filter { it.freguesia == s.freguesia } }, max(minSamples, MIN_PARISH_SAMPLES))
    else if (s.freguesias.size >= 2) {
        val set = s.freguesias.toSet()
        levels += Triple("freguesias", { history.filter { it.freguesia != null && it.freguesia in set } }, max(minSamples, MIN_PARISH_SAMPLES))
    }
    // "nome:Lisboa" is not a postal area (the address had no postal code): skipped, the whole locality is used instead.
    levels += Triple("zona", { if (s.zone.startsWith("nome:")) emptyList() else history.filter { it.zone == s.zone } }, minSamples)
    levels += Triple("localidade", { history.filter { it.zoneLabel == s.zoneLabel } }, minSamples)
    levels += Triple("geral", { history }, minSamples)
    var level = "sem-dados"
    var items: List<AfterDropoff> = emptyList()
    for ((l, list, min) in levels) {
        val found = list()
        if (found.size >= min) {
            level = l
            items = found
            break
        }
    }
    val startFar = (s.lat != null && s.lng != null && Places.isFar(s.lat, s.lng)) || s.zoneLabel in far
    if (startFar && !(level != "geral" && level != "sem-dados" && items.size >= FAR_LOCAL_MIN)) {
        val farRows = history.filter { it.zoneLabel in far }
        if (farRows.size >= max(minSamples, 5)) {
            level = "longe"
            items = farRows
        }
    }
    var acc = 0
    val longe = level == "longe"
    val cumulative = IntArray(items.size) { i -> acc += weight(items[i], s) * (if (longe && items[i].zoneLabel == s.zoneLabel) LOCAL_WEIGHT else 1); acc }
    return Pool(items, cumulative, level, startFar)
}

private fun pick(pool: Pool, r: Double): AfterDropoff {
    val total = pool.cumulative[pool.cumulative.size - 1]
    val x = r * total
    var lo = 0
    var hi = pool.cumulative.size - 1
    while (lo < hi) {
        val mid = (lo + hi) shr 1
        if (pool.cumulative[mid] >= x) hi = mid else lo = mid + 1
    }
    return pool.items[lo]
}

private fun <T> percentile(sorted: List<T>, p: Double): T = sorted[min(sorted.size - 1, floor(p * sorted.size).toInt())]

/** JavaScript Math.round: halves go up (towards +infinity). */
private fun jsRound(x: Double): Long = floor(x + 0.5).toLong()

private fun typicalKm(history: List<AfterDropoff>): Double {
    val known = history.mapNotNull { it.next.distanceKm }.sorted()
    return if (known.isEmpty()) 8.0 else known[known.size / 2]
}

object Advisor {
    /** Share of first waits over 30 minutes from which the destination is flagged as "no return". */
    const val STUCK_THRESHOLD = 0.25

    /** With "sem retorno" green needs this much more than staying put, in cents (as in simulate.ts). */
    /** The least an offer must beat staying put by (or fall short by) to be green (or red), in cents: 1,50 €, or 10% of staying if more. */
    const val MIN_MARGIN_CENTS = 150.0
    const val STUCK_GREEN_MARGIN_CENTS = 600.0

    /** The same situation [minutes] later on the clock (time band follows); unchanged without a clock. */
    fun later(s: Situation, minutes: Double): Situation {
        val m0 = s.minuteOfDay ?: return s
        val m = floor(m0 + minutes).toInt() % 1440
        return s.copy(minuteOfDay = m, band = Zones.timeBand(m / 60))
    }

    /**
     * Earnings over the horizon after becoming free in [start], plus [upfrontCents] earned in
     * [upfrontMin] minutes over [upfrontKm] before that (e.g. the offered trip: pickup + ride).
     */
    fun forecast(
        history: List<AfterDropoff>,
        start: Situation,
        upfrontCents: Double = 0.0,
        upfrontMin: Double = 0.0,
        upfrontKm: Double = 0.0,
        opts: SimOptions = SimOptions(),
    ): Forecast {
        val horizon = opts.horizonMin
        val random = Mulberry32(opts.seed)
        val far = farLabels(history)
        var first = buildPool(history, start, opts.minSamples, opts.radiusKm, far, opts.widenRadius)
        if (first.level == "sem-dados") return Forecast(0, 0, 0, 0, 0.0, 0, 0.0, 0.0, 0.0, 0.0, emptyList(), null, Evidence("sem-dados", 0, false))
        // Already waited: only the waits that last longer are possible, and the first wait is what is left of them.
        var spent = 0.0
        if (opts.waitedMin > 0) {
            val keep = first.items.indices.filter { first.items[it].waitMin * opts.waitFactor > opts.waitedMin }
            if (keep.size >= MIN_WAITED_POOL) {
                var acc = 0
                first = Pool(keep.map { first.items[it] }, IntArray(keep.size) { k -> val i = keep[k]; acc += first.cumulative[i] - (if (i > 0) first.cumulative[i - 1] else 0); acc }, first.level, first.far)
                spent = opts.waitedMin
            }
        }
        val fallbackKm = typicalKm(history)

        val pools = HashMap<String, Pool>()
        fun poolFor(s: Situation) =
            pools.getOrPut("${s.zone}|${s.zoneLabel}|${s.freguesia ?: ""}|${s.freguesias.joinToString(",")}|${s.minuteOfDay?.let { it / 60 } ?: s.band}") { buildPool(history, s, opts.minSamples, opts.radiusKm, far, opts.widenRadius) }

        val totals = ArrayList<Long>(opts.runs)
        val kms = ArrayList<Double>(opts.runs)
        val nets = ArrayList<Long>(opts.runs)
        val firstWaits = ArrayList<Double>(opts.runs)
        var quickFirst = 0
        var within20 = 0
        val nextCounts = LinkedHashMap<String, Int>()
        var stuckFirst = 0
        var returned = 0
        repeat(opts.runs) {
            var t = upfrontMin
            var total = upfrontCents
            var km = upfrontKm
            var s = start
            var firstStep = true
            while (t < horizon) {
                val pool = if (firstStep) first else poolFor(later(s, t - upfrontMin))
                if (pool.items.isEmpty()) break
                val a = pick(pool, random.next())
                val wait = a.waitMin * opts.waitFactor - (if (firstStep) spent else 0.0)
                if (firstStep) {
                    if (wait <= 10) quickFirst++
                    if (wait <= 20) within20++
                    val nl = a.next.zoneLabel ?: "?"
                    nextCounts[nl] = (nextCounts[nl] ?: 0) + 1
                    if (wait > 30) stuckFirst++
                    if (opts.returnToLabel != null && a.next.zoneLabel == opts.returnToLabel) returned++
                    firstWaits.add(wait)
                }
                firstStep = false
                t += wait
                if (t >= horizon) break
                km += a.returnKm ?: 0.0 // the long empty drive back that this past wait included
                val dur = max(1, a.next.durationMin).toDouble()
                // A trip that runs past the horizon counts in proportion to the time inside it.
                val share = min(1.0, (horizon - t) / dur)
                total += a.next.earningsCents * share
                km += opts.emptyKmPerTrip + (a.next.distanceKm ?: fallbackKm) * share
                t += dur
                // Later steps start from where that past trip ended: its area and parish (no exact point).
                s = s.copy(zone = a.next.zone ?: s.zone, zoneLabel = a.next.zoneLabel ?: s.zoneLabel, freguesia = a.next.freguesia, freguesias = emptyList(), lat = null, lng = null)
            }
            totals.add(jsRound(total))
            kms.add(km)
            nets.add(jsRound(total - km * opts.costPerKmCents))
        }
        totals.sort()
        kms.sort()
        nets.sort()
        firstWaits.sort()
        return Forecast(
            runs = opts.runs,
            p25 = percentile(totals, 0.25),
            p50 = percentile(totals, 0.5),
            p75 = percentile(totals, 0.75),
            km50 = jsRound(percentile(kms, 0.5) * 10) / 10.0,
            net50 = percentile(nets, 0.5),
            pNextWithin10 = quickFirst.toDouble() / opts.runs,
            pNextWithin20 = within20.toDouble() / opts.runs,
            nextTop = nextCounts.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).take(3).map { NextShare(it.key, it.value.toDouble() / opts.runs) },
            pWaitOver30 = stuckFirst.toDouble() / opts.runs,
            firstWait50 = if (firstWaits.isEmpty()) 0.0 else percentile(firstWaits, 0.5),
            pReturn = if (opts.returnToLabel != null) returned.toDouble() / opts.runs else null,
            evidence = Evidence(first.level, first.items.size, first.far),
        )
    }

    data class ZoneRank(val zoneLabel: String, val samples: Int, val forecast: Forecast)

    /** Localities with enough history, ranked by the typical net value of the next 2 hours starting there [at] this time. */
    fun rankZones(history: List<AfterDropoff>, at: Situation, opts: SimOptions = SimOptions(), minZoneSamples: Int = 15): List<ZoneRank> {
        val counts = LinkedHashMap<String, Int>()
        for (a in history) counts[a.zoneLabel] = (counts[a.zoneLabel] ?: 0) + 1
        return counts.entries
            .filter { it.value >= minZoneSamples }
            .map { (label, n) -> ZoneRank(label, n, forecast(history, at.copy(zone = "", zoneLabel = label, lat = null, lng = null, freguesia = null, freguesias = emptyList()), opts = opts)) }
            .sortedWith(compareByDescending<ZoneRank> { it.forecast.net50 }.thenBy { it.zoneLabel })
    }

    /**
     * Taking the offer (earn it, continue from its destination at arrival time) vs declining (continue
     * from here), on net values; also how likely the driver is to get stuck there and to come back.
     */
    fun adviseOffer(history: List<AfterDropoff>, offer: Offer, current: Situation, opts: SimOptions = SimOptions()): Advice {
        val upfrontKm = (offer.pickupKm ?: 0.0) + (offer.tripKm ?: 0.0)
        val minutes = offer.pickupMin + offer.tripMin
        val arrival = later(offer.destination, minutes)
        // Same window for both: the offered trip plus an hour after arriving (default), or that long staying here.
        val horizon = minutes + opts.horizonMin
        var accept = forecast(history, arrival, offer.earningsCents.toDouble(), minutes, upfrontKm, opts.copy(horizonMin = horizon, returnToLabel = current.zoneLabel, radiusKm = opts.acceptRadiusKm ?: opts.radiusKm, widenRadius = opts.acceptRadiusKm == null, waitedMin = 0.0))
        var decline = forecast(history, current, 0.0, 0.0, 0.0, opts.copy(horizonMin = horizon))
        var noZone = false
        var roundTrip = false
        var returnTollCents = 0
        var tollEstimated = false
        if (accept.evidence.level == "geral") {
            // The destination has nothing of its own: the average of the whole history is not what happens there.
            if (decline.evidence.level == "geral") noZone = true
            else if (upfrontKm >= FAR_TRIP_KM) {
                // Far and unknown: the way back is empty (same km and time), then work as usual from here, over the same window for both.
                roundTrip = true
                tollEstimated = offer.returnTollCents == null
                returnTollCents = offer.returnTollCents ?: estimateTollCents(offer.tripKm ?: 0.0)
                val horizonBack = minutes + offer.tripMin + opts.horizonMin
                accept = forecast(history, later(current, minutes + offer.tripMin), (offer.earningsCents - returnTollCents).toDouble(), minutes + offer.tripMin, upfrontKm + (offer.tripKm ?: 0.0), opts.copy(horizonMin = horizonBack, returnToLabel = current.zoneLabel, waitedMin = 0.0))
                decline = forecast(history, current, 0.0, 0.0, 0.0, opts.copy(horizonMin = horizonBack))
            }
        }
        val stuckRisk = accept.evidence.level != "sem-dados" && accept.pWaitOver30 >= STUCK_THRESHOLD
        if (noZone || accept.evidence.level == "sem-dados" || decline.evidence.level == "sem-dados") return Advice("sem-dados", accept, decline, if (noZone) false else stuckRisk, false, noZone, false, 0, false)
        val gain = accept.net50 - decline.net50
        val margin = max(MIN_MARGIN_CENTS, decline.net50 * 0.1)
        val fewData = accept.evidence.far && accept.evidence.samples < FEW_SAMPLES
        // A destination where the driver is often left waiting ("sem retorno") needs a much bigger advantage to be green.
        val thinData = !fewData && accept.evidence.far && accept.evidence.samples < THIN_SAMPLES
        var greenMargin = if (stuckRisk) max(STUCK_GREEN_MARGIN_CENTS, margin) else margin
        if (thinData) greenMargin = max(greenMargin, max(THIN_GREEN_MARGIN_CENTS, margin * 2))
        val raw = if (gain >= greenMargin) "verde" else if (gain <= -margin) "vermelho" else "amarelo"
        val light = if (fewData && raw == "verde") "amarelo" else raw
        return Advice(light, accept, decline, stuckRisk, fewData, false, roundTrip, returnTollCents, tollEstimated, thinData)
    }
}
