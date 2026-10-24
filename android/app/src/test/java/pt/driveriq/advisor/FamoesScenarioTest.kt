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
import java.time.ZonedDateTime

/**
 * An Uber Comfort offer of 6,07 € from Famões to Rua Xavier de Araújo (Lisboa), Tuesday 27/10 at 15:14, medium day.
 */
class FamoesScenarioTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    private val now: ZonedDateTime = ZonedDateTime.of(LocalDate.parse("2026-10-27"), LocalTime.of(15, 14), Zones.LISBON)
    private val texts = listOf(
        "Comfort", "6,07 €", "Após dedução de taxa de serviço", "4 min (1.5 km) de distância", "Praceta 19 de Abril, 1685-907 Famões, PT",
        "Viagem de 14 min (7.5 km)", "R. Xavier de Araújo, 1600-226 Lisboa, Portugal", "Aceitar",
    )

    private fun load(): AdvisorModel? = System.getenv("DRIVERIQ_MODEL")?.let { File(it) }?.takeIf { it.exists() }?.let { AdvisorModel.parse(it.readText()) }

    private fun view(m: AdvisorModel): AdviceView {
        val zones = Zones(m.zones)
        val offer = OfferParser.parse("uber", texts)!!
        val dest = Engine.locateOffline(m, zones, offer.destinationAddress)
        val here = Engine.locateOffline(m, zones, offer.pickupAddress)
        // A slow day: few offers per hour against the usual, so waits are stretched.
        val day = DayView(DayLevel.NORMAL, "Dia normal", "movimento médio", 1.0)
        val opts = SimOptions(costPerKmCents = m.defaultCostPerKmCents, emptyKmPerTrip = m.emptyKmPerTrip, waitFactor = day.waitFactor, runs = 3000)
        val pickupMin = offer.pickupMin ?: 5.0
        val tripMin = offer.tripMin ?: 20.0
        val advice = Advisor.adviseOffer(m.after, Offer(offer.earningsCents, pickupMin, tripMin, Engine.situation(dest, now), offer.pickupKm, offer.tripKm), Engine.situation(here, now), opts)
        val arrival = now.toLocalTime().plusMinutes(Math.round(pickupMin + tripMin))
        val base = AdviceView(offer, advice, dest, here, m.defaultCostPerKmCents, pickupMin + tripMin, arrival, day, earnedTodayCents = null, goalCents = 0, big = offer.earningsCents >= 3000)
        val home = Engine.locateOffline(m, zones, "x, 2840 Seixal")
        val rules = DriverRules(43, 1280, null, null, 0)
        val verdict = Rules.apply(base, rules, now.hour * 60 + now.minute, null, offer.surge)
        return base.copy(verdict = verdict)
    }

    private fun screen(level: String): View {
        val v = view(load()!!)
        val ctx = paparazzi.context
        val dp = ctx.resources.displayMetrics.density
        val card = AdviceCard(ctx, 0)
        val dot = level == "bola"
        return FrameLayout(ctx).apply {
            setBackgroundColor(Color.parseColor("#20242B"))
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((16 * dp).toInt(), (20 * dp).toInt(), (16 * dp).toInt(), (20 * dp).toInt())
                background = GradientDrawable().apply { setColor(Color.parseColor("#0F1115")); cornerRadius = 20 * dp }
                addView(TextView(ctx).apply { text = "Comfort · 6,07 €"; setTextColor(Color.parseColor("#E5E7EB")); textSize = 16f })
                addView(TextView(ctx).apply { text = "4 min (1,5 km) · Viagem de 14 min (7,5 km)"; setTextColor(Color.parseColor("#9CA3AF")); textSize = 13f })
                addView(TextView(ctx).apply { text = "R. Xavier de Araújo, Lisboa  ·  [ Aceitar ]"; setTextColor(Color.parseColor("#6B7280")); textSize = 13f })
            }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (190 * dp).toInt(), Gravity.BOTTOM))
            val content = when (level) {
                "bola" -> card.buildDot(v) {}
                "medio" -> card.buildCompact(v) {}
                "resumido" -> card.build(v, false) {}
                else -> card.build(v, true) {}
            }
            addView(content, FrameLayout.LayoutParams(if (dot) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, if (dot) Gravity.TOP or Gravity.CENTER_HORIZONTAL else Gravity.TOP).apply {
                setMargins((12 * dp).toInt(), (40 * dp).toInt(), (12 * dp).toInt(), 0)
            })
        }
    }

    @Test fun report() {
        val m = load()
        assumeTrue(m != null)
        val v = view(m!!)
        val a = v.advice
        val vd = v.verdict!!
        File("build/famoes.txt").writeText(
            buildString {
                appendLine("Destino: ${v.destination?.zone?.label} · fonte ${v.destination?.source} · freguesia ${v.destination?.freguesia}")
                appendLine("23,45 € · ${v.offerMin.toInt()} min · €/km ${"%.2f".format(607 / 100.0 / 9.0)} · €/h ${"%.2f".format(607 / 100.0 / (v.offerMin / 60))}")
                appendLine("Luz do advisor: ${a.light} · depois das regras: ${vd.light} · ganho ${vd.gainCents} c")
                appendLine("Aceitar ${a.accept.net50} c · Recusar ${a.decline.net50} c · evidência ${a.accept.evidence.level} (${a.accept.evidence.samples}) · longe=${a.accept.evidence.far}")
                appendLine("viagem em 10 min lá ${(a.accept.pNextWithin10 * 100).toInt()}% · espera>30 ${(a.accept.pWaitOver30 * 100).toInt()}% · pReturn ${a.accept.pReturn} · roundTrip ${a.roundTrip} · fewData ${a.fewData} · stuck ${a.stuckRisk}")
                vd.notes.forEach { appendLine("Nota: ${it.text}") }
                appendLine("Chegada ${v.arrival}")
            },
        )
    }

    @Test fun bola() { assumeTrue(load() != null); paparazzi.snapshot(screen("bola")) }
    @Test fun medio() { assumeTrue(load() != null); paparazzi.snapshot(screen("medio")) }
    @Test fun resumido() { assumeTrue(load() != null); paparazzi.snapshot(screen("resumido")) }
    @Test fun completo() { assumeTrue(load() != null); paparazzi.snapshot(screen("completo")) }
}
