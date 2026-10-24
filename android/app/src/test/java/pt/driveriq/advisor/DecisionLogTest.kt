package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class DecisionLogTest {
    private val day = LocalDate.parse("2026-10-20")

    private fun at(hour: Int, minute: Int) = day.atTime(hour, minute).atZone(ZoneId.of("Europe/Lisbon")).toInstant().toEpochMilli()

    private fun offer(hour: Int, minute: Int, cents: Int, tripMin: Double, light: String, outcome: String?, gain: Long = 300) = Decision(
        id = "$hour:$minute", at = at(hour, minute), platform = "uber", cents = cents,
        pickupMin = 5.0, pickupKm = 1.5, tripMin = tripMin, tripKm = 8.0, destination = "Oeiras", zone = "Oeiras", parish = "Algés",
        arrival = "09:00", light = light, gainCents = gain, dayLabel = "Dia normal", surge = false, outcome = outcome,
    )

    @Test
    fun remembersHowTheDestinationWasPlacedAndReadsOldLinesWithoutIt() {
        val d = offer(9, 0, 900, 20.0, "verde", null).copy(locSource = "candidatas")
        assertEquals("candidatas", Decision.fromJson(d.toJson()).locSource)
        assertEquals("esperar", Decision.fromJson(d.copy(flowHint = "esperar").toJson()).flowHint)
        val old = d.toJson().also { it.remove("loc") }
        assertNull(Decision.fromJson(old).locSource)
    }

    @Test
    fun aDeclinedGreenIsALostChanceAndADeclinedRedIsWellDeclined() {
        val a = DecisionLog.assess(listOf(offer(9, 0, 900, 20.0, "verde", "recusada", gain = 450), offer(9, 30, 400, 20.0, "vermelho", "recusada")))
        assertEquals("perdida", a[0].rating)
        assertTrue(a[0].text.contains("4,50"))
        assertEquals(false, a[0].followed)
        assertEquals("bem-recusada", a[1].rating)
        assertEquals(true, a[1].followed)
    }

    @Test
    fun anAcceptedTripIsComparedWithTheDaysAverageIncludingTheWaitAfterIt() {
        // Four accepted trips of 25 min (offer + trip); the next offer arrives right after, except after the last one.
        val list = listOf(
            offer(8, 0, 1000, 20.0, "verde", "aceite"),   // 25 min, next at 8:30 → waited 5 → 10 € in 30 min = 20 €/h
            offer(8, 30, 1000, 20.0, "verde", "aceite"),  // next at 9:00 → waited 5 → 20 €/h
            offer(9, 0, 1000, 20.0, "verde", "aceite"),   // next at 9:30 → 20 €/h
            offer(9, 30, 500, 20.0, "amarelo", "aceite"), // next at 11:00 → wait over an hour → counts without it: 5 € in 25 min = 12 €/h
            offer(11, 0, 1000, 20.0, "verde", "aceite"),
        )
        val a = DecisionLog.assess(list)
        assertEquals(5, a[0].waitedMin)
        assertEquals(20.0, a[0].realPerHour!!, 0.01)
        assertEquals("boa", a[0].rating)
        assertNull(a[3].waitedMin)
        assertEquals("fraca", a[3].rating)
        assertTrue(a[3].realPerHour!! < 13)
    }

    @Test
    fun withoutEnoughAcceptedTripsThereIsNoComparison() {
        val a = DecisionLog.assess(listOf(offer(8, 0, 1000, 20.0, "verde", "aceite"), offer(8, 30, 1000, 20.0, "verde", "aceite")))
        assertNull(a[0].rating)
        assertNotNull(a[0].realPerHour)
    }

    @Test
    fun anOfferWithoutOutcomeIsToConfirm() {
        val a = DecisionLog.assess(listOf(offer(8, 0, 1000, 20.0, "verde", null))).single()
        assertNull(a.rating)
        assertNull(a.followed)
        assertEquals("Resultado por confirmar", a.text)
    }

    @Test
    fun theDecisionSurvivesJson() {
        val d = offer(8, 0, 1000, 20.0, "verde", "aceite").copy(byHand = true, surge = true)
        val back = Decision.fromJson(d.toJson())
        assertEquals(d, back)
    }

    @Test
    fun outcomeGuessReadsATripUnderWay() {
        assertTrue(OutcomeGuess.tripUnderWay(listOf("A caminho do passageiro", "Navegar")))
        assertFalse(OutcomeGuess.tripUnderWay(listOf("Ficar offline", "Hoje 25,40 €")))
    }

    @Test
    fun whatTheHistoriesFoundReplacesTheGuessAndTheRealPayCounts() {
        val guessed = offer(8, 0, 1000, 20.0, "verde", "recusada")
        val fixed = DecisionLog.applyResolved(guessed, org.json.JSONObject("""{"id":"8:0","outcome":"aceite","realCents":1266,"realMin":30.0}"""))
        assertEquals("aceite", fixed.outcome)
        assertTrue(fixed.confirmed)
        assertEquals(1266, fixed.realCents)
        // 12,66 € over the pickup (5 min) and the real trip (30 min), with no next offer: 21,7 €/h.
        val a = DecisionLog.assess(listOf(fixed)).single()
        assertEquals(12.66 / (35 / 60.0), a.realPerHour!!, 0.01)
        assertEquals(fixed, Decision.fromJson(fixed.toJson()))
    }

    @Test
    fun theLogLineHasWhatTheCardSaid() {
        val d = offer(8, 0, 1000, 20.0, "verde", null).copy(pNext10 = 0.64, stuck = true, stayCents = 1520)
        val o = d.toJson()
        // 10 € over 9,5 km and 25 min.
        assertEquals(1.05, o.getDouble("ekm"), 0.001)
        assertEquals(24.0, o.getDouble("eh"), 0.001)
        assertEquals(0.64, o.getDouble("p10"), 0.0)
        assertTrue(o.getBoolean("stuck"))
        assertEquals(1520L, o.getLong("stay"))
        assertEquals("Dia normal", o.getString("day"))
        assertEquals("verde", o.getString("light"))
        assertEquals(d, Decision.fromJson(o))
    }

    @Test
    fun anOldLogLineWithoutTheNewFieldsStillReads() {
        val o = offer(8, 0, 1000, 20.0, "verde", null).toJson()
        listOf("p10", "stuck", "stay", "ekm", "eh").forEach { o.remove(it) }
        val back = Decision.fromJson(o)
        assertNull(back.pNext10)
        assertFalse(back.stuck)
        assertNull(back.stayCents)
    }

    @Test
    fun outcomesFromThePcSayGoodOrBadChoice() {
        val all = RealOutcome.parseAll("""{"8:0":{"aceite":true,"esperaMin":6,"horaSeguinteCents":1800,"liquidoReal":2510,"boa":true},
            "9:0":{"aceite":true,"esperaMin":41,"horaSeguinteCents":500,"liquidoReal":900,"boa":false},
            "10:0":{"aceite":false,"esperaMin":null,"horaSeguinteCents":null,"liquidoReal":null,"boa":null}}""")
        assertEquals(3, all.size)
        val good = DecisionLog.applyOutcome(offer(8, 0, 1000, 20.0, "verde", "recusada").copy(stayCents = 2000), all.getValue("8:0"))
        val bad = DecisionLog.applyOutcome(offer(9, 0, 600, 20.0, "vermelho", null), all.getValue("9:0"))
        val declined = DecisionLog.applyOutcome(offer(10, 0, 900, 20.0, "verde", "aceite", gain = 200), all.getValue("10:0"))
        assertEquals("aceite", good.outcome)
        assertTrue(good.confirmed)
        assertEquals("recusada", declined.outcome)
        val a = DecisionLog.assess(listOf(good, bad, declined))
        assertEquals("boa", a[0].rating)
        assertTrue(a[0].text, a[0].text.startsWith("Boa escolha"))
        assertTrue(a[0].text, a[0].text.contains("25,10") && a[0].text.contains("20,00") && a[0].text.contains("6 min"))
        assertEquals("ma", a[1].rating)
        assertTrue(a[1].text.startsWith("Má escolha"))
        assertEquals(41, a[1].waitedMin)
        assertEquals("perdida", a[2].rating)
    }
}
