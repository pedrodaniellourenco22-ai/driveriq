package pt.driveriq.advisor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the driver should set aside for the social security and the IRS, by quarter, from the days worked. Estimates: the accountant has the last word. */
object TaxReserve {
    data class Reserve(val socialCents: Int, val irsCents: Int) {
        val totalCents: Int get() = socialCents + irsCents
    }

    private const val CHANNEL = "impostos"

    /** The first day of the quarter [date] is in (1 Jan, 1 Apr, 1 Jul or 1 Oct). */
    fun quarterStart(date: LocalDate): LocalDate = LocalDate.of(date.year, ((date.monthValue - 1) / 3) * 3 + 1, 1)

    /** What the days of the quarter that starts on [start] set aside. */
    fun reserve(days: List<DaySummary>, start: LocalDate): Reserve {
        val end = start.plusMonths(3)
        val inQuarter = days.filter { !it.date.isBefore(start) && it.date.isBefore(end) }
        return Reserve(inQuarter.sumOf { it.costs.socialCents }, inQuarter.sumOf { it.costs.irsCents })
    }

    /** "jul–set" for the quarter that starts on [start]. */
    fun label(start: LocalDate): String {
        val fmt = DateTimeFormatter.ofPattern("MMM", Locale("pt", "PT"))
        return start.format(fmt).trimEnd('.') + "–" + start.plusMonths(2).format(fmt).trimEnd('.')
    }

    /** The social security is declared each quarter, in the first month after it: January, April, July and October. */
    fun declarationMonth(date: LocalDate): Boolean = date.monthValue in listOf(1, 4, 7, 10)

    /** The words of the reminder for the quarter that ended; null without days in it. */
    fun reminderText(days: List<DaySummary>, quarterStart: LocalDate, socialOn: Boolean): String? {
        val r = reserve(days, quarterStart)
        if (r.totalCents <= 0) return null
        val eur = { c: Int -> Engine.eur(c.toLong()) }
        val parts = if (socialOn) "Segurança Social ${eur(r.socialCents)}, IRS ${eur(r.irsCents)}" else "só IRS ${eur(r.irsCents)} (isento de Segurança Social)"
        return "Trimestre ${label(quarterStart)}: pôr de lado cerca de ${eur(r.totalCents)} ($parts). A declaração trimestral da Segurança Social faz-se este mês; confirma os valores com o teu contabilista."
    }

    /** Posts the reminder on the 1st of January, April, July and October (called by the morning alarm). */
    fun remind(context: Context) {
        val today = LocalDate.now(Zones.LISBON)
        if (today.dayOfMonth != 1 || !declarationMonth(today)) return
        val plan = ExpensePlan.load(context)
        val days = Workday.applyWeekly(Workday.history(context), WeeklyActuals.load(context), plan)
        val text = reminderText(days, quarterStart(today.minusDays(1)), plan.socialSecurity) ?: return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Impostos do trimestre", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 3, Intent(context, MainActivity::class.java).putExtra("tab", NavBar.EARNINGS), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(context, CHANNEL)
            .setContentTitle("Impostos do trimestre")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setSmallIcon(R.drawable.ic_stat_logo)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(14, n) }
    }
}

/** What the driver paid for charging on a working day (the real amount, when he knows it), by date; it replaces the estimate from the km. */
object ChargingDay {
    private fun p(context: Context) = context.getSharedPreferences("driveriq", Context.MODE_PRIVATE)

    fun get(context: Context, date: LocalDate): Int? = p(context).takeIf { it.contains("chargeday_$date") }?.getInt("chargeday_$date", 0)

    /** Sets the day's charging in cents; null goes back to the estimate. */
    fun set(context: Context, date: LocalDate, cents: Int?) {
        val e = p(context).edit()
        if (cents == null) e.remove("chargeday_$date") else e.putInt("chargeday_$date", cents)
        e.apply()
    }
}

/** The note posted when the working day ends: what is left after everything. */
object DayEnd {
    private const val CHANNEL = "fimdia"

    fun hoursText(h: Double): String {
        val total = Math.round(h * 60).toInt().coerceAtLeast(0)
        val hh = total / 60
        val mm = total % 60
        return when {
            hh == 0 -> "$mm min"
            mm == 0 -> "$hh h"
            else -> "$hh h $mm min"
        }
    }

    /** The two lines of the note for a finished day. */
    fun text(d: DaySummary): Pair<String, String> {
        val eur = { c: Int -> Engine.eur(c.toLong()) }
        val perHour = if (d.hours >= 0.5) String.format(Locale("pt", "PT"), " · %.1f €/h", d.realNetCents / 100.0 / d.hours) else ""
        return "Líquido real ${eur(d.realNetCents)} em ${hoursText(d.hours)}$perHour" to
            "Faturado ${eur(d.grossCents)} · carregamento ${eur(d.chargingCents)} · portagens ${eur(d.tollsCents)} · outras despesas e impostos ${eur(d.costs.totalCents)}"
    }

    fun notify(context: Context, day: DaySummary) {
        val (title, details) = text(day)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Resumo do dia", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 4, Intent(context, MainActivity::class.java).putExtra("tab", NavBar.EARNINGS), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(context, CHANNEL)
            .setContentTitle("Dia terminado")
            .setContentText(title)
            .setStyle(Notification.BigTextStyle().bigText(title + "\n" + details))
            .setSmallIcon(R.drawable.ic_stat_logo)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(15, n) }
    }
}
