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
    var overlayEnabled: Boolean
        get() = p.getBoolean("overlay", true)
        set(v) = p.edit().putBoolean("overlay", v).apply()
}

/** What the card shows for one offer. */
data class AdviceView(val offer: ParsedOffer, val advice: Advice, val destination: Zone?, val current: Zone?, val costPerKmCents: Double)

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
    fun zoneOf(context: Context, address: String?): Zone? {
        val z = zones(context) ?: return null
        z.fromAddress(address)?.let { return it }
        if (address.isNullOrBlank() || !Geocoder.isPresent()) return null
        return try {
            @Suppress("DEPRECATION")
            val a = Geocoder(context, Locale("pt", "PT")).getFromLocationName("$address, Portugal", 1)?.firstOrNull() ?: return null
            z.fromPostalCode(a.postalCode, a.locality)
        } catch (e: Exception) {
            null
        }
    }

    /** Where the driver is now, from the last known location (needs the location permission). */
    @SuppressLint("MissingPermission")
    fun currentZone(context: Context): Zone? {
        val z = zones(context) ?: return null
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val loc = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
                .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
                .maxByOrNull { it.time } ?: return null
            if (System.currentTimeMillis() - loc.time > 15 * 60_000) return null
            @Suppress("DEPRECATION")
            val a = Geocoder(context, Locale("pt", "PT")).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull() ?: return null
            z.fromPostalCode(a.postalCode, a.locality)
        } catch (e: Exception) {
            null
        }
    }

    /** Full advice for an offer read on screen. Runs the simulation: call off the main thread. */
    fun advise(context: Context, offer: ParsedOffer): AdviceView? {
        val m = model(context) ?: return null
        val prefs = Prefs(context)
        val cost = prefs.costPerKmCents.takeIf { it >= 0 } ?: m.defaultCostPerKmCents
        val dest = zoneOf(context, offer.destinationAddress)
        // The pickup is close to the driver, so it is the best guess of "here"; then the GPS.
        val here = zoneOf(context, offer.pickupAddress) ?: currentZone(context) ?: zones(context)?.fromAddress("x, 1100-001 Lisboa")
        val destSituation = Zones.situation(dest ?: Zone("?", "?", "?"))
        val hereSituation = Zones.situation(here ?: Zone("?", "?", "?"))
        val opts = SimOptions(costPerKmCents = cost, emptyKmPerTrip = m.emptyKmPerTrip)
        val advice = Advisor.adviseOffer(
            m.after,
            Offer(
                earningsCents = offer.earningsCents,
                pickupMin = offer.pickupMin ?: 5.0,
                tripMin = offer.tripMin ?: estimateTripMin(offer.tripKm),
                destination = destSituation,
                pickupKm = offer.pickupKm,
                tripKm = offer.tripKm,
            ),
            hereSituation,
            opts,
        )
        return AdviceView(offer, advice, dest, here, cost)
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
