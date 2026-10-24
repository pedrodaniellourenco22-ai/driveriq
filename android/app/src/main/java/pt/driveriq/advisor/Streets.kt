package pt.driveriq.advisor

import java.text.Normalizer
import java.util.Locale

/** A street placed for sure: its parish and a point. */
/** [lat]/[lng] are null when only the parish is certain (the postal codes of the street lie far apart). */
data class StreetHit(val freguesia: String, val lat: Double?, val lng: Double?)

/** A stretch of a street by door numbers (parity "P" even, "I" odd, "A" all) with its point and parish. */
data class Stretch(val parity: String, val from: Int, val to: Int, val lat: Double, val lng: Double, val freguesia: String)

/**
 * Finds where a street is when an offer shows its name but no full postal code ("Rua Correia Teles 36,
 * Lisboa"). The PC works out, from the driver's history, which streets can be placed for sure (see
 * domain/advisor/streets.ts) and puts them in the model; here only the street name is put in the
 * same form and looked up. [normalizeStreet] and [parseStreet] must give exactly what the TypeScript
 * copy gives (StreetsTest checks the same examples).
 */
object Streets {
    private val cp7 = Regex("""\b(\d{4}-\d{3})\b""")
    private val country = Regex("^(PT|PRT|Portugal)$", RegexOption.IGNORE_CASE)
    private val postalStart = Regex("""^\d{4}\b""")
    private val trailingNumber = Regex("""\b(\d{1,4})\s*$""")

    private val abbreviations = mapOf(
        "r" to "rua", "av" to "avenida", "avd" to "avenida", "tv" to "travessa", "trav" to "travessa", "pc" to "praca", "pca" to "praca", "pr" to "praca",
        "lg" to "largo", "est" to "estrada", "estr" to "estrada", "al" to "alameda", "cc" to "calcada", "calc" to "calcada", "bc" to "beco",
        "urb" to "urbanizacao", "qta" to "quinta", "dr" to "doutor", "dra" to "doutora", "eng" to "engenheiro", "prof" to "professor",
        "gen" to "general", "cap" to "capitao", "cmdt" to "comandante", "alm" to "almirante", "mal" to "marechal", "cel" to "coronel",
        "ten" to "tenente", "pe" to "padre", "sto" to "santo", "sta" to "santa", "sr" to "senhor", "sra" to "senhora", "s" to "sao", "nsra" to "nossa senhora",
        "vc" to "visconde", "cde" to "conde", "dom" to "dom", "d" to "dom", "ex" to "ex", "cmte" to "comandante", "maj" to "major", "tte" to "tenente",
    )
    private val stopwords = setOf("de", "da", "do", "das", "dos", "e", "a", "o", "as", "os")
    private val noise = setOf("n", "no", "lote", "lt", "bloco", "bl", "lj", "loja", "piso", "andar", "esq", "dto", "rc", "fraccao", "fr", "ap", "apt")
    private val marks = Regex("\\p{M}")
    private val nonAlnum = Regex("[^a-z0-9]+")
    private val quinta = Regex("""\bq\.\s?ta\b""")

    private fun strip(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(marks, "").lowercase(Locale.ROOT)

    /** The words that identify a street, in a fixed form: "R. Dr. Júlio de Matos 12" → "rua doutor julio matos". */
    fun normalizeStreet(raw: String): String {
        val out = ArrayList<String>()
        for (w in strip(raw).replace(quinta, "qta").replace(nonAlnum, " ").trim().split(' ').filter { it.isNotEmpty() }) {
            if (w.all { it.isDigit() }) continue
            if (w in noise || w in stopwords) continue
            out += abbreviations[w] ?: w
        }
        return out.joinToString(" ")
    }

    fun normalizeConcelho(raw: String?): String = strip(raw ?: "").replace(nonAlnum, " ").trim()

    data class Parsed(val street: String, val number: Int?)

    /** The street part of an address: its first part, if it is not a postal code or a country, with its number. */
    fun parseStreet(address: String?): Parsed? {
        if (address == null) return null
        val first = address.split(',').map { it.trim() }.firstOrNull { it.isNotEmpty() && !country.matches(it) } ?: return null
        if (cp7.containsMatchIn(first) || postalStart.containsMatchIn(first)) return null
        val street = normalizeStreet(first)
        if (street.split(' ').size < 2 || street.length < 8) return null
        return Parsed(street, trailingNumber.find(first)?.groupValues?.get(1)?.toInt())
    }

    /**
     * Where an address is, from the model's tables: its street as a whole, or its door number in a stretch of a street that
     * crosses parishes. Null when neither says.
     */
    fun place(streets: Map<String, StreetHit>, byNumber: Map<String, List<Stretch>>, address: String?, concelho: String?): StreetHit? {
        val parsed = parseStreet(address) ?: return null
        val key = "${parsed.street}|${normalizeConcelho(concelho)}"
        streets[key]?.let { return it }
        val n = parsed.number ?: return null
        val hit = byNumber[key]?.filter { n >= it.from && n <= it.to && (it.parity == "A" || (it.parity == "P") == (n % 2 == 0)) }.orEmpty()
        if (hit.isEmpty() || hit.map { it.lat to it.lng }.toSet().size != 1) return null
        return StreetHit(hit[0].freguesia, hit[0].lat, hit[0].lng)
    }

    /** The key under which the model's table stores a street: its words and its municipality. */
    fun key(address: String?, concelho: String?): String? = parseStreet(address)?.let { "${it.street}|${normalizeConcelho(concelho)}" }
}
