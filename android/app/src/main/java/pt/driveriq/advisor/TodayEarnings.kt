package pt.driveriq.advisor

import android.content.Context
import java.time.LocalDate

/**
 * Today's earnings as the driver apps show them on their home screens ("Ganhos de hoje" and the
 * amount next to it), kept per platform and day on the phone. PROVISIONAL like the offer reader:
 * the labels will be checked against captured screens.
 */
object TodayEarnings {
    private val label = Regex("""^(ganhos( de)? hoje|hoje|today|earnings today)$""", RegexOption.IGNORE_CASE)
    private val money = Regex("""(\d{1,4}(?:[.,]\d{2}))\s?€|€\s?(\d{1,4}(?:[.,]\d{2}))""")

    /** The amount right after an "earnings today" label, in cents, if the screen shows one. */
    fun parse(texts: List<String>): Int? {
        val i = texts.indexOfFirst { label.matches(it.trim()) }
        if (i < 0) return null
        for (t in texts.drop(i + 1).take(3)) {
            val m = money.find(t) ?: continue
            return Math.round(m.groupValues[1].ifEmpty { m.groupValues[2] }.replace(',', '.').toDouble() * 100).toInt()
        }
        return null
    }

    private fun key(platform: String, day: LocalDate) = "earn_${platform}_$day"

    fun remember(context: Context, platform: String, cents: Int, day: LocalDate = LocalDate.now(Zones.LISBON)) {
        context.getSharedPreferences("driveriq", Context.MODE_PRIVATE).edit().putInt(key(platform, day), cents).apply()
    }

    /** Uber + Bolt today, or null when neither home screen has been read today. */
    fun today(context: Context, day: LocalDate = LocalDate.now(Zones.LISBON)): Int? {
        val p = context.getSharedPreferences("driveriq", Context.MODE_PRIVATE)
        val values = listOf("uber", "bolt").mapNotNull { k -> if (p.contains(key(k, day))) p.getInt(key(k, day), 0) else null }
        return if (values.isEmpty()) null else values.sum()
    }
}
