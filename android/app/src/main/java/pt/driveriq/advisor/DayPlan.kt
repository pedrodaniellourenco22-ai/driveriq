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

/**
 * The advice for the day: where it pays most to be, by time of day, on this weekday and month, from
 * the driver's history — the typical net of the next hour starting free in each locality (earnings
 * minus the cost of the km), the same measure as "Onde rende mais agora".
 */
object DayPlan {
    data class Slot(val label: String, val minuteOfDay: Int, val best: List<Pair<String, Long>>)
    data class Plan(val title: String, val overall: List<String>, val slots: List<Slot>) {
        /** One paragraph for the notification and the app. */
        fun text(): String = buildString {
            if (overall.isEmpty()) {
                append("Ainda não há histórico suficiente para este dia.")
                return@buildString
            }
            append("Hoje compensa mais: ${overall.joinToString(", ").replace(Regex(", ([^,]+)$"), " e $1")}.")
            for (s in slots.filter { it.best.isNotEmpty() }) {
                append("\n${s.label}: ")
                append(s.best.joinToString(" · ") { (zone, net) -> "$zone ~${(net / 100.0).roundToInt()} €/h líq." })
            }
        }
    }

    private val SLOTS = listOf("Manhã" to 7 * 60 + 30, "Meio da manhã" to 10 * 60, "Almoço" to 13 * 60, "Tarde" to 16 * 60, "Fim de tarde" to 18 * 60 + 30)

    /** Plan for [date]; [costPerKmCents] and [emptyKmPerTrip] as in the advice. Pure: testable without a phone. */
    fun compute(after: List<AfterDropoff>, date: LocalDate, costPerKmCents: Double, emptyKmPerTrip: Double, runs: Int = 600): Plan {
        val opts = SimOptions(costPerKmCents = costPerKmCents, emptyKmPerTrip = emptyKmPerTrip, runs = runs)
        val slots = SLOTS.map { (label, minute) ->
            val at = Zones.situation(Zone("", "", ""), ZonedDateTime.of(date, LocalTime.of(minute / 60, minute % 60), Zones.LISBON))
            val ranked = Advisor.rankZones(after, at, opts)
            Slot(label, minute, ranked.take(2).map { it.zoneLabel to it.forecast.net50 })
        }
        // Overall: the localities that rank best on average over the day's slots.
        val score = HashMap<String, MutableList<Long>>()
        for (s in slots) for ((zone, net) in s.best) score.getOrPut(zone) { mutableListOf() } += net
        val overall = score.entries.sortedWith(compareByDescending<Map.Entry<String, MutableList<Long>>> { it.value.size }.thenByDescending { it.value.average() }).take(3).map { it.key }
        val title = date.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", Locale("pt", "PT"))).replaceFirstChar { it.uppercase() }
        return Plan(title, overall, slots)
    }

    /** Today's plan from the model on the phone, or null without a model. */
    fun today(context: Context): Plan? {
        val m = Engine.model(context) ?: return null
        val cost = Prefs(context).costPerKmCents.takeIf { it >= 0 } ?: m.defaultCostPerKmCents
        return compute(m.after, LocalDate.now(Zones.LISBON), cost, m.emptyKmPerTrip)
    }

    private const val CHANNEL = "plan"

    fun notify(context: Context) {
        val plan = today(context) ?: return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Conselho do dia", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 1, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(context, CHANNEL)
            .setContentTitle(plan.title)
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
