package pt.driveriq.advisor

// Reads a trip offer from the texts on the Uber Driver / Bolt Driver screen.
//
// PROVISIONAL: the exact offer layouts were not available when this was written, so the
// rules are deliberately loose (amount in €, "min"/"km" pairs, address-like lines) and
// every screen can be saved in capture mode to tune them with real examples.

data class ParsedOffer(
    val platform: String,
    val earningsCents: Int,
    val pickupMin: Double?,
    val pickupKm: Double?,
    val tripMin: Double?,
    val tripKm: Double?,
    val pickupAddress: String?,
    val destinationAddress: String?,
    /** The offer shows dynamic pricing ("Tarifa dinâmica", surge). */
    val surge: Boolean = false,
    /** The toll the offer shows ("Portagem • 2,20 €", Bolt), in cents. */
    val tollCents: Int? = null,
    /** The "Exclusivo" tag (Uber): counts towards keeping the driver's category. */
    val exclusive: Boolean = false,
) {
    /** Identity of the offer on screen, to avoid recomputing while it stays visible. */
    val signature: String get() = "$platform|$earningsCents|$tripMin|$tripKm|$destinationAddress"
}

object OfferParser {
    private val money = Regex("""(?:€\s?(\d{1,3}(?:[.,]\d{2})))|(?:(\d{1,3}(?:[.,]\d{2}))\s?€)""")
    private val rate = Regex("""/\s?(km|min|h)\b|por\s+(km|min)""", RegexOption.IGNORE_CASE)
    private const val NUM = """(\d+(?:[.,]\d+)?)"""
    // "?" is how Uber sometimes shows a duration it did not fill in ("$(duration) min (20 km)").
    private const val DUR = """(?:(\d+)\s?h\s?)?(\d+|\?)\s?min"""
    // "4 min (1.3 km)", "15 min · 8,2 km", "1 h 5 min (40 km)"
    private val minThenKm = Regex("""$DUR\.?\s*[(·•,\-–]?\s*$NUM\s?km""", RegexOption.IGNORE_CASE)
    // "1,2 km · 4 min", "8 km • 15 min"
    private val kmThenMin = Regex("""$NUM\s?km\s*[)·•,\-–]?\s*(?:(\d+)\s?h\s?)?(\d+)\s?min""", RegexOption.IGNORE_CASE)
    private val accept = Regex("""\b(aceitar|accept|selecionar|select|corresponder|match)\b""", RegexOption.IGNORE_CASE)
    private val tripWord = Regex("""\b(viagem|trip|destino|ride)\b""", RegexOption.IGNORE_CASE)
    private val exclusiveWord = Regex("""^\s*exclusiv[oa]\s*$|^\s*exclusive\s*$""", RegexOption.IGNORE_CASE)
    private val surgeWords = Regex("""din[aâ]mic|surge|pre[cç]o (elevado|alto)|procura (alta|elevada)|high demand""", RegexOption.IGNORE_CASE)
    // "Portagem • 2,20 €" (pt) and "Toll Fee • €3.20" (en)
    private val tollWord = Regex("""portagem|\btoll\b""", RegexOption.IGNORE_CASE)
    private val todayWords = Regex("""^(hoje|today|esta semana)\b""", RegexOption.IGNORE_CASE)
    private val breakdownWords = Regex("""inclu[ií]d|b[oó]nus|regalia|recolha|dedu[cç]""", RegexOption.IGNORE_CASE)
    private val postal = Regex("""\b\d{4}-\d{3}\b""")

    private fun num(s: String) = s.replace(',', '.').toDouble()

    /** [min] is NaN when the screen does not say how long the leg takes. */
    private data class Leg(val min: Double, val km: Double, val text: String)

    private val minutesWord = Regex("""\bminutos?\b""", RegexOption.IGNORE_CASE)
    private val doubledMin = Regex("""\bmin\s+min\b""", RegexOption.IGNORE_CASE)
    private val doubledKm = Regex("""\bkm\s+km\b""", RegexOption.IGNORE_CASE)

    /** Uber's wording varies: "22 minutos min (21.7 km km)" and "$(duration) min" mean "22 min (21.7 km)" and "? min". */
    private fun tidy(t: String) = t.replace("$(duration)", "?").replace(minutesWord, "min").replace(doubledMin, "min").replace(doubledKm, "km")

    private fun pairs(text: String): List<Leg> {
        val out = mutableListOf<Leg>()
        for (m in minThenKm.findAll(text)) {
            val h = m.groupValues[1].toIntOrNull() ?: 0
            val minutes = m.groupValues[2].toDoubleOrNull()?.let { h * 60 + it } ?: Double.NaN
            out += Leg(minutes, num(m.groupValues[3]), text)
        }
        if (out.isEmpty()) {
            for (m in kmThenMin.findAll(text)) {
                val h = m.groupValues[2].toIntOrNull() ?: 0
                out += Leg(h * 60 + m.groupValues[3].toDouble(), num(m.groupValues[1]), text)
            }
        }
        return out
    }

    /** A bare place name ("Lisboa", "Algés"): letters only, short, not a button. */
    private fun looksLikeLocality(t: String): Boolean =
        t.length in 3..40 && t.all { it.isLetter() || it == ' ' || it == '-' || it == '\'' } && !accept.containsMatchIn(t) && !tripWord.containsMatchIn(t)

    private fun looksLikeAddress(t: String): Boolean {
        if (t.length < 8 || money.containsMatchIn(t) || Regex("""\d\s?min\b""").containsMatchIn(t)) return false
        return postal.containsMatchIn(t) || (t.contains(',') && t.any { it.isLetter() })
    }

    /** Parses the visible texts (in reading order) of a screen from [platform] ("uber" or "bolt"). */
    fun parse(platform: String, texts: List<String>): ParsedOffer? {
        val clean = texts.map { it.replace(' ', ' ').replace(' ', ' ').replace('\u00a0', ' ').replace(Regex("[\u2068\u2069]"), "").trim() }.map { tidy(it) }.filter { it.isNotEmpty() }
        // The offer's price is the amount just above the first "min (km)" line. Amounts elsewhere on the
        // screen are not the offer: today's earnings bubble ("Hoje") and the breakdowns under the price
        // ("+1,03 € incluídos para recolha", "10% Regalia Pro incluída").
        val moneyLines = clean.withIndex()
            .filter { (i, t) -> !rate.containsMatchIn(t) && !t.contains("gratifica", ignoreCase = true) && !tollWord.containsMatchIn(t) && !todayWords.containsMatchIn(clean.getOrNull(i + 1) ?: "") && !t.startsWith("+") && !breakdownWords.containsMatchIn(t) }
            .mapNotNull { (i, t) -> money.find(t)?.let { m -> i to m.groupValues[1].ifEmpty { m.groupValues[2] } } }
        val firstLeg = clean.indices.firstOrNull { pairs(clean[it]).isNotEmpty() }
        val price = moneyLines.lastOrNull { firstLeg != null && it.first < firstLeg } ?: moneyLines.firstOrNull()
        val amount = price?.second ?: return null
        val cents = Math.round(num(amount) * 100).toInt()
        if (cents <= 0 || cents > 50000) return null

        // The pickup and trip legs are the ones under the price. A route bubble on the map ("4.5 km · 9 min", Bolt)
        // sits above it and would be taken for the pickup, so legs above the price are only used if there are none below.
        val below = clean.withIndex().filter { (i, _) -> i > price.first }.flatMap { (_, t) -> pairs(t) }
        val all = below.ifEmpty { clean.flatMap { pairs(it) } }
        val hasAccept = clean.any { accept.containsMatchIn(it) }
        if (all.isEmpty() || (!hasAccept && all.size < 2)) return null

        val (pickup, trip) = when {
            all.size >= 2 -> all[0] to all[1]
            tripWord.containsMatchIn(all[0].text) -> null to all[0]
            else -> all[0] to null
        }
        val addresses = clean.filter { looksLikeAddress(it) }
        // Uber shows only the place name under each leg ("8 min (4.5 km) de distância" / "Lisboa"):
        // take the line after each leg as the locality of the pickup and of the destination.
        val localities = clean.indices.filter { pairs(clean[it]).isNotEmpty() }.mapNotNull { i -> clean.getOrNull(i + 1)?.takeIf { looksLikeLocality(it) }?.let { "x, $it" } }
        val pickupAddress = if (addresses.size >= 2) addresses.first() else if (addresses.isEmpty() && localities.size >= 2) localities.first() else null
        val destinationAddress = addresses.lastOrNull() ?: localities.takeIf { it.size >= 2 }?.last()
        return ParsedOffer(
            platform = platform,
            earningsCents = cents,
            pickupMin = pickup?.min?.takeIf { !it.isNaN() },
            pickupKm = pickup?.km,
            tripMin = trip?.min?.takeIf { !it.isNaN() },
            tripKm = trip?.km,
            pickupAddress = pickupAddress,
            destinationAddress = destinationAddress,
            surge = clean.any { surgeWords.containsMatchIn(it) },
            exclusive = clean.any { exclusiveWord.containsMatchIn(it) },
            tollCents = clean.firstOrNull { tollWord.containsMatchIn(it) }?.let { t -> money.find(t) }?.let { m -> Math.round(num(m.groupValues[1].ifEmpty { m.groupValues[2] }) * 100).toInt() },
        )
    }
}
