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
 * where the next hour pays most net of km costs. "Pays" is what really came in the hour after the
 * driver's past drop-offs there, on the same weekday at the same hour (±1 h) — or the same kind of
 * day when that weekday has too few cases — with the number of cases; the simulation is only a
 * fallback when no place has enough history at that hour. The day starts where the driver starts (Lisboa), and
 * it only moves on when another place is clearly better: by 5%+ and enough, over the next two hours,
 * to pay the empty km of getting there — so the plan does not jump around. Between places it says whether trips usually take
 * you there (accept trips that way) or you have to go; outside Lisbon, how often the next trip
 * brings you back. Lunch is kept at the weakest time of the day.
 */
object DayPlan {
    /** One stretch of the day: [from]–[to] in minutes after midnight. */
    data class Block(
        val from: Int,
        val to: Int,
        val zone: String,
        val parish: String?,
        val netPerHourCents: Long,
        val note: String?,
        val lunch: Boolean = false,
        /** Typical earnings of the hour before km costs. */
        val grossPerHourCents: Long = 0,
        /** Past hours the figures come from (0 = simulated). */
        val cases: Int = 0,
        /** Where to be (centre of the parish, else of the locality), for the map. */
        val lat: Double? = null,
        val lng: Double? = null,
    )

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
                // The parish first, the municipality in brackets.
                append((b.parish ?: b.zone) + (b.parish?.let { " (" + b.zone + ")" } ?: ""))
                append(" · ~${(b.grossPerHourCents / 100.0).roundToInt()} €/h (${(b.netPerHourCents / 100.0).roundToInt()} € líq.)")
                if (b.cases > 0) append(" · ${b.cases} vezes")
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
        data class Pick(val start: Int, val zone: String, val net: Long, val gross: Long, val cases: Int)
        val picks = mutableListOf<Pick>()
        var current: String? = startZone
        for (s in starts) {
            val weekday = date.dayOfWeek.value % 7
            val real = after.map { it.zoneLabel }.distinct().mapNotNull { z -> realHour(after, { it.zoneLabel == z }, weekday, s / 60, costPerKmCents, emptyKmPerTrip)?.let { z to it } }
            val ranked: List<Pick> = if (real.isNotEmpty()) {
                real.map { (z, v) -> Pick(s, z, v.net, v.gross, v.cases) }
            } else {
                Advisor.rankZones(after, at(s), opts, minZoneSamples = 30).map { Pick(s, it.zoneLabel, it.forecast.net50, it.forecast.p50, 0) }
            }.sortedByDescending { it.net }
            if (ranked.isEmpty()) continue
            val best = ranked.first()
            val stay = current?.let { c -> ranked.firstOrNull { it.zone == c } }
            val worthMoving = stay == null || (best.net >= stay.net * 1.05 && (best.net - stay.net) * 2 >= moveCost(stay.zone, best.zone))
            val pick = if (worthMoving) best else stay!!
            current = pick.zone
            picks += pick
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
            val parish = bestParish(after, at(from), zone, opts, date.dayOfWeek.value % 7, from / 60, costPerKmCents, emptyKmPerTrip)
            val stretch = picks.subList(i, j + 1)
            val spot = after.filter { it.zoneLabel == zone && it.lat != null && it.lng != null && (parish == null || it.freguesia == parish) }
                .takeIf { it.isNotEmpty() }?.let { xs -> xs.map { it.lat!! }.average() to xs.map { it.lng!! }.average() } ?: centre[zone]
            blocks += Block(from, to, zone, parish?.let { shortParish(it) }, stretch.map { it.net }.average().roundToLong(), null, grossPerHourCents = stretch.map { it.gross }.average().roundToLong(), cases = stretch.sumOf { it.cases }, lat = spot?.first, lng = spot?.second)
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

    /** Real figures of the hour after past drop-offs: typical earnings, net of km costs, and how many cases. */
    data class RealHour(val gross: Long, val net: Long, val cases: Int)

    /** Fewest real past hours to trust a place at a given weekday and hour. */
    const val MIN_REAL_CASES = 6

    /**
     * What really came in the hour after the driver's past drop-offs matching [where], on [weekday] at
     * [hour] ±1 — or on the same kind of day (working day / weekend) when that weekday has too few.
     * Net = earnings − (loaded km + empty km per trip) × cost per km. Null with too few cases.
     */
    fun realHour(after: List<AfterDropoff>, where: (AfterDropoff) -> Boolean, weekday: Int, hour: Int, costPerKmCents: Double, emptyKmPerTrip: Double): RealHour? {
        val near = after.filter { it.nextHourCents != null && it.hour != null && kotlin.math.abs(it.hour - hour) <= 1 && where(it) }
        val kind = Zones.dayType(weekday)
        val sameDay = near.filter { it.weekday == weekday }
        val cases = if (sameDay.size >= MIN_REAL_CASES) sameDay else near.filter { it.day == kind }
        if (cases.size < MIN_REAL_CASES) return null
        val gross = cases.map { it.nextHourCents!!.toDouble() }.average()
        val km = cases.map { (it.nextHourKm ?: 0.0) + (it.nextHourTrips ?: 0) * emptyKmPerTrip }.average()
        return RealHour(gross.roundToLong(), (gross - km * costPerKmCents).roundToLong(), cases.size)
    }

    /** The parish in [zone] whose real next hour pays most (net) at that weekday and hour; else by simulation. */
    private fun bestParish(after: List<AfterDropoff>, at: Situation, zone: String, opts: SimOptions, weekday: Int, hour: Int, costPerKmCents: Double, emptyKmPerTrip: Double): String? {
        val parishes = after.filter { it.zoneLabel == zone && !it.freguesia.isNullOrEmpty() }.groupingBy { it.freguesia!! }.eachCount().filterValues { it >= MIN_PARISH }.keys
        if (parishes.size < 2) return null
        val real = parishes.mapNotNull { p -> realHour(after, { it.zoneLabel == zone && it.freguesia == p }, weekday, hour, costPerKmCents, emptyKmPerTrip)?.let { p to it.net } }
        if (real.size >= 2) return real.maxByOrNull { it.second }!!.first
        return parishes.maxByOrNull { p -> Advisor.forecast(after, at.copy(zone = "", zoneLabel = zone, freguesia = p), opts = opts).net50 }
    }

    /** Today's plan from the model on the phone, or null without a model. */
    fun today(context: Context): Plan? {
        val m = Engine.model(context) ?: return null
        val prefs = Prefs(context)
        val cost = prefs.costPerKmCents.takeIf { it >= 0 } ?: m.defaultCostPerKmCents
        return compute(m.after, LocalDate.now(Zones.LISBON), cost, m.emptyKmPerTrip, goalCents = prefs.goalCents())
    }

    private const val CHANNEL = "plan"

    fun notify(context: Context) {
        val plan = today(context) ?: return
        // How strong today is in the driver's typical week (the model carries it).
        val extra = runCatching { Engine.model(context)?.week?.let { WeekPlan.todayLine(it, java.time.LocalDate.now(Zones.LISBON).dayOfWeek.value % 7) } }.getOrNull()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Conselho do dia", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 1, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(context, CHANNEL)
            .setContentTitle(plan.heading())
            .setContentText(plan.text().lineSequence().first())
            .setStyle(
                Engine.model(context)?.outlines?.let { o -> Notification.BigPictureStyle().bigPicture(PlanMap.bitmap(plan, o, context.resources.displayMetrics.density)).setSummaryText(plan.text().lineSequence().first() + (extra?.let { "\n" + it } ?: "")) }
                    ?: Notification.BigTextStyle().bigText(plan.text() + (extra?.let { "\n\n" + it } ?: "")),
            )
            .setSmallIcon(R.drawable.ic_stat_logo)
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
                runCatching { Odometer.remind(context) }
                runCatching { TaxReserve.remind(context) }
            } finally {
                pending.finish()
            }
        }.start()
    }
}
