package pt.driveriq.advisor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.location.Location
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Watches for the driver being parked and waiting, and says when another parish is worth driving to (see [IdleAdvisor]). The GPS fixes
 * come from the working day's location service (a fix arrives every 20 m, so no fix for [IdleAdvisor.IDLE_MIN] minutes means parked);
 * a tick every 30 s from the reader service checks the rest: no offer on screen, no trip under way, not suggested lately.
 */
object IdleWatcher {
    private const val CHANNEL = "move"
    private const val NOTIFICATION_ID = 21
    private const val TRIP_QUIET_MS = 3 * 60_000L

    @Volatile private var lastFix: Location? = null
    @Volatile private var lastMoveAt = 0L
    @Volatile private var tripSeenAt = 0L
    private var lastParish: String? = null
    private var lastSuggestedAt = 0L

    /** A GPS fix: the car moved at least 20 m since the last one. */
    fun onFix(loc: Location) {
        if (loc.hasAccuracy() && loc.accuracy > 50) return
        lastFix = loc
        lastMoveAt = System.currentTimeMillis()
    }

    /** The driver app shows a trip under way (to the passenger or with one aboard). */
    fun tripSeen() {
        tripSeenAt = System.currentTimeMillis()
    }

    /** Minutes without moving, or null when there is no fix yet. */
    fun idleMinutes(now: Long = System.currentTimeMillis()): Int? = lastFix?.let { ((now - lastMoveAt) / 60_000L).toInt() }

    /** Called every 30 s from a worker thread: [offerOnScreen] is true while an offer shows. */
    fun tick(context: Context, offerOnScreen: Boolean) {
        val now = System.currentTimeMillis()
        val fix = lastFix ?: return
        val prefs = Prefs(context)
        if (offerOnScreen || !prefs.idleAdvice) return
        if ((idleMinutes(now) ?: 0) < IdleAdvisor.IDLE_MIN || now - tripSeenAt < TRIP_QUIET_MS) return
        if (now - lastSuggestedAt < 5 * 60_000L) return
        val m = Engine.model(context) ?: return
        val here = Engine.placeAt(context, fix.latitude, fix.longitude) ?: return
        val cost = prefs.costPerKmCents.takeIf { it >= 0 } ?: m.defaultCostPerKmCents
        val clock = java.time.ZonedDateTime.now(Zones.LISBON)
        val day = DayMeter.today(context, prefs.dayMode, clock)
        val s = IdleAdvisor.suggest(m.after, Engine.situation(here, clock), cost, m.emptyKmPerTrip, m.normalMinPerKm(Zones.timeBand(clock.hour)), day.waitFactor) ?: return
        // The same place is not suggested again within the cooldown.
        if (s.parish == lastParish && now - lastSuggestedAt < IdleAdvisor.COOLDOWN_MIN * 60_000L) return
        lastParish = s.parish
        lastSuggestedAt = now
        notify(context, s, idleMinutes(now) ?: 0, fix.latitude, fix.longitude, here.freguesia)
        runCatching {
            File(context.filesDir, "moves.jsonl").appendText(
                JSONObject().put("at", now).put("from", here.freguesia).put("to", s.parish).put("gain", s.gainCents).put("min", s.minutes).toString() + "\n",
            )
        }
    }

    fun text(s: MoveSuggestion, idleMin: Int): String =
        String.format(
            Locale("pt", "PT"), "%s: +%s na próxima hora, a %.1f km (~%d min). Estás parado há %d min. Viagem em 10 min: %d%% lá, %d%% aqui.",
            DayPlan.shortParish(s.parish), Engine.eur(s.gainCents), s.km, s.minutes, idleMin, Math.round(s.pThere10 * 100), Math.round(s.pHere10 * 100),
        )

    private fun notify(context: Context, s: MoveSuggestion, idleMin: Int, lat: Double, lng: Double, herePlace: String?) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Zona melhor para esperar", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(context, 2, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(context, CHANNEL)
            .setContentTitle("Zona melhor: ${DayPlan.shortParish(s.parish)}, ${s.zoneLabel}")
            .setContentText(text(s, idleMin))
            .setStyle(
                Engine.model(context)?.outlines?.takeIf { it.isNotEmpty() }?.let { o ->
                    Notification.BigPictureStyle().bigPicture(MoveMap.bitmap(s, lat, lng, herePlace, o, context.resources.displayMetrics.density)).setSummaryText(text(s, idleMin))
                } ?: Notification.BigTextStyle().bigText(text(s, idleMin)),
            )
            .setColor(android.graphics.Color.parseColor("#22C55E"))
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setTimeoutAfter(10 * 60_000L)
            .build()
        runCatching { nm.notify(NOTIFICATION_ID, n) }
    }
}
