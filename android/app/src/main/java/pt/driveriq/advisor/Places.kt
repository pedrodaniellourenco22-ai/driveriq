package pt.driveriq.advisor

import kotlin.math.sqrt

// Kotlin copy of app/domain/advisor/places.ts.

data class PostalPlace(val cp7: String, val lat: Double, val lng: Double, val freguesia: String?, val concelho: String?)

object Places {
    /** Central Lisbon (Marquês de Pombal) and the distance from it beyond which a place is "far" (as in places.ts). */
    private const val CENTRE_LAT = 38.7253
    private const val CENTRE_LNG = -9.15
    private const val FAR_KM = 30.0

    fun isFar(lat: Double, lng: Double): Boolean = distanceKm(lat, lng, CENTRE_LAT, CENTRE_LNG) > FAR_KM

    /** Flat-earth distance in km scaled for Lisbon's latitude; same arithmetic as distanceKm() in places.ts. */
    fun distanceKm(aLat: Double, aLng: Double, bLat: Double, bLng: Double): Double {
        val dy = aLat - bLat
        val dx = (aLng - bLng) * 0.7804
        return 111.2 * sqrt(dx * dx + dy * dy)
    }
}

/** Places by postal code and by proximity. */
class PlaceIndex(places: List<PostalPlace>) {
    private val byCode = LinkedHashMap<String, PostalPlace>().apply { for (p in places) put(p.cp7, p) }
    private val cp7 = Regex("""\b(\d{4}-\d{3})\b""")

    val size: Int get() = byCode.size

    fun all(): Collection<PostalPlace> = byCode.values

    fun fromAddress(address: String?): PostalPlace? = address?.let { cp7.find(it) }?.let { byCode[it.groupValues[1]] }

    fun nearest(lat: Double, lng: Double, maxKm: Double = 1.5): PostalPlace? {
        var best: PostalPlace? = null
        var bestKm = maxKm
        for (q in byCode.values) {
            val d = Places.distanceKm(lat, lng, q.lat, q.lng)
            if (d <= bestKm) {
                best = q
                bestKm = d
            }
        }
        return best
    }
}
