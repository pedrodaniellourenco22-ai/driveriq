package pt.driveriq.advisor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.time.LocalDate

/**
 * Tells the driver how the day's goal is going: a notice at 50%, 80% and 100% of it (once each, each day), with the amounts and an emoji.
 * The goal is the one of today if the driver set one for today, else the usual (see [Prefs.goalCents]).
 */
object GoalWatcher {
    /** The steps, in percent of the goal. */
    val STEPS = listOf(50, 80, 100)

    /** The highest step reached that has not been announced yet, or null. Pure. */
    fun due(earnedCents: Int, goalCents: Int, announced: Set<Int>): Int? =
        if (goalCents <= 0) null else STEPS.filter { earnedCents * 100L >= goalCents.toLong() * it && it !in announced }.maxOrNull()

    /** What the notice says. */
    fun message(step: Int, earnedCents: Int, goalCents: Int): Pair<String, String> {
        val e = Engine.eur(earnedCents.toLong())
        val g = Engine.eur(goalCents.toLong())
        val left = Engine.eur(maxOf(0, goalCents - earnedCents).toLong())
        return when (step) {
            100 -> "🎉 Objetivo cumprido!" to "Já fizeste $e de $g. O resto do dia é extra. 💰"
            80 -> "🔥 80% do objetivo! Estás quase." to "Já tens $e de $g: faltam só $left."
            else -> "💪 Metade do objetivo feita." to "Já tens $e de $g: faltam $left."
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("goal", Context.MODE_PRIVATE)

    /** Called every 30 s: notifies when a new step of today's goal was reached. */
    fun tick(context: Context) {
        val goal = Prefs(context).goalCents()
        if (goal <= 0) return
        val earned = TodayEarnings.today(context) ?: Workday.current(context)?.takeIf { it.endedAt == null }?.grossCents ?: return
        val p = prefs(context)
        val today = LocalDate.now(Zones.LISBON).toString()
        // A new day or a new goal starts again.
        val key = "$today|$goal"
        val announced = if (p.getString("key", null) == key) p.getStringSet("steps", emptySet())!!.mapNotNull { it.toIntOrNull() }.toSet() else emptySet()
        val step = due(earned, goal, announced) ?: return
        // Reaching 100% also settles the lower steps (they are not announced after it).
        val done = announced + STEPS.filter { it <= step }
        p.edit().putString("key", key).putStringSet("steps", done.map { it.toString() }.toSet()).apply()
        val (title, text) = message(step, earned, goal)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("goal", "Objetivo do dia", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 4, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        runCatching {
            nm.notify(
                41,
                Notification.Builder(context, "goal").setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
                    .setSmallIcon(R.drawable.ic_stat_logo).setColor(android.graphics.Color.parseColor("#22C55E")).setContentIntent(open).setAutoCancel(true).build(),
            )
        }
    }
}
