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
        get() = p.getInt("minPerHour", 1500)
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
    /** Goal for the month, in cents of real net (0 = off): the page Ganhos shows how far the month is from it. */
    var monthGoalCents: Int
        get() = p.getInt("monthGoal", 0)
        set(v) = p.edit().putInt("monthGoal", v).apply()
    /** Daily earnings goal in cents (0 = off). */
    var dailyGoalCents: Int
        get() = p.getInt("goal", 0)
        set(v) = p.edit().putInt("goal", v).apply()
    /** Goal for today only ("hoje faço 150"): replaces the usual goal until the day ends; the date is when it was set. */
    var goalTodayCents: Int
        get() = p.getInt("goalToday", 0)
        set(v) = p.edit().putInt("goalToday", v).putString("goalTodayDate", java.time.LocalDate.now(Zones.LISBON).toString()).apply()
    /** The goal that counts now: today's own when one was set today, else the usual one. */
    fun goalCents(): Int = if (p.getString("goalTodayDate", null) == java.time.LocalDate.now(Zones.LISBON).toString() && goalTodayCents > 0) goalTodayCents else dailyGoalCents
    /** Time to be home by ("14:00"; empty = off): an offer that would get the driver home later is warned about. */
    var homeDeadline: String
        get() = p.getString("homeDeadline", "") ?: ""
        set(v) = p.edit().putString("homeDeadline", v).apply()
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
    /** Where each card level sits ("bola", "compacto", "resumido", "completo"): distance from the top of the screen in dp (-1 = automatic, clear of the apps' buttons). */
    fun cardTopDp(level: String): Int = p.getInt("cardTop_$level", -1)
    fun setCardTopDp(level: String, dp: Int) = p.edit().putInt("cardTop_$level", dp).apply()
    /** The width of a card in % of the screen (94 = the usual, edge to edge with a small margin). */
    fun cardWidthPct(level: String): Int = p.getInt("cardWidth_$level", 94)
    fun setCardWidthPct(level: String, pct: Int) = p.edit().putInt("cardWidth_$level", pct).apply()
    /** The side a narrower card sits on: "esquerda", "centro" (default) or "direita". */
    fun cardSide(level: String): String = p.getString("cardSide_$level", "centro") ?: "centro"
    fun setCardSide(level: String, side: String) = p.edit().putString("cardSide_$level", side).apply()
    var overlayEnabled: Boolean
        get() = p.getBoolean("overlay", true)
        set(v) = p.edit().putBoolean("overlay", v).apply()
    /** Turn the GPS on by itself when the Uber or the Bolt come to the screen (for the notice of a better zone). */
    var autoGps: Boolean
        get() = p.getBoolean("autoGps", true)
        set(v) = p.edit().putBoolean("autoGps", v).apply()
    /** Say when parked where another parish is worth driving to (needs the working day's location on). */
    var idleAdvice: Boolean
        get() = p.getBoolean("idleAdvice", true)
        set(v) = p.edit().putBoolean("idleAdvice", v).apply()
    /** What the driver would earn net per month in another job, in cents (the page Ganhos compares each month with it; 0 = off). */
    var jobCents: Int
        get() = p.getInt("jobNet", 140_000)
        set(v) = p.edit().putInt("jobNet", v).apply()
    /** Least share of Uber "Exclusivo" offers to accept to keep the category, in % (0 = off). */
    var exclusiveMinPct: Int
        get() = p.getInt("exclusiveMin", 10)
        set(v) = p.edit().putInt("exclusiveMin", v).apply()
    /** Look an address the model does not know up with the phone's geocoder (Google receives the address text); off = municipality only. */
    var geocoder: Boolean
        get() = p.getBoolean("geocoder", true)
        set(v) = p.edit().putBoolean("geocoder", v).apply()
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
    /** What the offers of the last minutes say (informative, never changes the colour). */
    val flow: Flow? = null,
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
    /** The model files that could not be read (path, time, size): not tried again until one changes. */
    @Volatile private var unreadableKey: String? = null

    fun modelFile(context: Context): File = File(context.getExternalFilesDir(null), MODEL_FILE)

    fun model(context: Context): AdvisorModel? {
        model?.let { return it }
        return synchronized(this) {
            model ?: run {
                val candidates = listOf(modelFile(context), File(context.filesDir, MODEL_FILE))
                    .filter { runCatching { it.canRead() }.getOrDefault(false) }
                    .sortedByDescending { it.lastModified() }
                val key = candidates.joinToString("|") { "${it.path}:${it.lastModified()}:${it.length()}" }
                if (candidates.isEmpty()) {
                    loadError = "Falta o ficheiro do modelo ($MODEL_FILE). Copie-o do PC (ver instruções)."
                    null
                } else if (key == unreadableKey) {
                    null // the same files failed already: not parsed again at every offer
                } else {
                    // The newest first; if it cannot be read, the next one is tried.
                    var parsed: AdvisorModel? = null
                    var failure: String? = null
                    for (f in candidates) {
                        try {
                            parsed = AdvisorModel.parse(f.readText())
                            break
                        } catch (e: Exception) {
                            if (failure == null) failure = "Modelo inválido: ${e.message}"
                        }
                    }
                    if (parsed != null) {
                        model = parsed
                        zones = Zones(parsed.zones)
                        loadError = null
                        unreadableKey = null
                    } else {
                        loadError = failure
                        unreadableKey = key
                    }
                    parsed
                }
            }
        }
    }

    fun reload(context: Context): AdvisorModel? {
        synchronized(this) { model = null; zones = null }
        return model(context)
    }

    fun zones(context: Context): Zones? = model(context)?.let { zones }

    /**
     * A place at street level: its zone (CP4 + concelho) and, when known, point and parish. [candidates] when the street is in SEVERAL
     * parishes (the place is one of them, see [StreetTable]); [source] says how it was found ("cp7", "rua", "freguesia", "numero",
     * "candidatas", "viagem", "ponto", "gps", "geocoder", "concelho").
     */
    data class Located(val zone: Zone, val lat: Double? = null, val lng: Double? = null, val freguesia: String? = null, val candidates: List<ParishCand> = emptyList(), val source: String = "")

    /**
     * A place from a point (a geocoder answer, the GPS): the parish whose outline holds it, else the parish of the nearest known postal code.
     * [cp7]: the postal code of the address, when it has one (its point and parish are then the place's).
     */
    private fun located(m: AdvisorModel, z: Zones, zone: Zone?, lat: Double?, lng: Double?, cp7: PostalPlace?, source: String): Located? {
        val p = cp7 ?: if (lat != null && lng != null) m.places.nearest(lat, lng) else null
        val zz = zone ?: p?.let { z.fromAddress("x, ${it.cp7} ${it.concelho ?: ""}") } ?: return null
        val parish = cp7?.freguesia ?: if (lat != null && lng != null) m.parishAt(lat, lng) ?: p?.freguesia else p?.freguesia
        return Located(zz, lat ?: p?.lat, lng ?: p?.lng, parish, source = source)
    }

    /**
     * Where an address is, from the model alone (no phone, no network): a well-known place (an airport terminal, with its real point),
     * the full postal code of the address (point and parish), the street in the model's table (its parish, or the parishes it may be
     * in, and its point), or only the municipality, from the text rules.
     */
    internal fun locateOffline(m: AdvisorModel, z: Zones, address: String?): Located? {
        // A well-known place named in the address: its real point, even when the address has a postal code
        // ("1700-111" is the airport as a whole, both terminals).
        KnownPlaces.find(address)?.let { spot -> z.fromAddress(address)?.let { zone -> return Located(zone, spot.lat, spot.lng, null, source = "conhecido") } }
        val zone = z.fromAddress(address)
        val known = m.places.fromAddress(address)
        if (known != null) return located(m, z, zone, known.lat, known.lng, known, "cp7")
        // No postal code on the offer: the street, at once and offline.
        if (zone != null) Streets.resolve(m.streetTable, m.parishNames, address, zone.label)?.let { r ->
            val c = r.candidates
            return if (c.size == 1) Located(zone, c[0].lat, c[0].lng, c[0].parish, source = r.how) else Located(zone, null, null, null, candidates = c, source = r.how)
        }
        return zone?.let { Located(it, source = "concelho") }
    }

    /**
     * Where an address is: [locateOffline] first and, when that gives no more than the municipality, the phone geocoder (point; network,
     * so only when [allowNetwork]; answers are kept, see [GeocodeCache]).
     */
    fun locate(context: Context, address: String?, allowNetwork: Boolean = true): Located? {
        val m = model(context) ?: return null
        val z = zones(context) ?: return null
        val offline = locateOffline(m, z, address)
        if (offline != null && offline.source != "concelho") return offline
        if (address.isNullOrBlank()) return offline
        // An address the geocoder answered before: at once and offline (even when asking is off or there is no network now).
        GeocodeCache.get(context, address)?.let { c -> located(m, z, offline?.zone ?: z.fromPostalCode(c.postalCode, c.locality), c.lat, c.lng, null, "geocoder")?.let { return it } }
        if (!allowNetwork || !Prefs(context).geocoder) return offline
        if (Geocoder.isPresent()) {
            try {
                @Suppress("DEPRECATION")
                val a = Geocoder(context, Locale("pt", "PT")).getFromLocationName("$address, Portugal", 1)?.firstOrNull()
                if (a != null) {
                    GeocodeCache.put(context, address, GeocodeStore.Hit(a.latitude, a.longitude, a.postalCode, a.locality))
                    located(m, z, offline?.zone ?: z.fromPostalCode(a.postalCode, a.locality), a.latitude, a.longitude, null, "geocoder")?.let { return it }
                }
            } catch (_: Exception) {
            }
        }
        return offline
    }

    /** A place from a GPS point, from the model alone (no network): the nearest postal code gives the zone, the outlines the parish. */
    fun placeAt(context: Context, lat: Double, lng: Double): Located? {
        val m = model(context) ?: return null
        val z = zones(context) ?: return null
        val near = m.places.nearest(lat, lng) ?: return null
        val zone = z.fromAddress("x, ${near.cp7} ${near.concelho ?: ""}") ?: return null
        return Located(zone, lat, lng, m.parishAt(lat, lng) ?: near.freguesia, source = "gps")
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
            Located(zone, loc.latitude, loc.longitude, m.parishAt(loc.latitude, loc.longitude) ?: near?.freguesia, source = "gps")
        } catch (e: Exception) {
            null
        }
    }

    internal fun situation(l: Located?, now: java.time.ZonedDateTime = java.time.ZonedDateTime.now(Zones.LISBON)): Situation =
        Zones.situation(l?.zone ?: Zone("?", "?", "?"), now).copy(lat = l?.lat, lng = l?.lng, freguesia = l?.freguesia, freguesias = l?.candidates?.map { it.parish }.orEmpty())

    /**
     * A destination in several parishes, narrowed by the length of the trip: a parish farther from where the trip starts than the trip is
     * long is ruled out (the road is never shorter than the straight line). If one is left, that is the place.
     */
    internal fun narrowByTrip(dest: Located?, offer: ParsedOffer, pickup: Located?, here: Located?): Located? {
        if (dest == null || dest.candidates.size < 2) return dest
        // From the pickup when it is a known point (the trip is at most tripKm long from there); else from the driver, up to pickupKm away from it.
        val fromPickup = pickup != null && pickup.lat != null && pickup.lng != null
        val from = if (fromPickup) pickup else here
        val reach = offer.tripKm?.let { it + if (fromPickup) 0.0 else (offer.pickupKm ?: 0.0) }
        val kept = StreetTable.filterByTrip(dest.candidates, from?.lat, from?.lng, reach)
        return if (kept.size == 1) dest.copy(lat = kept[0].lat, lng = kept[0].lng, freguesia = kept[0].parish, candidates = emptyList(), source = "viagem") else dest.copy(candidates = kept)
    }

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
        val found = locate(context, offer.destinationAddress, net)
        // Where the driver is: the GPS first; else the pickup (it is close by); else central Lisbon.
        // A test offer typed in the app uses the place typed there.
        val typed = if (offer.platform == "teste") locate(context, offer.pickupAddress, net) else null
        val here = typed ?: currentPlace(context, net) ?: locate(context, offer.pickupAddress, net) ?: zones(context)?.fromAddress("x, 1100-001 Lisboa")?.let { Located(it) }
        val dest = narrowByTrip(found, offer, if (found != null && found.candidates.size > 1) locate(context, offer.pickupAddress, false) else null, here)
        val day = DayMeter.today(context, prefs.dayMode)
        val opts = SimOptions(costPerKmCents = cost, emptyKmPerTrip = m.emptyKmPerTrip, waitFactor = day.waitFactor, waitedMin = (IdleWatcher.idleMinutes() ?: 0).let { if (it > MAX_WAITED_MIN) 0 else it }.toDouble(), runs = if (fast) 1000 else 2000, acceptRadiusKm = KnownPlaces.find(offer.destinationAddress)?.radiusKm)
        val pickupMin = offer.pickupMin ?: estimatePickupMin(offer.pickupKm)
        val tripMin = offer.tripMin ?: estimateTripMin(offer.tripKm)
        val asOffer = Offer(
            earningsCents = offer.earningsCents,
            pickupMin = pickupMin,
            tripMin = tripMin,
            destination = situation(dest),
            pickupKm = offer.pickupKm,
            tripKm = offer.tripKm,
            returnTollCents = offer.tollCents,
        )
        val started = System.currentTimeMillis()
        var advice = Advisor.adviseOffer(m.after, asOffer, situation(here), opts)
        // Close to the line between two colours, the draw of the simulation could tip it: more runs (same seed) before the card is
        // drawn, so the colour is settled when it first appears. Only while the first pass was quick, to keep the card fast.
        if (fast && System.currentTimeMillis() - started <= NEAR_EDGE_BUDGET_MS && nearColourEdge(advice)) {
            advice = Advisor.adviseOffer(m.after, asOffer, situation(here), opts.copy(runs = EXTRA_RUNS))
        }
        val arrival = java.time.LocalTime.now(Zones.LISBON).plusMinutes(Math.round(pickupMin + tripMin))
        val nowMs = System.currentTimeMillis()
        val flow = FlowMeter.read(DayMeter.seen(context), offer, nowMs, m.normalMinPerKm(Zones.timeBand(java.time.LocalTime.now(Zones.LISBON).hour)))
        val base = AdviceView(offer, advice, dest, here, cost, pickupMin + tripMin, arrival, day, flow = flow)
        val earned = TodayEarnings.today(context)
        val now = java.time.LocalTime.now(Zones.LISBON)
        val guard = if (offer.exclusive && offer.platform == "uber" && prefs.exclusiveMinPct > 0) ExclusiveGuard.of(DecisionLog.load(context), prefs.exclusiveMinPct) else null
        val verdict = Rules.apply(base, rules(context, prefs), now.hour * 60 + now.minute, earned, offer.surge, guard)
        return base.copy(verdict = verdict, earnedTodayCents = earned, goalCents = prefs.goalCents(), big = prefs.bigTripCents > 0 && offer.earningsCents >= prefs.bigTripCents)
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
        val deadline = Regex("""^(\d{1,2})[:h](\d{2})$""").find(prefs.homeDeadline.trim())?.let { it.groupValues[1].toInt() * 60 + it.groupValues[2].toInt() }
        val minPerKm = model(context)?.normalMinPerKm(Zones.timeBand(java.time.LocalTime.now(Zones.LISBON).hour)) ?: 2.0
        return DriverRules(prefs.minPerKmCents, prefs.minPerHourCents, home, from, prefs.goalCents(), deadline, minPerKm)
    }

    /** Without a pickup time on screen (Uber sometimes leaves it blank): about 2 min per km, at least 3 min; 5 min without a distance. */
    fun estimatePickupMin(km: Double?): Double = if (km == null) 5.0 else maxOf(3.0, km * 2.0)

    /** Without a trip time on screen: about 2.2 min per km in the city (from the history), at least 8 min. */
    private fun estimateTripMin(km: Double?): Double = if (km == null) 20.0 else maxOf(8.0, km * 2.2)

    /** Longer than this parked is a break, not a wait: not counted as time already waited. */
    const val MAX_WAITED_MIN = 40

    /** Simulation runs of the second pass for an offer on the edge of a colour. */
    const val EXTRA_RUNS = 3000
    /** The second pass only runs if the first took at most this long (ms). */
    const val NEAR_EDGE_BUDGET_MS = 120L

    /** True when the gain is within 1 euro of a colour limit (the margin of the advisor, in either direction). */
    fun nearColourEdge(a: Advice): Boolean {
        if (a.light == "sem-dados") return false
        val gain = a.accept.net50 - a.decline.net50
        val margin = maxOf(Advisor.MIN_MARGIN_CENTS, a.decline.net50 * 0.1)
        // Green asks for more when the return is uncertain or the history thin (as in the advisor).
        var green = if (a.stuckRisk) maxOf(Advisor.STUCK_GREEN_MARGIN_CENTS, margin) else margin
        if (a.thinData) green = maxOf(green, maxOf(THIN_GREEN_MARGIN_CENTS, margin * 2))
        return Math.abs(gain - green) < 100 || Math.abs(gain + margin) < 100
    }

    /** Milliseconds from the offer appearing to the card, kept on the phone to check the speed. */
    fun logTiming(context: Context, ms: Long) {
        runCatching { File(context.filesDir, "timings.txt").appendText("$ms\n") }
    }

    /** One line per offer: ms reading the screen, ms working out the advice, ms in all (to find where the time goes). */
    fun logPhases(context: Context, readMs: Long, adviseMs: Long, totalMs: Long) {
        runCatching { File(context.filesDir, "phases.txt").appendText("$readMs $adviseMs $totalMs\n") }
    }

    /** Median of each phase over the last 200 offers: reading, advice, total; null when there are none yet. */
    fun phases(context: Context): Triple<Long, Long, Long>? {
        val f = File(context.filesDir, "phases.txt")
        if (!f.exists()) return null
        val rows = f.readLines().takeLast(200).mapNotNull { l -> l.trim().split(' ').mapNotNull { it.toLongOrNull() }.takeIf { it.size == 3 } }
        if (rows.isEmpty()) return null
        fun med(i: Int) = rows.map { it[i] }.sorted().let { it[it.size / 2] }
        return Triple(med(0), med(1), med(2))
    }

    /** A throw-away advice for a made-up offer, so the first real one is not slower (class loading, caches). */
    fun warmUp(context: Context) {
        runCatching {
            advise(context, ParsedOffer("teste", 900, 4.0, 1.0, 15.0, 6.0, "Rua Augusta 10, Lisboa", "Avenida da Liberdade 50, Lisboa"), fast = true)
        }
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
    fun saveCapture(context: Context, platform: String, texts: List<String>, parsed: ParsedOffer?, layout: org.json.JSONObject? = null, unreadable: Boolean = false) {
        try {
            val dir = File(context.getExternalFilesDir(null), "captures").apply { mkdirs() }
            val day = java.time.LocalDate.now(Zones.LISBON).toString()
            val line = org.json.JSONObject()
                .put("at", java.time.ZonedDateTime.now(Zones.LISBON).toString())
                .put("platform", platform)
                .put("parsed", parsed?.let { org.json.JSONObject().put("cents", it.earningsCents).put("pickupMin", it.pickupMin).put("pickupKm", it.pickupKm).put("tripMin", it.tripMin).put("tripKm", it.tripKm).put("pickup", it.pickupAddress).put("dest", it.destinationAddress) })
                .put("layout", layout)
                .put("unreadable", unreadable)
                .put("texts", org.json.JSONArray(texts))
            File(dir, "capturas-$day.jsonl").appendText(line.toString() + "\n")
        } catch (_: Exception) {
        }
    }
}
