package pt.driveriq.advisor

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The card shown over Uber/Bolt, top to bottom: verdict and gain, the offer, a "no return" warning,
 * how fast trips come at the destination (bar), where the next trips go, and the numbers behind the
 * verdict. It never takes focus and only covers the top of the screen (offers and their buttons are
 * at the bottom); a tap hides it.
 */
class AdviceCard(private val context: Context, private val windowType: Int) {
    // Only needed to show the card over other apps (not to build it, e.g. for the in-app preview).
    private val wm by lazy { context.getSystemService(Context.WINDOW_SERVICE) as WindowManager }
    private val handler = Handler(Looper.getMainLooper())
    private var view: View? = null
    private val hide = Runnable { dismiss() }

    private object C {
        val card = Color.parseColor("#F2161A22")
        val text = Color.parseColor("#F3F4F6")
        val muted = Color.parseColor("#9CA3AF")
        val faint = Color.parseColor("#6B7280")
        val line = Color.parseColor("#2E333D")
        val green = Color.parseColor("#4ADE80")
        val greenBg = Color.parseColor("#1F3A2A")
        val lime = Color.parseColor("#97C459")
        val amber = Color.parseColor("#FAC775")
        val yellow = Color.parseColor("#FACC15")
        val yellowBg = Color.parseColor("#3A3415")
        val red = Color.parseColor("#F87171")
        val redBar = Color.parseColor("#E24B4A")
        val redBg = Color.parseColor("#3D1F1F")
        val grayBg = Color.parseColor("#2A2E36")
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).roundToInt()

    private fun text(s: CharSequence, sp: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun rounded(color: Int, radiusDp: Int, strokeColor: Int? = null, strokeDp: Int = 0) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
        if (strokeColor != null) setStroke(dp(strokeDp), strokeColor)
    }

    /** A row with [left] at the start and [right] at the end. */
    private fun spread(left: View, right: View) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(left)
        addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        addView(right)
    }

    /** Adds [v] below the previous child, [topDp] apart, full width. */
    private fun LinearLayout.below(v: View, topDp: Int, heightPx: Int = LinearLayout.LayoutParams.WRAP_CONTENT) {
        addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, heightPx).apply { topMargin = dp(topDp) })
    }

    private fun LinearLayout.divider(topDp: Int) = below(View(context).apply { setBackgroundColor(C.line) }, topDp, max(1, dp(1) / 2))

    /** Small section title (Proposta, No destino, Hoje). */
    private fun section(title: String) = text(title, 12f, C.faint, bold = true)

    /** A big number with a small label under it. */
    private fun stat(value: String, label: String, sp: Float) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(text(value, sp, C.text, bold = true))
        addView(text(label, 11f, C.muted))
    }

    private fun pct(p: Double) = "${(p * 100).roundToInt()}%"

    private fun shortParish(name: String) = name.replace(Regex("^União das freguesias d[eoa]s? "), "")

    /** Segmented bar: next trip within 10 / 10–20 / 20–30 min, or stuck more than 30 min. */
    private fun mobilityBar(f: Forecast): View {
        val parts = listOf(
            f.pNextWithin10 to C.green,
            max(0.0, f.pNextWithin20 - f.pNextWithin10) to C.lime,
            max(0.0, 1 - f.pWaitOver30 - f.pNextWithin20) to C.amber,
            f.pWaitOver30 to C.redBar,
        )
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rounded(C.line, 4)
            clipToOutline = true
            for ((share, color) in parts) {
                if (share <= 0.0) continue
                addView(View(context).apply { setBackgroundColor(color) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, share.toFloat()))
            }
        }
    }

    /** The three shares under the bar, evenly spread. */
    private fun mobilityLabels(f: Forecast) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        listOf("≤10 min ${pct(f.pNextWithin10)}", "≤20 min ${pct(f.pNextWithin20)}", "+30 min ${pct(f.pWaitOver30)}").forEachIndexed { i, s ->
            addView(
                text(s, 11f, C.muted).apply { gravity = listOf(Gravity.START, Gravity.CENTER_HORIZONTAL, Gravity.END)[i] },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
        }
    }

    private fun nextTrips(f: Forecast) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(text("A seguir vai para:", 11f, C.muted))
        for (n in f.nextTop) {
            addView(
                text("${n.zoneLabel} ${pct(n.share)}", 11f, C.muted).apply {
                    setPadding(dp(7), dp(2), dp(7), dp(2))
                    background = rounded(C.grayBg, 999)
                },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(5) },
            )
        }
    }

    /**
     * The card itself (also shown inside the app as a preview): compact, or with the details when
     * [expanded]. [onTap] runs when it is tapped.
     */
    fun build(v: AdviceView, expanded: Boolean, onTap: () -> Unit): View {
        val a = v.advice
        val o = v.offer
        val light = v.verdict?.light ?: a.light
        val (label, accent, accentBg) = when (light) {
            "verde" -> Triple("✓  Compensa", C.green, C.greenBg)
            "amarelo" -> Triple("≈  No limite", C.yellow, C.yellowBg)
            "vermelho" -> Triple("✕  Não compensa", C.red, C.redBg)
            else -> Triple("?  Sem dados suficientes", C.muted, C.grayBg)
        }
        val gain = v.verdict?.gainCents ?: (a.accept.net50 - a.decline.net50)
        val km = (o.tripKm ?: 0.0) + (o.pickupKm ?: 0.0)
        val hours = v.offerMin / 60.0
        val dest = v.destination?.let { d ->
            d.freguesia?.let { shortParish(it) }?.let { p -> if (p.equals(d.zone.label, ignoreCase = true)) p else "$p, ${d.zone.label}" } ?: d.zone.locality
        }
        val windowMin = v.offerMin.roundToInt() + 60
        val window = "${windowMin / 60}h${String.format("%02d", windowMin % 60)}"
        val tripTime = (o.tripMin ?: v.offerMin).roundToInt().let { if (it >= 60) "${it / 60}h${String.format("%02d", it % 60)}" else "$it min" }
        val where = mapOf("rua" to "nesta rua", "freguesia" to "nesta freguesia", "zona" to "neste código postal", "localidade" to "neste concelho", "geral" to "em todo o histórico")
        val ev = a.accept.evidence
        val weak = ev.samples < 10 || ev.level == "geral"

        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(C.card, 18, accent, 2)

            // Verdict and how much more (or less) than staying
            addView(spread(
                text(label, 16f, accent, bold = true).apply {
                    setPadding(dp(11), dp(4), dp(11), dp(4))
                    background = rounded(accentBg, 999)
                },
                text((if (gain >= 0) "+" else "−") + Engine.eur(abs(gain)), 22f, accent, bold = true),
            ))
            // The driver's rules and the other platform, when they say something
            for (n in v.verdict?.notes.orEmpty()) below(text(n.text, 13f, if (n.warn) C.amber else C.muted, bold = n.warn), 6)
            v.other?.let { other ->
                val diff = gain - other.gainCents
                val name = other.platform.replaceFirstChar { it.uppercase() }
                if (diff >= 0) {
                    below(text("Melhor do que a proposta $name (+${Engine.eur(diff)})", 13f, C.green, bold = true), 6)
                } else {
                    // The other app's offer is better: one tap brings that app to the front (the driver accepts there).
                    below(spread(
                        text("A proposta $name é melhor (+${Engine.eur(-diff)})", 13f, C.amber, bold = true),
                        text("Abrir $name", 13f, C.text, bold = true).apply {
                            setPadding(dp(12), dp(5), dp(12), dp(5))
                            background = rounded(C.grayBg, 999, C.amber, 1)
                            setOnClickListener { openApp(other.platform) }
                        },
                    ), 6)
                }
            }

            // The offer: value, €/km and €/h in big numbers, then time, distance, destination
            divider(10)
            below(section("Proposta"), 8)
            below(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(stat(Engine.eur(o.earningsCents.toLong()), "valor", 24f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f))
                addView(stat(if (km > 0) Engine.eur(Math.round(o.earningsCents / km)) else "—", "por km", 20f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(stat(if (hours > 0) Engine.eur(Math.round(o.earningsCents / hours)) else "—", "por hora", 20f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }, 4)
            below(text("$tripTime" + (if (km > 0) " · ${km.roundToInt()} km" else "") + "  →  ${dest ?: "destino desconhecido"}  ·  chegas ${v.arrival.format(DateTimeFormatter.ofPattern("HH:mm"))}", 14f, C.text), 6)

            // Mobility at the destination
            divider(10)
            below(spread(section("No destino"), text("espera típica ${a.accept.firstWait50.roundToInt()} min", 13f, C.muted)), 8)
            below(mobilityBar(a.accept), 7, dp(10))
            below(
                if (a.stuckRisk) {
                    text("⚠ Sem retorno: ${pct(a.accept.pWaitOver30)} das vezes ficas +30 min parado", 14f, C.red, bold = true)
                } else {
                    text("Viagem lá em 10 min: ${pct(a.accept.pNextWithin10)}", 14f, C.text)
                },
                6,
            )
            if (v.destination == null) below(text("Não percebi o destino: conselho geral.", 12f, C.amber), 4)

            // Today: how strong the day is compared with the usual at this time
            v.day?.let { d ->
                divider(10)
                val color = when (d.level) {
                    DayLevel.FORTE -> C.green
                    DayLevel.FRACO -> C.red
                    else -> C.muted
                }
                below(spread(section("Hoje"), text(d.label, 14f, color, bold = true)), 8)
                below(text(d.detail, 12f, C.muted), 3)
                v.verdict?.let { vd ->
                    if (vd.minKmToday > 0 || vd.minHourToday > 0) {
                        val mins = listOfNotNull(
                            if (vd.minKmToday > 0) "${Engine.eur(vd.minKmToday.toLong())}/km" else null,
                            if (vd.minHourToday > 0) "${Engine.eur(vd.minHourToday.toLong())}/h" else null,
                        ).joinToString(" · ")
                        below(text("Mínimo hoje $mins" + (vd.minWhy?.let { " ($it)" } ?: ""), 12f, C.muted), 3)
                    }
                }
                v.earnedTodayCents?.let { e ->
                    below(text("Ganhos hoje ${Engine.eur(e.toLong())}" + if (v.goalCents > 0) " de ${Engine.eur(v.goalCents.toLong())} (${(e * 100 / v.goalCents)}%)" else "", 13f, C.text), 3)
                }
            }

            // Details, after a tap
            if (expanded) {
                divider(10)
                below(mobilityLabels(a.accept), 8)
                if (a.accept.nextTop.isNotEmpty()) below(nextTrips(a.accept), 8)
                below(spread(
                    text("Próx. $window: aceitar ${Engine.eur(a.accept.net50)}", 13f, C.text),
                    text("ficar ${Engine.eur(a.decline.net50)}", 13f, C.muted),
                ), 8)
                below(text("${ev.samples} viagens tuas ${where[ev.level] ?: ""}  ·  já sem custo dos km" + if (weak) "  ·  pouca evidência" else "", 11f, if (weak) C.amber else C.faint), 3)
            } else {
                below(text("Toca para ver detalhes", 11f, C.faint), 6)
            }
            setOnClickListener { onTap() }
        }
        return box
    }

    /** Brings the Uber or Bolt driver app to the front. It never accepts anything: the driver does. */
    private fun openApp(platform: String) {
        val pkg = OfferReaderService.PLATFORMS.entries.firstOrNull { it.value == platform }?.key ?: return
        val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        runCatching { context.startActivity(intent) }
    }

    /** Shows the compact card over the driver app; a first tap expands it, a second one hides it. */
    fun show(v: AdviceView) {
        handler.post {
            dismiss()
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP
                y = dp(44)
                horizontalMargin = 0.03f
            }
            fun place(expanded: Boolean) {
                view?.let { runCatching { wm.removeView(it) } }
                val box = build(v, expanded) { if (expanded) dismiss() else place(true) }
                try {
                    wm.addView(box, lp)
                    view = box
                } catch (_: Exception) {
                }
            }
            place(false)
            handler.postDelayed(hide, 25_000)
        }
    }

    fun dismiss() {
        handler.removeCallbacks(hide)
        view?.let { runCatching { wm.removeView(it) } }
        view = null
    }

    val showing: Boolean get() = view != null
}
