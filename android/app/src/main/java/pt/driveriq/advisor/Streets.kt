package pt.driveriq.advisor

import java.text.Normalizer
import java.util.Locale

/**
 * Finds where a street is when an offer shows its name but no full postal code ("Rua Correia Teles 36,
 * Lisboa"). The PC works out where every street of the municipalities the driver works in is (the CTT list of postal
 * codes plus the point of each one, see scripts/ctt-table.ts) and puts it in the model; here only the street name is put
 * in the same form and looked up. [normalizeStreet] and [parseStreet] must give exactly what the TypeScript
 * copy gives (StreetsTest checks the same examples).
 */
object Streets {
    private val cp7 = Regex("""\b(\d{4}-\d{3})\b""")
    private val country = Regex("^(PT|PRT|Portugal)$", RegexOption.IGNORE_CASE)
    private val postalStart = Regex("""^\d{4}\b""")
    private val trailingNumber = Regex("""\b(\d{1,4})\s*[A-Za-z]?\s*$""")

    private val abbreviations = mapOf(
        "r" to "rua", "av" to "avenida", "avd" to "avenida", "tv" to "travessa", "trav" to "travessa", "pc" to "praca", "pca" to "praca", "pr" to "praca",
        "lg" to "largo", "est" to "estrada", "estr" to "estrada", "al" to "alameda", "cc" to "calcada", "calc" to "calcada", "bc" to "beco",
        "urb" to "urbanizacao", "qta" to "quinta", "dr" to "doutor", "dra" to "doutora", "eng" to "engenheiro", "prof" to "professor",
        "gen" to "general", "cap" to "capitao", "cmdt" to "comandante", "alm" to "almirante", "mal" to "marechal", "cel" to "coronel",
        "ten" to "tenente", "pe" to "padre", "sto" to "santo", "sta" to "santa", "sr" to "senhor", "sra" to "senhora", "s" to "sao", "nsra" to "nossa senhora",
        "vc" to "visconde", "cde" to "conde", "dom" to "dom", "d" to "dom", "ex" to "ex", "cmte" to "comandante", "maj" to "major", "tte" to "tenente",
        // as Bolt writes them
        "pct" to "praceta", "az" to "azinhaga", "br" to "bairro", "imp" to "impasse", "ccnh" to "caminho", "cpo" to "campo", "pto" to "patio",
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
        // The door number ("36", "36A") is cut off before the name is put in its fixed form.
        val num = trailingNumber.find(first)
        val street = normalizeStreet(if (num != null) first.substring(0, num.range.first) else first)
        if (street.split(' ').size < 2 || street.length < 8) return null
        return Parsed(street, num?.groupValues?.get(1)?.toInt())
    }

    /**
     * Where an address is, from the model's street table: the entry of its street (decoded when needed) and its door number.
     * Null when the street is not in the table. See [StreetTable.resolve] for what comes back.
     */
    fun resolve(table: Map<String, String>, parishes: List<String>, address: String?, concelho: String?): StreetResolved? {
        val parsed = parseStreet(address) ?: return null
        val text = table["${parsed.street}|${normalizeConcelho(concelho)}"] ?: return null
        return StreetTable.resolve(StreetTable.decode(text, parishes), parsed.number)
    }

    /** The key under which the model's table stores a street: its words and its municipality. */
    fun key(address: String?, concelho: String?): String? = parseStreet(address)?.let { "${it.street}|${normalizeConcelho(concelho)}" }
}
