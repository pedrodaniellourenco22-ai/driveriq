package pt.driveriq.advisor

/** One parish a street may be in, with the mean point of the street's postal codes there (null when they lie far apart). */
data class ParishCand(val parish: String, val lat: Double?, val lng: Double?)

/** A stretch of a street by door numbers (parity "P" even, "I" odd, "A" all) with the point of its postal code. */
data class StreetStretch(val parity: String, val from: Int, val to: Int, val parish: String, val lat: Double, val lng: Double)

data class StreetEntry(val whole: ParishCand? = null, val set: List<ParishCand> = emptyList(), val stretches: List<StreetStretch> = emptyList())

/** [how]: "numero", "rua", "freguesia" or "candidatas" (see domain/advisor/streettable.ts). */
data class StreetResolved(val how: String, val candidates: List<ParishCand>)

/**
 * Where a street is, as the model keeps it: a street name (with its municipality) maps to a compact text decoded when it is
 * needed. Same answers as streettable.ts (street-golden.json is checked on both sides).
 */
object StreetTable {
    const val MAX_POINT_SPREAD_KM = 0.6
    const val MAX_SET = 6
    const val TRIP_SLACK_KM = 0.6

    private fun num(s: String): Double? = if (s.isEmpty()) null else s.toDouble()

    fun decode(text: String, parishes: List<String>): StreetEntry {
        var whole: ParishCand? = null
        var set = emptyList<ParishCand>()
        var stretches = emptyList<StreetStretch>()
        fun one(s: String): ParishCand {
            val f = s.split(':')
            return ParishCand(parishes[f[0].toInt()], num(f.getOrElse(1) { "" }), num(f.getOrElse(2) { "" }))
        }
        for (part in text.split('#')) {
            if (part.length < 2) continue
            val body = part.substring(2)
            when (part[0]) {
                'W' -> whole = one(body)
                'S' -> set = body.split(';').map { one(it) }
                'N' -> stretches = body.split(';').map { x ->
                    val f = x.split(':')
                    StreetStretch(f[0], f[1].toInt(), f[2].toInt(), parishes[f[3].toInt()], f[4].toDouble(), f[5].toDouble())
                }
            }
        }
        return StreetEntry(whole, set, stretches)
    }

    /** What the street says about where an address is, given its door number (null when it has none). */
    fun resolve(e: StreetEntry, number: Int?): StreetResolved? {
        if (number != null && e.stretches.isNotEmpty()) {
            val hits = e.stretches.filter { number >= it.from && number <= it.to && (it.parity == "A" || (it.parity == "P") == (number % 2 == 0)) }
            if (hits.isNotEmpty()) {
                val byParish = LinkedHashMap<String, MutableList<StreetStretch>>()
                for (h in hits) byParish.getOrPut(h.parish) { mutableListOf() }.add(h)
                val cands = ArrayList<ParishCand>()
                for ((parish, hs) in byParish) {
                    var spread = 0.0
                    for (i in hs.indices) for (j in i + 1 until hs.size) spread = maxOf(spread, Places.distanceKm(hs[i].lat, hs[i].lng, hs[j].lat, hs[j].lng))
                    val close = spread <= MAX_POINT_SPREAD_KM
                    cands += ParishCand(parish, if (close) hs.sumOf { it.lat } / hs.size else null, if (close) hs.sumOf { it.lng } / hs.size else null)
                }
                return StreetResolved(if (cands.size == 1) "numero" else "candidatas", cands.take(MAX_SET))
            }
        }
        e.whole?.let { return StreetResolved(if (it.lat != null) "rua" else "freguesia", listOf(it)) }
        if (e.set.isNotEmpty()) return StreetResolved("candidatas", e.set)
        return null
    }

    /**
     * Rules out the parishes that are farther from [fromLat]/[fromLng] (where the driver picks up) than the trip is long: the
     * road is never shorter than the straight line. Parishes with no point stay. If everything would go, nothing does.
     */
    fun filterByTrip(cands: List<ParishCand>, fromLat: Double?, fromLng: Double?, tripKm: Double?): List<ParishCand> {
        if (cands.size < 2 || fromLat == null || fromLng == null || tripKm == null) return cands
        val kept = cands.filter { it.lat == null || it.lng == null || Places.distanceKm(fromLat, fromLng, it.lat, it.lng) <= tripKm + TRIP_SLACK_KM }
        return kept.ifEmpty { cands }
    }
}
