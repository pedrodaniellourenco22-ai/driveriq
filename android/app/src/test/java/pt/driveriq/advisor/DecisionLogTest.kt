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
}
