package pt.driveriq.advisor

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.ZonedDateTime
import kotlin.math.max
import kotlin.math.min

enum class DayLevel { FORTE, NORMAL, FRACO, A_APRENDER }

/**
 * How today is going, for the card, and the factor applied to waits in the advisor. [payKm] and
 * [payHour] are what the apps pay today (€/km, €/h of the offers) relative to the usual, when known.
 */
data class DayView(
    val level: DayLevel,
    val label: String,
    val detail: String,
    val waitFactor: Double,
    val payKm: Double? = null,
    val payHour: Double? = null,
)

/**
 * Reads the day from the offers seen on the phone: offers per hour in the last hour and their €/km,
 * against the driver's usual at the same time of day on the same kind of day (learned from earlier
 * days on this phone; at least [MIN_DAYS] of them). A slow day stretches the expected waits (staying
 * put is worth less, so a long well-paid trip turns green more easily); a busy day shortens them.
 * Offers are kept only on the phone (files/offers.jsonl).
 */
object DayMeter {
    const val MIN_DAYS = 3
    private const val FILE = "offers.jsonl"

    data class Seen(val at: Long, val platform: String, val cents: Int, val km: Double?, val min: Double?)

    @Volatile private var cache: List<Seen> = emptyList()
    @Volatile private var cacheSize = -1L

    private fun file(context: Context) = File(context.filesDir, FILE)

    /** Remembers one offer (called once per distinct offer on screen). */
    fun record(context: Context, offer: ParsedOffer, at: Long = System.currentTimeMillis()) {
        val km = listOfNotNull(offer.tripKm, offer.pickupKm).takeIf { it.isNotEmpty() }?.sum()
        val min = listOfNotNull(offer.tripMin, offer.pickupMin).takeIf { it.isNotEmpty() }?.sum()
        val line = JSONObject().put("at", at).put("p", offer.platform).put("c", offer.earningsCents).put("km", km).put("min", min)
        runCatching { file(context).appendText(line.toString() + "\n") }
    }

    /** Every offer seen so far on this phone. */
    fun seen(context: Context): List<Seen> = load(context)

    private fun load(context: Context): List<Seen> {
        val f = file(context)
        if (!f.exists()) return emptyList()
        if (f.length() == cacheSize) return cache
        val list = f.readLines().mapNotNull { l ->
            runCatching {
                val o = JSONObject(l)
                Seen(o.getLong("at"), o.optString("p"), o.getInt("c"), if (o.isNull("km")) null else o.getDouble("km"), if (o.isNull("min")) null else o.getDouble("min"))
            }.getOrNull()
        }
        cache = list
        cacheSize = f.length()
        return list
    }

    private fun perKm(list: List<Seen>): Double? {
        val withKm = list.filter { it.km != null && it.km > 0 }
        return if (withKm.isEmpty()) null else withKm.sumOf { it.cents / 100.0 } / withKm.sumOf { it.km!! }
    }

    private fun perHour(list: List<Seen>): Double? {
        val withMin = list.filter { it.min != null && it.min > 0 }
        return if (withMin.isEmpty()) null else withMin.sumOf { it.cents / 100.0 } / (withMin.sumOf { it.min!! } / 60)
    }

    private fun ratio(today: Double?, usual: Double?) = if (today != null && usual != null && usual > 0) today / usual else null

    private fun median(xs: List<Double>) = xs.sorted().let { it[it.size / 2] }

    private fun eurKm(x: Double?) = x?.let { String.format("%.2f €/km", it).replace('.', ',') } ?: "—"

    /** Today's reading at [now]; [mode] is "auto", or a manual "fraco" / "normal" / "forte". */
    fun today(context: Context, mode: String, now: ZonedDateTime = ZonedDateTime.now(Zones.LISBON)): DayView =
        read(if (mode == "auto") load(context) else emptyList(), mode, now)

    /** The reading itself, from the offers seen so far. */
    fun read(all: List<Seen>, mode: String, now: ZonedDateTime): DayView {
        when (mode) {
            "fraco" -> return DayView(DayLevel.FRACO, "Dia fraco", "escolhido por ti · esperas 1,5× mais longas", 1.5)
            "forte" -> return DayView(DayLevel.FORTE, "Dia forte", "escolhido por ti · esperas mais curtas", 0.75)
            "normal" -> return DayView(DayLevel.NORMAL, "Dia normal", "escolhido por ti", 1.0)
        }
        val zone = Zones.LISBON
        val day = { s: Seen -> Instant.ofEpochMilli(s.at).atZone(zone).toLocalDate() }
        val today = now.toLocalDate()
        val nowMs = now.toInstant().toEpochMilli()

        // Today: offers per hour over the last hour (or since the first offer today, if more recent).
        val todays = all.filter { day(it) == today && it.at <= nowMs }
        val first = todays.minOfOrNull { it.at }
        val windowMin = if (first == null) 0.0 else min(60.0, (nowMs - first) / 60000.0)
        if (windowMin < 20) {
            return DayView(DayLevel.A_APRENDER, "Ainda cedo", "${todays.size} propostas hoje · a ler o dia", 1.0)
        }
        val recent = todays.filter { it.at >= nowMs - (windowMin * 60000).toLong() }
        val rate = recent.size / windowMin * 60

        // The usual: the same clock window on earlier days of the same kind, when the driver was active then.
        val kind = Zones.dayType(now.dayOfWeek.value % 7)
        val startOfWindow = now.toLocalTime().minusMinutes(60)
        val usual = all.groupBy(day)
            .filterKeys { it != today && it.isAfter(today.minusDays(43)) && Zones.dayType(it.dayOfWeek.value % 7) == kind }
            .mapNotNull { (d, offers) ->
                val from = d.atTime(startOfWindow).atZone(zone).toInstant().toEpochMilli()
                val to = d.atTime(now.toLocalTime()).atZone(zone).toInstant().toEpochMilli()
                // Active that day around this time: offers seen before and after the window.
                if (offers.none { it.at <= from + 15 * 60000 } || offers.none { it.at >= to - 15 * 60000 }) null
                else offers.filter { it.at in from..to }
            }
        val km = perKm(recent)
        // The window of the last hour crosses midnight until 01:00: the days are cut at midnight, so it cannot be compared.
        if (now.toLocalTime().isBefore(java.time.LocalTime.of(1, 0))) {
            return DayView(DayLevel.A_APRENDER, "A aprender", "${rate.toInt()} propostas/h · ${eurKm(km)} · depois da 1h compara", 1.0)
        }
        if (usual.size < MIN_DAYS) {
            return DayView(DayLevel.A_APRENDER, "A aprender", "${rate.toInt()} propostas/h · ${eurKm(km)} · faltam ${MIN_DAYS - usual.size} dias para comparar", 1.0)
        }
        val base = max(0.5, median(usual.map { it.size.toDouble() }))
        val baseKm = perKm(usual.flatten())
        val r = rate / base
        val level = if (r >= 1.25) DayLevel.FORTE else if (r <= 0.75) DayLevel.FRACO else DayLevel.NORMAL
        val label = when (level) {
            DayLevel.FORTE -> "Dia forte"
            DayLevel.FRACO -> "Dia fraco"
            else -> "Dia normal"
        }
        val detail = "${rate.toInt()} propostas/h (normal ${base.toInt()}) · ${eurKm(km)} (normal ${eurKm(baseKm).removeSuffix(" €/km")})"
        // What the apps pay: the offers of the last 2 hours against the usual window.
        val pay = todays.filter { it.at >= nowMs - 2 * 3600_000 }
        return DayView(level, label, detail, (1 / r).coerceIn(0.6, 2.0), ratio(perKm(pay), baseKm), ratio(perHour(pay), perHour(usual.flatten())))
    }
}
