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
import java.time.Instant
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
    /** Offers seen with the advice and what happened, from the log. */
    val decisions: List<Decision> = emptyList(),
    /** What the driver would earn net per month in another job (cents; 0 = no comparison). */
    val jobCents: Int = 0,
    val car: CarProfile? = null,
    /** What was really paid for charging, by month. */
    val actualCharging: Map<String, Int> = emptyMap(),
    /** The tolls paid by month besides the bridges (Via Verde). */
    val extraTolls: Map<String, Int> = emptyMap(),
    /** The weekly totals put in by the driver, by week "2026-S43". */
    val weeklyActuals: Map<String, WeekEntry> = emptyMap(),
    /** The km for work put in by the driver, by month. */
    val monthKm: Map<String, Double> = emptyMap(),
    /** The app is asking for the odometer reading (the 1st to the 3rd of the month, none put in yet). */
    val odometerDue: Boolean = false,
    /** The car's km now, to start the dialog from. */
    val carKm: Double = 0.0,
    /** The personal trips, apart from the work (their own page). */
    val personalRunning: Boolean = false,
    val personalSince: Long = 0L,
    val personalKm: Double = 0.0,
    val personalTrips: List<PersonalTrip> = emptyList(),
    val personalCharging: Map<String, Int> = emptyMap(),
    val carCosts: CarCosts = CarCosts(),
    /** The usual goal for a day (cents of invoiced, 0 = off) and the goal for the month (cents of real net, 0 = off). */
    val dayGoalCents: Int = 0,
    val monthGoalCents: Int = 0,
    val expenses: ExpensePlan = ExpensePlan(),
    /** The driver's typical week (Conselho). */
    val week: List<WeekDay> = emptyList(),
)

/** What the buttons on the home page do. */
class HomeActions(
    val toggle: (Boolean) -> Unit = {},
    val dayButton: () -> Unit = {},
    val pauseButton: () -> Unit = {},
    val fixProblems: () -> Unit = {},
    val openTab: (Int) -> Unit = {},
    /** The driver says what happened to an offer: id and "aceite" / "recusada". */
    val setOutcome: (String, String) -> Unit = { _, _ -> },
    /** The driver says what he really paid for charging in a month ("2026-10", cents); null goes back to the estimate. */
    val setCharging: (String, Int?) -> Unit = { _, _ -> },
    /** The driver says what he paid in tolls in a month besides the bridges (Via Verde); null removes it. */
    val setTolls: (String, Int?) -> Unit = { _, _ -> },
    /** The driver puts in what the Uber and the Bolt paid in a week ("2026-S43", cents; null = not put in). */
    val setWeekly: (String, Int?, Int?) -> Unit = { _, _, _ -> },
    /** The driver puts in the km he drove for work in a month ("2026-10", from the odometer); null removes them. */
    val setKm: (String, Double?) -> Unit = { _, _ -> },
    /** The driver puts in the km of the car's odometer, as it is now. */
    val addReading: (Double) -> Unit = {},
    /** The driver says what he paid for charging today (cents); null goes back to the estimate. */
    val setChargingToday: (Int?) -> Unit = {},
    /** The personal trips (apart from the work): start, stop (km of the odometer and a note), add by hand, delete, and the real charging of the month. */
    val startPersonal: () -> Unit = {},
    val stopPersonal: (Double?, String?) -> Unit = { _, _ -> },
    val addPersonal: (LocalDate, Double, String?) -> Unit = { _, _, _ -> },
    val deletePersonal: (Long) -> Unit = {},
    val setPersonalCharging: (String, Int?) -> Unit = { _, _ -> },
    /** The driver edits a goal or an expense on the page Ganhos: "dayGoal", "monthGoal", "insurance" (euros), "irs" (%), "social" (1 = on, 0 = off). */
    val setValue: (String, Double) -> Unit = { _, _ -> },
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
        val heroBg = Color.parseColor("#12241B")
        val heroLine = Color.parseColor("#235A3A")
    }

    private val pt = Locale("pt", "PT")

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).roundToInt()

    private fun text(s: CharSequence, sp: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        fontFeatureSettings = "tnum" // digits of the same width: amounts line up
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

    // ---- Viagens pessoais: the car's own use, apart from the work ----

    /** A button for something that stops (red outline). */
    private fun dangerButton(label: String, onClick: () -> Unit) = text(label, 13.5f, C.red, bold = true).apply {
        gravity = Gravity.CENTER
        minHeight = dp(44)
        background = rounded(Color.TRANSPARENT, 12, Color.parseColor("#5B2B2B"))
        setPadding(dp(12), dp(10), dp(12), dp(10))
        setOnClickListener { onClick() }
    }

    private fun timeOf(ms: Long) = Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.of("Europe/Lisbon")).toLocalTime().toString().take(5)

    /** On the home page: start or stop a personal trip, and the way to the page of the personal trips. */
    private fun personalCard(s: HomeState): View {
        val c = card()
        c.addView(spread(title("Viagem pessoal"), text("fora dos ganhos", 11f, C.faint)))
        if (s.personalRunning) {
            c.below(text("A decorrer desde ${timeOf(s.personalSince)} · ${String.format(pt, "%.1f km", s.personalKm)}", 14f, C.text, bold = true), 10)
            c.below(dangerButton("Parar a viagem pessoal") { askStopPersonal(s.personalKm) }, 12)
        } else {
            c.below(text("Uso do carro que não é trabalho: os km e o custo ficam à parte e não entram nos ganhos.", 13f, C.muted), 8)
            c.below(ghostButton("Iniciar viagem pessoal") { actions.startPersonal() }, 12)
        }
        c.below(
            text("Ver as viagens pessoais ›", 13f, C.green, bold = true).apply {
                setPadding(0, dp(8), 0, dp(4))
                setOnClickListener { actions.openTab(NavBar.PERSONAL) }
            },
            6,
        )
        return c
    }

    /**
     * The page of the personal trips: start or stop one, what the month's personal km cost (energy, depreciation, tyres and cleaning)
     * kept apart from the earnings, how the odometer km split between work and personal, and the trips.
     */
    private fun personalPage(s: HomeState): View {
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        col.addView(text("Fora dos ganhos: só mostram o que o carro te custa quando o usas para ti.", 13f, C.muted))
        // Start or stop
        val control = card()
        if (s.personalRunning) {
            control.addView(title("A decorrer"))
            control.below(text(String.format(pt, "%.1f km", s.personalKm), 34f, C.text, bold = true), 6)
            control.addView(text("desde ${timeOf(s.personalSince)} · o GPS conta; o dia de trabalho fica em pausa", 12f, C.muted))
            control.below(dangerButton("Parar a viagem pessoal") { askStopPersonal(s.personalKm) }, 16)
        } else {
            control.addView(title("Nova viagem"))
            control.below(text("Toca em iniciar quando saíres para uma viagem tua e em parar quando chegares. Se um dia de trabalho estiver a contar, fica em pausa até parares.", 13f, C.muted), 8)
            control.below(pill("Iniciar viagem pessoal", C.green, Color.parseColor("#0B0F17")) { actions.startPersonal() }, 14)
        }
        col.below(control, 14)

        // The month
        val month = LocalDate.now().toString().take(7)
        val monthName = LocalDate.now().format(DateTimeFormatter.ofPattern("MMMM", pt))
        val km = Personal.monthKm(s.personalTrips)[month] ?: 0.0
        val real = s.personalCharging[month]
        val costs = Personal.costs(km, s.expenses, s.carCosts, real)
        val hero = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(C.card, 20, C.border)
            setPadding(dp(20), dp(18), dp(20), dp(18))
        }
        hero.addView(title("Este mês · $monthName"))
        hero.below(text(String.format(pt, "%.0f km", km) + " pessoais", 30f, C.text, bold = true), 6)
        hero.addView(text("Custo do carro: ${eur(costs.totalCents)} · fica de fora dos ganhos", 13f, C.amber))
        hero.divider(16)
        fun line(label: String, cents: Int) = hero.below(spread(text(label, 14f, C.muted), text(eur(cents), 14f, C.text, bold = true)), 10)
        line(if (real != null) "Energia (valor real)" else "Energia (estimada pelos km)", costs.energyCents)
        line("Desvalorização do carro", costs.depreciationCents)
        line("Pneus e limpeza", costs.wearCents)
        s.monthKm[month]?.let { work ->
            hero.divider(14)
            hero.below(text("No conta-quilómetros deste mês: trabalho ${String.format(pt, "%.0f", work)} km + pessoais ${String.format(pt, "%.0f", km)} km", 12f, C.muted), 10)
        }
        hero.below(ghostButton(if (real != null) "Alterar a energia pessoal do mês" else "Energia pessoal do mês (valor real)") { askPersonalCharging(month, monthName, real) }, 16)
        hero.below(ghostButton("Adicionar uma viagem pessoal (km)") { askAddPersonal() }, 8)
        col.below(hero, 12)

        // Earlier months
        val others = Personal.monthKm(s.personalTrips).filterKeys { it != month }.toSortedMap(compareByDescending { it })
        if (others.isNotEmpty()) {
            col.below(sectionLabel("Meses anteriores"), 28)
            for ((m, k) in others.entries.take(6)) {
                val label = LocalDate.parse("$m-01").format(DateTimeFormatter.ofPattern("MMMM yyyy", pt)).replaceFirstChar { it.uppercase(pt) }
                val cost = Personal.costs(k, s.expenses, s.carCosts, s.personalCharging[m]).totalCents
                col.below(
                    card().apply {
                        addView(spread(text(label, 15f, C.text, bold = true), text(String.format(pt, "%.0f km", k), 15f, C.text, bold = true)))
                        addView(text("Custo do carro ${eur(cost)}", 12f, C.muted))
                    },
                    8,
                )
            }
        }

        // The trips
        col.below(sectionLabel("Viagens", "Toca numa viagem para a apagar, se foi engano"), 28)
        if (s.personalTrips.isEmpty()) {
            col.below(card().apply { addView(text("Ainda sem viagens pessoais.", 14f, C.muted)) }, 10)
        } else {
            val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", pt)
            for (t in s.personalTrips.sortedByDescending { it.startedAt }.take(30)) {
                val minutes = ((t.endedAt - t.startedAt) / 60_000).toInt()
                val sub = listOfNotNull(
                    if (t.manual) "posta à mão" else if (minutes > 0) hours(minutes / 60.0) else null,
                    t.note,
                ).joinToString(" · ")
                col.below(
                    card().apply {
                        addView(spread(text(t.date.format(dayFmt).replace(".", ""), 15f, C.text, bold = true), text(String.format(pt, "%.1f km", t.km), 15f, C.text, bold = true)))
                        if (sub.isNotEmpty()) addView(text(sub, 12f, C.muted))
                        setOnClickListener { askDeletePersonal(t) }
                    },
                    8,
                )
            }
        }
        return col
    }

    /** Stops the trip: the km of the GPS can be replaced by the odometer's, and a note added. */
    private fun askStopPersonal(gpsKm: Double) {
        val km = android.widget.EditText(context).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = String.format(pt, "km do GPS: %.1f (opcional: os do conta-quilómetros)", gpsKm)
        }
        val note = android.widget.EditText(context).apply { hint = "Nota (opcional), ex. supermercado" }
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(km)
            addView(note)
        }
        android.app.AlertDialog.Builder(context)
            .setTitle("Parar a viagem pessoal?")
            .setView(box)
            .setPositiveButton("Parar") { _, _ -> actions.stopPersonal(km.text.toString().replace(',', '.').toDoubleOrNull(), note.text.toString()) }
            .setNegativeButton("Continuar", null)
            .show()
    }

    /** Adds a personal trip that was not started in the app. */
    private fun askAddPersonal() {
        val date = android.widget.EditText(context).apply {
            hint = "Dia (aaaa-mm-dd)"
            setText(LocalDate.now().toString())
        }
        val km = android.widget.EditText(context).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "Km da viagem"
        }
        val note = android.widget.EditText(context).apply { hint = "Nota (opcional)" }
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(date)
            addView(km)
            addView(note)
        }
        android.app.AlertDialog.Builder(context)
            .setTitle("Viagem pessoal")
            .setMessage("Uma viagem tua que não iniciaste na app. Os km entram nos pessoais e saem dos de trabalho.")
            .setView(box)
            .setPositiveButton("Guardar") { _, _ ->
                val d = runCatching { LocalDate.parse(date.text.toString().trim()) }.getOrNull()
                val k = km.text.toString().replace(',', '.').toDoubleOrNull()
                if (d != null && k != null && k > 0) actions.addPersonal(d, k, note.text.toString())
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun askDeletePersonal(t: PersonalTrip) {
        android.app.AlertDialog.Builder(context)
            .setTitle("Apagar esta viagem?")
            .setMessage(String.format(pt, "%.1f km em %s", t.km, t.date))
            .setPositiveButton("Apagar") { _, _ -> actions.deletePersonal(t.startedAt) }
            .setNegativeButton("Manter", null)
            .show()
    }

    /** What was really paid for the personal charging in the month, when known. */
    private fun askPersonalCharging(month: String, label: String, current: Int?) {
        val input = android.widget.EditText(context).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "ex. 32,40"
            if (current != null) setText(String.format(pt, "%.2f", current / 100.0))
        }
        android.app.AlertDialog.Builder(context)
            .setTitle("Energia pessoal · $label")
            .setMessage("Quanto pagaste neste mês pelos carregamentos para uso pessoal, em euros. Fica no lugar da estimativa pelos km. Não entra nos ganhos.")
            .setView(input)
            .setPositiveButton("Guardar") { _, _ ->
                val v = input.text.toString().replace(',', '.').toDoubleOrNull()
                if (v != null && v >= 0) actions.setPersonalCharging(month, (v * 100).roundToInt())
            }
            .setNeutralButton("Voltar ao estimado") { _, _ -> actions.setPersonalCharging(month, null) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ---- Design: sections, buttons and the receipt ----

    /** The label that opens a section of a page, outside the cards: small, spaced capitals, with a line of help under it when needed. */
    private fun sectionLabel(s: String, help: String? = null): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(4), 0, dp(4), 0)
        addView(text(s.uppercase(pt), 12f, C.muted, bold = true).apply { letterSpacing = 0.1f })
        if (help != null) addView(text(help, 12f, C.faint).apply { setPadding(0, dp(2), 0, 0) })
    }

    /** A quiet outlined button for the actions inside a card (at least 44 dp tall, easy to hit). */
    private fun ghostButton(label: String, onClick: () -> Unit) = text(label, 13.5f, C.green, bold = true).apply {
        gravity = Gravity.CENTER
        minHeight = dp(44)
        background = rounded(Color.TRANSPARENT, 12, C.border)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        setOnClickListener { onClick() }
    }

    /** The money of a day, a week or a month: what was invoiced and every cost that came off it. */
    private class ReceiptData(
        val gross: Int, val charging: Int, val chargingReal: Boolean, val tolls: Int, val viaVerde: Int, val wear: Int,
        val insurance: Int, val other: Int, val social: Int, val irs: Int, val net: Int,
    )

    private fun DaySummary.receipt() = ReceiptData(grossCents, chargingCents, false, tollsCents, 0, costs.wearCents, costs.insuranceCents, costs.otherCents, costs.socialCents, costs.irsCents, realNetCents)

    private fun Totals.receipt() = ReceiptData(grossCents, chargingCents, chargingReal, tollsCents, viaVerdeCents, costs.wearCents, costs.insuranceCents, costs.otherCents, costs.socialCents, costs.irsCents, realNetCents)

    /**
     * The sum as a receipt: invoiced, then three groups of costs (the car, the fixed expenses, the taxes set aside) that open with a tap
     * to show their lines, then the real net. Few lines at first, all the detail one tap away.
     */
    private fun receipt(r: ReceiptData, showNet: Boolean = true): View {
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        box.below(spread(text("Faturado", 15f, C.text), text(eur(r.gross), 15f, C.text, bold = true)), 0)
        fun group(name: String, lines: List<Pair<String, Int>>) {
            val total = lines.sumOf { it.second }
            if (total <= 0) return
            val details = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.GONE
                setPadding(dp(14), 0, 0, dp(4))
            }
            for ((label, v) in lines) if (v > 0) details.below(spread(text(label, 12.5f, C.muted), text("− " + eur(v), 12.5f, C.muted)), 6)
            val arrow = text("›", 16f, C.faint)
            val head = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(44)
                addView(text(name, 14f, C.muted), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(text("− " + eur(total), 14f, C.red, bold = true))
                addView(arrow, LinearLayout.LayoutParams(dp(22), LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(4) })
                setOnClickListener {
                    val open = details.visibility != View.VISIBLE
                    details.visibility = if (open) View.VISIBLE else View.GONE
                    arrow.rotation = if (open) 90f else 0f
                }
            }
            box.below(head, 2)
            box.addView(details)
        }
        group("Carro", listOf((if (r.chargingReal) "Carregamento (valor real)" else "Carregamento") to r.charging, "Portagens (pontes, pelo GPS)" to r.tolls, "Portagens da Via Verde" to r.viaVerde, "Pneus, desvalorização e limpeza" to r.wear))
        group("Despesas fixas", listOf("Seguro" to r.insurance, "Outras despesas" to r.other))
        group("Impostos a pôr de lado", listOf("Segurança Social" to r.social, "IRS" to r.irs))
        if (showNet) {
            box.divider(8)
            box.below(spread(text("Líquido real", 16f, C.text, bold = true), text(eur(r.net), 20f, if (r.net >= 0) C.green else C.red, bold = true)), 12)
        }
        return box
    }

    private fun eur(c: Int) = Engine.eur(c.toLong())
    private fun eurShort(c: Int) = "${(c / 100.0).roundToInt().toString().reversed().chunked(3).joinToString(" ").reversed().replace("- ", "-")} €"
    /** Hours as "1 h 10 min" (never "1,2 h"). */
    private fun hours(h: Double): String {
        val total = (h * 60).roundToInt().coerceAtLeast(0)
        val hh = total / 60
        val mm = total % 60
        return when {
            hh == 0 -> "$mm min"
            mm == 0 -> "$hh h"
            else -> "$hh h $mm min"
        }
    }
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
                col.addView(text("Conselho", 24f, C.text, bold = true))
                if (s.plan != null) col.below(planPage(s.plan, s.outlines), 4)
                else col.below(card().apply { addView(text("A preparar o conselho do dia… Precisa do histórico carregado (Definições).", 14f, C.muted)) }, 16)
                if (s.week.isNotEmpty()) {
                    col.below(sectionLabel("Semana tipo", "Pelo teu histórico: os dias e as horas que pagam mais"), 28)
                    col.below(weekCard(s.week), 10)
                }
            }
            NavBar.PERSONAL -> {
                col.addView(
                    text("‹ Início", 13f, C.green, bold = true).apply {
                        setPadding(0, 0, dp(12), dp(8))
                        setOnClickListener { actions.openTab(NavBar.HOME) }
                    },
                )
                col.addView(text("Viagens pessoais", 24f, C.text, bold = true))
                col.below(personalPage(s), 4)
            }
            NavBar.OFFERS -> {
                col.addView(text("Propostas", 24f, C.text, bold = true))
                col.below(offersPage(s.decisions), 16)
            }
            NavBar.EARNINGS -> {
                col.addView(text("Ganhos", 24f, C.text, bold = true))
                col.below(earningsPage(s.history, s.jobCents, s.car, s.actualCharging, s), 12)
            }
            else -> {
                col.addView(text("DriverIQ", 24f, C.text, bold = true))
                col.below(switchCard(s), 16)
                for (p in s.problems) col.below(problem(p), 8)
                col.below(todayCard(s), 12)
                nextStop(s.plan)?.let { col.below(it, 12) }
                col.below(personalCard(s), 12)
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
        c.addView(spread(title("A seguir"), text("Ver conselho ›", 12f, C.green, bold = true)))
        // The parish first (where to be), the municipality after it.
        val where = (next.parish ?: next.zone) + (next.parish?.let { " · " + next.zone } ?: "")
        c.below(text(where, 18f, C.text, bold = true), 8)
        c.addView(text("${hhmm(next.from)} – ${hhmm(next.to)} · ~${(next.grossPerHourCents / 100.0).roundToInt()} €/h", 13f, C.muted))
        c.setOnClickListener { actions.openTab(NavBar.ROUTE) }
        return c
    }

    // ---- Propostas: every offer, the advice, and whether the choice was a good one ----

    private fun lightColor(light: String) = when (light) { "verde" -> C.green; "vermelho" -> C.red; else -> C.amber }

    private fun chip(label: String, color: Int, bg: Int) = text(label, 11f, color, bold = true).apply {
        background = rounded(bg, 8)
        setPadding(dp(8), dp(3), dp(8), dp(3))
    }

    private fun ratingChip(a: Assessment): View? = when (a.rating) {
        "boa" -> chip("Boa escolha", C.green, C.greenBg)
        "razoavel" -> chip("Razoável", C.amber, C.amberBg)
        "fraca" -> chip("Fraca", C.red, Color.parseColor("#3D1F1F"))
        "ma" -> chip("Má escolha", C.red, Color.parseColor("#3D1F1F"))
        "bem-recusada" -> chip("Bem recusada", C.green, C.greenBg)
        "perdida" -> chip("Podias ter ganho", C.amber, C.amberBg)
        else -> null
    }

    private fun offersPage(all: List<Decision>): View {
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        if (all.isEmpty()) {
            col.addView(card().apply {
                addView(title("Ainda sem propostas"))
                below(text("Cada proposta que a Uber ou a Bolt te mostrar fica aqui, com o conselho que deste e o que aconteceu. Depois vês se a escolha foi boa. Só funciona com o DriverIQ ligado e a leitura ativa.", 14f, C.muted), 10)
            })
            return col
        }
        val assessed = DecisionLog.assess(all)
        val byDay = assessed.groupBy { it.decision.date }.toSortedMap(compareByDescending { it })
        val today = byDay.entries.first()
        col.addView(summaryCard(today.key, today.value))
        val fmt = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", pt)
        for ((day, list) in byDay.entries.take(14)) {
            col.below(text(day.format(fmt).replaceFirstChar { it.uppercase(pt) } + " · " + list.size + " propostas", 13f, C.muted, bold = true), 18)
            val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            for (a in list.reversed()) box.below(offerRow(a), 8)
            col.below(box, 4)
        }
        return col
    }

    /** The day in numbers: how many offers, how many taken, and how often the advice was followed. */
    private fun summaryCard(day: LocalDate, list: List<Assessment>): View {
        val c = card()
        val taken = list.count { it.decision.outcome == "aceite" }
        val known = list.filter { it.followed != null }
        val followed = known.count { it.followed == true }
        val missed = list.filter { it.rating == "perdida" }
        c.addView(spread(title(if (day == LocalDate.now()) "Hoje" else day.toString()), text("${list.size} propostas", 12f, C.muted, bold = true)))
        val stats = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(
            "$taken" to "aceites",
            (if (known.isEmpty()) "–" else "$followed/${known.size}") to "seguiste o conselho",
            "${missed.size}" to "verdes recusadas",
        ).forEach { (v, l) ->
            stats.addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(v, 22f, C.text, bold = true))
                addView(text(l, 11f, C.muted))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        c.below(stats, 10)
        if (missed.isNotEmpty()) c.below(text("Verdes que recusaste: o conselho previa ~${Engine.eur(missed.sumOf { it.decision.gainCents })} a mais.", 12f, C.amber), 10)
        return c
    }

    private fun offerRow(a: Assessment): View {
        val d = a.decision
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(C.card, 12, C.border)
        }
        val head = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), dp(12), dp(10))
        }
        head.addView(View(context).apply { background = rounded(lightColor(d.light), 2) }, LinearLayout.LayoutParams(dp(4), dp(40)).apply { leftMargin = dp(8) })
        val mid = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val time = java.time.Instant.ofEpochMilli(d.at).atZone(java.time.ZoneId.of("Europe/Lisbon")).toLocalTime().toString().take(5)
        mid.addView(text("$time · ${if (d.platform == "uber") "Uber" else "Bolt"}" + (d.totalKm?.let { String.format(pt, " · %.0f km", it) } ?: "") + (d.totalMin?.let { String.format(pt, " · %.0f min", it) } ?: ""), 12f, C.muted))
        mid.addView(text((d.zone ?: d.destination ?: "Destino desconhecido") + (d.parish?.let { " · $it" } ?: ""), 15f, C.text, bold = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        val chips = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(4), 0, 0) }
        chips.addView(
            when (d.outcome) {
                "aceite" -> chip(if (d.confirmed) "Aceite ✓" else if (d.byHand) "Aceitei" else "Aceite", C.text, C.grayBg)
                "recusada" -> chip(if (d.confirmed) "Recusada ✓" else if (d.byHand) "Recusei" else "Recusada", C.muted, C.grayBg)
                else -> chip("Por confirmar", C.amber, C.amberBg)
            },
        )
        ratingChip(a)?.let { chips.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(6) }) }
        mid.addView(chips)
        head.addView(mid, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(12) })
        head.addView(text(Engine.eur(d.cents.toLong()), 17f, C.text, bold = true))
        box.addView(head)

        val detail = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(24), 0, dp(14), dp(12))
        }
        fun line(k: String, v: String) = detail.below(spread(text(k, 13f, C.muted), text(v, 13f, C.text, bold = true)), 4)
        d.perKm?.let { line("Valor por km", String.format(pt, "%.2f €/km", it)) }
        d.perHour?.let { line("Valor por hora (a proposta)", String.format(pt, "%.1f €/h", it)) }
        if (d.pickupMin != null || d.pickupKm != null) line("Até à recolha", listOfNotNull(d.pickupMin?.let { String.format(pt, "%.0f min", it) }, d.pickupKm?.let { String.format(pt, "%.1f km", it) }).joinToString(" · "))
        if (d.tripMin != null || d.tripKm != null) line("Viagem", listOfNotNull(d.tripMin?.let { String.format(pt, "%.0f min", it) }, d.tripKm?.let { String.format(pt, "%.1f km", it) }).joinToString(" · "))
        d.arrival?.let { line("Chegada prevista", it) }
        line("Conselho", when (d.light) { "verde" -> "Aceitar"; "vermelho" -> "Recusar"; else -> "Indiferente" } + " (${if (d.gainCents >= 0) "+" else ""}${Engine.eur(d.gainCents)})")
        d.stayCents?.let { line("Ficar (previsto)", Engine.eur(it)) }
        d.pNext10?.let { line("Viagem em ≤10 min no destino", String.format(pt, "%.0f%%", it * 100)) }
        if (d.stuck) line("Zona sem retorno", "aviso dado")
        d.dayLabel?.let { line("O dia", it) }
        d.real?.takeIf { it.accepted }?.let { r ->
            r.waitMin?.let { line("Espera real no destino", "$it min") }
            r.nextHourCents?.let { line("A hora seguinte rendeu", Engine.eur(it.toLong())) }
            r.realNetCents?.let { line("Líquido real", Engine.eur(it)) }
        }
        if (d.surge) line("Preço dinâmico", "sim")
        detail.below(text(a.text, 13f, C.muted), 8)
        val buttons = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(pill("Aceitei", C.grayBg, C.text) { actions.setOutcome(d.id, "aceite") }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        buttons.addView(pill("Recusei", C.grayBg, C.text) { actions.setOutcome(d.id, "recusada") }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(8) })
        detail.below(buttons, 10)
        box.addView(detail)
        box.setOnClickListener { detail.visibility = if (detail.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
        return box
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
        c.below(text("Líquido real", 13f, C.muted), 10)
        c.addView(text(eur(d.realNetCents), 40f, if (d.realNetCents >= 0) C.green else C.red, bold = true))
        c.addView(text("o que sobra depois de todas as despesas e impostos", 12f, C.faint))
        // Hours, km and net per hour: small but always there, under the net.
        val stats = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(
            hours(d.hours) to if (d.pausedMs > 0) "a trabalhar · pausas ${d.pausedMs / 60000} min" else "a trabalhar",
            String.format(pt, "%.0f km", d.km) to "percorridos",
            perHour(d.realNetCents, d.hours) to "líquido real por hora",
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
        c.divider(16)
        c.below(text("DE ONDE VEM", 11f, C.faint, bold = true).apply { letterSpacing = 0.1f }, 14)
        c.below(receipt(d.receipt(), showNet = false), 6)
        c.below(ghostButton("Colocar o carregamento de hoje (valor real)") { askChargingToday() }, 12)
        c.below(text("Estimativa: o seguro, o desgaste e os impostos são repartidos pelos dias. Muda-os em Definições → Despesas e impostos.", 11f, C.faint), 8)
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

    // ---- Conselho: where to be along the day ----

    /** A number with its label under it, side by side with others. */
    private fun statColumn(value: String, label: String, valueColor: Int = C.text) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(text(value, 20f, valueColor, bold = true))
        addView(text(label, 11f, C.muted))
    }

    /** The advice of the day: a summary, the map, and the stretches of the day as a timeline. */
    private fun planPage(plan: DayPlan.Plan, outlines: List<Outline>): View {
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        col.addView(text(plan.title, 14f, C.muted))
        val work = plan.blocks.filter { !it.lunch }
        if (work.isEmpty()) {
            col.below(card().apply { addView(text(plan.text(), 14f, C.muted)) }, 14)
            return col
        }
        val minutes = max(1, work.sumOf { it.to - it.from })
        val average = work.sumOf { it.grossPerHourCents * (it.to - it.from) } / minutes
        val summary = card()
        val stats = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        stats.addView(statColumn("${hhmm(plan.blocks.first().from)} – ${hhmm(plan.blocks.last().to)}", "do dia"), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f))
        stats.addView(statColumn("~${(average / 100.0).roundToInt()} €/h", "média prevista", C.green), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        stats.addView(
            statColumn(if (plan.goalCents > 0) "${plan.goalCents / 100} €" else "${work.size}", if (plan.goalCents > 0) "meta do dia" else "zonas"),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        summary.addView(stats)
        col.below(summary, 14)

        val map = card()
        map.addView(spread(title("Mapa"), text("${work.size} zonas", 12f, C.muted, bold = true)))
        map.below(PlanMap.MapView(context, plan, outlines, legend = false).apply { clipToOutline = true; background = rounded(C.page, 14) }, 12)
        col.below(map, 12)

        col.below(sectionLabel("Onde estar", "Toca numa zona para ver o porquê"), 28)
        val mapped = work.filter { it.lat != null && it.lng != null }
        val best = work.maxOf { it.grossPerHourCents }.coerceAtLeast(1)
        for ((i, b) in plan.blocks.withIndex()) col.below(timelineRow(b, mapped.indexOf(b), best, first = i == 0, last = i == plan.blocks.lastIndex), 8)
        return col
    }

    /** One stretch of the plan on a vertical rail: the number (colour of its pin on the map), the hours, the place and the €/h. */
    private fun timelineRow(b: DayPlan.Block, k: Int, best: Long, first: Boolean, last: Boolean): View {
        val color = if (k >= 0) PlanMap.colorOf(k) else C.faint
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val rail = FrameLayout(context)
        rail.addView(
            View(context).apply { setBackgroundColor(C.line) },
            FrameLayout.LayoutParams(max(2, dp(2)), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER_HORIZONTAL).apply {
                topMargin = if (first) dp(20) else 0
                bottomMargin = if (last) dp(80) else -dp(8)
            },
        )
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
        rail.addView(badge, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply { topMargin = dp(8) })
        row.addView(rail, LinearLayout.LayoutParams(dp(34), LinearLayout.LayoutParams.MATCH_PARENT))

        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.parseColor("#1C212A"), 14, C.border)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val line = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val words = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(text("${hhmm(b.from)} – ${hhmm(b.to)}", 12f, C.muted, bold = true))
            addView(text(if (b.lunch) "Almoço" else (b.parish ?: b.zone), 17f, if (b.lunch) C.muted else C.text, bold = true))
            if (!b.lunch && b.parish != null) addView(text(b.zone, 12f, C.muted).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        }
        line.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (!b.lunch) {
            // The €/h as a pill: green when it is close to the best stretch of the day, amber when less, grey at the bottom.
            val share = b.grossPerHourCents.toDouble() / best
            val (fg, bg) = when {
                share >= 0.9 -> C.green to C.greenBg
                share >= 0.7 -> C.amber to C.amberBg
                else -> C.muted to C.grayBg
            }
            line.addView(
                text("~${(b.grossPerHourCents / 100.0).roundToInt()} €/h", 15f, fg, bold = true).apply {
                    background = rounded(bg, 10)
                    setPadding(dp(10), dp(5), dp(10), dp(5))
                },
            )
        }
        box.addView(line)
        if (!b.lunch) {
            val notes = listOfNotNull(
                "${(b.netPerHourCents / 100.0).roundToInt()} €/h já sem o custo dos km",
                if (b.cases > 0) "visto ${b.cases} vezes no teu histórico" else "estimativa (pouco histórico a esta hora)",
                b.note,
            ).joinToString("\n")
            val detail = text(notes, 13f, C.muted).apply {
                visibility = View.GONE
                setLineSpacing(0f, 1.2f)
                setPadding(0, dp(10), 0, 0)
            }
            box.addView(detail)
            box.setOnClickListener { detail.visibility = if (detail.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
        } else {
            box.alpha = 0.75f
        }
        row.addView(box, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    // ---- Semana tipo: the strong days and hours ----

    /** "06–10h", from the hours of a window. */
    private fun span(w: DayWindow) = String.format("%02d–%02dh", w.from, w.to)

    private fun euroH(cents: Int) = String.format(pt, "~%.0f €/h", cents / 100.0)

    /** Red (weak) to amber to green (strong) for [t] between 0 and 1: a scale with a clear difference between the hours. */
    private fun heat(t: Double): Int {
        val x = t.coerceIn(0.0, 1.0)
        fun mix(from: Int, to: Int, k: Double) = Color.rgb(
            (Color.red(from) + (Color.red(to) - Color.red(from)) * k).toInt(),
            (Color.green(from) + (Color.green(to) - Color.green(from)) * k).toInt(),
            (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * k).toInt(),
        )
        val red = Color.parseColor("#DC2626")
        val amber = Color.parseColor("#FACC15")
        val green = Color.parseColor("#22C55E")
        return if (x < 0.5) mix(red, amber, x * 2) else mix(amber, green, (x - 0.5) * 2)
    }

    /** A strip of the hours 06h to 22h of a weekday: each cell from red (weak) to green (strong) between the [low] and the [high] of the week (grey without data). */
    private fun heatStrip(d: WeekDay, low: Int, high: Int): View {
        val byHour = d.hours.associateBy { it.hour }
        val strip = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        for (h in 6..22) {
            val v = byHour[h]
            val color = if (v == null || high <= low) C.grayBg else heat((v.centsPerHour - low).toDouble() / (high - low))
            strip.addView(
                View(context).apply { background = rounded(color, 3) },
                LinearLayout.LayoutParams(0, dp(18), 1f).apply { setMargins(if (h == 6) 0 else dp(1), 0, dp(1), 0) },
            )
        }
        return strip
    }

    /**
     * The typical week from the history: the days from the best to the worst per hour, the hours of each day as a strip, the two best
     * windows (morning and afternoon) and when the day usually starts. To plan the days, not to follow every hour.
     */
    private fun weekCard(week: List<WeekDay>): View {
        val rank = WeekPlan.ranking(week)
        // The scale runs from the weakest to the strongest hour of the whole week, so the colours are comparable between the days.
        val all = week.flatMap { it.hours }.map { it.centsPerHour }
        val scaleLow = all.minOrNull() ?: 0
        val scaleHigh = all.maxOrNull() ?: 0
        val today = java.time.LocalDate.now().dayOfWeek.value % 7
        val c = card()
        val top = rank.take(2).joinToString(" e ") { WeekPlan.NAMES[it.weekday].orEmpty().lowercase(pt) }
        val low = rank.takeLast(2).reversed().joinToString(" e ") { WeekPlan.NAMES[it.weekday].orEmpty().lowercase(pt) }
        c.below(text("Mais forte por hora: ${top}. Mais fraco: ${low}.", 13f, C.text), 10)
        // The scale of the strips: 6h, 10h, 14h, 18h, 22h.
        val scale = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        for (label in listOf("6h", "10h", "14h", "18h", "22h")) scale.addView(text(label, 10f, C.faint), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        for (wd in WeekPlan.ORDER) {
            val d = week.firstOrNull { it.weekday == wd } ?: continue
            val position = rank.indexOf(d)
            val (fg, bg) = when {
                position < 2 -> C.green to C.greenBg
                position >= rank.size - 2 -> C.muted to C.grayBg
                else -> C.amber to C.amberBg
            }
            val box = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(if (wd == today) Color.parseColor("#1C2A22") else Color.parseColor("#1C212A"), 14, if (wd == today) C.green else C.border)
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }
            box.addView(spread(
                text(WeekPlan.NAMES[wd].orEmpty() + if (wd == today) " · hoje" else "", 15f, C.text, bold = true),
                text(euroH(d.grossPerHourCents), 14f, fg, bold = true).apply { background = rounded(bg, 10); setPadding(dp(10), dp(4), dp(10), dp(4)) },
            ))
            box.below(heatStrip(d, scaleLow, scaleHigh), 10)
            val morning = WeekPlan.morning(d)
            val afternoon = WeekPlan.afternoon(d)
            val windows = listOfNotNull(morning?.let { "manhã ${span(it)} (${euroH(it.centsPerHour)})" }, afternoon?.let { "tarde ${span(it)} (${euroH(it.centsPerHour)})" }).joinToString(" · ")
            if (windows.isNotEmpty()) box.below(text("Melhor: $windows", 12f, C.text), 8)
            val start = morning?.let { String.format("%02d:00", it.from) }
            box.below(text("Costumas começar às ${hhmm(d.firstMin)}" + (start?.let { " · arranque sugerido $it" } ?: ""), 12f, C.muted), 2)
            c.below(box, 10)
        }
        c.below(scale, 4)
        c.below(text("Vermelho = hora fraca, amarelo = média, verde = forte (quanto a hora pagou quando estavas a trabalhar nela). Inclui as tuas pausas: à hora de almoço costuma cair.", 11f, C.faint), 8)
        return c
    }

    // ---- Ganhos: by week and by month, with everything taken off ----

    private fun weekKey(d: DaySummary) = "${d.date.get(java.time.temporal.IsoFields.WEEK_BASED_YEAR)}-S${String.format("%02d", d.date.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR))}"

    /**
     * The first thing on the page Ganhos: the real net of the month in big, how much was invoiced and the time, the progress to the goal,
     * and the week and the hourly rate under it.
     */
    private fun heroCard(monthLabel: String, month: Totals?, week: Totals?, goalCents: Int): View {
        val c = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(C.heroBg, 22, C.heroLine)
            setPadding(dp(20), dp(18), dp(20), dp(20))
        }
        c.addView(title("Líquido real · $monthLabel"))
        if (month == null || month.days == 0) {
            c.below(text("–", 38f, C.faint, bold = true), 8)
            c.addView(text("Ainda sem dias terminados este mês", 13f, C.muted))
            return c
        }
        c.below(text(eur(month.realNetCents), 40f, if (month.realNetCents >= 0) C.green else C.red, bold = true), 6)
        c.addView(text("${eur(month.grossCents)} faturado · ${month.days} ${if (month.days == 1) "dia" else "dias"} · ${hours(month.hours)}", 13f, C.muted))
        if (goalCents > 0) {
            val share = (month.realNetCents * 100.0 / goalCents).roundToInt().coerceAtLeast(0)
            c.below(spread(text("Objetivo ${eurShort(goalCents)}", 12f, C.muted), text("$share%", 13f, if (share >= 100) C.green else C.amber, bold = true)), 16)
            val frac = (share / 100.0).coerceIn(0.0, 1.0).toFloat().coerceAtLeast(0.001f)
            val bar = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; background = rounded(C.grayBg, 5) }
            bar.addView(View(context).apply { background = rounded(if (share >= 100) C.green else C.amber, 5) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, frac))
            bar.addView(View(context), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, (1f - frac).coerceAtLeast(0.001f)))
            c.below(bar, 8, dp(10))
        }
        c.divider(18)
        val two = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        two.addView(statColumn(week?.takeIf { it.days > 0 }?.let { eur(it.realNetCents) } ?: "–", "esta semana"), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        two.addView(statColumn(perHour(month.realNetCents, month.hours), "líquido real por hora", C.green), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        c.below(two, 14)
        return c
    }

    /** The line under a period's receipt: the km (real and GPS), the hours and the net per hour. */
    private fun periodCaption(t: Totals): View =
        text("${String.format(pt, "%.0f km", t.km)}${if (t.kmReal) " (reais" + (if (t.gpsKm > 0) "; o GPS contou %.0f".format(pt, t.gpsKm) else "") + ")" else ""} · ${hours(t.hours)} · ${perHour(t.realNetCents, t.hours)} líquido real", 12f, C.faint)

    /** A week, a month or a day: the name and the real net; a tap opens the receipt, the figures the driver can correct, and the days. */
    private fun periodRow(label: String, sub: String, t: Totals, days: List<DaySummary> = emptyList(), monthKey: String? = null, weekKey: String? = null, weekEntry: WeekEntry? = null): View {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(C.card, 16, C.border)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val left = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(label, 16f, C.text, bold = true))
            addView(text(sub, 12f, C.muted))
        }
        val right = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            addView(text(eur(t.realNetCents), 19f, if (t.realNetCents >= 0) C.green else C.red, bold = true))
            addView(text(perHour(t.realNetCents, t.hours), 12f, C.muted))
        }
        box.addView(spread(left, right))
        val detail = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        detail.divider(14)
        detail.below(receipt(t.receipt()), 8)
        detail.below(periodCaption(t), 8)
        // The figures that can be corrected with what the apps and the statements say: one button each.
        val fixes = mutableListOf<Pair<String, () -> Unit>>()
        if (weekKey != null) {
            fixes += (if (weekEntry != null) "Alterar o faturado da semana" else "Faturado da semana (Uber e Bolt)") to { askWeekly(weekKey, label, weekEntry) }
        }
        if (monthKey != null) {
            fixes += (if (t.chargingReal) "Alterar os carregamentos do mês" else "Carregamentos do mês (valor real)") to { askCharging(monthKey, label, if (t.chargingReal) t.chargingCents else null) }
            fixes += (if (t.viaVerdeCents > 0) "Alterar as portagens da Via Verde" else "Portagens da Via Verde") to { askTolls(monthKey, label, if (t.viaVerdeCents > 0) t.viaVerdeCents else null) }
            fixes += (if (t.kmReal) "Alterar os km do mês" else "Km do mês (conta-quilómetros)") to { askKm(monthKey, label, if (t.kmReal) t.km else null) }
            fixes += "Km do carro agora" to { askReading(0.0) }
        }
        if (fixes.isNotEmpty()) {
            detail.below(text("VALORES REAIS", 11f, C.faint, bold = true).apply { letterSpacing = 0.1f }, 18)
            if (weekEntry != null) detail.below(text("Posto por ti: Uber ${eur(weekEntry.uberCents ?: 0)} · Bolt ${eur(weekEntry.boltCents ?: 0)}", 12f, C.muted), 4)
            else if (monthKey != null && !t.chargingReal) detail.below(text("O carregamento está estimado pelos km: com os relatórios da PowerDot podes pôr o valor exato.", 12f, C.faint), 4)
            else if (weekKey != null) detail.below(text("A Uber e a Bolt mostram o total da semana: se for diferente do que a app leu, põe o certo.", 12f, C.faint), 4)
            for ((label2, action) in fixes) detail.below(ghostButton(label2, action), 8)
        }
        if (days.size > 1) {
            val dayFmt = DateTimeFormatter.ofPattern("EEE d", pt)
            detail.below(text("DIAS", 11f, C.faint, bold = true).apply { letterSpacing = 0.1f }, 20)
            for (d in days.sortedBy { it.date }) {
                detail.below(spread(text(d.date.format(dayFmt).replace(".", ""), 13f, C.muted), text("${eur(d.realNetCents)} · ${hours(d.hours)}", 13f, C.text, bold = true)), 8)
            }
        }
        box.addView(detail)
        box.setOnClickListener { detail.visibility = if (detail.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
        return box
    }

    /** Km with a space between thousands: 72 340. */
    private fun kmText(km: Double) = km.roundToInt().toString().reversed().chunked(3).joinToString(" ").reversed()

    /**
     * The balance, at the end of Ganhos: this month against what another job would pay, how the last months went, and the car against its
     * planned sale (the km left, its estimated value). Only signals: the decision is the driver's.
     */
    private fun balanceCard(days: List<DaySummary>, jobCents: Int, car: CarProfile?, actual: Map<String, Int> = emptyMap(), tolls: Map<String, Int> = emptyMap(), km: Map<String, Double> = emptyMap()): View? {
        if (jobCents <= 0 && car == null) return null
        val c = card()
        c.addView(title("Trabalho e carro"))
        if (jobCents > 0) {
            val months = Balance.months(days, jobCents, LocalDate.now().toString().take(7), actual, tolls, km)
            val netNow = months.firstOrNull { it.current }?.netCents ?: 0
            c.below(text("Trabalho · este mês", 13f, C.muted), 12)
            c.below(spread(text(eur(netNow), 22f, if (netNow >= jobCents) C.green else C.text, bold = true), text("de ${eur(jobCents)} noutro trabalho", 12f, C.muted)), 4)
            val share = (netNow.toDouble() / jobCents).coerceIn(0.0, 1.0)
            val bar = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; background = rounded(C.grayBg, 4) }
            bar.addView(View(context).apply { background = rounded(if (netNow >= jobCents) C.green else C.amber, 4) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, share.toFloat().coerceAtLeast(0.001f)))
            bar.addView(View(context), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, (1 - share).toFloat().coerceAtLeast(0.001f)))
            c.below(bar, 8, dp(8))
            c.below(text(if (netNow >= jobCents) "Já passaste o que ganharias noutro trabalho ✓" else "Faltam ${eur(jobCents - netNow)} para igualar", 12f, C.muted), 6)
            months.firstOrNull { !it.current }?.let { last ->
                val verdict = when (last.verdict) {
                    "verde" -> chip("Compensou", C.green, C.greenBg)
                    "amarelo" -> chip("Por pouco", C.amber, C.amberBg)
                    else -> chip("Abaixo", C.red, Color.parseColor("#3D1F1F"))
                }
                val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                row.addView(text("Mês passado: ${eur(last.netCents)}", 13f, C.text, bold = true))
                row.addView(verdict, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(8) })
                c.below(row, 12)
            }
            val streak = Balance.belowStreak(months, jobCents)
            if (streak >= 2) c.below(text("Há $streak meses seguidos abaixo do que ganharias noutro trabalho.", 12f, C.amber, bold = true), 8)
        }
        if (car != null) {
            // The car is a small note at the bottom: its km can be edited in the settings (a tap goes there).
            if (jobCents > 0) c.divider(12)
            val advice = Balance.carAdvice(car)
            val color = when (advice.level) { "vender", "passou" -> C.red; "atencao" -> C.amber; else -> C.faint }
            val note = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(text("Carro · ${kmText(car.odometerKm)} km · vale ≈ ${eurShort(car.valueNowCents)}", 12f, C.muted))
                addView(text(advice.text + "  ›", 11f, color, bold = advice.level != "ok"))
                setOnClickListener { actions.openTab(NavBar.SETTINGS) }
            }
            c.below(note, 10)
        }
        return c
    }

    /** A dialog for a number (euros or %); [onValue] gets it. */
    private fun askNumber(title: String, message: String, current: String, hint: String, onValue: (Double) -> Unit) {
        val input = android.widget.EditText(context).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            this.hint = hint
            setText(current)
        }
        android.app.AlertDialog.Builder(context)
            .setTitle(title)
            .setMessage(message)
            .setView(input)
            .setPositiveButton("Guardar") { _, _ -> input.text.toString().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }?.let(onValue) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun num(cents: Int) = if (cents > 0) String.format(pt, "%.2f", cents / 100.0).replace(Regex("[.,]00$"), "") else ""

    /** One line of the card: the name, its value, and an arrow; a tap edits it. */
    private fun editRow(name: String, value: String, onClick: () -> Unit): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
            setOnClickListener { onClick() }
        }
        row.addView(text(name, 14f, C.text), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(text(value, 14f, C.green, bold = true))
        row.addView(text("  ›", 18f, C.faint))
        return row
    }

    /** Goals and expenses, editable from the page Ganhos (the rest of the expenses are in the settings). */
    private fun editCard(s: HomeState): View {
        val c = card()
        c.addView(spread(title("Objetivos e despesas"), text("toca para editar", 11f, C.faint)))
        val e = s.expenses
        fun line(name: String, value: String, onClick: () -> Unit) {
            c.divider(2)
            c.below(editRow(name, value, onClick), 0)
        }
        line("Objetivo do dia (faturado)", if (s.dayGoalCents > 0) eurShort(s.dayGoalCents) else "desligado") {
            askNumber("Objetivo do dia", "Quanto queres faturar num dia normal, em euros. Vazio ou 0 desliga.", num(s.dayGoalCents), "ex. 100") { actions.setValue("dayGoal", it) }
        }
        line("Objetivo do mês (líquido real)", if (s.monthGoalCents > 0) eurShort(s.monthGoalCents) else "desligado") {
            askNumber("Objetivo do mês", "O líquido real que queres fazer no mês, em euros. 0 desliga.", num(s.monthGoalCents), "ex. 2000") { actions.setValue("monthGoal", it) }
        }
        line("Seguro", eurShort(e.insuranceCents) + if (e.insurancePerYear) " por ano" else " por mês") {
            askNumber("Seguro do carro", "O valor do seguro, em euros (" + (if (e.insurancePerYear) "por ano" else "por mês") + ", como está nas Definições).", num(e.insuranceCents), "ex. 1000") { actions.setValue("insurance", it) }
        }
        line("Reserva para o IRS", String.format(pt, "%.1f%%", e.irsPct).replace(",0%", "%")) {
            askNumber("Reserva para o IRS", "A parte do faturado a pôr de lado, em %.", String.format(Locale.US, "%.1f", e.irsPct).removeSuffix(".0"), "ex. 6") { actions.setValue("irs", it) }
        }
        line("Segurança Social", if (e.socialSecurity) "reservada (14,98%)" else "isento") { actions.setValue("social", if (e.socialSecurity) 0.0 else 1.0) }
        line("Pneus e outras despesas", "Definições") { actions.openTab(NavBar.SETTINGS) }
        c.below(text("As alterações valem para os dias e meses daqui para a frente e para as contas que vês aqui.", 11f, C.faint), 8)
        return c
    }

    /** Asks what the Uber and the Bolt paid in a week, as their apps show it (tolls and tips included). */
    private fun askWeekly(weekKey: String, label: String, current: WeekEntry?) {
        fun field(hint: String, cents: Int?) = android.widget.EditText(context).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            this.hint = hint
            if (cents != null) setText(String.format(pt, "%.2f", cents / 100.0))
        }
        val uber = field("Uber, ex. 402,88", current?.uberCents)
        val bolt = field("Bolt, ex. 731,69", current?.boltCents)
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(uber)
            addView(bolt)
        }
        fun cents(e: android.widget.EditText) = e.text.toString().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }?.let { (it * 100).roundToInt() }
        android.app.AlertDialog.Builder(context)
            .setTitle("Faturado · " + label)
            .setMessage("O que a plataforma te pagou nesta semana, com portagens e gorjetas. Uber: Rendimentos totais mais Reembolsos. Bolt: Ganhos.")
            .setView(box)
            .setPositiveButton("Guardar") { _, _ -> actions.setWeekly(weekKey, cents(uber), cents(bolt)) }
            .setNeutralButton("Voltar ao lido") { _, _ -> actions.setWeekly(weekKey, null, null) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** The card that asks for the odometer reading (the 1st to the 3rd of the month): one reading is the end of the month before and the start of this one. */
    private fun odometerCard(carKm: Double): View {
        val c = card().apply { background = rounded(C.amberBg, 18, Color.parseColor("#5C4B14")) }
        c.addView(title("Km do carro"))
        c.below(text("Início do mês: escreve os km do conta-quilómetros. Esta leitura é o fim do mês passado e o início deste, e assim os km do mês ficam reais, ao lado dos que o GPS contou.", 13f, C.text), 8)
        c.below(pill("Colocar os km do carro", C.green, Color.parseColor("#0B0F17")) { askReading(carKm) }, 12)
        return c
    }

    /** Asks for the odometer reading as it is now. */
    private fun askReading(current: Double) {
        val input = android.widget.EditText(context).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "ex. 76800"
            if (current > 0) setText(String.format(Locale.US, "%.0f", current))
        }
        android.app.AlertDialog.Builder(context)
            .setTitle("Km do carro")
            .setMessage("Os km que o conta-quilómetros mostra agora. Fica guardado com a data de hoje: a leitura do dia 1 é o fim do mês passado e o início deste.")
            .setView(input)
            .setPositiveButton("Guardar") { _, _ ->
                val v = input.text.toString().replace(',', '.').toDoubleOrNull()
                if (v != null && v > 0) actions.addReading(v)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Asks what was paid for charging today, when it is known (a receipt, the charger's app). */
    private fun askChargingToday() {
        val input = android.widget.EditText(context).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "ex. 14,60"
        }
        android.app.AlertDialog.Builder(context)
            .setTitle("Carregamento de hoje")
            .setMessage("Quanto pagaste em carregamentos hoje, em euros. Fica no lugar da estimativa pelos km e o líquido de hoje acompanha.")
            .setView(input)
            .setPositiveButton("Guardar") { _, _ ->
                val v = input.text.toString().replace(',', '.').toDoubleOrNull()
                if (v != null && v >= 0) actions.setChargingToday((v * 100).roundToInt())
            }
            .setNeutralButton("Voltar ao estimado") { _, _ -> actions.setChargingToday(null) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** What to set aside for the social security and the IRS: this quarter so far and the last one (the social security is declared in the month after). */
    private fun taxCard(days: List<DaySummary>, e: ExpensePlan): View {
        val c = card()
        c.addView(spread(title("Impostos a pôr de lado"), text("estimativa", 11f, C.faint)))
        val now = TaxReserve.quarterStart(LocalDate.now())
        fun row(label: String, r: TaxReserve.Reserve) {
            c.below(spread(text(label, 14f, C.text, bold = true), text(eur(r.totalCents), 16f, C.green, bold = true)), 12)
            c.addView(text(if (e.socialSecurity) "Segurança Social ${eur(r.socialCents)} · IRS ${eur(r.irsCents)}" else "só IRS ${eur(r.irsCents)} (isento de Segurança Social)", 12f, C.muted))
        }
        row("Este trimestre (${TaxReserve.label(now)})", TaxReserve.reserve(days, now))
        row("Trimestre anterior (${TaxReserve.label(now.minusMonths(3))})", TaxReserve.reserve(days, now.minusMonths(3)))
        c.below(text("A Segurança Social declara-se em janeiro, abril, julho e outubro. Confirma os valores com o teu contabilista.", 11f, C.faint), 10)
        return c
    }

    /** Asks the km driven for work in the month, from the odometer: they replace the GPS ones for the costs that depend on the km. */
    private fun askKm(monthKey: String, label: String, current: Double?) {
        val input = android.widget.EditText(context).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "ex. 4800"
            if (current != null) setText(String.format(Locale.US, "%.0f", current))
        }
        android.app.AlertDialog.Builder(context)
            .setTitle("Km · " + label)
            .setMessage("Os km que fizeste a trabalhar neste mês, pelo conta-quilómetros (fim do mês menos o início, sem as voltas pessoais). O carregamento estimado e o desgaste passam a seguir estes km.")
            .setView(input)
            .setPositiveButton("Guardar") { _, _ ->
                val v = input.text.toString().replace(',', '.').toDoubleOrNull()
                if (v != null && v > 0) actions.setKm(monthKey, v)
            }
            .setNeutralButton("Voltar ao GPS") { _, _ -> actions.setKm(monthKey, null) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Asks what was paid in tolls in the month besides the bridges (the Via Verde statement). */
    private fun askTolls(monthKey: String, label: String, current: Int?) {
        val input = android.widget.EditText(context).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "ex. 45,60"
            if (current != null) setText(String.format(pt, "%.2f", current / 100.0))
        }
        android.app.AlertDialog.Builder(context)
            .setTitle("Portagens · " + label)
            .setMessage("O total das portagens que pagaste neste mês na Via Verde, em euros (sem as pontes, que a app já soma pelo GPS). Fica descontado ao líquido do mês.")
            .setView(input)
            .setPositiveButton("Guardar") { _, _ ->
                val v = input.text.toString().replace(',', '.').toDoubleOrNull()
                if (v != null && v >= 0) actions.setTolls(monthKey, if (v == 0.0) null else (v * 100).roundToInt())
            }
            .setNeutralButton("Remover") { _, _ -> actions.setTolls(monthKey, null) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Asks how much was really paid for charging in the month (from the PowerDot reports, for instance). */
    private fun askCharging(monthKey: String, label: String, current: Int?) {
        val input = android.widget.EditText(context).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "ex. 118,40"
            if (current != null) setText(String.format(pt, "%.2f", current / 100.0))
        }
        android.app.AlertDialog.Builder(context)
            .setTitle("Carregamentos · " + label)
            .setMessage("Quanto pagaste em eletricidade neste mês, em euros (os relatórios da PowerDot, por exemplo). Fica no lugar da estimativa pelos km.")
            .setView(input)
            .setPositiveButton("Guardar") { _, _ ->
                val v = input.text.toString().replace(',', '.').toDoubleOrNull()
                if (v != null && v >= 0) actions.setCharging(monthKey, (v * 100).roundToInt())
            }
            .setNeutralButton("Voltar ao estimado") { _, _ -> actions.setCharging(monthKey, null) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Earnings by week and by month (and by day): this week and this month on top, then the list, each with every expense taken off. */
    private fun earningsPage(rawDays: List<DaySummary>, jobCents: Int = 0, car: CarProfile? = null, actual: Map<String, Int> = emptyMap(), state: HomeState? = null): View {
        // What the driver put in for a week (the apps show it by week) replaces what the days read.
        val days = if (state != null) Workday.applyWeekly(rawDays, state.weeklyActuals, state.expenses) else rawDays
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        if (days.isEmpty()) {
            col.addView(card().apply {
                addView(title("Ainda sem dias terminados"))
                below(text("Cada dia que terminas fica aqui, com o líquido real (depois do seguro, dos pneus, da desvalorização e dos impostos), somado por semana e por mês.", 14f, C.muted), 10)
            })
            balanceCard(days, jobCents, car, actual, state?.extraTolls.orEmpty(), state?.monthKm.orEmpty())?.let { col.below(it, 12) }
            if (state != null) col.below(editCard(state), 12)
            if (state?.odometerDue == true) col.below(odometerCard(state.carKm), 12)
            return col
        }
        val today = LocalDate.now()
        if (state?.odometerDue == true) col.below(odometerCard(state.carKm), 0)
        val thisWeek = days.filter { weekKey(it) == weekKey(DaySummary.of(today, 0L, null, 0.0, 0, CarCosts())) }
        val thisMonth = days.filter { it.date.year == today.year && it.date.month == today.month }
        val monthNow = Workday.byMonth(days, actual, state?.extraTolls.orEmpty(), state?.monthKm.orEmpty()).firstOrNull { it.first == today.toString().take(7) }?.second ?: Workday.totals(thisMonth)
        val monthName = today.format(DateTimeFormatter.ofPattern("MMMM", pt))
        col.below(heroCard(monthName, monthNow, Workday.totals(thisWeek), state?.monthGoalCents ?: 0), if (state?.odometerDue == true) 12 else 0)
        col.below(sectionLabel("Histórico", "Toca numa linha para ver as contas e corrigir os valores"), 28)

        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val tabs = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rounded(C.card, 14, C.border)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val dayFmt = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", pt)
        val shortFmt = DateTimeFormatter.ofPattern("d MMM", pt)
        val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy", pt)
        fun show(k: Int) {
            for (i in 0 until tabs.childCount) (tabs.getChildAt(i) as TextView).apply {
                background = if (i == k) rounded(C.grayBg, 10) else null
                setTextColor(if (i == k) C.text else C.faint)
            }
            list.removeAllViews()
            when (k) {
                0 -> for ((key, t) in Workday.byWeek(days).take(12)) {
                    val inWeek = days.filter { weekKey(it) == key }
                    val first = inWeek.minOf { it.date }.with(java.time.DayOfWeek.MONDAY)
                    val range = "${first.format(shortFmt).replace(".", "")} – ${first.plusDays(6).format(shortFmt).replace(".", "")}"
                    list.below(periodRow("Semana ${key.substringAfter("-S").trimStart('0')}", "$range · ${t.days} ${if (t.days == 1) "dia" else "dias"} · ${hours(t.hours)}", t, inWeek, null, key, state?.weeklyActuals?.get(key)), 8)
                }
                1 -> for ((key, t) in Workday.byMonth(days, actual, state?.extraTolls.orEmpty(), state?.monthKm.orEmpty()).take(12)) {
                    val inMonth = days.filter { it.date.toString().startsWith(key) }
                    val label = LocalDate.parse("$key-01").format(monthFmt).replaceFirstChar { it.uppercase(pt) }
                    list.below(periodRow(label, "${t.days} ${if (t.days == 1) "dia" else "dias"} · ${hours(t.hours)}", t, inMonth, key), 8)
                }
                else -> for (d in days.takeLast(14).reversed()) {
                    val t = Workday.totals(listOf(d))
                    list.below(periodRow(d.date.format(dayFmt).replaceFirstChar { it.uppercase(pt) }, "${String.format(pt, "%.0f km", d.km)} · ${hours(d.hours)}", t), 8)
                }
            }
        }
        listOf("Semanas", "Meses", "Dias").forEachIndexed { i, label ->
            tabs.addView(text(label, 14f, C.faint, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(9), 0, dp(9))
                setOnClickListener { show(i) }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        col.below(tabs, 12)
        col.below(list, 4)
        show(0)
        col.below(sectionLabel("Balanço e impostos", "Sinais para decidir; a decisão é tua"), 28)
        balanceCard(days, jobCents, car, actual, state?.extraTolls.orEmpty(), state?.monthKm.orEmpty())?.let { col.below(it, 10) }
        if (state != null) col.below(taxCard(days, state.expenses), 12)
        if (state != null) {
            col.below(sectionLabel("Ajustes", "Objetivos e despesas que mudam as contas"), 28)
            col.below(editCard(state), 10)
        }
        return col
    }
}
