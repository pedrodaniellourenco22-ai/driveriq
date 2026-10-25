package pt.driveriq.advisor

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.ConcurrentHashMap

/**
 * Reads (never touches) the Uber Driver and Bolt Driver screens. When an offer appears it
 * computes the advice and shows the card. It performs no actions: no taps, no gestures.
 *
 * Each platform has its own state, so an Uber offer and a Bolt offer on screen together do not
 * disturb each other: the card follows the offers that are on screen, shows both (one card plus the
 * other platform's verdict) while both are there, stays inside the strip that is free of both
 * sheets, and drops an offer's part the moment that offer leaves the screen.
 */
class OfferReaderService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var worker: Handler
    private var workerThread: HandlerThread? = null
    private lateinit var card: AdviceCard
    private lateinit var moveCard: MoveCard

    /** An offer that is on screen now, for one platform. */
    private class Live(val signature: String, val seenAt: Long, @Volatile var band: FreeBand?, @Volatile var view: AdviceView? = null, @Volatile var shownAt: Long = 0L)

    /** Platform → its offer on screen now. Changed on the main thread; read by the worker. */
    private val live = ConcurrentHashMap<String, Live>()
    /** Platform → the offer in the log still waiting for its outcome. */
    private val pending = ConcurrentHashMap<String, String>()
    private val goneRunnable = ConcurrentHashMap<String, Runnable>()
    private val declinedRunnable = ConcurrentHashMap<String, Runnable>()
    private val pendingPackages = LinkedHashSet<String>()
    private val burstStart = HashMap<String, Long>()
    private var lastCaptureKey: String? = null
    private var lastFailKey: String? = null
    @Volatile private var lastDriverAppAt = 0L
    private var lastGpsTry = 0L
    private val scan = Runnable { scanNow() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        workerThread?.quitSafely() // a reconnection: the old thread, and its 30 s loop, end here
        val thread = HandlerThread("driveriq-advisor").apply { start() }
        workerThread = thread
        worker = Handler(thread.looper)
        val w = worker
        card = AdviceCard(this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        moveCard = MoveCard(this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        // Load the model early and run one throw-away advice, so the first real offer does not pay for the start-up.
        worker.post { Engine.model(this); Engine.warmUp(this) }
        // Parked and waiting: every 30 s, is another parish worth driving to?
        worker.postDelayed(object : Runnable {
            override fun run() {
                // A GPS that came on by itself goes off again when the driver apps have been away for 20 minutes.
                if (WorkdayService.running && System.currentTimeMillis() - lastDriverAppAt > 20 * 60_000L) WorkdayService.stopGps(this@OfferReaderService)
                runCatching { GoalWatcher.tick(this@OfferReaderService) }
                runCatching {
                    IdleWatcher.tick(this@OfferReaderService, live.isNotEmpty())?.let { sh ->
                        val outlines = Engine.model(this@OfferReaderService)?.outlines.orEmpty()
                        // Only while no offer is on screen (checked again on the main thread, where offers are handled).
                        main.post { if (live.isEmpty()) moveCard.show(sh.s, sh.lat, sh.lng, sh.herePlace, outlines, sh.idleMin) }
                        val prefs = Prefs(this@OfferReaderService)
                        Feedback.signal(this@OfferReaderService, "mover", prefs.vibrate, prefs.sound)
                    }
                }
                w.postDelayed(this, 30_000L)
            }
        }, 30_000L)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (pkg !in PLATFORMS) {
            // The driver left the driver apps for another app: no offer is on screen any more.
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && pkg != packageName && live.isNotEmpty()) main.post { clearAll() }
            return
        }
        // Switched off: nothing is read, shown or recorded.
        val prefs = Prefs(this)
        if (!prefs.enabled) return
        pendingPackages += pkg
        lastDriverAppAt = System.currentTimeMillis()
        // The Uber or the Bolt on screen: the GPS comes on by itself (once a minute at most is tried), for the "zona melhor" notice.
        if (prefs.autoGps && !WorkdayService.running && lastGpsTry + 60_000L < lastDriverAppAt) {
            lastGpsTry = lastDriverAppAt
            WorkdayService.startGps(this)
        }
        burstStart.getOrPut(pkg) { System.currentTimeMillis() }
        // A new window (the offer popping up) is read at once; content changes come in bursts, so
        // those wait a moment for the screen to settle.
        main.removeCallbacks(scan)
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) main.post(scan) else main.postDelayed(scan, 100)
    }

    private fun scanNow() {
        val pkgs = pendingPackages.toList()
        pendingPackages.clear()
        for (pkg in pkgs) scanPackage(pkg)
    }

    private fun scanPackage(pkg: String) {
        val seenAt = burstStart.remove(pkg) ?: System.currentTimeMillis()
        val platform = PLATFORMS[pkg] ?: return
        val started = System.currentTimeMillis()
        val texts = mutableListOf<String>()
        val dm = resources.displayMetrics
        // One walk of the screen reads the offer and also finds Aceitar and Recusar for the card's place.
        val probe = ScreenProbe.Collector(dm.widthPixels, dm.heightPixels)
        try {
            val roots = windows.mapNotNull { it.root }.filter { it.packageName?.toString() == pkg }.ifEmpty { listOfNotNull(rootInActiveWindow) }
            for (r in roots) collect(r, texts, 0, probe)
        } catch (_: Exception) {
            return
        }
        val readMs = System.currentTimeMillis() - started
        if (OutcomeGuess.tripUnderWay(texts)) IdleWatcher.tripSeen()
        val parsed = OfferParser.parse(platform, texts)
        val prefs = Prefs(this)
        // Home screens show today's earnings: remember them for the daily goal.
        if (parsed == null) TodayEarnings.parse(texts)?.let { cents -> worker.post { TodayEarnings.remember(this, platform, cents) } }
        if (prefs.captureMode) {
            // Save screens that look like offers (an amount and a time/distance), once each.
            val key = texts.joinToString("|")
            val interesting = parsed != null || texts.any { it.contains('€') } && texts.any { Regex("""\d\s?min""").containsMatchIn(it) }
            if (interesting && key != lastCaptureKey) {
                lastCaptureKey = key
                val sb = resources.getIdentifier("status_bar_height", "dimen", "android").let { if (it > 0) resources.getDimensionPixelSize(it) else (24 * dm.density).toInt() }
                val band = runCatching { probe.band(platform, sb, dm.density) }.getOrNull()
                val (recusarBottom, acceptTop) = probe.found()
                val layout = org.json.JSONObject().put("screenH", dm.heightPixels).put("recusarBottom", recusarBottom).put("acceptTop", acceptTop).put("bandTop", band?.topPx).put("bandBottom", band?.bottomPx)
                val unreadable = parsed == null && ReadHealth.looksLikeOffer(texts)
                worker.post { Engine.saveCapture(this, platform, texts, parsed, layout, unreadable) }
            }
        }

        // A screen that looks like an offer but cannot be read: counted, and the driver is told if it keeps happening.
        if (parsed == null && ReadHealth.looksLikeOffer(texts) && texts.joinToString("|") != lastFailKey) {
            lastFailKey = texts.joinToString("|")
            ReadHealth.failed(this, platform)
        }

        if (parsed == null) {
            // This platform's offer left the screen (accepted, declined or expired): its part of the card goes
            // at once (a short wait only so a screen redraw does not make the card blink). The other platform is untouched.
            if (live.containsKey(platform) && !goneRunnable.containsKey(platform)) {
                val r = Runnable { goneRunnable.remove(platform); dropOffer(platform) }
                goneRunnable[platform] = r
                main.postDelayed(r, GONE_DELAY_MS)
                // Wait a few seconds for signs of a trip under way; none means declined or expired.
                if (pending.containsKey(platform)) {
                    val d = Runnable { declinedRunnable.remove(platform); resolve(platform, "recusada") }
                    declinedRunnable[platform] = d
                    main.postDelayed(d, 15_000)
                }
            }
            if (pending.containsKey(platform) && OutcomeGuess.tripUnderWay(texts)) resolve(platform, "aceite")
            return
        }

        // Still (or again) on screen: cancel a pending removal.
        goneRunnable.remove(platform)?.let { main.removeCallbacks(it) }
        val current = live[platform]
        if (current != null && current.signature == parsed.signature) return
        // A new offer while the last one of this platform has no outcome: the last one is gone, so it was not taken.
        resolve(platform, "recusada")
        // An offer is on screen: the "zona melhor" card goes at once, before the offer card is drawn.
        moveCard.hide()
        val entry = Live(parsed.signature, seenAt, probeBand(platform, probe))
        live[platform] = entry
        // Every distinct offer counts for reading the day, even when the card is off.
        worker.post { DayMeter.record(this, parsed) }
        if (!prefs.overlayEnabled) return
        worker.post {
            val adviseStart = System.currentTimeMillis()
            val advised = Engine.advise(this, parsed, fast = true) ?: return@post
            val adviseMs = System.currentTimeMillis() - adviseStart
            // Gone meanwhile (declined, expired, replaced): nothing to show and no sound.
            if (live[platform] !== entry) return@post
            entry.view = advised
            val verdict = advised.verdict
            // The card and the sound first; the log (a file write) after, so it never delays them.
            main.post { if (live[platform] === entry) render(platform) }
            if (live[platform] === entry) Feedback.signal(this, verdict?.light ?: advised.advice.light, prefs.vibrate, prefs.sound, big = advised.big)
            val total = System.currentTimeMillis() - seenAt
            Engine.logTiming(this, total)
            Engine.logPhases(this, readMs, adviseMs, total)
            pending[platform] = DecisionLog.record(this, advised)
            // Destination not known from the postal codes: ask the geocoder (network) and refresh the card.
            if (advised.destination?.lat == null && parsed.destinationAddress != null) {
                Engine.advise(this, parsed)?.takeIf { live[platform] === entry }?.let { entry.view = it; main.post { if (live[platform] === entry) render(platform) } }
            }
        }
    }

    /** Sets the outcome of this platform's pending offer (a guess from the screens) and stops waiting. */
    private fun resolve(platform: String, outcome: String) {
        val id = pending.remove(platform) ?: return
        declinedRunnable.remove(platform)?.let { main.removeCallbacks(it) }
        worker.post { DecisionLog.setOutcome(this, id, outcome, byHand = false) }
    }

    /** An offer left the screen: forget it and redraw the card for what is still there (or remove the card). */
    private fun dropOffer(platform: String) {
        live.remove(platform)
        if (live.isEmpty()) IdleWatcher.offerGone()
        render(null)
    }

    /** The driver left the driver apps: forget every offer and remove the card. */
    private fun clearAll() {
        for (r in goneRunnable.values) main.removeCallbacks(r)
        goneRunnable.clear()
        live.clear()
        card.dismiss()
        moveCard.hide()
        IdleWatcher.offerGone()
    }

    /**
     * Draws the card for the offers on screen: the one that changed last (or [primary]) is the card; the other
     * platform's offer, while it is still there, appears as its verdict next to it. The card goes in the strip that
     * is free of both sheets. Nothing on screen: no card.
     */
    private fun render(primary: String?) {
        val prefs = Prefs(this)
        val shown = live.entries.filter { it.value.view != null }
        if (shown.isEmpty()) {
            card.dismiss()
            return
        }
        if (primary != null) live[primary]?.shownAt = System.currentTimeMillis()
        val top = shown.maxByOrNull { it.value.shownAt }!!
        val view = top.value.view!!
        val other = shown.firstOrNull { it.key != top.key }?.let { (platform, e) ->
            val v = e.view!!
            OtherOffer(platform, v.verdict?.gainCents ?: (v.advice.accept.net50 - v.advice.decline.net50), v.verdict?.light ?: v.advice.light)
        }
        // The strip free of every sheet on screen.
        val bands = shown.mapNotNull { it.value.band }
        val band = ScreenProbe.common(bands)
        card.show(view.copy(other = other), prefs.cardLevel, prefs.dotPosition, band)
    }

    /** The free strip of the screen for the card: clear of Bolt's Recusar button and of the offer sheet. */
    private fun probeBand(platform: String, probe: ScreenProbe.Collector): FreeBand? = try {
        val dm = resources.displayMetrics
        val sb = resources.getIdentifier("status_bar_height", "dimen", "android").let { if (it > 0) resources.getDimensionPixelSize(it) else (24 * dm.density).toInt() }
        probe.band(platform, sb, dm.density)
    } catch (_: Exception) {
        null
    }

    private fun collect(node: AccessibilityNodeInfo, out: MutableList<String>, depth: Int, probe: ScreenProbe.Collector) {
        if (depth > 40) return
        probe.visit(node)
        node.text?.toString()?.takeIf { it.isNotBlank() }?.let { out += it }
        node.contentDescription?.toString()?.takeIf { it.isNotBlank() && it != node.text?.toString() }?.let { out += it }
        for (i in 0 until node.childCount) node.getChild(i)?.let { collect(it, out, depth + 1, probe) }
    }

    fun hideCard() = main.post { clearAll() }

    /** Shows a card for a test offer (from the app's test screen). */
    /** Shows [view] as a card over the app on screen; with [adjust] it can be dragged and each tap goes to the next level (see [AdviceCard.show]). */
    fun showTest(view: AdviceView, adjust: Boolean = false) {
        val prefs = Prefs(this)
        card.show(view, prefs.cardLevel, prefs.dotPosition, null, adjust) // goes by itself after 25 s (2 min when adjusting)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) instance = null
        if (::card.isInitialized) card.dismiss()
        workerThread?.quitSafely()
        workerThread = null
        super.onDestroy()
    }

    companion object {
        val PLATFORMS = mapOf("com.ubercab.driver" to "uber", "ee.mtakso.driver" to "bolt")
        @Volatile var instance: OfferReaderService? = null

        /** How long an offer must be gone from the screen before its card goes: short, only to ride out a redraw. */
        const val GONE_DELAY_MS = 350L
    }
}
