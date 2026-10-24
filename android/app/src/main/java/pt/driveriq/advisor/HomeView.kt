package pt.driveriq.advisor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** What the home page shows. Built by the activity, drawn by [HomeView]. */
data class HomeState(
    val enabled: Boolean,
    /** Things that stop the advice from working (reading off, no location, no model). */
    val problems: List<String> = emptyList(),
    /** The day so far (running) or null when no day was started. */
    val today: DaySummary? = null,
    val running: Boolean = false,
    val paused: Boolean = false,
    val goalCents: Int = 0,
    val plan: DayPlan.Plan? = null,
    val outlines: List<Outline> = emptyList(),
    /** Finished days, oldest first. */
    val history: List<DaySummary> = emptyList(),
)

/** What the buttons on the home page do. */
class HomeActions(
    val toggle: (Boolean) -> Unit = {},
    val dayButton: () -> Unit = {},
    val pauseButton: () -> Unit = {},
    val fixProblems: () -> Unit = {},
    val openTab: (Int) -> Unit = {},
)

/**
 * The home page, all in one scroll: the on/off switch, the money of the day, the advice of the day
 * on the map, and the earnings history by day, week and month. Settings live on their own screen.
 */
class HomeView(private val context: Context, private val actions: HomeActions) {
    private object C {
        val page = Color.parseColor("#0B0F17")
        val card = Color.parseColor("#161A21")
        val border = Color.parseColor("#232833")
        val text = Color.parseColor("#F3F4F6")
        val muted = Color.parseColor("#9CA3AF")
        val faint = Color.parseColor("#6B7280")
        val line = Color.parseColor("#2E333D")
        val green = Color.parseColor("#4ADE80")
        val greenBg = Color.parseColor("#1E3B2C")
        val amber = Color.parseColor("#FAC775")
        val amberBg = Color.parseColor("#3A3115")
        val red = Color.parseColor("#F87171")
        val grayBg = Color.parseColor("#2A2E36")
    }

    private val pt = Locale("pt", "PT")

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).roundToInt()

    private fun text(s: CharSequence, sp: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun rounded(color: Int, radiusDp: Int, strokeColor: Int? = null) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
        if (strokeColor != null) setStroke(max(1, dp(1)), strokeColor)
    }

    private fun spread(left: View, right: View) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(left)
        addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        addView(right)
    }

    private fun LinearLayout.below(v: View, topDp: Int, heightPx: Int = LinearLayout.LayoutParams.WRAP_CONTENT) {
        addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, heightPx).apply { topMargin = dp(topDp) })
    }

    private fun LinearLayout.divider(topDp: Int) = below(View(context).apply { setBackgroundColor(C.line) }, topDp, max(1, dp(1) / 2))

    private fun card() = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(C.card, 18, C.border)
        setPadding(dp(16), dp(14), dp(16), dp(16))
    }

    private fun title(s: String) = text(s.uppercase(pt), 12f, C.faint, bold = true).apply { letterSpacing = 0.08f }

    private fun pill(label: String, fill: Int, color: Int, onClick: () -> Unit) = text(label, 15f, color, bold = true).apply {
        gravity = Gravity.CENTER
        background = rounded(fill, 14)
        setPadding(dp(12), dp(12), dp(12), dp(12))
        setOnClickListener { onClick() }
    }

    private fun eur(c: Int) = Engine.eur(c.toLong())
    private fun eurShort(c: Int) = "${(c / 100.0).roundToInt()} €"
    private fun hours(h: Double) = String.format(pt, "%.1f h", h)
    private fun perHour(c: Int, h: Double) = if (h >= 0.5) String.format(pt, "%.1f €/h", c / 100.0 / h) else "–"

    /** One tab of the app: [NavBar.HOME], [NavBar.ROUTE] or [NavBar.EARNINGS]. */
    fun build(s: HomeState, tab: Int = NavBar.HOME): View {
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C.page)
            setPadding(dp(16), dp(20), dp(16), dp(28))
        }
        when (tab) {
            NavBar.ROUTE -> {
                col.addView(text("Percurso", 24f, C.text, bold = true))
                if (s.plan != null) col.below(planCard(s.plan, s.outlines), 16)
                else col.below(card().apply { addView(text("A preparar o conselho do dia… Precisa do histórico carregado (Definições).", 14f, C.muted)) }, 16)
            }
            NavBar.EARNINGS -> {
                col.addView(text("Ganhos", 24f, C.text, bold = true))
                col.below(historyCard(s.history), 16)
            }
            else -> {
                col.addView(text("DriverIQ", 24f, C.text, bold = true))
                col.below(switchCard(s), 16)
                for (p in s.problems) col.below(problem(p), 8)
                col.below(todayCard(s), 12)
                nextStop(s.plan)?.let { col.below(it, 12) }
            }
        }
        return col
    }

    /** What comes next in the plan, as a small card that opens the route. */
    private fun nextStop(plan: DayPlan.Plan?): View? {
        plan ?: return null
        val now = java.time.LocalTime.now().let { it.hour * 60 + it.minute }
        val next = plan.blocks.firstOrNull { !it.lunch && it.to > now } ?: return null
        val c = card()
        c.addView(spread(title("A seguir"), text("Ver percurso ›", 12f, C.green, bold = true)))
        val where = next.zone + (next.parish?.let { " · $it" } ?: "")
        c.below(text(where, 18f, C.text, bold = true), 8)
        c.addView(text("${hhmm(next.from)} – ${hhmm(next.to)} · ~${(next.grossPerHourCents / 100.0).roundToInt()} €/h", 13f, C.muted))
        c.setOnClickListener { actions.openTab(NavBar.ROUTE) }
        return c
    }

    /** Big on/off: on, the cards appear over Uber/Bolt; off, nothing is read. */
    private fun switchCard(s: HomeState): View {
        val on = s.enabled
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(if (on) C.greenBg else C.card, 18, if (on) C.green else C.border)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setOnClickListener { actions.toggle(!on) }
        }
        val words = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(if (on) "Ligado" else "Desligado", 22f, if (on) C.green else C.text, bold = true))
            addView(text(if (on) "A ler as propostas da Uber e da Bolt" else "Não lê propostas. O conselho do dia chega na mesma.", 13f, C.muted))
        }
        box.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        // The switch itself: a track with a knob.
        val track = FrameLayout(context).apply { background = rounded(if (on) C.green else C.grayBg, 18) }
        track.addView(View(context).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) } },
            FrameLayout.LayoutParams(dp(28), dp(28), (if (on) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL).apply { setMargins(dp(4), 0, dp(4), 0) })
        box.addView(track, LinearLayout.LayoutParams(dp(60), dp(36)).apply { leftMargin = dp(12) })
        return box
    }

    private fun problem(p: String) = text("⚠  $p  ›", 13f, C.amber, bold = true).apply {
        background = rounded(C.amberBg, 12)
        setPadding(dp(14), dp(10), dp(14), dp(10))
        setOnClickListener { actions.fixProblems() }
    }

    /** The money of the day: net in big, how it is made up, and the start/pause/end buttons. */
    private fun todayCard(s: HomeState): View {
        val c = card()
        val d = s.today
        c.addView(spread(title("Hoje"), text(
            when {
                s.paused -> "Em pausa"
                s.running -> "A contar desde ${d?.let { java.time.Instant.ofEpochMilli(it.startedAt).atZone(java.time.ZoneId.systemDefault()).toLocalTime().toString().take(5) } ?: ""}"
                else -> "Dia por começar"
            },
            12f, if (s.paused) C.amber else if (s.running) C.green else C.faint, bold = true,
        )))
        if (d == null) {
            c.below(text("Carrega em Começar o dia: o GPS conta os km, as pontes somam as portagens e vês aqui o líquido.", 14f, C.muted), 10)
            c.below(pill("Começar o dia", C.green, Color.parseColor("#0B0F17"), actions.dayButton), 14)
            return c
        }
        c.below(text("Líquido", 13f, C.muted), 10)
        c.addView(text(eur(d.netCents), 40f, C.green, bold = true))
        // Hours, km and net per hour: small but always there, under the net.
        val stats = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(
            hours(d.hours) to if (d.pausedMs > 0) "a trabalhar · pausas ${d.pausedMs / 60000} min" else "a trabalhar",
            String.format(pt, "%.0f km", d.km) to "percorridos",
            perHour(d.netCents, d.hours) to "líquido por hora",
        ).forEachIndexed { i, (value, label) ->
            stats.addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(value, 15f, C.text, bold = true))
                addView(text(label, 11f, C.muted))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, if (i == 0) 1.3f else 1f))
        }
        c.below(stats, 10)
        if (s.goalCents > 0) {
            val share = min(1.0, d.grossCents.toDouble() / s.goalCents)
            c.below(spread(text("Objetivo ${eurShort(s.goalCents)} bruto", 12f, C.muted), text(
                if (d.grossCents >= s.goalCents) "Atingido ✓" else "faltam ${eurShort(s.goalCents - d.grossCents)}", 12f, C.text, bold = true,
            )), 12)
            val bar = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; background = rounded(C.grayBg, 4) }
            bar.addView(View(context).apply { background = rounded(C.green, 4) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, share.toFloat()))
            bar.addView(View(context), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, (1 - share).toFloat()))
            c.below(bar, 6, dp(8))
        }
        c.divider(14)
        val row = { label: String, value: String, color: Int, bold: Boolean ->
            c.below(spread(text(label, 14f, if (bold) C.text else C.muted, bold), text(value, 14f, color, bold = true)), 8)
        }
        row("Bruto (Uber + Bolt)", eur(d.grossCents), C.text, false)
        row("Carregamento · ${String.format(pt, "%.0f km", d.km)}", "− " + eur(d.chargingCents), C.red, false)
        row("Portagens", "− " + eur(d.tollsCents), C.red, false)
        c.divider(10)
        row("Líquido", eur(d.netCents), C.green, true)
        row("Real (sem pneus e desvalorização)", eur(d.realNetCents), C.text, false)
        val buttons = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        if (s.running) {
            buttons.addView(pill(if (s.paused) "Retomar" else "Pausa", C.grayBg, C.text, actions.pauseButton), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            buttons.addView(pill("Terminar o dia", C.grayBg, C.red, actions.dayButton), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(8) })
        } else {
            buttons.addView(pill("Começar o dia", C.green, Color.parseColor("#0B0F17"), actions.dayButton), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        c.below(buttons, 16)
        return c
    }

    /** Small drawn icons (no image files): 0 a clock for the hours, 1 coins for the money, 2 a pause. */
    private class Icon(context: Context, private val kind: Int, private val color: Int) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }

        override fun onDraw(canvas: Canvas) {
            val s = min(width, height).toFloat()
            p.color = color
            p.strokeWidth = s * 0.1f
            if (kind == 2) {
                p.strokeWidth = s * 0.16f
                canvas.drawLine(s * 0.36f, s * 0.2f, s * 0.36f, s * 0.8f, p)
                canvas.drawLine(s * 0.64f, s * 0.2f, s * 0.64f, s * 0.8f, p)
            } else if (kind == 1) {
                for (i in 0..2) {
                    val top = s * (0.12f + i * 0.24f)
                    canvas.drawOval(RectF(s * 0.12f, top, s * 0.88f, top + s * 0.3f), p)
                }
            } else {
                canvas.drawCircle(s / 2, s / 2, s * 0.42f, p)
                canvas.drawLine(s / 2, s / 2, s / 2, s * 0.24f, p)
                canvas.drawLine(s / 2, s / 2, s * 0.7f, s * 0.6f, p)
            }
        }
    }

    private fun icon(kind: Int, color: Int) = Icon(context, kind, color)

    private fun hhmm(m: Int) = String.format("%02d:%02d", m / 60, m % 60)

    /** The advice of the day: the map with the route, then the stops as a list ("Percurso do dia"). */
    private fun planCard(plan: DayPlan.Plan, outlines: List<Outline>): View {
        val c = card()
        c.addView(spread(title("Conselho do dia"), text(if (plan.goalCents > 0) "meta ${plan.goalCents / 100} €" else "", 12f, C.muted, bold = true)))
        if (plan.blocks.none { !it.lunch }) {
            c.below(text(plan.text(), 14f, C.muted), 10)
            return c
        }
        c.below(PlanMap.MapView(context, plan, outlines, legend = false).apply { clipToOutline = true; background = rounded(C.page, 14) }, 12)
        c.below(text("Percurso do dia", 20f, C.text, bold = true), 16)
        c.addView(text(plan.title, 13f, C.muted))
        // Same numbers and colours as the pins on the map.
        val mapped = plan.blocks.filter { !it.lunch && it.lat != null && it.lng != null }
        for (b in plan.blocks) {
            val k = mapped.indexOf(b)
            c.below(stopRow(b, k), 8)
        }
        return c
    }

    /** One stretch of the plan: colour bar, number, hours and place, €/h; a tap shows the notes. */
    private fun stopRow(b: DayPlan.Block, k: Int): View {
        val color = if (k >= 0) PlanMap.colorOf(k) else C.faint
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.parseColor("#1C212A"), 12, C.border)
        }
        val line = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), dp(10), dp(10))
        }
        line.addView(View(context).apply { background = rounded(color, 2) }, LinearLayout.LayoutParams(dp(4), dp(36)).apply { leftMargin = dp(8) })
        val badge = if (b.lunch) {
            FrameLayout(context).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(C.grayBg) }
                addView(icon(2, C.muted), FrameLayout.LayoutParams(dp(12), dp(12), Gravity.CENTER))
            }
        } else {
            text("${k + 1}", 14f, Color.WHITE, bold = true).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }
            }
        }
        line.addView(badge, LinearLayout.LayoutParams(dp(30), dp(30)).apply { leftMargin = dp(10) })
        val words = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val hours = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(icon(0, C.muted),LinearLayout.LayoutParams(dp(12), dp(12)).apply { rightMargin = dp(5) })
                addView(text("${hhmm(b.from)} – ${hhmm(b.to)}", 12f, C.muted))
            }
            addView(hours)
            addView(text(if (b.lunch) "Almoço" else b.zone, 15f, if (b.lunch) C.muted else C.text, bold = true))
            if (!b.lunch) b.parish?.let { addView(text(it, 12f, C.muted).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }) }
        }
        line.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(10) })
        if (!b.lunch) {
            line.addView(icon(1, C.muted),LinearLayout.LayoutParams(dp(13), dp(13)).apply { rightMargin = dp(5) })
            line.addView(text("~${(b.grossPerHourCents / 100.0).roundToInt()} €/h", 14f, C.text, bold = true))
            line.addView(text("›", 20f, C.faint), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(8) })
        }
        row.addView(line)
        if (!b.lunch) {
            val notes = listOfNotNull(
                "${(b.netPerHourCents / 100.0).roundToInt()} €/h já sem o custo dos km",
                if (b.cases > 0) "visto ${b.cases} vezes no teu histórico" else "estimativa (pouco histórico a esta hora)",
                b.note,
            ).joinToString("\n")
            val detail = text(notes, 13f, C.muted).apply {
                visibility = View.GONE
                setLineSpacing(0f, 1.2f)
                setPadding(dp(62), 0, dp(12), dp(12))
            }
            row.addView(detail)
            row.setOnClickListener { detail.visibility = if (detail.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
        } else {
            row.alpha = 0.75f
        }
        return row
    }

    /** Finished days, weeks and months: net in big, gross, km and hours under it. */
    private fun historyCard(days: List<DaySummary>): View {
        val c = card()
        c.addView(title("Histórico de ganhos"))
        if (days.isEmpty()) {
            c.below(text("Ainda sem dias terminados. Cada dia que terminas fica aqui, com o líquido, e somado por semana e por mês.", 14f, C.muted), 10)
            return c
        }
        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val tabs = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rounded(C.page, 12)
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }
        val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", pt)
        val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy", pt)
        val rows: List<() -> List<Pair<String, Totals>>> = listOf(
            { days.takeLast(7).reversed().map { it.date.format(dayFmt).replace(".", "") to Workday.totals(listOf(it)) } },
            { Workday.byWeek(days).take(8).map { (k, t) -> "Semana ${k.substringAfter("-S").trimStart('0')}" to t } },
            { Workday.byMonth(days).take(12).map { (k, t) -> LocalDate.parse("$k-01").format(monthFmt).replaceFirstChar { it.uppercase(pt) } to t } },
        )
        fun show(k: Int) {
            for (i in 0 until tabs.childCount) (tabs.getChildAt(i) as TextView).apply {
                background = if (i == k) rounded(C.grayBg, 10) else null
                setTextColor(if (i == k) C.text else C.faint)
            }
            list.removeAllViews()
            for ((n, pair) in rows[k]().withIndex()) {
                val (label, t) = pair
                if (n > 0) list.divider(10)
                val left = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(text(label, 15f, C.text, bold = true))
                    addView(text("${eur(t.grossCents)} bruto · ${String.format(pt, "%.0f km", t.km)} · ${hours(t.hours)}" + if (t.days > 1) " · ${t.days} dias" else "", 12f, C.muted))
                }
                val right = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.END
                    addView(text(eur(t.netCents), 17f, C.green, bold = true))
                    addView(text(perHour(t.netCents, t.hours), 12f, C.muted))
                }
                list.below(spread(left, right), 10)
            }
        }
        listOf("Dias", "Semanas", "Meses").forEachIndexed { i, label ->
            tabs.addView(text(label, 14f, C.faint, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, dp(8))
                setOnClickListener { show(i) }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        c.below(tabs, 12)
        c.below(list, 4)
        show(0)
        return c
    }
}
