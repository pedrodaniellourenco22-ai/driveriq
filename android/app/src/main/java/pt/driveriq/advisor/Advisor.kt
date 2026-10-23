package pt.driveriq.advisor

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

private fun weight(a: AfterDropoff, s: Situation): Int =
    (if (a.band == s.band) 3 else 1) * (if (a.day == s.day) 2 else 1) * (if (a.season == s.season) 2 else 1)

private class Pool(val items: List<AfterDropoff>, val cumulative: IntArray, val level: String)

private fun buildPool(history: List<AfterDropoff>, s: Situation, minSamples: Int): Pool {
    val levels = listOf(
        "zona" to history.filter { it.zone == s.zone },
        "localidade" to history.filter { it.zoneLabel == s.zoneLabel },
        "geral" to history,
    )
    val found = levels.firstOrNull { it.second.size >= minSamples }
    val level = found?.first ?: "sem-dados"
    val items = found?.second ?: emptyList()
    var acc = 0
    val cumulative = IntArray(items.size) { i -> acc += weight(items[i], s); acc }
    return Pool(items, cumulative, level)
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
        val first = buildPool(history, start, opts.minSamples)
        if (first.level == "sem-dados") return Forecast(0, 0, 0, 0, 0.0, 0, 0.0, Evidence("sem-dados", 0))
        val fallbackKm = typicalKm(history)

        val pools = HashMap<String, Pool>()
        fun poolFor(s: Situation) = pools.getOrPut("${s.zone}|${s.zoneLabel}") { buildPool(history, s, opts.minSamples) }

        val totals = ArrayList<Long>(opts.runs)
        val kms = ArrayList<Double>(opts.runs)
        val nets = ArrayList<Long>(opts.runs)
        var quickFirst = 0
        repeat(opts.runs) {
            var t = upfrontMin
            var total = upfrontCents
            var km = upfrontKm
            var s = start
            var firstStep = true
            while (t < horizon) {
                val pool = if (firstStep) first else poolFor(s)
                if (pool.items.isEmpty()) break
                val a = pick(pool, random.next())
                if (firstStep && a.waitMin <= 10) quickFirst++
                firstStep = false
                t += a.waitMin
                if (t >= horizon) break
                val dur = max(1, a.next.durationMin).toDouble()
                // A trip that runs past the horizon counts in proportion to the time inside it.
                val share = min(1.0, (horizon - t) / dur)
                total += a.next.earningsCents * share
                km += opts.emptyKmPerTrip + (a.next.distanceKm ?: fallbackKm) * share
                t += dur
                s = s.copy(zone = a.next.zone ?: s.zone, zoneLabel = a.next.zoneLabel ?: s.zoneLabel)
            }
            totals.add(jsRound(total))
            kms.add(km)
            nets.add(jsRound(total - km * opts.costPerKmCents))
        }
        totals.sort()
        kms.sort()
        nets.sort()
        return Forecast(
            runs = opts.runs,
            p25 = percentile(totals, 0.25),
            p50 = percentile(totals, 0.5),
            p75 = percentile(totals, 0.75),
            km50 = jsRound(percentile(kms, 0.5) * 10) / 10.0,
            net50 = percentile(nets, 0.5),
            pNextWithin10 = quickFirst.toDouble() / opts.runs,
            evidence = Evidence(first.level, first.items.size),
        )
    }

    data class ZoneRank(val zoneLabel: String, val samples: Int, val forecast: Forecast)

    /** Localities with enough history, ranked by the typical net value of the next 2 hours starting there now. */
    fun rankZones(history: List<AfterDropoff>, band: String, day: String, season: String, opts: SimOptions = SimOptions(), minZoneSamples: Int = 15): List<ZoneRank> {
        val counts = LinkedHashMap<String, Int>()
        for (a in history) counts[a.zoneLabel] = (counts[a.zoneLabel] ?: 0) + 1
        return counts.entries
            .filter { it.value >= minZoneSamples }
            .map { (label, n) -> ZoneRank(label, n, forecast(history, Situation("", label, band, day, season), opts = opts)) }
            .sortedWith(compareByDescending<ZoneRank> { it.forecast.net50 }.thenBy { it.zoneLabel })
    }

    /** Taking the offer (earn it, continue from its destination) vs declining (continue from here), on net values. */
    fun adviseOffer(history: List<AfterDropoff>, offer: Offer, current: Situation, opts: SimOptions = SimOptions()): Advice {
        val upfrontKm = (offer.pickupKm ?: 0.0) + (offer.tripKm ?: 0.0)
        val accept = forecast(history, offer.destination, offer.earningsCents.toDouble(), offer.pickupMin + offer.tripMin, upfrontKm, opts)
        val decline = forecast(history, current, 0.0, 0.0, 0.0, opts)
        if (accept.evidence.level == "sem-dados" || decline.evidence.level == "sem-dados") return Advice("sem-dados", accept, decline)
        val gain = accept.net50 - decline.net50
        val margin = max(200.0, decline.net50 * 0.1)
        val light = if (gain >= margin) "verde" else if (gain <= -margin) "vermelho" else "amarelo"
        return Advice(light, accept, decline)
    }
}
