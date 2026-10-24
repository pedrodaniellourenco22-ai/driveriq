package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FlowMeterTest {
    private val now = 1_000_000_000L
    private fun min(m: Int) = now - m * 60_000L
    // 20 min of trip, so cents/100*3 = €/h
    private fun seen(minAgo: Int, cents: Int, platform: String = "uber") = DayMeter.Seen(min(minAgo), platform, cents, 8.0, 20.0)
    private fun offer(cents: Int, tripMin: Double = 15.0, tripKm: Double? = 8.0) = ParsedOffer("uber", cents, 5.0, 1.0, tripMin, tripKm, "a", "b")

    // six offers in under 3 minutes, one a bit older
    private val busy = listOf(seen(0, 900).copy(at = now - 20_000), seen(1, 1100, "bolt"), seen(1, 1000).copy(at = now - 80_000), seen(2, 1200, "bolt"), seen(2, 950), seen(2, 1050).copy(at = now - 150_000), seen(8, 990))

    @Test fun aWeakOfferInABusyMomentSaysWait() {
        val f = FlowMeter.read(busy, offer(500), now, null)
        assertEquals(6, f.n)
        assertEquals(3, f.windowMin) // a busy moment is read over 3 minutes
        assertEquals(120.0, f.perHour, 0.01) // 6 in 3 minutes
        assertEquals("esperar", f.hint)
        assertEquals("Talvez esperar · 7.ª de 7", FlowMeter.remark(f))
    }

    @Test fun aStrongOfferSaysGo() {
        val f = FlowMeter.read(busy, offer(2000), now, null)
        assertEquals("avancar", f.hint)
        assertEquals(0, f.better)
    }

    @Test fun anOfferInTheMiddleSaysNothing() {
        assertNull(FlowMeter.read(busy, offer(1000), now, null).hint)
    }

    @Test fun tooFewOffersSayNothing() {
        assertNull(FlowMeter.read(busy.take(3), offer(500), now, null).hint)
    }

    @Test fun aSlowMomentIsReadOverLongerAndNeverSaysWait() {
        val slow = listOf(seen(12, 900), seen(14, 1100), seen(16, 1000), seen(18, 1200))
        val f = FlowMeter.read(slow, offer(500), now, null)
        assertEquals(20, f.windowMin)
        assertEquals(12.0, f.perHour, 0.01) // 4 in 20 minutes
        assertNull(f.hint)
    }

    @Test fun aPauseWidensTheWindowAndTheRateResumes() {
        // a burst 7 minutes ago, nothing since: not "busy now"
        val burst = listOf(seen(7, 900), seen(7, 1100), seen(8, 1000), seen(8, 1200), seen(9, 950))
        val f = FlowMeter.read(burst, offer(500), now, null)
        assertEquals(10, f.windowMin)
        assertEquals(30.0, f.perHour, 0.01)
        assertNull(f.hint) // nothing in the last 3 minutes: the burst is over, so no "wait"
    }

    @Test fun theOfferItselfIsLeftOut() {
        val withSelf = busy + seen(0, 500)
        assertEquals(6, FlowMeter.read(withSelf, offer(500), now, null).n)
    }

    @Test fun offersOlderThanTheWindowDoNotCount() {
        assertEquals(0, FlowMeter.read(listOf(seen(45, 900)), offer(500), now, null).n)
    }

    @Test fun slowTrafficIsSaidWhenTheTripTakesMuchLongerThanUsual() {
        // 15 min for 8 km = 1.875 min/km against 1.2 usual: 56% slower
        val f = FlowMeter.read(emptyList(), offer(1000), now, 1.2)
        assertEquals(1.5625, f.traffic!!, 1e-9)
        assertEquals("Trânsito 56% mais lento", FlowMeter.remark(f))
        assertNull(FlowMeter.read(emptyList(), offer(1000), now, 1.8).traffic?.takeIf { it >= FlowMeter.SLOW_TRAFFIC })
    }
}
