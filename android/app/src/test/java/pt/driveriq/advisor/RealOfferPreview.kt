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
 * Real offers read from screenshots (the texts as the accessibility service would see them), run through
 * the real model on the day and time of the screenshot, first trip of the day. Writes build/proposta-*.txt
 * and the card in its levels. Runs only when DRIVERIQ_MODEL points to the model (personal data).
 */
class RealOfferPreview {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    /** A screenshot: platform, the texts in reading order, when it was taken, and a label for the stand-in screen. */
    private class Case(val name: String, val texts: List<String>, val at: ZonedDateTime, val label: String, val platform: String = "uber")

    private val lisbon = ZoneId.of("Europe/Lisbon")

    // Saturday 24/10, 12:00. The earnings bubble ("5,52 € / Hoje") is at the top, then the offer sheet.
    private val saturday = Case(
        "sabado",
        listOf("5,52 €", "Hoje", "Uber", "Comfort", "Exclusivo", "4,39 €", "Após dedução de taxa de serviço", "8 min (4.5 km) de distância", "Lisboa", "Viagem de 1 min (0.2 km)", "Lisboa", "Aceitar"),
        ZonedDateTime.of(LocalDate.parse("2026-10-24"), LocalTime.of(12, 0), lisbon), "Comfort · 4,39 €",
    )

    // Tuesday 27/10, 11:40: price, two breakdown lines under it, and full street addresses.
    private val tuesday = Case(
        "terca",
        listOf(
            "UberX Priority", "Exclusivo", "5,05 €", "Após dedução de taxa de serviço", "10% Regalia Pro incluída", "+1,03 € incluídos para recolha",
            "5 min (1.1 km) de distância", "R. da Palmeira 23, 1200-311 Lisboa, Portugal, Lisbon", "Viagem de 11 min (2.7 km)", "Rua Correia Teles 36, Lisboa", "Aceitar",
        ),
        ZonedDateTime.of(LocalDate.parse("2026-10-27"), LocalTime.of(11, 40), lisbon), "UberX Priority · 5,05 €",
    )

    // Tuesday 27/10, 17:35: Uber Electric, 20 km to the pickup (Uber left its time blank), "Selecionar" button.
    private val evening = Case(
        "terca-tarde",
        listOf(
            "Electric", "€ 13,49", "Após dedução de taxa de serviço", "$(duration) min (20 km) de distância", "Avenida Doutor Desidério Cambournac, Sintra",
            "Viagem de 22 minutos min (21.7 km km)", "Estrada de Benfica 795, Lisboa", "< de 1 km do carregamento rápido", "Selecionar",
        ),
        ZonedDateTime.of(LocalDate.parse("2026-10-27"), LocalTime.of(17, 35), lisbon), "Electric · € 13,49",
    )

    // Tuesday 27/10, 08:11: Uber Share in Cascais, street and door number but no postal code.
    private val morning = Case(
        "terca-manha",
        listOf(
            "Share", "Exclusivo", "2,03 €", "Após dedução de taxa de serviço", "8 min (4.7 km) de distância", "Rua Hermenegildo Capelo 116, Cascais",
            "Viagem de 7 min (3.2 km)", "Rua Marquês de Pombal 6, Cascais", "Aceitar",
        ),
        ZonedDateTime.of(LocalDate.parse("2026-10-27"), LocalTime.of(8, 11), lisbon), "Share · 2,03 €",
    )

    // Tuesday 27/10, 18:49: UberX from Odivelas to Oeiras, a red battery banner at the top, street and number only.
    private val dusk = Case(
        "terca-fim-tarde",
        listOf(
            "Resta-lhe 12% de bateria do telemóvel. Considere ligar a um carregador em breve.", "Bolt", "UberX", "Exclusivo", "8,19 €", "Após dedução de taxa de serviço",
            "2 min (0.6 km) de distância", "Rua Principal LT2, Odivelas", "Viagem de 22 min (20.9 km)", "Rua Rogério de Figueiroa Rego 7, Oeiras", "Aceitar",
        ),
        ZonedDateTime.of(LocalDate.parse("2026-10-27"), LocalTime.of(18, 49), lisbon), "UberX · 8,19 €",
    )

    // Bolt offer as GigU's card shows it (no clock on the picture: Monday 26/10 morning, 09:00 assumed): Amadora → Setúbal, 54 km.
    private val bolt = Case(
        "bolt-setubal",
        listOf(
            "Bolt", "Portagem • 2,20 €", "22,98 € (Líquidos, incluindo impostos)", "2 min • 0.8 km", "R. Dom Dinis 7, Amadora 2720-163",
            "44 min • 54.1 km", "Atlantic Ferris, Doca do Comércio, Setúbal", "Aceitar",
        ),
        ZonedDateTime.of(LocalDate.parse("2026-10-26"), LocalTime.of(9, 0), lisbon), "Bolt · 22,98 €", "bolt",
    )

    // The real Bolt screen, in Aveiro (a city with no history): postal codes on both addresses. Monday morning.
    private val aveiro = Case(
        "bolt-aveiro",
        listOf(
            "Recusar", "Economy", "2,36 € (Líquidos, incluindo impostos)", "Wakala", "2 min • 0.9 km", "Rua do Loureiro 3, Aveiro 3810-164",
            "4 min • 1.8 km", "Loja do Cidadão de Aveiro, Rua Dr.Orlando de Oliveira 41, Aveiro 3800-990", "Aceitar",
        ),
        ZonedDateTime.of(LocalDate.parse("2026-10-26"), LocalTime.of(9, 0), lisbon), "Bolt · 2,36 €", "bolt",
    )

    // Real Bolt screen, Monday morning: Lisbon to the airport (departures), no postal code on either address.
    private val airport = Case(
        "bolt-aeroporto",
        listOf(
            "Recusar", "4.5 km · 9 min", "Bolt", "4,17 € (Líquidos, incluindo impostos)", "Antonio", "6 min • 2.3 km", "Rua Francisco Sanches 120, Lisboa",
            "9 min • 4.5 km", "Terminal 1 - Partidas - Kiss&Fly, Aeroporto de Lisboa (LIS)", "Aceitar",
        ),
        ZonedDateTime.of(LocalDate.parse("2026-10-26"), LocalTime.of(9, 0), lisbon), "Bolt · 4,17 €", "bolt",
    )

    // Uber: Lisbon to Peniche, 74.6 km, 29,19 € ("Viagem longa" tag). No clock on the picture: Monday morning 09:00 assumed.
    private val peniche = Case(
        "peniche",
        listOf(
            "UberX", "Exclusivo", "29,19 €", "Após dedução de taxa de serviço", "4 min (2.3 km) de distância", "Rua Actor António Silva 9, Lisboa",
            "Viagem de 1 h 1 min (74.6 km)", "Rua Rei Dom Dinis 16, Peniche", "Viagem longa (mais de 30 min)", "Aceitar",
        ),
        ZonedDateTime.of(LocalDate.parse("2026-10-26"), LocalTime.of(9, 0), lisbon), "UberX · 29,19 €",
    )

    // A made-up offer (the distances and times are estimates): Restelo to the airport, Tuesday 27/10 at 10:35, 11 €.
    private val helen = Case(
        "helen-keller",
        listOf(
            "UberX", "Exclusivo", "11,00 €", "Após dedução de taxa de serviço", "4 min (1.2 km) de distância", "Avenida Helen Keller, 1400-081 Lisboa",
            "Viagem de 22 min (13 km)", "Terminal 1 - Partidas - Kiss&Fly, Aeroporto de Lisboa (LIS)", "Aceitar",
        ),
        ZonedDateTime.of(LocalDate.parse("2026-10-27"), LocalTime.of(10, 35), lisbon), "UberX · 11,00 €",
    )

    // Uber: Amadora to Seixal, 25.9 km, 10,66 €. Wednesday 28/10 at 10:00.
    private val seixal = Case(
        "quarta-seixal",
        listOf(
            "UberX", "10,66 €", "Após dedução de taxa de serviço", "5 min (2.2 km) de distância", "Praceta Comércio 5A, Amadora",
            "Viagem de 29 min (25.9 km)", "Rua Dr. Emídio Guilherme Garcia Mendes 30, Seixal", "Corresponder",
        ),
        ZonedDateTime.of(LocalDate.parse("2026-10-28"), LocalTime.of(10, 0), lisbon), "UberX · 10,66 €",
    )

    private fun load(): AdvisorModel? {
        val path = System.getenv("DRIVERIQ_MODEL") ?: return null
        return File(path).takeIf { it.exists() }?.let { AdvisorModel.parse(it.readText()) }
    }

    /** Like Engine.locate without the phone (no GPS, no network): the same lookups, from the model alone. */
    private fun locate(m: AdvisorModel, zones: Zones, address: String?): Engine.Located? = Engine.locateOffline(m, zones, address)

    private fun advise(m: AdvisorModel, offer: ParsedOffer, now: ZonedDateTime): AdviceView {
        val zones = Zones(m.zones)
        val found = locate(m, zones, offer.destinationAddress)
        val here = locate(m, zones, offer.pickupAddress) ?: zones.fromAddress("x, 1100-001 Lisboa")?.let { Engine.Located(it) }
        val dest = Engine.narrowByTrip(found, offer, if (found != null && found.candidates.size > 1) locate(m, zones, offer.pickupAddress) else null, here)
        fun sit(l: Engine.Located?) = Engine.situation(l, now)
        val cost = m.defaultCostPerKmCents
        val day = DayView(DayLevel.A_APRENDER, "A aprender o dia", "primeira proposta do dia", 1.0)
        val opts = SimOptions(costPerKmCents = cost, emptyKmPerTrip = m.emptyKmPerTrip, waitFactor = day.waitFactor, runs = 1000)
        val pickupMin = offer.pickupMin ?: Engine.estimatePickupMin(offer.pickupKm)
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

    private fun report(c: Case) {
        val m = load()
        assumeTrue(m != null)
        val t0 = System.nanoTime()
        val offer = OfferParser.parse(c.platform, c.texts)!!
        val tParse = (System.nanoTime() - t0) / 1e6
        val cold = System.nanoTime()
        val v = advise(m!!, offer, c.at)
        val tCold = (System.nanoTime() - cold) / 1e6
        val warm = (1..5).map { val s = System.nanoTime(); advise(m, offer, c.at); (System.nanoTime() - s) / 1e6 }
        val a = v.advice
        val verdict = v.verdict!!
        val km = (offer.pickupKm ?: 0.0) + (offer.tripKm ?: 0.0)
        File("build/proposta-${c.name}.txt").writeText(buildString {
            appendLine("Lido: ${offer.earningsCents / 100.0} € · recolha ${offer.pickupMin} min ${offer.pickupKm} km · viagem ${offer.tripMin} min ${offer.tripKm} km")
            appendLine("Recolha: ${offer.pickupAddress} · Destino: ${offer.destinationAddress}")
            appendLine("Zona de destino: ${v.destination?.zone?.label} · freguesia ${v.destination?.freguesia} · ponto ${v.destination?.lat} · fonte ${v.destination?.source}" + (v.destination?.candidates?.takeIf { it.isNotEmpty() }?.let { c -> " · candidatas ${c.joinToString { it.parish }}" } ?: ""))
            appendLine("Onde estás (recolha): ${v.current?.zone?.label} · freguesia ${v.current?.freguesia}")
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
    }

    private fun screen(c: Case, expanded: Boolean, dot: Boolean, flow: Flow? = null, compact: Boolean = false): View {
        val m = load()!!
        val v = advise(m, OfferParser.parse(c.platform, c.texts)!!, c.at).copy(flow = flow)
        val ctx = paparazzi.context
        val dp = ctx.resources.displayMetrics.density
        return FrameLayout(ctx).apply {
            setBackgroundColor(Color.parseColor("#20242B"))
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((16 * dp).toInt(), (20 * dp).toInt(), (16 * dp).toInt(), (20 * dp).toInt())
                background = GradientDrawable().apply { setColor(Color.parseColor("#0F1115")); cornerRadius = 20 * dp }
                addView(TextView(ctx).apply { text = c.label; setTextColor(Color.parseColor("#E5E7EB")); textSize = 16f })
                addView(TextView(ctx).apply { text = "(ecrã da ${c.platform.replaceFirstChar { it.uppercase() }} — botão Aceitar)"; setTextColor(Color.parseColor("#6B7280")); textSize = 13f })
            }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (190 * dp).toInt(), Gravity.BOTTOM))
            val card = AdviceCard(ctx, 0)
            addView(if (dot) card.buildDot(v) {} else if (compact) card.buildCompact(v) {} else card.build(v, expanded) {}, FrameLayout.LayoutParams(if (dot) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, if (dot) Gravity.TOP or Gravity.CENTER_HORIZONTAL else Gravity.TOP).apply {
                setMargins((12 * dp).toInt(), (40 * dp).toInt(), (12 * dp).toInt(), 0)
            })
        }
    }

    // The flow of recent offers on the card (Tuesday 09:00, Rua Correia Teles): wait, go, slow traffic; as the dot and as the compact card.
    private val waitFlow = Flow(n = 6, perHour = 120.0, windowMin = 3, thisEurH = 18.9, medianEurH = 31.0, better = 6, traffic = null, hint = "esperar")
    private val goFlow = Flow(n = 6, perHour = 120.0, windowMin = 3, thisEurH = 24.0, medianEurH = 18.0, better = 0, traffic = null, hint = "avancar")
    private val trafficFlow = Flow(n = 2, perHour = 12.0, windowMin = 20, thisEurH = 18.9, medianEurH = null, better = 0, traffic = 1.56, hint = null)
    @Test fun flowEsperarBola() { assumeTrue(load() != null); paparazzi.snapshot(screen(tuesday, false, true, waitFlow)) }
    @Test fun flowEsperarMedio() { assumeTrue(load() != null); paparazzi.snapshot(screen(tuesday, false, false, waitFlow, compact = true)) }
    @Test fun flowAvancarBola() { assumeTrue(load() != null); paparazzi.snapshot(screen(tuesday, false, true, goFlow)) }
    @Test fun flowAvancarMedio() { assumeTrue(load() != null); paparazzi.snapshot(screen(tuesday, false, false, goFlow, compact = true)) }
    @Test fun flowTransitoMedio() { assumeTrue(load() != null); paparazzi.snapshot(screen(tuesday, false, false, trafficFlow, compact = true)) }

    @Test fun saturdayReport() = report(saturday)
    @Test fun saturdayBola() { assumeTrue(load() != null); paparazzi.snapshot(screen(saturday, expanded = false, dot = true)) }
    @Test fun saturdayResumido() { assumeTrue(load() != null); paparazzi.snapshot(screen(saturday, expanded = false, dot = false)) }
    @Test fun saturdayCompleto() { assumeTrue(load() != null); paparazzi.snapshot(screen(saturday, expanded = true, dot = false)) }

    @Test fun airportReport() = report(airport)
    @Test fun airportResumido() { assumeTrue(load() != null); paparazzi.snapshot(screen(airport, expanded = false, dot = false)) }
    @Test fun airportCompleto() { assumeTrue(load() != null); paparazzi.snapshot(screen(airport, expanded = true, dot = false)) }

    @Test fun aveiroReport() = report(aveiro)
    @Test fun aveiroResumido() { assumeTrue(load() != null); paparazzi.snapshot(screen(aveiro, expanded = false, dot = false)) }

    @Test fun modelLoadTime() {
        val path = System.getenv("DRIVERIQ_MODEL")
        assumeTrue(path != null && File(path).exists())
        val text = File(path!!).readText()
        val times = (1..4).map { val t0 = System.nanoTime(); AdvisorModel.parse(text); (System.nanoTime() - t0) / 1e6 }
        File("build/modelo-tempo.txt").writeText("modelo ${text.length / 1000} KB · leitura (ms): " + times.joinToString { "%.0f".format(it) })
    }

    @Test fun seixalReport() = report(seixal)
    @Test fun seixalResumido() { assumeTrue(load() != null); paparazzi.snapshot(screen(seixal, expanded = false, dot = false)) }
    @Test fun seixalCompleto() { assumeTrue(load() != null); paparazzi.snapshot(screen(seixal, expanded = true, dot = false)) }
    @Test fun helenReport() = report(helen)
    @Test fun helenResumido() { assumeTrue(load() != null); paparazzi.snapshot(screen(helen, expanded = false, dot = false)) }
    @Test fun helenCompacto() { assumeTrue(load() != null); paparazzi.snapshot(screen(helen, expanded = false, dot = false)) }

    @Test fun penicheReport() = report(peniche)
    @Test fun penicheResumido() { assumeTrue(load() != null); paparazzi.snapshot(screen(peniche, expanded = false, dot = false)) }
    @Test fun penicheCompleto() { assumeTrue(load() != null); paparazzi.snapshot(screen(peniche, expanded = true, dot = false)) }

    @Test fun boltReport() = report(bolt)
    @Test fun boltBola() { assumeTrue(load() != null); paparazzi.snapshot(screen(bolt, expanded = false, dot = true)) }
    @Test fun boltResumido() { assumeTrue(load() != null); paparazzi.snapshot(screen(bolt, expanded = false, dot = false)) }
    @Test fun boltCompleto() { assumeTrue(load() != null); paparazzi.snapshot(screen(bolt, expanded = true, dot = false)) }

    @Test fun duskReport() = report(dusk)
    @Test fun duskBola() { assumeTrue(load() != null); paparazzi.snapshot(screen(dusk, expanded = false, dot = true)) }
    @Test fun duskResumido() { assumeTrue(load() != null); paparazzi.snapshot(screen(dusk, expanded = false, dot = false)) }
    @Test fun duskCompleto() { assumeTrue(load() != null); paparazzi.snapshot(screen(dusk, expanded = true, dot = false)) }

    @Test fun morningReport() = report(morning)
    @Test fun morningBola() { assumeTrue(load() != null); paparazzi.snapshot(screen(morning, expanded = false, dot = true)) }
    @Test fun morningResumido() { assumeTrue(load() != null); paparazzi.snapshot(screen(morning, expanded = false, dot = false)) }
    @Test fun morningCompleto() { assumeTrue(load() != null); paparazzi.snapshot(screen(morning, expanded = true, dot = false)) }

    @Test fun eveningReport() = report(evening)
    @Test fun eveningBola() { assumeTrue(load() != null); paparazzi.snapshot(screen(evening, expanded = false, dot = true)) }
    @Test fun eveningResumido() { assumeTrue(load() != null); paparazzi.snapshot(screen(evening, expanded = false, dot = false)) }
    @Test fun eveningCompleto() { assumeTrue(load() != null); paparazzi.snapshot(screen(evening, expanded = true, dot = false)) }

    @Test fun tuesdayReport() = report(tuesday)
    @Test fun tuesdayBola() { assumeTrue(load() != null); paparazzi.snapshot(screen(tuesday, expanded = false, dot = true)) }
    @Test fun tuesdayResumido() { assumeTrue(load() != null); paparazzi.snapshot(screen(tuesday, expanded = false, dot = false)) }
    @Test fun tuesdayCompleto() { assumeTrue(load() != null); paparazzi.snapshot(screen(tuesday, expanded = true, dot = false)) }
}
