package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class ExclusiveGuardTest {
    private fun decision(i: Int, outcome: String?, exclusive: Boolean = true) = Decision(
        id = "$i-uber", at = i * 1000L, platform = "uber", cents = 900, pickupMin = 5.0, pickupKm = 1.0, tripMin = 15.0, tripKm = 6.0,
        destination = "x", zone = "Lisboa", parish = null, arrival = "10:00", light = "vermelho", gainCents = -200, dayLabel = null,
        surge = false, outcome = outcome, exclusive = exclusive,
    )

    @Test fun countsTheLastHundredExclusiveOffersWithAKnownOutcome() {
        val all = (1..130).map { decision(it, if (it % 10 == 0) "aceite" else "recusada") } +
            decision(200, null) + decision(201, "aceite", exclusive = false)
        val g = ExclusiveGuard.of(all, 10)
        assertEquals(100, g.offered) // the unknown outcome and the non-Exclusivo one are left out
        assertEquals(10, g.accepted)
        assertEquals(10.0, g.ratePct, 1e-9)
    }

    @Test fun isRiskyOnlyWithEnoughOffersAndNearTheMinimum() {
        assertFalse(ExclusiveGuard(10, 0, 10).risky) // too few offers counted: only informs
        assertTrue(ExclusiveGuard(50, 5, 10).risky) // 10%: at the minimum
        assertTrue(ExclusiveGuard(50, 6, 10).risky) // 12%: inside the 3-point buffer
        assertFalse(ExclusiveGuard(50, 8, 10).risky) // 16%: comfortable
    }

    // --- in the verdict
    private fun view(light: String, offerExclusive: Boolean) = AdviceView(
        offer = ParsedOffer("uber", 600, 5.0, 1.0, 15.0, 5.0, null, null, exclusive = offerExclusive),
        advice = Advice(light, Forecast(0, 0, 0, 0, 0.0, 1000, 0.4, 0.7, 0.1, 10.0, emptyList(), null, Evidence("rua", 20)), Forecast(0, 0, 0, 0, 0.0, 1600, 0.4, 0.7, 0.1, 10.0, emptyList(), null, Evidence("rua", 20)), false),
        destination = null, current = null, costPerKmCents = 13.0, offerMin = 20.0, arrival = LocalTime.of(10, 0),
    )
    private val noRules = DriverRules(minPerKmCents = 0, minPerHourCents = 0)

    @Test fun aRedExclusiveNearTheMinimumBecomesAmberAndSaysToAccept() {
        val r = Rules.apply(view("vermelho", true), noRules, 600, null, false, ExclusiveGuard(50, 5, 10))
        assertEquals("amarelo", r.light)
        assertTrue(r.notes.last().text.contains("aceita esta para não perder a categoria"))
    }

    @Test fun aComfortableShareOnlyShowsTheNumbers() {
        val r = Rules.apply(view("vermelho", true), noRules, 600, null, false, ExclusiveGuard(50, 12, 10))
        assertEquals("vermelho", r.light)
        assertEquals("Exclusivo: aceitaste 12 de 50 (24%, mín. 10%)", r.notes.last().text)
    }

    @Test fun theAlertAlsoShowsWhenThereIsNoDataForTheAdvice() {
        val v = view("sem-dados", true)
        val r = Rules.apply(v, noRules, 600, null, false, ExclusiveGuard(50, 5, 10))
        assertEquals("sem-dados", r.light)
        assertTrue(r.keepCategory)
        assertTrue(r.notes.last().text.contains("aceita esta para não perder a categoria"))
    }

    @Test fun withoutTheGuardNothingChanges() {
        assertEquals("vermelho", Rules.apply(view("vermelho", true), noRules, 600, null, false).light)
    }

    @Test fun theParserSeesTheExclusivoTag() {
        val texts = listOf("UberX", "Exclusivo", "11,00 €", "Após dedução de taxa de serviço", "4 min (1.2 km) de distância", "Avenida Helen Keller, 1400-081 Lisboa", "Viagem de 22 min (13 km)", "Rua A 1, Lisboa", "Aceitar")
        assertTrue(OfferParser.parse("uber", texts)!!.exclusive)
        assertFalse(OfferParser.parse("uber", texts.filter { it != "Exclusivo" })!!.exclusive)
    }
}
