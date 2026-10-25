package pt.driveriq.advisor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * The readings of the car's odometer that the driver puts in (on the 1st of each month, when the app asks): with them the km of a month
 * are real, next to the ones the GPS counted. One reading around the 1st is the end of the month before and the start of the new one.
 */
object Odometer {
    data class Reading(val date: LocalDate, val km: Double)

    /** A reading counts for a boundary of the month when it is this many days or less from the 1st. */
    const val TOLERANCE_DAYS = 4L

    /** The app asks for the reading on the 1st, and again each day up to this day of the month, until one is put in. */
    const val ASK_UNTIL_DAY = 3

    private const val CHANNEL = "odometro"

    private fun p(context: Context) = context.getSharedPreferences("driveriq", Context.MODE_PRIVATE)

    fun load(context: Context): List<Reading> =
        p(context).all.filterKeys { it.startsWith("odo_") }
            .mapNotNull { (k, v) -> runCatching { Reading(LocalDate.parse(k.removePrefix("odo_")), (v as Float).toDouble()) }.getOrNull() }
            .sortedBy { it.date }

    /** Keeps the reading of [date]; when it is the latest, it is also the car's km in the balance. */
    fun add(context: Context, date: LocalDate, km: Double) {
        p(context).edit().putFloat("odo_$date", km.toFloat()).apply()
        if (load(context).lastOrNull()?.date == date) CarStore.save(context, CarStore.load(context).copy(odometerKm = km))
    }

    private fun nearest(readings: List<Reading>, target: LocalDate): Reading? =
        readings.filter { Math.abs(ChronoUnit.DAYS.between(it.date, target)) <= TOLERANCE_DAYS }.minByOrNull { Math.abs(ChronoUnit.DAYS.between(it.date, target)) }

    /** The km of [month]: the reading around the next 1st minus the one around this 1st; null when either is missing or they do not grow. */
    fun monthKm(readings: List<Reading>, month: YearMonth): Double? {
        val start = nearest(readings, month.atDay(1)) ?: return null
        val end = nearest(readings, month.plusMonths(1).atDay(1)) ?: return null
        return if (end.date > start.date && end.km > start.km) end.km - start.km else null
    }

    /** The real km of every month that has both readings, by month "2026-10". */
    fun monthKms(readings: List<Reading>): Map<String, Double> {
        if (readings.isEmpty()) return emptyMap()
        val months = generateSequence(YearMonth.from(readings.first().date).minusMonths(1)) { it.plusMonths(1) }.takeWhile { it <= YearMonth.from(readings.last().date) }
        return months.mapNotNull { m -> monthKm(readings, m)?.let { m.toString() to it } }.toMap()
    }

    /** True from the 1st to the [ASK_UNTIL_DAY]th of the month while there is no reading around the 1st. */
    fun due(readings: List<Reading>, today: LocalDate): Boolean = today.dayOfMonth <= ASK_UNTIL_DAY && nearest(readings, today.withDayOfMonth(1)) == null

    /** Posts the reminder when the reading is due (called by the daily morning alarm). */
    fun remind(context: Context) {
        val today = LocalDate.now(Zones.LISBON)
        if (!due(load(context), today)) return
        val fmt = DateTimeFormatter.ofPattern("MMMM", Locale("pt", "PT"))
        val text = "Fim de ${today.minusMonths(1).format(fmt)} e início de ${today.format(fmt)}: abre os Ganhos e escreve os km do conta-quilómetros."
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Quilometragem do carro", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 2, Intent(context, MainActivity::class.java).putExtra("tab", NavBar.EARNINGS), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(context, CHANNEL)
            .setContentTitle("Coloca os km do carro")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setSmallIcon(R.drawable.ic_stat_logo)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(13, n) }
    }
}
