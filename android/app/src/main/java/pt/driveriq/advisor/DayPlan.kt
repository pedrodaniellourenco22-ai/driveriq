package pt.driveriq.advisor

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * The advice for the day as a short route: from hour to hour, the locality (and the parish in it)
 * where the next hour pays most net of km costs on this weekday and month, from the driver's history
 * — the same measure as "Onde rende mais agora". The day starts where the driver starts (Lisboa), and
 * it only moves on when another place is clearly better: by 5%+ and enough, over the next two hours,
 * to pay the empty km of getting there — so the plan does not jump around. Between places it says whether trips usually take
 * you there (accept trips that way) or you have to go; outside Lisbon, how often the next trip
 * brings you back. Lunch is kept at the weakest time of the day.
 */
object DayPlan {
    /** One stretch of the day: [from]–[to] in minutes after midnight. */
    data class Block(val from: Int, val to: Int, val zone: String, val parish: String?, val netPerHourCents: Long, val note: String?, val lunch: Boolean = false)

    data class Plan(val title: String, val blocks: List<Block>, val goalCents: Int = 0) {
        private fun hhmm(m: Int) = String.format("%02d:%02d", m / 60, m % 60)

        /** Short lines for the notification and the app, easy to read in the morning. */
        fun text(): String = buildString {
            if (blocks.none { !it.lunch }) {
                append("Ainda não há histórico suficiente para este dia.")
                return@buildString
            }
            for ((i, b) in blocks.withIndex()) {
                if (i > 0) append("\n")
                append("${hhmm(b.from)}–${hhmm(b.to)}  ")
                if (b.lunch) {
                    append("Almoço (hora mais fraca)")
                    continue
                }
                append(b.zone + (b.parish?.let { " ($it)" } ?: ""))
                append(" · ~${(b.netPerHourCents / 100.0).roundToInt()} €/h líq.")
                b.note?.let { append(" · $it") }
            }
        }

        /** The title with the goal, if any. */
        fun heading(): String = title + if (goalCents > 0) " · meta ${goalCents / 100} €" else ""
    }

    /** Fewest past drop-offs for a parish to be suggested. */
    private const val MIN_PARISH = 10

    /** "União das freguesias de Algés, Linda-a-Velha e …" → "Algés/Linda-a-Velha"; "Sintra (Santa Maria …)" → "Sintra". */
    fun shortParish(name: String): String {
        val parts = name.replace(Regex("^União das freguesias d[eoa]s? "), "").replace(Regex("""\s*\(.*\)"""), "")
            .split(Regex(", | e ")).map { it.trim() }.filter { it.isNotEmpty() }
        return parts.take(2).joinToString("/")
    }

    /** Average point of each locality's drop-offs (to price moving between places). */
    private fun centres(after: List<AfterDropoff>): Map<String, Pair<Double, Double>> =
        after.filter { it.lat != null && it.lng != null }.groupBy { it.zoneLabel }
            .mapValues { (_, xs) -> xs.map { it.lat!! }.average() to xs.map { it.lng!! }.average() }

    /**
     * Plan for [date] from [startMin] to [endMin], with lunch [lunch] (null = none). [costPerKmCents]
     * and [emptyKmPerTrip] as in the advice. Pure: testable without a phone.
     */
    fun compute(
        after: List<AfterDropoff>,
        date: LocalDate,
        costPerKmCents: Double,
        emptyKmPerTrip: Double,
        runs: Int = 800,
        goalCents: Int = 0,
        startMin: Int = 6 * 60,
        endMin: Int = 20 * 60,
        lunch: Pair<Int, Int>? = 13 * 60 to 14 * 60 + 30,
        startZone: String? = "Lisboa",
    ): Plan {
        val opts = SimOptions(costPerKmCents = costPerKmCents, emptyKmPerTrip = emptyKmPerTrip, runs = runs)
        val at = { minute: Int -> Zones.situation(Zone("", "", ""), ZonedDateTime.of(date, LocalTime.of(minute / 60, minute % 60), Zones.LISBON)) }

        // Hour slots, skipping lunch.
        val starts = mutableListOf<Int>()
        var m = startMin
        while (m < endMin) {
            if (lunch != null && m >= lunch.first && m < lunch.second) m = lunch.second
            if (m >= endMin) break
            starts += m
            m += 60
        }

        // Best locality per slot, staying put unless another is clearly better, moving costs included.
        val centre = centres(after)
        val moveCost = { a: String, b: String ->
            val p = centre[a]
            val q = centre[b]
            if (p == null || q == null) 0.0 else Places.distanceKm(p.first, p.second, q.first, q.second) * Rules.ROAD_FACTOR * costPerKmCents
        }
        data class Pick(val start: Int, val zone: String, val net: Long)
        val picks = mutableListOf<Pick>()
        var current: String? = startZone
        for (s in starts) {
            val ranked = Advisor.rankZones(after, at(s), opts, minZoneSamples = 30)
            if (ranked.isEmpty()) continue
            val best = ranked.first()
            val stay = current?.let { c -> ranked.firstOrNull { it.zoneLabel == c } }
            val worthMoving = stay == null || (best.forecast.net50 >= stay.forecast.net50 * 1.05 &&
                (best.forecast.net50 - stay.forecast.net50) * 2 >= moveCost(stay.zoneLabel, best.zoneLabel))
            val pick = if (worthMoving) best else stay!!
            current = pick.zoneLabel
            picks += Pick(s, pick.zoneLabel, pick.forecast.net50)
        }

        // Merge consecutive slots in the same place (lunch breaks a stretch).
        val blocks = mutableListOf<Block>()
        var i = 0
        while (i < picks.size) {
            var j = i
            while (j + 1 < picks.size && picks[j + 1].zone == picks[i].zone && picks[j + 1].start == picks[j].start + 60) j++
            val from = picks[i].start
            val to = minOf(picks[j].start + 60, endMin, if (lunch != null && from < lunch.first) lunch.first else endMin)
            val zone = picks[i].zone
            val parish = bestParish(after, at(from), zone, opts)
            blocks += Block(from, to, zone, parish?.let { shortParish(it) }, picks.subList(i, j + 1).map { it.net }.average().roundToLong(), null)
            i = j + 1
        }

        // Notes: how to get to the next place, and whether trips bring you back to Lisbon.
        val withNotes = blocks.mapIndexed { k, b ->
            // Where the driver comes from: the previous stretch, or the start of the day.
            val fromZone = blocks.getOrNull(k - 1)?.zone ?: startZone
            val toHere = fromZone?.takeIf { it != b.zone }?.let { z -> share(after, z, b.from - 60, b.from + 60) { it.next.zoneLabel == b.zone } ?: 0.0 }
            val back = if (b.zone != "Lisboa") share(after, b.zone, b.from, b.to) { it.next.zoneLabel == "Lisboa" } else null
            val note = when {
                toHere != null && toHere >= 0.2 -> "aceita viagens para ${b.zone}"
                toHere != null -> "vai para ${b.zone}"
                back != null && back >= 0.3 -> "${(back * 100).roundToInt()}% das viagens de lá voltam a Lisboa"
                back != null && back < 0.2 -> "poucas viagens voltam a Lisboa"
                else -> null
            }
            b.copy(note = note)
        }.toMutableList()

        if (lunch != null && withNotes.any { it.to <= lunch.first } && withNotes.any { it.from >= lunch.second }) {
            val at13 = withNotes.indexOfFirst { it.from >= lunch.second }
            withNotes.add(at13, Block(lunch.first, lunch.second, "", null, 0, null, lunch = true))
        }
        val title = date.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", Locale("pt", "PT"))).replaceFirstChar { it.uppercase() }
        return Plan(title, withNotes, goalCents)
    }

    /** Share of past drop-offs in [zone] between [fromMin] and [toMin] whose next trip matches. */
    private fun share(after: List<AfterDropoff>, zone: String, fromMin: Int, toMin: Int, test: (AfterDropoff) -> Boolean): Double? {
        val xs = after.filter { it.zoneLabel == zone && it.hour != null && it.hour * 60 + 30 in fromMin until toMin }
        return if (xs.size < 8) null else xs.count(test).toDouble() / xs.size
    }

    /** The parish in [zone] where the next hour pays most at [at], among those with enough history. */
    private fun bestParish(after: List<AfterDropoff>, at: Situation, zone: String, opts: SimOptions): String? {
        val parishes = after.filter { it.zoneLabel == zone && !it.freguesia.isNullOrEmpty() }.groupingBy { it.freguesia!! }.eachCount().filterValues { it >= MIN_PARISH }.keys
        if (parishes.size < 2) return null
        return parishes.maxByOrNull { p -> Advisor.forecast(after, at.copy(zone = "", zoneLabel = zone, freguesia = p), opts = opts).net50 }
    }

    /** Today's plan from the model on the phone, or null without a model. */
    fun today(context: Context): Plan? {
        val m = Engine.model(context) ?: return null
        val prefs = Prefs(context)
        val cost = prefs.costPerKmCents.takeIf { it >= 0 } ?: m.defaultCostPerKmCents
        return compute(m.after, LocalDate.now(Zones.LISBON), cost, m.emptyKmPerTrip, goalCents = prefs.dailyGoalCents)
    }

    private const val CHANNEL = "plan"

    fun notify(context: Context) {
        val plan = today(context) ?: return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Conselho do dia", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 1, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(context, CHANNEL)
            .setContentTitle(plan.heading())
            .setContentText(plan.text().lineSequence().first())
            .setStyle(Notification.BigTextStyle().bigText(plan.text()))
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(11, n) }
    }

    /** Schedules the daily advice at the time chosen in the app ("06:00" by default), every day. */
    fun schedule(context: Context) {
        val time = Regex("""^(\d{1,2})[:h](\d{2})$""").find(Prefs(context).planTime.trim())?.let { LocalTime.of(it.groupValues[1].toInt() % 24, it.groupValues[2].toInt() % 60) } ?: LocalTime.of(6, 0)
        var next = ZonedDateTime.now(Zones.LISBON).with(time)
        if (!next.isAfter(ZonedDateTime.now(Zones.LISBON))) next = next.plusDays(1)
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(context, 12, Intent(context, PlanReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), AlarmManager.INTERVAL_DAY, pi)
    }
}

/** Posts the day's advice (every day, even with the app switched off) and re-arms it after a reboot. */
class PlanReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            DayPlan.schedule(context)
            return
        }
        val pending = goAsync()
        Thread {
            try {
                DayPlan.notify(context)
            } finally {
                pending.finish()
            }
        }.start()
    }
}
