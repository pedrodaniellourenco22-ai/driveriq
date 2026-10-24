package pt.driveriq.advisor

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * A real offer read from a screenshot (texts as the accessibility service would see them), run through
 * the real model as on a Saturday at 12:00, first trip of the day. Writes build/proposta.txt and the card
 * in its three levels. Runs only when DRIVERIQ_MODEL points to the model (personal data).
 */
class RealOfferPreview {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    // Reading order of the Uber screen: the earnings bubble at the top, then the offer sheet.
    private val texts = listOf(
        "5,52 €", "Hoje", "Uber", "Comfort", "Exclusivo", "4,39 €", "Após dedução de taxa de serviço",
        "8 min (4.5 km) de distância", "Lisboa", "Viagem de 1 min (0.2 km)", "Lisboa", "Aceitar",
    )

    private fun load(): AdvisorModel? {
        val path = System.getenv("DRIVERIQ_MODEL") ?: return null
        return File(path).takeIf { it.exists() }?.let { AdvisorModel.parse(it.readText()) }
    }

    private fun advise(m: AdvisorModel, offer: ParsedOffer, now: ZonedDateTime): AdviceView {
        val zones = Zones(m.zones)
        val here = zones.fromAddress(offer.pickupAddress ?: "x, 1100-001 Lisboa")?.let { Engine.Located(it) }
        val dest = zones.fromAddress(offer.destinationAddress)?.let { Engine.Located(it) }
        fun sit(l: Engine.Located?) = Zones.situation(l?.zone ?: Zone("?", "?", "?"), now).copy(lat = l?.lat, lng = l?.lng, freguesia = l?.freguesia)
        val cost = m.defaultCostPerKmCents
        val day = DayView(DayLevel.A_APRENDER, "A aprender o dia", "primeira proposta do dia", 1.0)
        val opts = SimOptions(costPerKmCents = cost, emptyKmPerTrip = m.emptyKmPerTrip, waitFactor = day.waitFactor, runs = 1000)
        val pickupMin = offer.pickupMin ?: 5.0
        val tripMin = offer.tripMin ?: 8.0
        val advice = Advisor.adviseOffer(
            m.after,
            Offer(offer.earningsCents, pickupMin, tripMin, sit(dest), offer.pickupKm, offer.tripKm),
            sit(here), opts,
        )
        val arrival = now.toLocalTime().plusMinutes(Math.round(pickupMin + tripMin))
        val base = AdviceView(offer, advice, dest, here, cost, pickupMin + tripMin, arrival, day)
        val rules = DriverRules(43, 1280, null, null, 0)
        val verdict = Rules.apply(base, rules, now.hour * 60 + now.minute, null, offer.surge)
        return base.copy(verdict = verdict, goalCents = 0)
    }

    private val saturdayNoon: ZonedDateTime = ZonedDateTime.of(LocalDate.parse("2026-10-24"), LocalTime.of(12, 0), ZoneId.of("Europe/Lisbon"))

    @Test
    fun writesTheAdvice() {
        val m = load()
        assumeTrue(m != null)
        val t0 = System.nanoTime()
        val offer = OfferParser.parse("uber", texts)!!
        val tParse = (System.nanoTime() - t0) / 1e6
        val cold = System.nanoTime()
        val v = advise(m!!, offer, saturdayNoon)
        val tCold = (System.nanoTime() - cold) / 1e6
        val warm = (1..5).map { val s = System.nanoTime(); advise(m, offer, saturdayNoon); (System.nanoTime() - s) / 1e6 }
        val a = v.advice
        val verdict = v.verdict!!
        val km = (offer.pickupKm ?: 0.0) + (offer.tripKm ?: 0.0)
        File("build/proposta.txt").writeText(buildString {
            appendLine("Lido: ${offer.earningsCents / 100.0} € · recolha ${offer.pickupMin} min ${offer.pickupKm} km · viagem ${offer.tripMin} min ${offer.tripKm} km")
            appendLine("Recolha: ${offer.pickupAddress} · Destino: ${offer.destinationAddress}")
            appendLine("Zona de destino: ${v.destination?.zone?.label} · freguesia ${v.destination?.freguesia}")
            appendLine("€/km (proposta): ${"%.2f".format(offer.earningsCents / 100.0 / km)} · €/h (proposta): ${"%.2f".format(offer.earningsCents / 100.0 / (v.offerMin / 60))}")
            appendLine("Luz do advisor: ${a.light} · luz depois das regras: ${verdict.light} · stuckRisk=${a.stuckRisk}")
            appendLine("Aceitar net50: ${a.accept.net50} c · Recusar net50: ${a.decline.net50} c · ganho: ${verdict.gainCents} c")
            appendLine("Evidência: ${a.accept.evidence.level} (${a.accept.evidence.samples} casos)")
            appendLine("p próxima proposta em 10/20 min: ${a.accept.pNextWithin10} / ${a.accept.pNextWithin20} · espera mediana: ${a.accept.firstWait50} min · p espera>30: ${a.accept.pWaitOver30} · destinos: ${a.accept.nextTop} · pReturn ${a.accept.pReturn}")
            appendLine("Mínimos: ${verdict.minKmToday} c/km, ${verdict.minHourToday} c/h · ${verdict.minWhy}")
            verdict.notes.forEach { appendLine("Nota: ${it.text}") }
            appendLine("Chegada: ${v.arrival}")
            appendLine("Tempo (PC): leitura ${"%.1f".format(tParse)} ms · 1.º cálculo ${"%.0f".format(tCold)} ms · seguintes ${warm.joinToString { "%.0f".format(it) }} ms")
        })
        // The three levels, on a stand-in of the offer screen.
        for ((name, level) in listOf("bola" to 0, "resumido" to 1, "completo" to 2)) File("build/proposta-$name.flag").writeText("$level")
        paparazzi.snapshot(screen(v, expanded = false, dot = true))
    }

    private fun screen(v: AdviceView, expanded: Boolean, dot: Boolean): View {
        val ctx = paparazzi.context
        val dp = ctx.resources.displayMetrics.density
        return FrameLayout(ctx).apply {
            setBackgroundColor(Color.parseColor("#20242B"))
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((16 * dp).toInt(), (20 * dp).toInt(), (16 * dp).toInt(), (20 * dp).toInt())
                background = GradientDrawable().apply { setColor(Color.parseColor("#0F1115")); cornerRadius = 20 * dp }
                addView(TextView(ctx).apply { text = "Comfort · 4,39 €"; setTextColor(Color.parseColor("#E5E7EB")); textSize = 16f })
                addView(TextView(ctx).apply { text = "(ecrã da Uber — botão Aceitar)"; setTextColor(Color.parseColor("#6B7280")); textSize = 13f })
            }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (190 * dp).toInt(), Gravity.BOTTOM))
            val card = AdviceCard(ctx, 0)
            addView(if (dot) card.buildDot(v) {} else card.build(v, expanded) {}, FrameLayout.LayoutParams(if (dot) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, if (dot) Gravity.TOP or Gravity.CENTER_HORIZONTAL else Gravity.TOP).apply {
                setMargins((12 * dp).toInt(), (40 * dp).toInt(), (12 * dp).toInt(), 0)
            })
        }
    }

    @Test
    fun cardResumido() {
        val m = load()
        assumeTrue(m != null)
        val v = advise(m!!, OfferParser.parse("uber", texts)!!, saturdayNoon)
        paparazzi.snapshot(screen(v, expanded = false, dot = false))
    }

    @Test
    fun cardCompleto() {
        val m = load()
        assumeTrue(m != null)
        val v = advise(m!!, OfferParser.parse("uber", texts)!!, saturdayNoon)
        paparazzi.snapshot(screen(v, expanded = true, dot = false))
    }
}
