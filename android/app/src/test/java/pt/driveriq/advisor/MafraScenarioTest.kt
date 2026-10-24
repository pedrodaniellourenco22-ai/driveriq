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
 * A slow Wednesday morning: 20 € made by 10:00 against a goal of 100 €, home at 14:00. Then an Uber offer of 23,45 € to the bus
 * station of Mafra (about 45 km, 1 h). The card in its levels, on the real model (runs only when DRIVERIQ_MODEL is set).
 */
class MafraScenarioTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    private val now: ZonedDateTime = ZonedDateTime.of(LocalDate.parse("2026-10-28"), LocalTime.of(10, 0), Zones.LISBON)
    private val texts = listOf(
        "UberX", "23,45 €", "Após dedução de taxa de serviço", "4 min (1.5 km) de distância", "Avenida da República 50, Lisboa",
        "Viagem de 1 h 1 min (44.8 km)", "Estação de Autocarros de Mafra, Mafra", "Aceitar",
    )

    private fun load(): AdvisorModel? = System.getenv("DRIVERIQ_MODEL")?.let { File(it) }?.takeIf { it.exists() }?.let { AdvisorModel.parse(it.readText()) }

    private fun view(m: AdvisorModel): AdviceView {
        val zones = Zones(m.zones)
        val offer = OfferParser.parse("uber", texts)!!
        val dest = Engine.locateOffline(m, zones, offer.destinationAddress)
        val here = Engine.locateOffline(m, zones, offer.pickupAddress)
        // A slow day: few offers per hour against the usual, so waits are stretched.
        val day = DayView(DayLevel.FRACO, "Dia fraco", "2 propostas/h (normal 6) · 0,38 €/km (normal 0,52)", 1.7, payKm = 0.75, payHour = 0.8)
        val opts = SimOptions(costPerKmCents = m.defaultCostPerKmCents, emptyKmPerTrip = m.emptyKmPerTrip, waitFactor = day.waitFactor, runs = 3000)
        val pickupMin = offer.pickupMin ?: 5.0
        val tripMin = offer.tripMin ?: 20.0
        val advice = Advisor.adviseOffer(m.after, Offer(offer.earningsCents, pickupMin, tripMin, Engine.situation(dest, now), offer.pickupKm, offer.tripKm), Engine.situation(here, now), opts)
        val arrival = now.toLocalTime().plusMinutes(Math.round(pickupMin + tripMin))
        val base = AdviceView(offer, advice, dest, here, m.defaultCostPerKmCents, pickupMin + tripMin, arrival, day, earnedTodayCents = 2000, goalCents = 10000)
        val home = Engine.locateOffline(m, zones, "x, 2840 Seixal")
        val rules = DriverRules(43, 1280, home, 14 * 60, 10000)
        val verdict = Rules.apply(base, rules, now.hour * 60 + now.minute, 2000, offer.surge)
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
                addView(TextView(ctx).apply { text = "UberX · 23,45 €"; setTextColor(Color.parseColor("#E5E7EB")); textSize = 16f })
                addView(TextView(ctx).apply { text = "4 min (1,5 km) · Viagem de 1 h 1 min (44,8 km)"; setTextColor(Color.parseColor("#9CA3AF")); textSize = 13f })
                addView(TextView(ctx).apply { text = "Estação de Autocarros de Mafra  ·  [ Aceitar ]"; setTextColor(Color.parseColor("#6B7280")); textSize = 13f })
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
        File("build/mafra.txt").writeText(
            buildString {
                appendLine("Destino: ${v.destination?.zone?.label} · fonte ${v.destination?.source} · freguesia ${v.destination?.freguesia}")
                appendLine("23,45 € · ${v.offerMin.toInt()} min · €/km ${"%.2f".format(2345 / 100.0 / 46.3)} · €/h ${"%.2f".format(2345 / 100.0 / (v.offerMin / 60))}")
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
