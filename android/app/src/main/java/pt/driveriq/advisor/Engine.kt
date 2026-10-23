package pt.driveriq.advisor

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.location.LocationManager
import java.io.File
import java.util.Locale

/** Settings kept on the phone. */
class Prefs(context: Context) {
    private val p = context.getSharedPreferences("driveriq", Context.MODE_PRIVATE)
    var captureMode: Boolean
        get() = p.getBoolean("capture", true)
        set(v) = p.edit().putBoolean("capture", v).apply()
    /** Cost per km in cents; negative means "use the model default". */
    var costPerKmCents: Double
        get() = p.getFloat("costPerKm", -1f).toDouble()
        set(v) = p.edit().putFloat("costPerKm", v.toFloat()).apply()
    /** "auto" (read the day from the offers) or a manual "fraco" / "normal" / "forte". */
    var dayMode: String
        get() = p.getString("dayMode", "auto") ?: "auto"
        set(v) = p.edit().putString("dayMode", v).apply()
    var overlayEnabled: Boolean
        get() = p.getBoolean("overlay", true)
        set(v) = p.edit().putBoolean("overlay", v).apply()
}

/** What the card shows for one offer. [offerMin] = minutes to pick up and drive; [arrival] = Lisbon time of arrival. */
data class AdviceView(
    val offer: ParsedOffer,
    val advice: Advice,
    val destination: Engine.Located?,
    val current: Engine.Located?,
    val costPerKmCents: Double,
    val offerMin: Double,
    val arrival: java.time.LocalTime,
    /** How today is going (offers per hour and €/km against the usual). */
    val day: DayView? = null,
)

/** Loads the model copied from the PC and turns a parsed offer into advice. */
object Engine {
    const val MODEL_FILE = "advisor-model.json"

    @Volatile private var model: AdvisorModel? = null
    @Volatile private var zones: Zones? = null
    @Volatile var loadError: String? = null
        private set

    fun modelFile(context: Context): File = File(context.getExternalFilesDir(null), MODEL_FILE)

    fun model(context: Context): AdvisorModel? {
        model?.let { return it }
        return synchronized(this) {
            model ?: run {
                val candidates = listOf(modelFile(context), File(context.filesDir, MODEL_FILE))
                val f = candidates.filter { runCatching { it.canRead() }.getOrDefault(false) }.maxByOrNull { it.lastModified() }
                if (f == null) {
                    loadError = "Falta o ficheiro do modelo ($MODEL_FILE). Copie-o do PC (ver instruções)."
                    null
                } else {
                    try {
                        AdvisorModel.parse(f.readText()).also {
                            model = it
                            zones = Zones(it.zones)
                            loadError = null
                        }
                    } catch (e: Exception) {
                        loadError = "Modelo inválido: ${e.message}"
                        null
                    }
                }
            }
        }
    }

    fun reload(context: Context): AdvisorModel? {
        synchronized(this) { model = null; zones = null }
        return model(context)
    }

    fun zones(context: Context): Zones? = model(context)?.let { zones }

    /** Zone of an address: rules on the text first, the phone's geocoder as a fallback. */
    /** A place at street level: its zone (CP4 + concelho) and, when known, point and parish. */
    data class Located(val zone: Zone, val lat: Double? = null, val lng: Double? = null, val freguesia: String? = null)

    private fun located(z: Zones, places: PlaceIndex, zone: Zone?, lat: Double?, lng: Double?, cp7: PostalPlace?): Located? {
        val p = cp7 ?: if (lat != null && lng != null) places.nearest(lat, lng) else null
        val zz = zone ?: p?.let { z.fromAddress("x, ${it.cp7} ${it.concelho ?: ""}") } ?: return null
        return Located(zz, lat ?: p?.lat, lng ?: p?.lng, p?.freguesia)
    }

    /**
     * Where an address is: its full postal code in the trip history first (centroid and parish),
     * then the phone geocoder (point), then the text rules (area only).
     */
    fun locate(context: Context, address: String?): Located? {
        val m = model(context) ?: return null
        val z = zones(context) ?: return null
        val known = m.places.fromAddress(address)
        if (known != null) return located(z, m.places, z.fromAddress(address), known.lat, known.lng, known)
        if (!address.isNullOrBlank() && Geocoder.isPresent()) {
            try {
                @Suppress("DEPRECATION")
                val a = Geocoder(context, Locale("pt", "PT")).getFromLocationName("$address, Portugal", 1)?.firstOrNull()
                if (a != null) return located(z, m.places, z.fromAddress(address) ?: z.fromPostalCode(a.postalCode, a.locality), a.latitude, a.longitude, null)
            } catch (_: Exception) {
            }
        }
        return z.fromAddress(address)?.let { Located(it) }
    }

    /** Where the driver is now, from the last known location (needs the location permission). */
    @SuppressLint("MissingPermission")
    fun currentPlace(context: Context): Located? {
        val m = model(context) ?: return null
        val z = zones(context) ?: return null
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val loc = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
                .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
                .maxByOrNull { it.time } ?: return null
            if (System.currentTimeMillis() - loc.time > 15 * 60_000) return null
            val near = m.places.nearest(loc.latitude, loc.longitude)
            val zone = near?.let { z.fromAddress("x, ${it.cp7} ${it.concelho ?: ""}") } ?: run {
                @Suppress("DEPRECATION")
                val a = Geocoder(context, Locale("pt", "PT")).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull()
                a?.let { z.fromPostalCode(it.postalCode, it.locality) }
            } ?: return null
            Located(zone, loc.latitude, loc.longitude, near?.freguesia)
        } catch (e: Exception) {
            null
        }
    }

    private fun situation(l: Located?): Situation =
        Zones.situation(l?.zone ?: Zone("?", "?", "?")).copy(lat = l?.lat, lng = l?.lng, freguesia = l?.freguesia)

    /** Full advice for an offer read on screen. Runs the simulation: call off the main thread. */
    fun advise(context: Context, offer: ParsedOffer): AdviceView? {
        val m = model(context) ?: return null
        val prefs = Prefs(context)
        val cost = prefs.costPerKmCents.takeIf { it >= 0 } ?: m.defaultCostPerKmCents
        val dest = locate(context, offer.destinationAddress)
        // Where the driver is: the GPS first; else the pickup (it is close by); else central Lisbon.
        // A test offer typed in the app uses the place typed there.
        val typed = if (offer.platform == "teste") locate(context, offer.pickupAddress) else null
        val here = typed ?: currentPlace(context) ?: locate(context, offer.pickupAddress) ?: zones(context)?.fromAddress("x, 1100-001 Lisboa")?.let { Located(it) }
        val day = DayMeter.today(context, prefs.dayMode)
        val opts = SimOptions(costPerKmCents = cost, emptyKmPerTrip = m.emptyKmPerTrip, waitFactor = day.waitFactor)
        val pickupMin = offer.pickupMin ?: 5.0
        val tripMin = offer.tripMin ?: estimateTripMin(offer.tripKm)
        val advice = Advisor.adviseOffer(
            m.after,
            Offer(
                earningsCents = offer.earningsCents,
                pickupMin = pickupMin,
                tripMin = tripMin,
                destination = situation(dest),
                pickupKm = offer.pickupKm,
                tripKm = offer.tripKm,
            ),
            situation(here),
            opts,
        )
        val arrival = java.time.LocalTime.now(Zones.LISBON).plusMinutes(Math.round(pickupMin + tripMin))
        return AdviceView(offer, advice, dest, here, cost, pickupMin + tripMin, arrival, day)
    }

    /** Without a trip time on screen: about 2.2 min per km in the city (from the history), at least 8 min. */
    private fun estimateTripMin(km: Double?): Double = if (km == null) 20.0 else maxOf(8.0, km * 2.2)

    fun eur(cents: Long): String = String.format(Locale("pt", "PT"), "%.2f €", cents / 100.0)

    /** One line per capture, so real offer screens can be studied later (adb pull). */
    fun saveCapture(context: Context, platform: String, texts: List<String>, parsed: ParsedOffer?) {
        try {
            val dir = File(context.getExternalFilesDir(null), "captures").apply { mkdirs() }
            val day = java.time.LocalDate.now(Zones.LISBON).toString()
            val line = org.json.JSONObject()
                .put("at", java.time.ZonedDateTime.now(Zones.LISBON).toString())
                .put("platform", platform)
                .put("parsed", parsed?.let { org.json.JSONObject().put("cents", it.earningsCents).put("pickupMin", it.pickupMin).put("pickupKm", it.pickupKm).put("tripMin", it.tripMin).put("tripKm", it.tripKm).put("pickup", it.pickupAddress).put("dest", it.destinationAddress) })
                .put("texts", org.json.JSONArray(texts))
            File(dir, "capturas-$day.jsonl").appendText(line.toString() + "\n")
        } catch (_: Exception) {
        }
    }
}
