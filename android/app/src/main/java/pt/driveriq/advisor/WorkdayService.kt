package pt.driveriq.advisor

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import java.util.Locale

/**
 * Counts the km of the working day from GPS while the day is running (started in the app). Android
 * requires a visible notification for this; it shows the km and the gross so far.
 */
class WorkdayService : Service(), LocationListener {
    private var last: Location? = null
    private val lm by lazy { getSystemService(Context.LOCATION_SERVICE) as LocationManager }
    private val nm by lazy { getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Dia de trabalho", NotificationManager.IMPORTANCE_LOW))
        val n = notification()
        // The Android (or the phone maker's layer) may refuse a location service started from the background: stop quietly, the reader lives on.
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION) else startForeground(ID, n)
        } catch (e: Exception) {
            blocked = true
            stopSelf()
            return START_NOT_STICKY
        }
        runCatching { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5_000L, 20f, this, Looper.getMainLooper()) }
        running = true
        return START_STICKY
    }

    /** Adds the distance from the previous good fix; ignores poor fixes and impossible jumps. */
    override fun onLocationChanged(loc: Location) {
        IdleWatcher.onFix(loc)
        if (loc.hasAccuracy() && loc.accuracy > 30) return
        val prev = last
        last = loc
        if (prev == null) return
        val meters = prev.distanceTo(loc)
        val seconds = (loc.time - prev.time) / 1000.0
        if (seconds <= 0 || meters / seconds > 50) return // > 180 km/h: a GPS jump, not driving
        if (Personal.running(this)) {
            // A personal trip: its km are not the work's, and no bridge toll is counted for it.
            Personal.addKm(this, meters / 1000.0)
            nm.notify(ID, notification())
        } else if (Workday.current(this) != null) {
            Workday.addKm(this, meters / 1000.0)
            Tolls.onMove(this, prev.latitude, prev.longitude, loc.latitude, loc.longitude)
            nm.notify(ID, notification())
        }
    }

    private fun notification(): Notification {
        val personal = Personal.running(this)
        val day = Workday.current(this)
        val text = if (personal) String.format(Locale("pt", "PT"), "%.1f km · fora dos ganhos", Personal.currentKm(this)) else day?.let { String.format(Locale("pt", "PT"), "%.1f km · faturado %s · líquido real %s", it.km, Engine.eur(it.grossCents.toLong()), Engine.eur(it.realNetCents.toLong())) } ?: "GPS ligado (zona melhor quando parado)"
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setContentTitle(if (personal) "Viagem pessoal" else if (day != null) "Dia de trabalho" else "DriverIQ")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_stat_logo)
            .setOngoing(true)
            .setContentIntent(open)
            .build()
    }

    override fun onDestroy() {
        running = false
        runCatching { lm.removeUpdates(this) }
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "workday"
        private const val ID = 7

        /** True while the location service runs (started by the working day or by itself, see [startGps]). */
        @Volatile var running = false
            private set

        /** The Android would not let the service start by itself (shown in the status screen). */
        @Volatile var blocked = false
            private set

        /**
         * Starts only the GPS (no working day: no km, no tolls counted), for the "zona melhor" notice. Called when the Uber or the
         * Bolt come to the screen. The Android may refuse to start a service from the background: then [blocked] says so.
         */
        fun startGps(context: Context) {
            if (running) return
            val ok = context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!ok) return
            try {
                context.startForegroundService(Intent(context, WorkdayService::class.java))
                blocked = false
            } catch (e: Exception) {
                blocked = true
            }
        }

        /** Stops the GPS started by [startGps] (not the working day's). */
        fun stopGps(context: Context) {
            if (Workday.current(context) == null && !Personal.running(context)) context.stopService(Intent(context, WorkdayService::class.java))
        }

        fun start(context: Context) {
            Workday.start(context)
            context.startForegroundService(Intent(context, WorkdayService::class.java))
        }

        fun stop(context: Context, kmByHand: Double? = null): DaySummary? {
            context.stopService(Intent(context, WorkdayService::class.java))
            val day = Workday.end(context, kmByHand = kmByHand)
            day?.let { runCatching { DayEnd.notify(context, it) } }
            return day
        }
    }
}
