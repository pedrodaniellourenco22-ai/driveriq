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
    /** Minimums in cents (0 = off); defaults are the driver's 10% worst trips. */
    var minPerKmCents: Int
        get() = p.getInt("minPerKm", 43)
        set(v) = p.edit().putInt("minPerKm", v).apply()
    var minPerHourCents: Int
        get() = p.getInt("minPerHour", 1280)
        set(v) = p.edit().putInt("minPerHour", v).apply()
    /** Home (address or postal code) and the time the way home starts ("18:30"; empty = off). */
    var homeAddress: String
        get() = p.getString("home", "2840 Seixal") ?: ""
        set(v) = p.edit().putString("home", v).apply()
    var homeFrom: String
        get() = p.getString("homeFrom", "") ?: ""
        set(v) = p.edit().putString("homeFrom", v).apply()
    /** "Regresso a casa" switch: off, the way home never counts. On from the start for drivers who had set a time. */
    var homeReturn: Boolean
        get() = p.getBoolean("homeReturn", homeFrom.isNotBlank())
        set(v) = p.edit().putBoolean("homeReturn", v).apply()
    /** Daily earnings goal in cents (0 = off). */
    var dailyGoalCents: Int
        get() = p.getInt("goal", 0)
        set(v) = p.edit().putInt("goal", v).apply()
    /** A trip paying this much or more (cents) gets its own loud alert; 0 = off. */
    var bigTripCents: Int
        get() = p.getInt("bigTrip", 3000)
        set(v) = p.edit().putInt("bigTrip", v).apply()
    var vibrate: Boolean
        get() = p.getBoolean("vibrate", true)
        set(v) = p.edit().putBoolean("vibrate", v).apply()
    var sound: Boolean
        get() = p.getBoolean("sound", true)
        set(v) = p.edit().putBoolean("sound", v).apply()
    /** Master switch: off = no reading, no card, no sound (the daily advice still comes). */
    var enabled: Boolean
        get() = p.getBoolean("enabled", true)
        set(v) = p.edit().putBoolean("enabled", v).apply()
    /** Time of the daily advice notification ("06:00"). */
    var planTime: String
        get() = p.getString("planTime", "06:00") ?: "06:00"
        set(v) = p.edit().putString("planTime", v).apply()
    /** How much the card shows: "completo", "resumido", "compacto" (default: fits any free strip) or "bola" (just the coloured dot). */
    var cardLevel: String
        get() = p.getString("cardLevel", "compacto") ?: "compacto"
        set(v) = p.edit().putString("cardLevel", v).apply()
    /** Where the dot sits at the top: "esquerda", "centro" (default) or "direita". */
    var dotPosition: String
        get() = p.getString("dotPosition", "centro") ?: "centro"
        set(v) = p.edit().putString("dotPosition", v).apply()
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
    /** The verdict after the driver's own rules (minimums, way home, goal), with its remarks. */
    val verdict: Verdict? = null,
    /** Earnings today (both apps) and the goal, in cents, when known. */
    val earnedTodayCents: Int? = null,
    val goalCents: Int = 0,
    /** The other platform's offer seen just before, to compare. */
    val other: OtherOffer? = null,
    /** A big trip (at or above the amount set in the rules): shown in purple instead of the verdict colour. */
    val big: Boolean = false,
)

/** An offer from the other platform seen a moment ago: its platform and gain over staying. */
data class OtherOffer(val platform: String, val gainCents: Long, val light: String = "amarelo")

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
     * then the phone geocoder (point; network, so only when [allowNetwork]), then the text rules (area only).
     */
    fun locate(context: Context, address: String?, allowNetwork: Boolean = true): Located? {
        val m = model(context) ?: return null
        val z = zones(context) ?: return null
        // A well-known place named in the address (an airport terminal): its real point, even when the address has a postal code.
        KnownPlaces.find(address)?.let { spot -> z.fromAddress(address)?.let { zone -> return Located(zone, spot.lat, spot.lng, null) } }
        val known = m.places.fromAddress(address)
        if (known != null) return located(z, m.places, z.fromAddress(address), known.lat, known.lng, known)
        // A well-known place named without postal code (the airport): its real point.
        // (checked before the postal code: "1700-111" is the airport as a whole, both terminals)
        // A street the history knows for sure (no postal code on the offer): its parish and point, at once and offline.
        val zone = z.fromAddress(address)
        if (zone != null) Streets.place(m.streets, m.streetsByNumber, address, zone.label)?.let { h -> return Located(zone, h.lat, h.lng, h.freguesia) }
        if (allowNetwork && !address.isNullOrBlank() && Geocoder.isPresent()) {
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
    fun currentPlace(context: Context, allowNetwork: Boolean = true): Located? {
        val m = model(context) ?: return null
        val z = zones(context) ?: return null
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val loc = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
                .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
                .maxByOrNull { it.time } ?: return null
            if (System.currentTimeMillis() - loc.time > 15 * 60_000) return null
            val near = m.places.nearest(loc.latitude, loc.longitude)
            val zone = near?.let { z.fromAddress("x, ${it.cp7} ${it.concelho ?: ""}") } ?: if (!allowNetwork) return null else run {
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

    /**
     * Full advice for an offer read on screen. Runs the simulation: call off the main thread.
     * [fast]: no network (places come from the model's postal codes and the text) and 1000 runs, so the
     * card shows in a fraction of a second; a slower pass can refine an unknown destination.
     */
    fun advise(context: Context, offer: ParsedOffer, fast: Boolean = false): AdviceView? {
        val m = model(context) ?: return null
        val prefs = Prefs(context)
        val cost = prefs.costPerKmCents.takeIf { it >= 0 } ?: m.defaultCostPerKmCents
        val net = !fast
        val dest = locate(context, offer.destinationAddress, net)
        // Where the driver is: the GPS first; else the pickup (it is close by); else central Lisbon.
        // A test offer typed in the app uses the place typed there.
        val typed = if (offer.platform == "teste") locate(context, offer.pickupAddress, net) else null
        val here = typed ?: currentPlace(context, net) ?: locate(context, offer.pickupAddress, net) ?: zones(context)?.fromAddress("x, 1100-001 Lisboa")?.let { Located(it) }
        val day = DayMeter.today(context, prefs.dayMode)
        val opts = SimOptions(costPerKmCents = cost, emptyKmPerTrip = m.emptyKmPerTrip, waitFactor = day.waitFactor, runs = if (fast) 1000 else 2000, acceptRadiusKm = KnownPlaces.find(offer.destinationAddress)?.radiusKm)
        val pickupMin = offer.pickupMin ?: estimatePickupMin(offer.pickupKm)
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
                returnTollCents = offer.tollCents,
            ),
            situation(here),
            opts,
        )
        val arrival = java.time.LocalTime.now(Zones.LISBON).plusMinutes(Math.round(pickupMin + tripMin))
        val base = AdviceView(offer, advice, dest, here, cost, pickupMin + tripMin, arrival, day)
        val earned = TodayEarnings.today(context)
        val now = java.time.LocalTime.now(Zones.LISBON)
        val verdict = Rules.apply(base, rules(context, prefs), now.hour * 60 + now.minute, earned, offer.surge)
        return base.copy(verdict = verdict, earnedTodayCents = earned, goalCents = prefs.dailyGoalCents, big = prefs.bigTripCents > 0 && offer.earningsCents >= prefs.bigTripCents)
    }

    @Volatile private var homeCache: Pair<String, Located?>? = null

    /** Home from an address or just a postal code area ("2840 Seixal": centre of the known codes there). */
    private fun locateHome(context: Context, address: String): Located? {
        if (address.isBlank()) return null
        val found = locate(context, if (address.contains(',')) address else "x, $address")
        if (found?.lat != null) return found
        val cp4 = Regex("""\b(\d{4})\b""").find(address)?.groupValues?.get(1) ?: return found
        val inArea = model(context)?.places?.all()?.filter { it.cp7.startsWith("$cp4-") }.orEmpty()
        if (inArea.isEmpty()) return found
        val zone = found?.zone ?: zones(context)?.fromAddress("x, ${inArea[0].cp7} ${inArea[0].concelho ?: ""}") ?: return found
        return Located(zone, inArea.map { it.lat }.average(), inArea.map { it.lng }.average(), null)
    }

    /** The driver's rules from the settings (home is looked up once per address). */
    fun rules(context: Context, prefs: Prefs = Prefs(context)): DriverRules {
        val address = prefs.homeAddress.trim()
        val home = homeCache?.takeIf { it.first == address }?.second ?: locateHome(context, address).also { homeCache = address to it }
        val from = if (!prefs.homeReturn) null else Regex("""^(\d{1,2})[:h](\d{2})$""").find(prefs.homeFrom.trim())?.let { it.groupValues[1].toInt() * 60 + it.groupValues[2].toInt() }
        return DriverRules(prefs.minPerKmCents, prefs.minPerHourCents, home, from, prefs.dailyGoalCents)
    }

    /** Without a pickup time on screen (Uber sometimes leaves it blank): about 2 min per km, at least 3 min; 5 min without a distance. */
    fun estimatePickupMin(km: Double?): Double = if (km == null) 5.0 else maxOf(3.0, km * 2.0)

    /** Without a trip time on screen: about 2.2 min per km in the city (from the history), at least 8 min. */
    private fun estimateTripMin(km: Double?): Double = if (km == null) 20.0 else maxOf(8.0, km * 2.2)

    /** Milliseconds from the offer appearing to the card, kept on the phone to check the speed. */
    fun logTiming(context: Context, ms: Long) {
        runCatching { File(context.filesDir, "timings.txt").appendText("$ms\n") }
    }

    /** Median and 90th percentile of the last 200 timings, or null when there are none yet. */
    fun timings(context: Context): Pair<Long, Long>? {
        val f = File(context.filesDir, "timings.txt")
        if (!f.exists()) return null
        val xs = f.readLines().mapNotNull { it.trim().toLongOrNull() }.takeLast(200).sorted()
        return if (xs.isEmpty()) null else xs[xs.size / 2] to xs[(xs.size * 9) / 10]
    }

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
