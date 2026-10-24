package pt.driveriq.advisor

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.Locale

/**
 * Is the app reading the offers? If the Uber or the Bolt change their screens, the reader may stop understanding offers and the
 * card would just never appear, with no sign of it. A screen that looks like an offer (an amount in €, a time, an Aceitar/Recusar
 * button) but cannot be read is counted; twice in a day the driver is told once.
 */
object ReadHealth {
    /** Unreadable offer-like screens in one day that raise the alarm. */
    const val ALERT_AT = 2
    /** The model is older than this many days: time to update it. */
    const val MODEL_OLD_DAYS = 14L

    private val min = Regex("""\d\s?min""", RegexOption.IGNORE_CASE)
    private val action = Regex("""^\s*(aceitar|accept|selecionar|select|corresponder|match|recusar|decline)\b""", RegexOption.IGNORE_CASE)

    /** True when the texts of a screen look like an offer: an amount, a time and a button to take it. */
    fun looksLikeOffer(texts: List<String>): Boolean = texts.any { it.contains('€') } && texts.any { min.containsMatchIn(it) } && texts.any { action.containsMatchIn(it) }

    /** What is kept for one day: how many unreadable offer-like screens, and whether the alarm was already raised. */
    data class Day(val date: String, val failed: Int, val alerted: Boolean)

    /** The day after one more unreadable screen, and whether to raise the alarm now (once a day). Pure. */
    fun next(day: Day?, today: String): Pair<Day, Boolean> {
        val d = if (day?.date == today) day else Day(today, 0, false)
        val n = d.copy(failed = d.failed + 1)
        val alert = n.failed >= ALERT_AT && !n.alerted
        return (if (alert) n.copy(alerted = true) else n) to alert
    }

    private fun prefs(context: Context) = context.getSharedPreferences("health", Context.MODE_PRIVATE)

    private fun load(context: Context): Day? = prefs(context).let { p -> p.getString("date", null)?.let { Day(it, p.getInt("failed", 0), p.getBoolean("alerted", false)) } }

    /** Unreadable offer-like screens seen today. */
    fun failedToday(context: Context): Int = load(context)?.takeIf { it.date == LocalDate.now(Zones.LISBON).toString() }?.failed ?: 0

    /** One more unreadable screen of [platform]; tells the driver the first time it happens twice in a day. */
    fun failed(context: Context, platform: String) {
        val (day, alert) = next(load(context), LocalDate.now(Zones.LISBON).toString())
        prefs(context).edit().putString("date", day.date).putInt("failed", day.failed).putBoolean("alerted", day.alerted).apply()
        if (!alert) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("alert", "Avisos da app", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(context, 3, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        runCatching {
            nm.notify(
                31,
                android.app.Notification.Builder(context, "alert")
                    .setContentTitle("A ${platform.replaceFirstChar { it.uppercase() }} mudou o ecrã?")
                    .setContentText("Vi ${day.failed} propostas que não consegui ler hoje. O cartão pode não aparecer.")
                    .setSmallIcon(R.drawable.ic_stat_logo)
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build(),
            )
        }
    }

    /** Whole days since the model was generated (null when its date is unknown). */
    fun modelAgeDays(generatedAt: String, now: ZonedDateTime = ZonedDateTime.now(Zones.LISBON)): Long? =
        runCatching { java.time.Duration.between(java.time.Instant.parse(generatedAt), now.toInstant()).toDays() }.getOrNull()

    /** Lines for the status screen: each ✅ or ⚠️ with what to do. */
    fun checks(context: Context, model: AdvisorModel?): List<String> = buildList {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        add(if (pm.isIgnoringBatteryOptimizations(context.packageName)) "✅ Bateria sem restrições" else "⚠️ Bateria: o Android pode parar a app (botão «Bateria» abaixo)")
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        add(if (nm.areNotificationsEnabled()) "✅ Notificações permitidas" else "⚠️ Notificações desligadas (nas definições da app)")
        val age = model?.let { modelAgeDays(it.generatedAt) }
        if (age != null) add(if (age > MODEL_OLD_DAYS) "⚠️ O modelo tem $age dias: atualiza-o no PC (atualizar.sh)" else "✅ Modelo com $age dias")
        add(
            when {
                WorkdayService.running -> "✅ GPS ligado"
                WorkdayService.blocked -> "⚠️ O Android não deixou ligar o GPS sozinho: carrega em «Começar o dia»"
                else -> "ℹ️ GPS desligado (liga-se quando abres a Uber ou a Bolt)"
            },
        )
        val failed = failedToday(context)
        add(if (failed == 0) "✅ Nenhuma proposta ilegível hoje" else String.format(Locale("pt", "PT"), "⚠️ %d proposta(s) que não consegui ler hoje", failed))
    }
}
