package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same case as "green at a destination with no return" in tests/domain/advisor-simulate.test.ts. */
class StuckMarginTest {
    private fun row(zone: String, label: String, wait: Double, cents: Int, nextZone: String, nextLabel: String) = AfterDropoff(
        zone = zone, zoneLabel = label, band = "tarde", day = "util", season = "escolar", waitMin = wait, next = Next(cents, 20, 8.0, nextZone, nextLabel),
    )

    // Centro is busy; Periferia has waits of 30–50 min (the driver is often left waiting).
    private val history = (0 until 10).map { row("1000", "Lisboa", 3.0 + it % 4, 1000, "1000", "Lisboa") } +
        (0 until 10).map { row("2700", "Amadora", 30.0 + (it % 5) * 5, 600, if (it % 2 == 1) "1000" else "2700", if (it % 2 == 1) "Lisboa" else "Amadora") }
    private fun at(zone: String) = if (zone == "centro") Situation("1000", "Lisboa", "tarde", "util", "escolar") else Situation("2700", "Amadora", "tarde", "util", "escolar")
    private fun advice(cents: Int) = Advisor.adviseOffer(history, Offer(cents, 4.0, 18.0, at("periferia"), 1.0, 9.0), at("centro"), SimOptions(costPerKmCents = 10.0))

    @Test
    fun withNoReturnGreenNeedsSixEurosMore() {
        var amber: Advice? = null
        var green: Advice? = null
        var cents = 300
        while (cents <= 6000) {
            val a = advice(cents)
            val gain = a.accept.net50 - a.decline.net50
            if (a.stuckRisk && gain in 200..599 && amber == null) amber = a
            if (a.stuckRisk && gain >= 600 && green == null) green = a
            cents += 25
        }
        assertNotNull(amber)
        assertEquals("amarelo", amber!!.light)
        assertNotNull(green)
        assertEquals("verde", green!!.light)
        assertTrue(green.stuckRisk)
    }
}
