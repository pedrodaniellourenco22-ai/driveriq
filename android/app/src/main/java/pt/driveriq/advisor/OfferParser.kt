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
) {
    /** Identity of the offer on screen, to avoid recomputing while it stays visible. */
    val signature: String get() = "$platform|$earningsCents|$tripMin|$tripKm|$destinationAddress"
}

object OfferParser {
    private val money = Regex("""(?:€\s?(\d{1,3}(?:[.,]\d{2})))|(?:(\d{1,3}(?:[.,]\d{2}))\s?€)""")
    private val rate = Regex("""/\s?(km|min|h)\b|por\s+(km|min)""", RegexOption.IGNORE_CASE)
    private const val NUM = """(\d+(?:[.,]\d+)?)"""
    private const val DUR = """(?:(\d+)\s?h\s?)?(\d+)\s?min"""
    // "4 min (1.3 km)", "15 min · 8,2 km", "1 h 5 min (40 km)"
    private val minThenKm = Regex("""$DUR\.?\s*[(·•,\-–]?\s*$NUM\s?km""", RegexOption.IGNORE_CASE)
    // "1,2 km · 4 min", "8 km • 15 min"
    private val kmThenMin = Regex("""$NUM\s?km\s*[)·•,\-–]?\s*(?:(\d+)\s?h\s?)?(\d+)\s?min""", RegexOption.IGNORE_CASE)
    private val accept = Regex("""\b(aceitar|accept|corresponder|match)\b""", RegexOption.IGNORE_CASE)
    private val tripWord = Regex("""\b(viagem|trip|destino|ride)\b""", RegexOption.IGNORE_CASE)
    private val surgeWords = Regex("""din[aâ]mic|surge|pre[cç]o (elevado|alto)|procura (alta|elevada)""", RegexOption.IGNORE_CASE)
    private val postal = Regex("""\b\d{4}-\d{3}\b""")

    private fun num(s: String) = s.replace(',', '.').toDouble()

    private data class Leg(val min: Double, val km: Double, val text: String)

    private fun pairs(text: String): List<Leg> {
        val out = mutableListOf<Leg>()
        for (m in minThenKm.findAll(text)) {
            val h = m.groupValues[1].toIntOrNull() ?: 0
            out += Leg(h * 60 + m.groupValues[2].toDouble(), num(m.groupValues[3]), text)
        }
        if (out.isEmpty()) {
            for (m in kmThenMin.findAll(text)) {
                val h = m.groupValues[2].toIntOrNull() ?: 0
                out += Leg(h * 60 + m.groupValues[3].toDouble(), num(m.groupValues[1]), text)
            }
        }
        return out
    }

    private fun looksLikeAddress(t: String): Boolean {
        if (t.length < 8 || money.containsMatchIn(t) || Regex("""\d\s?min\b""").containsMatchIn(t)) return false
        return postal.containsMatchIn(t) || (t.contains(',') && t.any { it.isLetter() })
    }

    /** Parses the visible texts (in reading order) of a screen from [platform] ("uber" or "bolt"). */
    fun parse(platform: String, texts: List<String>): ParsedOffer? {
        val clean = texts.map { it.replace(' ', ' ').replace(Regex("[⁨⁩]"), "").trim() }.filter { it.isNotEmpty() }
        val amount = clean.asSequence()
            .filter { !rate.containsMatchIn(it) && !it.contains("gratifica", ignoreCase = true) && !it.contains("portagem", ignoreCase = true) }
            .mapNotNull { money.find(it) }
            .map { m -> (m.groupValues[1].ifEmpty { m.groupValues[2] }) }
            .firstOrNull() ?: return null
        val cents = Math.round(num(amount) * 100).toInt()
        if (cents <= 0 || cents > 50000) return null

        val all = clean.flatMap { pairs(it) }
        val hasAccept = clean.any { accept.containsMatchIn(it) }
        if (all.isEmpty() || (!hasAccept && all.size < 2)) return null

        val (pickup, trip) = when {
            all.size >= 2 -> all[0] to all[1]
            tripWord.containsMatchIn(all[0].text) -> null to all[0]
            else -> all[0] to null
        }
        val addresses = clean.filter { looksLikeAddress(it) }
        return ParsedOffer(
            platform = platform,
            earningsCents = cents,
            pickupMin = pickup?.min,
            pickupKm = pickup?.km,
            tripMin = trip?.min,
            tripKm = trip?.km,
            pickupAddress = if (addresses.size >= 2) addresses.first() else null,
            destinationAddress = addresses.lastOrNull(),
            surge = clean.any { surgeWords.containsMatchIn(it) },
        )
    }
}
