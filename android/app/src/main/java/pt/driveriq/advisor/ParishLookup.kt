package pt.driveriq.advisor

/**
 * Which parish a point is in, from the parish outlines the model carries (simplified to about 45 m by scripts/export-advisor-model.ts:
 * right 99.8% of the time against the parish of the postal code). Where two outlines overlap the smaller one wins. Null when the point
 * is in none (the sea, the river, a gap between simplified outlines): the caller then goes by the nearest postal code.
 */
class ParishLookup(outlines: List<Outline>) {
    private class Ring(val outline: Outline, val pts: DoubleArray, val minLat: Double, val maxLat: Double, val minLng: Double, val maxLng: Double) {
        val area: Double get() = (maxLat - minLat) * (maxLng - minLng)
    }

    private val rings: List<Ring> = outlines.flatMap { o ->
        o.rings.filter { it.size >= 6 }.map { r ->
            var minLat = Double.MAX_VALUE
            var maxLat = -Double.MAX_VALUE
            var minLng = Double.MAX_VALUE
            var maxLng = -Double.MAX_VALUE
            for (i in r.indices step 2) {
                minLat = minOf(minLat, r[i])
                maxLat = maxOf(maxLat, r[i])
                minLng = minOf(minLng, r[i + 1])
                maxLng = maxOf(maxLng, r[i + 1])
            }
            Ring(o, r, minLat, maxLat, minLng, maxLng)
        }
    }

    fun at(lat: Double, lng: Double): Outline? {
        var best: Ring? = null
        for (r in rings) {
            if (lat < r.minLat || lat > r.maxLat || lng < r.minLng || lng > r.maxLng) continue
            if (inside(r.pts, lat, lng) && (best == null || r.area < best.area)) best = r
        }
        return best?.outline
    }

    companion object {
        /** Even-odd ray casting over a ring stored as lat, lng, lat, lng, … */
        fun inside(pts: DoubleArray, lat: Double, lng: Double): Boolean {
            var inside = false
            val n = pts.size / 2
            var j = n - 1
            for (i in 0 until n) {
                val yi = pts[2 * i]
                val xi = pts[2 * i + 1]
                val yj = pts[2 * j]
                val xj = pts[2 * j + 1]
                if ((yi > lat) != (yj > lat) && lng < (xj - xi) * (lat - yi) / (yj - yi) + xi) inside = !inside
                j = i
            }
            return inside
        }
    }
}
