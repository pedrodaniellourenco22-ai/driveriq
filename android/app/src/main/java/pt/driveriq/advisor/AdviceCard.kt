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
        val card = Color.parseColor("#F21C1F26")
        val text = Color.parseColor("#F3F4F6")
        val muted = Color.parseColor("#9CA3AF")
        val faint = Color.parseColor("#6B7280")
        val line = Color.parseColor("#2E333D")
        val green = Color.parseColor("#4ADE80")
        val greenBg = Color.parseColor("#1E3B2C")
        val lime = Color.parseColor("#97C459")
        val amber = Color.parseColor("#FAC775")
        val yellow = Color.parseColor("#FACC15")
        val yellowBg = Color.parseColor("#3A3415")
        val red = Color.parseColor("#F87171")
        val redBar = Color.parseColor("#E24B4A")
        val redBg = Color.parseColor("#3D1F1F")
        val grayBg = Color.parseColor("#2A2E36")
        val purple = Color.parseColor("#A78BFA")
        val purpleBg = Color.parseColor("#2E2150")
        // The flow of recent offers has its own colours, apart from the verdict: wait = white, go = blue.
        val blue = Color.parseColor("#3B82F6")
        val gold = Color.parseColor("#EC4899") // pink: the category alert, not confusable with the amber of the verdict
        val cyan = Color.parseColor("#F9FAFB")
    }

    /** "⭐ ACEITA" in pink, when this Uber Exclusivo offer should be taken to keep the category. */
    private fun categoryPill(v: AdviceView, sp: Float): View? {
        if (v.verdict?.keepCategory != true) return null
        return text("⭐ ACEITA · categoria", sp, Color.WHITE, bold = true).apply {
            setPadding(dp(10), dp(2), dp(10), dp(2))
            background = rounded(C.gold, 999)
        }
    }

    private fun flowColor(hint: String?) = if (hint == "esperar") C.cyan else C.blue

    /** "⏸ Esperar" (blue) or "▶ Avançar" (cyan) next to the verdict, when the flow of offers suggests one. */
    private fun flowPill(v: AdviceView, sp: Float): View? {
        val hint = v.flow?.hint ?: return null
        return text(if (hint == "esperar") "⏸ Esperar" else "▶ Avançar", sp, if (hint == "esperar") Color.parseColor("#06222B") else Color.WHITE, bold = true).apply {
            setPadding(dp(10), dp(2), dp(10), dp(2))
            background = rounded(flowColor(hint), 999)
        }
    }

    /** A small round badge on the dot: ⏸ blue or ▶ cyan. */
    private fun flowBadge(hint: String, sizeDp: Int): View = text(if (hint == "esperar") "⏸" else "▶", sizeDp * 0.55f, if (hint == "esperar") Color.parseColor("#06222B") else Color.WHITE, bold = true).apply {
        gravity = Gravity.CENTER
        background = rounded(flowColor(hint), 999, Color.WHITE, 2)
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
        // A past trip whose destination was not placed ("?") says nothing about where the next ones go.
        for (n in f.nextTop.filter { it.zoneLabel != "?" }) {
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
     * The compact card, about half the height of the summary (≈150 dp): the verdict and the gain, the value
     * with €/h and €/km, the destination with the chance of a trip there in 10 min, and one line with the
     * arrival, time, km and the remark that matters most. Fits any free band without scrolling.
     */
    fun buildCompact(v: AdviceView, onTap: () -> Unit): View {
        val a = v.advice
        val o = v.offer
        val vd = v.verdict
        val light = vd?.light ?: a.light
        val (verdictLabel, verdictAccent, verdictBg) = when (light) {
            "verde" -> Triple("Compensa  →", C.green, C.greenBg)
            "amarelo" -> Triple("No limite", C.yellow, C.yellowBg)
            "vermelho" -> Triple("Não compensa", C.red, C.redBg)
            else -> Triple("Sem dados nesta zona", C.muted, C.grayBg)
        }
        val accent = if (v.big) C.purple else verdictAccent
        val accentBg = if (v.big) C.purpleBg else verdictBg
        val label = if (v.big) "Viagem grande" else verdictLabel
        val gain = vd?.gainCents ?: (a.accept.net50 - a.decline.net50)
        val km = (o.tripKm ?: 0.0) + (o.pickupKm ?: 0.0)
        val hours = v.offerMin / 60.0
        val perKm = if (km > 0) o.earningsCents / km else null
        val perHour = if (hours > 0) o.earningsCents / hours else null
        val okHour = perHour == null || vd == null || vd.minHourToday <= 0 || perHour >= vd.minHourToday
        val okKm = perKm == null || vd == null || vd.minKmToday <= 0 || perKm >= vd.minKmToday
        val dest = v.destination?.let { d ->
            d.freguesia?.let { shortParish(it) }?.let { p -> if (p.equals(d.zone.label, ignoreCase = true)) p else "$p, ${d.zone.label}" } ?: d.zone.locality
        }
        val platformName = o.platform.replaceFirstChar { it.uppercase() }
        val better = v.other?.let { if (gain >= it.gainCents) o.platform else it.platform }
        val title = if (better != null) "Melhor na ${better.replaceFirstChar { it.uppercase() }}" else if (o.platform in OfferReaderService.PLATFORMS.values) platformName else "Proposta"
        val homeNote = vd?.notes?.firstOrNull { it.text.startsWith("Regresso a casa") || it.text.startsWith("Afasta-te de casa") }
        val belowMin = vd?.notes?.any { it.text.startsWith("Abaixo do teu mínimo") } == true
        val weakCheap = vd?.notes?.any { it.text.startsWith("Paga pouco") } == true
        val (remark, remarkColor) = when {
            v.verdict?.keepCategory == true -> "⭐ Aceita: Exclusivo, para manter a categoria" to C.gold
            a.stuckRisk -> "⚠ Sem retorno" to C.red
            a.roundTrip -> "Ida e volta (sem histórico)" to C.amber
            a.fewData -> "Pouco histórico (${a.accept.evidence.samples})" to C.amber
            homeNote != null -> (if (homeNote.warn) "Afasta de casa" else "Regresso a casa") to (if (homeNote.warn) C.amber else C.green)
            weakCheap -> "⚠ Paga pouco, mas dia fraco" to C.amber
            belowMin -> "Abaixo do mínimo" to C.red
            v.flow?.hint == "esperar" -> FlowMeter.remark(v.flow)!! to C.cyan
            v.flow?.hint == "avancar" -> FlowMeter.remark(v.flow)!! to C.blue
            (v.flow?.traffic ?: 0.0) >= FlowMeter.SLOW_TRAFFIC -> FlowMeter.remark(v.flow)!! to C.amber
            v.day?.level == DayLevel.FRACO -> "Dia fraco" to C.amber
            v.day?.level == DayLevel.FORTE -> "Dia forte" to C.green
            else -> "" to C.muted
        }
        val tripTime = (o.tripMin ?: v.offerMin).roundToInt().let { if (it >= 60) "${it / 60}h${String.format("%02d", it % 60)}" else "$it min" }
        val wrap = LinearLayout.LayoutParams.WRAP_CONTENT

        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(C.card, 16, accent, 2)
            setPadding(dp(2), dp(2), dp(2), dp(2))

            // Verdict and gain
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(6), dp(12), dp(6))
                background = GradientDrawable().apply {
                    setColor(accentBg)
                    val r = dp(14).toFloat()
                    cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                }
                addView(text("⚡ $title", 14f, C.text, bold = true))
                addView(text(label, 12f, C.card, bold = true).apply {
                    setPadding(dp(10), dp(2), dp(10), dp(2))
                    background = rounded(accent, 999)
                }, LinearLayout.LayoutParams(wrap, wrap).apply { leftMargin = dp(8) })
                categoryPill(v, 12f)?.let { addView(it, LinearLayout.LayoutParams(wrap, wrap).apply { leftMargin = dp(6) }) }
                flowPill(v, 12f)?.let { addView(it, LinearLayout.LayoutParams(wrap, wrap).apply { leftMargin = dp(6) }) }
                // A big trip is purple whatever the verdict: the verdict stays as words next to it.
                if (v.big) addView(text(verdictLabel.replace("  →", ""), 12f, verdictAccent, bold = true), LinearLayout.LayoutParams(wrap, wrap).apply { leftMargin = dp(8) })
                addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
                if (light != "sem-dados") addView(text((if (gain >= 0) "+" else "−") + Engine.eur(abs(gain)), 18f, accent, bold = true))
            })

            // The value, €/h and €/km
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(6), dp(12), dp(6))
                addView(text(Engine.eur(o.earningsCents.toLong()), 28f, C.text, bold = true), LinearLayout.LayoutParams(0, wrap, 1.1f))
                addView(centered(perHour?.let { "${Engine.eur(Math.round(it))}/h" } ?: "—", "por hora", if (okHour) C.green else C.red), LinearLayout.LayoutParams(0, wrap, 1f))
                addView(centered(perKm?.let { "${Engine.eur(Math.round(it))}/km" } ?: "—", "por km", if (okKm) C.green else C.red), LinearLayout.LayoutParams(0, wrap, 1f))
            })
            rule()

            // Destination and the chance of a trip there in 10 minutes
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(5), dp(12), dp(5))
                addView(text("⌖", 16f, C.green, bold = true))
                addView(text(dest ?: "Destino desconhecido", 14f, C.text).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, wrap, 1f).apply { leftMargin = dp(8) })
                if (a.light == "sem-dados") {
                    // No history for this region: the numbers drawn from the whole history would only mislead, so none are shown.
                    addView(text("sem histórico aqui", 11f, C.muted))
                } else {
                    addView(text(pct(a.accept.pNextWithin10), 18f, if (a.stuckRisk) C.red else if (a.accept.pNextWithin10 >= 0.4) C.green else C.amber, bold = true))
                    addView(text("  viagem em 10 min", 11f, C.muted))
                }
            })
            rule()

            // Arrival, time, km and the remark that matters most
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(5), dp(12), dp(7))
                addView(text("Chegas ${v.arrival.format(DateTimeFormatter.ofPattern("HH:mm"))}  ·  $tripTime  ·  ${if (km > 0) "${km.roundToInt()} km" else "—"}", 12f, C.muted), LinearLayout.LayoutParams(0, wrap, 1f))
                if (remark.isNotEmpty()) addView(text(remark, 12f, remarkColor, bold = true))
            })
            setOnClickListener { onTap() }
        }
    }

    /**
     * The card itself (also shown inside the app as a preview), in the approved dark style: a tinted
     * header with the verdict and the gain, the value in big type, €/h and €/km (green above the
     * minimums of the day, red below), the destination, and a strip with time, km and the one remark
     * that matters most. The details open with a tap ([expanded]); [onTap] runs when it is tapped.
     */
    fun build(v: AdviceView, expanded: Boolean, onTap: () -> Unit): View {
        val a = v.advice
        val o = v.offer
        val vd = v.verdict
        val light = vd?.light ?: a.light
        val (verdictLabel, verdictAccent, verdictBg) = when (light) {
            "verde" -> Triple("Compensa  →", C.green, C.greenBg)
            "amarelo" -> Triple("No limite", C.yellow, C.yellowBg)
            "vermelho" -> Triple("Não compensa", C.red, C.redBg)
            else -> Triple("Sem dados nesta zona", C.muted, C.grayBg)
        }
        // A big trip is purple, whatever the verdict, so it catches the eye; the verdict stays as words under the title.
        val label = if (v.big) "Viagem grande" else verdictLabel
        val accent = if (v.big) C.purple else verdictAccent
        val accentBg = if (v.big) C.purpleBg else verdictBg
        val gain = vd?.gainCents ?: (a.accept.net50 - a.decline.net50)
        val km = (o.tripKm ?: 0.0) + (o.pickupKm ?: 0.0)
        val hours = v.offerMin / 60.0
        val perKm = if (km > 0) o.earningsCents / km else null
        val perHour = if (hours > 0) o.earningsCents / hours else null
        val dest = v.destination?.let { d ->
            d.freguesia?.let { shortParish(it) }?.let { p -> if (p.equals(d.zone.label, ignoreCase = true)) p else "$p, ${d.zone.label}" } ?: d.zone.locality
        }
        val windowMin = v.offerMin.roundToInt() + 60
        val window = "${windowMin / 60}h${String.format("%02d", windowMin % 60)}"
        val tripTime = (o.tripMin ?: v.offerMin).roundToInt().let { if (it >= 60) "${it / 60}h${String.format("%02d", it % 60)}" else "$it min" }
        val where = mapOf("rua" to "nesta rua", "freguesia" to "nesta freguesia", "freguesias" to "nestas freguesias", "zona" to "neste código postal", "localidade" to "neste concelho", "longe" to "em destinos longe do centro", "geral" to "em todo o histórico")
        val ev = a.accept.evidence
        val weak = ev.samples < 10 || ev.level == "geral" || a.fewData
        val platformName = { p: String -> p.replaceFirstChar { it.uppercase() } }
        val better = v.other?.let { if (gain >= it.gainCents) o.platform else it.platform }
        val title = when {
            better != null -> "Melhor na ${platformName(better)}"
            o.platform in OfferReaderService.PLATFORMS.values -> "Proposta ${platformName(o.platform)}"
            else -> "Proposta"
        }

        // The one remark for the bottom strip, most important first.
        val homeNote = vd?.notes?.firstOrNull { it.text.startsWith("Regresso a casa") || it.text.startsWith("Afasta-te de casa") }
        val belowMin = vd?.notes?.any { it.text.startsWith("Abaixo do teu mínimo") } == true
        val weakCheap = vd?.notes?.any { it.text.startsWith("Paga pouco") } == true
        val (remark, remarkColor) = when {
            v.verdict?.keepCategory == true -> "⭐ Aceita: Exclusivo, para manter a categoria" to C.gold
            a.stuckRisk -> "⚠ Sem retorno" to C.red
            a.roundTrip -> "Ida e volta (sem histórico)" to C.amber
            a.fewData -> "Pouco histórico (${ev.samples})" to C.amber
            homeNote != null -> (if (homeNote.warn) "Afasta de casa" else "Regresso a casa") to (if (homeNote.warn) C.amber else C.green)
            weakCheap -> "⚠ Paga pouco, mas dia fraco" to C.amber
            belowMin -> "Abaixo do mínimo" to C.red
            v.day?.level == DayLevel.FRACO -> "Dia fraco" to C.amber
            v.day?.level == DayLevel.FORTE -> "Dia forte" to C.green
            else -> "Chegas ${v.arrival.format(DateTimeFormatter.ofPattern("HH:mm"))}" to C.muted
        }

        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(C.card, 16, accent, 2)
            setPadding(dp(2), dp(2), dp(2), dp(2))

            // Header: which app wins, the verdict and how much more than staying
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(8), dp(14), dp(8))
                background = GradientDrawable().apply {
                    setColor(accentBg)
                    val r = dp(14).toFloat()
                    cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                }
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(text("⚡ $title", 16f, C.text, bold = true))
                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        addView(text(label, 14f, C.card, bold = true).apply {
                            setPadding(dp(12), dp(4), dp(12), dp(4))
                            background = rounded(accent, 999)
                        })
                        categoryPill(v, 14f)?.let { addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(8) }) }
                        flowPill(v, 14f)?.let { addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(8) }) }
                    }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
                    if (v.big) addView(text("Conselho: " + verdictLabel.replace("  →", ""), 12f, verdictAccent, bold = true), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                if (light != "sem-dados") addView(text((if (gain >= 0) "+" else "−") + Engine.eur(abs(gain)), 20f, accent, bold = true))
            })

            // The value, big
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(14), dp(4), dp(14), dp(4))
                addView(text(Engine.eur(o.earningsCents.toLong()), 34f, C.text, bold = true).apply { gravity = Gravity.CENTER_HORIZONTAL })
            })
            rule()

            // €/h and €/km against today's minimums
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(6), 0, dp(6))
                val okHour = perHour == null || vd == null || vd.minHourToday <= 0 || perHour >= vd.minHourToday
                val okKm = perKm == null || vd == null || vd.minKmToday <= 0 || perKm >= vd.minKmToday
                addView(centered(perHour?.let { "${Engine.eur(Math.round(it))}/h" } ?: "—", "por hora", if (okHour) C.green else C.red), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(View(context).apply { setBackgroundColor(C.line) }, LinearLayout.LayoutParams(max(1, dp(1) / 2), LinearLayout.LayoutParams.MATCH_PARENT))
                addView(centered(perKm?.let { "${Engine.eur(Math.round(it))}/km" } ?: "—", "por km", if (okKm) C.green else C.red), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            })
            rule()

            // Destination
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(6), dp(14), dp(6))
                addView(text("⌖", 20f, C.green, bold = true))
                addView(text(dest ?: "Destino desconhecido", 16f, C.text).apply { maxLines = 2 }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(10) })
                addView(text(if (expanded) "⌄" else "›", 20f, C.muted))
            })
            rule()

            if (a.light != "sem-dados") {
                // Chance of a trip at the destination (the main thing after the value)
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), dp(6), dp(14), dp(6))
                    addView(spread(
                        text("Viagem lá em 10 min", 14f, C.muted),
                        text(pct(a.accept.pNextWithin10), 20f, if (a.stuckRisk) C.red else if (a.accept.pNextWithin10 >= 0.4) C.green else C.amber, bold = true),
                    ))
                    below(mobilityBar(a.accept), 6, dp(8))
                    below(spread(
                        text("em 20 min ${pct(a.accept.pNextWithin20)}", 12f, C.muted),
                        text("+30 min parado ${pct(a.accept.pWaitOver30)}", 12f, if (a.stuckRisk) C.red else C.muted),
                    ), 4)
                })
                rule()
            }

            // Strip: time · km · the remark that matters most
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                val cell = { s: String, color: Int ->
                    text(s, 14f, color, bold = true).apply {
                        gravity = Gravity.CENTER
                        setPadding(dp(4), dp(7), dp(4), dp(7))
                    }
                }
                val sep = { View(context).apply { setBackgroundColor(C.line) } }
                addView(cell(tripTime, C.green), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(sep(), LinearLayout.LayoutParams(max(1, dp(1) / 2), LinearLayout.LayoutParams.MATCH_PARENT))
                addView(cell(if (km > 0) "${km.roundToInt()} km" else "—", C.green), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(sep(), LinearLayout.LayoutParams(max(1, dp(1) / 2), LinearLayout.LayoutParams.MATCH_PARENT))
                addView(cell(remark, remarkColor), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f))
            })

            // Details, after a tap
            if (expanded) {
                rule()
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), dp(4), dp(14), dp(12))
                    for (n in vd?.notes.orEmpty()) below(text(n.text, 13f, if (n.warn) C.amber else C.muted, bold = n.warn), 8)
                    v.other?.let { other ->
                        val diff = gain - other.gainCents
                        if (diff < 0) {
                            // The other app's offer is better: one tap brings that app to the front (the driver accepts there).
                            below(spread(
                                text("A proposta ${platformName(other.platform)} é melhor (+${Engine.eur(-diff)})", 13f, C.amber, bold = true),
                                text("Abrir ${platformName(other.platform)}", 13f, C.text, bold = true).apply {
                                    setPadding(dp(12), dp(5), dp(12), dp(5))
                                    background = rounded(C.grayBg, 999, C.amber, 1)
                                    setOnClickListener { openApp(other.platform) }
                                },
                            ), 8)
                        }
                    }
                    if (a.light != "sem-dados") {
                        below(spread(text("No destino · chegas ${v.arrival.format(DateTimeFormatter.ofPattern("HH:mm"))}", 12f, C.faint, bold = true), text("espera típica ${a.accept.firstWait50.roundToInt()} min", 12f, C.muted)), 10)
                        below(mobilityBar(a.accept), 6, dp(8))
                        below(mobilityLabels(a.accept), 3)
                        if (a.accept.nextTop.isNotEmpty()) below(nextTrips(a.accept), 8)
                    } else {
                        below(text("Sem histórico nesta zona (nem no destino nem onde estás): só contam o valor e os teus mínimos.", 13f, C.amber, bold = true), 10)
                    }
                    v.day?.let { d ->
                        val dayColor = when (d.level) {
                            DayLevel.FORTE -> C.green
                            DayLevel.FRACO -> C.red
                            else -> C.muted
                        }
                        below(spread(text("Hoje", 12f, C.faint, bold = true), text(d.label, 13f, dayColor, bold = true)), 10)
                        below(text(d.detail, 12f, C.muted), 2)
                    }
                    if (vd != null && (vd.minKmToday > 0 || vd.minHourToday > 0)) {
                        val mins = listOfNotNull(
                            if (vd.minKmToday > 0) "${Engine.eur(vd.minKmToday.toLong())}/km" else null,
                            if (vd.minHourToday > 0) "${Engine.eur(vd.minHourToday.toLong())}/h" else null,
                        ).joinToString(" · ")
                        below(text("Mínimo hoje $mins" + (vd.minWhy?.let { " ($it)" } ?: ""), 12f, C.muted), 2)
                    }
                    v.earnedTodayCents?.let { e ->
                        below(text("Ganhos hoje ${Engine.eur(e.toLong())}" + if (v.goalCents > 0) " de ${Engine.eur(v.goalCents.toLong())} (${e * 100 / v.goalCents}%)" else "", 13f, C.text), 2)
                    }
                    if (a.light != "sem-dados") {
                        below(spread(
                            text("Próx. $window: aceitar ${Engine.eur(a.accept.net50)}", 13f, C.text),
                            text("ficar ${Engine.eur(a.decline.net50)}", 13f, C.muted),
                        ), 10)
                        below(text("${ev.samples} viagens tuas ${where[ev.level] ?: ""}  ·  já sem custo dos km" + if (weak) "  ·  pouca evidência" else "", 11f, if (weak) C.amber else C.faint), 2)
                    }
                    if (v.destination == null) below(text("Não percebi o destino: conselho geral.", 12f, C.amber), 4)
                })
            }
            setOnClickListener { onTap() }
        }
        return box
    }

    /** A full-width hairline between the card's sections. */
    private fun LinearLayout.rule() = addView(View(context).apply { setBackgroundColor(C.line) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, max(1, dp(1) / 2)))

    /** A number in green/red with its small label, centred. */
    private fun centered(value: String, label: String, color: Int) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        addView(text(value, 20f, color, bold = true).apply { gravity = Gravity.CENTER_HORIZONTAL })
        addView(text(label, 12f, C.muted).apply { gravity = Gravity.CENTER_HORIZONTAL })
    }

    /** Brings the Uber or Bolt driver app to the front. It never accepts anything: the driver does. */
    private fun openApp(platform: String) {
        val pkg = OfferReaderService.PLATFORMS.entries.firstOrNull { it.value == platform }?.key ?: return
        val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        runCatching { context.startActivity(intent) }
    }

    /** Shows the compact card over the driver app; a first tap expands it, a second one hides it. */
    private fun colorOf(light: String) = when (light) {
        "roxo" -> C.purple
        "verde" -> C.green
        "amarelo" -> C.yellow
        "vermelho" -> C.red
        else -> C.muted
    }

    /** A glowing dot: a soft halo of its colour, a light rim and the verdict symbol inside. */
    private fun glowDot(light: String, sizeDp: Int): View {
        val color = colorOf(light)
        val glow = 18
        val symbol = when (light) {
            "roxo" -> "★"
            "verde" -> "✓"
            "amarelo" -> "≈"
            "vermelho" -> "✕"
            else -> "?"
        }
        return android.widget.FrameLayout(context).apply {
            // Halo: the dot's colour fading out around it
            addView(View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    gradientType = GradientDrawable.RADIAL_GRADIENT
                    gradientRadius = dp(sizeDp / 2 + glow).toFloat()
                    colors = intArrayOf(Color.argb(150, Color.red(color), Color.green(color), Color.blue(color)), Color.argb(0, Color.red(color), Color.green(color), Color.blue(color)))
                }
            }, android.widget.FrameLayout.LayoutParams(dp(sizeDp + 2 * glow), dp(sizeDp + 2 * glow)))
            addView(text(symbol, sizeDp * 0.45f, if (light == "vermelho") Color.WHITE else C.card, bold = true).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    setStroke(dp(2), Color.argb(150, 255, 255, 255))
                }
            }, android.widget.FrameLayout.LayoutParams(dp(sizeDp), dp(sizeDp), Gravity.CENTER))
        }
    }

    /**
     * The smallest card: a glowing dot. With offers from both apps at once, a dark capsule with one dot
     * per app and its name (Bolt first, then Uber), so the driver knows where to tap Aceitar.
     */
    fun buildDot(v: AdviceView, onTap: () -> Unit): View {
        val mine = v.offer.platform to (if (v.big) "roxo" else (v.verdict?.light ?: v.advice.light))
        val dots = listOfNotNull(mine, v.other?.let { it.platform to it.light }).sortedBy { it.first }
        val name = { p: String -> p.replaceFirstChar { it.uppercase() } }
        val hint = v.flow?.hint
        if (dots.size == 1) return android.widget.FrameLayout(context).apply {
            addView(glowDot(dots[0].second, 64))
            // The flow of offers as a second, smaller dot at the corner of the verdict dot.
            if (hint != null) addView(flowBadge(hint, 40), android.widget.FrameLayout.LayoutParams(dp(40), dp(40), Gravity.BOTTOM or Gravity.END))
            // The category alert: a pink star at the top corner of the dot.
            if (v.verdict?.keepCategory == true) addView(text("⭐", 18f, Color.WHITE, bold = true).apply { gravity = Gravity.CENTER; background = rounded(C.gold, 999, Color.WHITE, 2) }, android.widget.FrameLayout.LayoutParams(dp(34), dp(34), Gravity.TOP or Gravity.END))
            setOnClickListener { onTap() }
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(2), dp(20), dp(2))
            background = rounded(Color.argb(215, 42, 46, 54), 999, Color.argb(60, 255, 255, 255), 1)
            dots.forEachIndexed { i, (platform, light) ->
                addView(glowDot(light, 50), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { if (i > 0) leftMargin = dp(4) })
                addView(text(name(platform), 20f, C.text, bold = true), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = -dp(8) })
            }
            if (hint != null) addView(flowBadge(hint, 34), LinearLayout.LayoutParams(dp(34), dp(34)).apply { leftMargin = dp(8) })
            setOnClickListener { onTap() }
        }
    }

    /**
     * Shows the card at the chosen [level] ("bola", "compacto", "resumido", "completo"); each tap goes one level further. Where each
     * level sits can be set in the settings (distance from the top, width and side); without it the card goes in the free band.
     * With [adjust] the card can be dragged anywhere in height, each tap goes to the next level, and where it is let go is kept for the
     * level it shows.
     */
    fun show(v: AdviceView, level: String = "resumido", dotPosition: String = "centro", band: FreeBand? = null, adjust: Boolean = false) {
        handler.post {
            dismiss()
            val prefs = Prefs(context)
            val dm = context.resources.displayMetrics
            val levels = listOf("bola", "compacto", "resumido", "completo")
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP
                horizontalMargin = 0.03f
            }
            fun place(step: Int) {
                view?.let { runCatching { wm.removeView(it) } }
                // step 0 = dot, 1 = compact, 2 = summary, 3 = complete
                val name = levels[step]
                val fixedTop = prefs.cardTopDp(name).takeIf { it >= 0 }
                val usedBand = if (adjust) null else band
                val card = when (step) {
                    0 -> buildDot(v) { place(1) }
                    1 -> buildCompact(v) { place(2) }
                    2 -> build(v, false) { place(3) }
                    else -> build(v, true) { if (adjust) place(0) else dismiss() }
                }
                // A card taller than the free band scrolls inside it instead of covering the app; with a fixed place, only the offer sheet
                // below (when it is known) limits it.
                val maxH = when {
                    step == 0 -> null
                    fixedTop != null -> usedBand?.let { max(it.bottomPx - dp(fixedTop), dp(120)) }
                    usedBand != null -> max(usedBand.heightPx, dp(120))
                    else -> null
                }
                val box = if (maxH == null) card else MaxHeightScrollView(context, maxH).apply { addView(card) }
                // Inside the free band: below Bolt's Recusar and above the offer sheet (Aceitar); or where the driver put it.
                lp.y = fixedTop?.let { dp(it) } ?: (usedBand?.topPx ?: dp(44))
                val pct = prefs.cardWidthPct(name)
                val side = prefs.cardSide(name)
                if (step == 0) {
                    lp.width = WindowManager.LayoutParams.WRAP_CONTENT
                    lp.horizontalMargin = 0.03f
                    lp.gravity = Gravity.TOP or when (dotPosition) {
                        "esquerda" -> Gravity.START
                        "direita" -> Gravity.END
                        else -> Gravity.CENTER_HORIZONTAL
                    }
                } else if (pct >= 94) {
                    lp.width = WindowManager.LayoutParams.MATCH_PARENT
                    lp.horizontalMargin = 0.03f
                    lp.gravity = Gravity.TOP
                } else {
                    lp.width = (dm.widthPixels * pct / 100.0).toInt()
                    lp.horizontalMargin = if (side == "centro") 0f else 0.03f
                    lp.gravity = Gravity.TOP or when (side) {
                        "esquerda" -> Gravity.START
                        "direita" -> Gravity.END
                        else -> Gravity.CENTER_HORIZONTAL
                    }
                }
                if (adjust) {
                    var downY = 0f
                    var startY = 0
                    var moved = false
                    box.setOnTouchListener { _, e ->
                        when (e.action) {
                            android.view.MotionEvent.ACTION_DOWN -> { downY = e.rawY; startY = lp.y; moved = false }
                            android.view.MotionEvent.ACTION_MOVE -> {
                                if (Math.abs(e.rawY - downY) > dp(6)) moved = true
                                if (moved) {
                                    lp.y = (startY + (e.rawY - downY)).toInt().coerceIn(0, dm.heightPixels - dp(60))
                                    runCatching { wm.updateViewLayout(box, lp) }
                                }
                            }
                            android.view.MotionEvent.ACTION_UP -> {
                                if (moved) {
                                    val top = Math.round(lp.y / dm.density)
                                    prefs.setCardTopDp(name, top)
                                    android.widget.Toast.makeText(context, "Guardado: " + top + " dp do topo (" + name + ")", android.widget.Toast.LENGTH_SHORT).show()
                                } else {
                                    place((step + 1) % 4)
                                }
                            }
                        }
                        true
                    }
                }
                try {
                    wm.addView(box, lp)
                    view = box
                } catch (_: Exception) {
                }
            }
            place(
                when {
                    level == "bola" -> 0
                    // No room for a card between Recusar and the sheet: the dot, which opens the card on a tap.
                    !adjust && band != null && band.heightPx < dp(150) && prefs.cardTopDp("compacto") < 0 -> 0
                    level == "completo" -> 3
                    level == "resumido" -> 2
                    else -> 1 // "compacto"
                },
            )
            handler.postDelayed(hide, if (adjust) 120_000 else 25_000)
        }
    }

    fun dismiss() {
        handler.removeCallbacks(hide)
        view?.let { runCatching { wm.removeView(it) } }
        view = null
    }

    val showing: Boolean get() = view != null
}

/** A scroll view that never grows past [maxPx]: the card stays inside the band it was given. */
class MaxHeightScrollView(context: android.content.Context, private val maxPx: Int) : android.widget.ScrollView(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, android.view.View.MeasureSpec.makeMeasureSpec(maxPx, android.view.View.MeasureSpec.AT_MOST))
    }
}
