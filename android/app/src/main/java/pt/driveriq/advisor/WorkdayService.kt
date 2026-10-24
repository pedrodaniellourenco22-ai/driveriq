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
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION) else startForeground(ID, n)
        runCatching { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5_000L, 20f, this, Looper.getMainLooper()) }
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
        Workday.addKm(this, meters / 1000.0)
        Tolls.onMove(this, prev.latitude, prev.longitude, loc.latitude, loc.longitude)
        nm.notify(ID, notification())
    }

    private fun notification(): Notification {
        val day = Workday.current(this)
        val text = day?.let { String.format(Locale("pt", "PT"), "%.1f km · bruto %s · líquido %s", it.km, Engine.eur(it.grossCents.toLong()), Engine.eur(it.netCents.toLong())) } ?: "A contar os km"
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setContentTitle("Dia de trabalho")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .setContentIntent(open)
            .build()
    }

    override fun onDestroy() {
        runCatching { lm.removeUpdates(this) }
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "workday"
        private const val ID = 7

        fun start(context: Context) {
            Workday.start(context)
            context.startForegroundService(Intent(context, WorkdayService::class.java))
        }

        fun stop(context: Context, kmByHand: Double? = null): DaySummary? {
            context.stopService(Intent(context, WorkdayService::class.java))
            return Workday.end(context, kmByHand = kmByHand)
        }
    }
}
