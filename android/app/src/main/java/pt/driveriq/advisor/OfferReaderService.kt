package pt.driveriq.advisor

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Reads (never touches) the Uber Driver and Bolt Driver screens. When an offer appears it
 * computes the advice and shows the card. It performs no actions: no taps, no gestures.
 */
class OfferReaderService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var worker: Handler
    private lateinit var card: AdviceCard
    private var lastSignature: String? = null
    private var lastCaptureKey: String? = null
    private var pendingPackage: String? = null
    /** When the first event of the current burst arrived (to time the card). */
    @Volatile private var burstStart = 0L
    /** Where the card may go on the current offer screen (below Recusar, above the sheet). */
    @Volatile private var band: FreeBand? = null
    private val scan = Runnable { scanNow() }
    private val dismissIfGone = Runnable { if (lastSignature == null) card.dismiss() }
    /** The offer in the log still waiting for its outcome, and whether it already left the screen. */
    @Volatile private var pendingDecision: String? = null
    /** Nothing showed a trip under way after the offer left: it was declined or expired. */
    private val declinedIfNoTrip = Runnable { resolve("recusada") }

    /** Sets the outcome of the pending offer (a guess from the screens) and stops waiting. */
    private fun resolve(outcome: String) {
        val id = pendingDecision ?: return
        pendingDecision = null
        main.removeCallbacks(declinedIfNoTrip)
        worker.post { DecisionLog.setOutcome(this, id, outcome, byHand = false) }
    }

    /** Last offer per platform: when it was seen and its gain over staying (to compare Uber and Bolt). */
    private val lastByPlatform = java.util.concurrent.ConcurrentHashMap<String, Triple<Long, Long, String>>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        worker = Handler(HandlerThread("driveriq-advisor").apply { start() }.looper)
        card = AdviceCard(this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        worker.post { Engine.model(this) } // load the model early
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (pkg !in PLATFORMS) return
        // Switched off: nothing is read, shown or recorded.
        if (!Prefs(this).enabled) return
        pendingPackage = pkg
        if (burstStart == 0L) burstStart = System.currentTimeMillis()
        // A new window (the offer popping up) is read at once; content changes come in bursts, so
        // those wait a moment for the screen to settle.
        main.removeCallbacks(scan)
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) main.post(scan) else main.postDelayed(scan, 100)
    }

    private fun scanNow() {
        val pkg = pendingPackage ?: return
        val seenAt = burstStart.takeIf { it > 0 } ?: System.currentTimeMillis()
        burstStart = 0L
        val platform = PLATFORMS[pkg] ?: return
        val texts = mutableListOf<String>()
        try {
            val roots = windows.mapNotNull { it.root }.filter { it.packageName?.toString() == pkg }.ifEmpty { listOfNotNull(rootInActiveWindow) }
            for (r in roots) collect(r, texts, 0)
        } catch (_: Exception) {
            return
        }
        val parsed = OfferParser.parse(platform, texts)
        val prefs = Prefs(this)
        if (parsed != null) band = probeBand(pkg, platform)
        // Home screens show today's earnings: remember them for the daily goal.
        if (parsed == null) TodayEarnings.parse(texts)?.let { cents -> worker.post { TodayEarnings.remember(this, platform, cents) } }
        if (prefs.captureMode) {
            // Save screens that look like offers (an amount and a time/distance), once each.
            val key = texts.joinToString("|")
            val interesting = parsed != null || texts.any { it.contains('€') } && texts.any { Regex("""\d\s?min""").containsMatchIn(it) }
            if (interesting && key != lastCaptureKey) {
                lastCaptureKey = key
                worker.post { Engine.saveCapture(this, platform, texts, parsed) }
            }
        }
        if (parsed == null) {
            // The offer left the screen (accepted, declined or expired): hide the card soon after.
            if (lastSignature != null) {
                main.postDelayed(dismissIfGone, 2000)
                // Wait a few seconds for signs of a trip under way; none means declined or expired.
                if (pendingDecision != null) main.postDelayed(declinedIfNoTrip, 15_000)
            }
            if (pendingDecision != null && OutcomeGuess.tripUnderWay(texts)) resolve("aceite")
            lastSignature = null
            return
        }
        main.removeCallbacks(dismissIfGone)
        if (parsed.signature == lastSignature) return
        lastSignature = parsed.signature
        // A new offer while the last one has no outcome: the last one is gone, so it was not taken.
        resolve("recusada")
        // Every distinct offer counts for reading the day, even when the card is off.
        worker.post { DayMeter.record(this, parsed) }
        if (!prefs.overlayEnabled) return
        worker.post {
            val advised = Engine.advise(this, parsed, fast = true) ?: return@post
            // An offer from the other app seen in the last 30 s: say which one is better.
            val now = System.currentTimeMillis()
            val other = lastByPlatform.entries.firstOrNull { it.key != platform && now - it.value.first < 30_000 }?.let { OtherOffer(it.key, it.value.second, it.value.third) }
            val view = advised.copy(other = other)
            if (parsed.signature == lastSignature) pendingDecision = DecisionLog.record(this, view)
            val verdict = view.verdict
            lastByPlatform[platform] = Triple(now, verdict?.gainCents ?: (view.advice.accept.net50 - view.advice.decline.net50), verdict?.light ?: view.advice.light)
            card.show(view, prefs.cardLevel, prefs.dotPosition, band)
            Feedback.signal(this, verdict?.light ?: view.advice.light, prefs.vibrate, prefs.sound, big = prefs.bigTripCents > 0 && parsed.earningsCents >= prefs.bigTripCents)
            Engine.logTiming(this, System.currentTimeMillis() - seenAt)
            // Destination not known from the postal codes: ask the geocoder (network) and refresh the card.
            if (view.destination?.lat == null && parsed.destinationAddress != null) {
                Engine.advise(this, parsed)?.takeIf { parsed.signature == lastSignature }?.let { card.show(it.copy(other = other), prefs.cardLevel, prefs.dotPosition, band) }
            }        }
    }

    /** The free strip of the screen for the card: clear of Bolt's Recusar button and of the offer sheet. */
    private fun probeBand(pkg: String, platform: String): FreeBand? = try {
        val roots = windows.mapNotNull { it.root }.filter { it.packageName?.toString() == pkg }.ifEmpty { listOfNotNull(rootInActiveWindow) }
        val dm = resources.displayMetrics
        val sb = resources.getIdentifier("status_bar_height", "dimen", "android").let { if (it > 0) resources.getDimensionPixelSize(it) else (24 * dm.density).toInt() }
        ScreenProbe.probe(roots, platform, dm.widthPixels, dm.heightPixels, sb, dm.density)
    } catch (_: Exception) {
        null
    }

    private fun collect(node: AccessibilityNodeInfo, out: MutableList<String>, depth: Int) {
        if (depth > 40) return
        node.text?.toString()?.takeIf { it.isNotBlank() }?.let { out += it }
        node.contentDescription?.toString()?.takeIf { it.isNotBlank() && it != node.text?.toString() }?.let { out += it }
        for (i in 0 until node.childCount) node.getChild(i)?.let { collect(it, out, depth + 1) }
    }

    fun hideCard() = main.post { card.dismiss() }

    /** Shows a card for a test offer (from the app's test screen). */
    fun showTest(view: AdviceView) = card.show(view)

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) instance = null
        if (::card.isInitialized) card.dismiss()
        super.onDestroy()
    }

    companion object {
        val PLATFORMS = mapOf("com.ubercab.driver" to "uber", "ee.mtakso.driver" to "bolt")
        @Volatile var instance: OfferReaderService? = null
    }
}
