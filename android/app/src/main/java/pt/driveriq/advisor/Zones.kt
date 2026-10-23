package pt.driveriq.advisor

import java.time.ZoneId
import java.time.ZonedDateTime

// Kotlin copy of app/domain/advisor/zones.ts and concelhos.ts (tables come from the model file).

data class Zone(val cp4: String, val label: String, val locality: String)

class Zones(private val tables: ZoneTables) {
    private val cpFull = Regex("""\b(\d{4})-\d{3}\b""")
    private val cpShort = Regex("""\b(\d{4})\s+([A-Za-zÀ-ÿ][^,]*)""")
    // "Portugal" as some Bolt addresses write it, in the passenger's language.
    private val country = Regex("^(PT|PRT|Portugal|Portugália|Portugalia|Portogallo|Португалија|Португалия|Портуґалія|Португалія|פורטוגל|葡萄牙|ポルトガル)$", RegexOption.IGNORE_CASE)
    private val lisbon = Regex("^(Lisbonne|Lisbon|Lissabon)$", RegexOption.IGNORE_CASE)

    fun concelhoFromCp4(cp4: String): String? {
        tables.overrides[cp4]?.let { return it }
        val n = cp4.toIntOrNull() ?: return null
        return tables.cp4Ranges.firstOrNull { n >= it.first && n <= it.second }?.third
    }

    fun concelhoFromName(name: String): String? = tables.nameAliases[name.trim().lowercase()]

    /** Same rules as zoneFromAddress in zones.ts. */
    fun fromAddress(address: String?): Zone? {
        if (address.isNullOrEmpty()) return null
        val parts = address.split(",").map { it.trim() }.filter { it.isNotEmpty() && !country.matches(it) }

        var cp4: String? = null
        var locality: String? = null
        val full = cpFull.find(address)
        if (full != null) {
            cp4 = full.groupValues[1]
            val after = address.substring(full.range.last + 1).split(",")[0].trim()
            val before = address.substring(0, full.range.first).split(",").last().trim()
            locality = if (after.isNotEmpty() && !country.matches(after)) after else before
        } else {
            val short = parts.firstNotNullOfOrNull { cpShort.find(it) }
            if (short != null) {
                cp4 = short.groupValues[1]
                locality = short.groupValues[2]
            } else if (parts.size >= 2) {
                locality = parts.last()
            }
        }
        if (locality.isNullOrEmpty() && cp4 == null) return null

        val loc = (if (!locality.isNullOrEmpty()) locality else cp4 ?: "").replace(lisbon, "Lisboa").trim()
        val concelho = cp4?.let { concelhoFromCp4(it) } ?: concelhoFromName(loc)
        return Zone(cp4 ?: "nome:$loc", concelho ?: loc, loc)
    }

    /** A zone from a postal code read by the phone's geocoder ("1600-226"). */
    fun fromPostalCode(postal: String?, locality: String?): Zone? {
        val cp4 = postal?.let { Regex("""^(\d{4})""").find(it.trim())?.groupValues?.get(1) } ?: return locality?.let { fromAddress("x, $it") }
        val label = concelhoFromCp4(cp4) ?: locality ?: cp4
        return Zone(cp4, label, locality ?: label)
    }

    companion object {
        val LISBON: ZoneId = ZoneId.of("Europe/Lisbon")

        fun timeBand(hour: Int): String = when {
            hour < 6 -> "madrugada"
            hour < 11 -> "manha"
            hour < 14 -> "almoco"
            hour < 17 -> "tarde"
            hour < 20 -> "final-tarde"
            else -> "noite"
        }

        /** 0 = Sunday … 6 = Saturday. */
        fun dayType(weekday: Int): String = if (weekday == 0 || weekday == 6) "fim-de-semana" else "util"

        fun season(month: Int, day: Int): String = when {
            (month == 12 && day >= 20) || (month == 1 && day <= 6) -> "natal"
            month == 7 || month == 8 || (month == 9 && day <= 15) || (month == 6 && day >= 20) -> "verao"
            else -> "escolar"
        }

        /** The situation "now" (Lisbon time) in a zone. */
        fun situation(zone: Zone, now: ZonedDateTime = ZonedDateTime.now(LISBON)): Situation {
            val t = now.withZoneSameInstant(LISBON)
            val weekday = t.dayOfWeek.value % 7
            return Situation(zone.cp4, zone.label, timeBand(t.hour), dayType(weekday), season(t.monthValue, t.dayOfMonth), t.hour * 60 + t.minute, weekday, t.monthValue)
        }
    }
}
