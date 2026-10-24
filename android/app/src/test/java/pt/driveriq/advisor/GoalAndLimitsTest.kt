package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class GoalAndLimitsTest {
    @Test fun announcesTheHighestStepReachedOnlyOnce() {
        assertNull(GoalWatcher.due(4900, 10000, emptySet()))
        assertEquals(50, GoalWatcher.due(5000, 10000, emptySet()))
        assertNull(GoalWatcher.due(7900, 10000, setOf(50)))
        assertEquals(80, GoalWatcher.due(8000, 10000, setOf(50)))
        assertEquals(100, GoalWatcher.due(12000, 10000, setOf(50, 80)))
        assertNull(GoalWatcher.due(12000, 10000, setOf(50, 80, 100)))
        assertEquals(100, GoalWatcher.due(10000, 10000, emptySet())) // a jump past several steps announces the highest
        assertNull(GoalWatcher.due(9000, 0, emptySet())) // no goal
    }

    @Test fun theMessagesCarryAnEmojiAndTheAmounts() {
        val (t80, x80) = GoalWatcher.message(80, 8000, 10000)
        assertTrue(t80.startsWith("🔥") && t80.contains("80%"))
        assertEquals("Já tens 80,00 € de 100,00 €: faltam só 20,00 €.", x80)
        assertTrue(GoalWatcher.message(100, 10500, 10000).first.startsWith("🎉"))
        assertTrue(GoalWatcher.message(50, 5000, 10000).first.startsWith("💪"))
    }

    // --- deadline to be home, and the 10 hours
    private fun place(lat: Double, lng: Double) = Engine.Located(Zone("0000", "X", "X"), lat, lng, null)
    private val seixal = place(38.62, -9.10)
    private val mafra = place(38.94, -9.33) // ~45 km from Seixal by road
    private val lisboa = place(38.74, -9.15)

    private fun fc(net: Long) = Forecast(0, 0, 0, 0, 0.0, net, 0.4, 0.7, 0.1, 10.0, emptyList(), null, Evidence("rua", 20))
    private fun view(minutes: Double, dest: Engine.Located?) = AdviceView(
        offer = ParsedOffer("uber", 2345, 5.0, 1.5, minutes - 5, 40.0, null, null),
        advice = Advice("verde", fc(2200), fc(1400), false), destination = dest, current = lisboa, costPerKmCents = 13.0,
        offerMin = minutes, arrival = LocalTime.of(11, 5),
    )

    @Test fun anOfferThatGetsTheDriverHomeAfterTheDeadlineIsLoweredAndSaysWhen() {
        // 10:00 + 65 min = 11:05 at Mafra; ~55 km back by road at 2 min/km = 110 min: home at ~12:55 -> fine for 14:00, not for 12:30
        val rules = { deadline: Int -> DriverRules(0, 0, seixal, null, 0, deadline, null, 2.0) }
        val ok = Rules.apply(view(65.0, mafra), rules(14 * 60), 600, null, false)
        assertEquals("verde", ok.light)
        val late = Rules.apply(view(65.0, mafra), rules(12 * 60 + 30), 600, null, false)
        assertEquals("amarelo", late.light)
        assertTrue(late.notes.single().text.startsWith("Chegas a casa só às 12:"))
    }

    @Test fun withTheDestinationUnknownTheWayHomeIsAnUpperBound() {
        val late = Rules.apply(view(65.0, null), DriverRules(0, 0, seixal, null, 0, 12 * 60, null, 2.0), 600, null, false)
        assertEquals("amarelo", late.light)
    }

    @Test fun theTenHoursOfDrivingAreWatched() {
        val rules = { driven: Double -> DriverRules(0, 0, null, null, 0, null, driven, 2.0) }
        assertEquals("verde", Rules.apply(view(65.0, mafra), rules(300.0), 600, null, false).light) // 5 h + 65 min
        val near = Rules.apply(view(65.0, mafra), rules(520.0), 600, null, false) // 585 min: 15 min left
        assertEquals("verde", near.light)
        assertEquals("Perto das 10 h de condução: ficam 15 min", near.notes.single().text)
        val over = Rules.apply(view(65.0, mafra), rules(560.0), 600, null, false) // 625 min
        assertEquals("amarelo", over.light)
        assertEquals("Passas das 10 h de condução (10 h 25 min)", over.notes.single().text)
        assertFalse(Rules.apply(view(65.0, mafra), DriverRules(0, 0, null, null, 0, null, null, 2.0), 600, null, false).notes.any { it.text.contains("10 h") }) // no day started: not counted
    }
}
