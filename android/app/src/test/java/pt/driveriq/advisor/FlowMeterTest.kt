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

    private val busy = listOf(seen(1, 900), seen(2, 1100, "bolt"), seen(4, 1000), seen(6, 1200, "bolt"), seen(8, 950), seen(9, 1050))

    @Test fun aWeakOfferInABusyMomentSaysWait() {
        val f = FlowMeter.read(busy, offer(500), now, null)
        assertEquals(6, f.n)
        assertEquals(36.0, f.perHour, 0.01) // 6 in 10 minutes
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

    @Test fun aSlowMomentNeverSaysWait() {
        val slow = listOf(seen(25, 900), seen(26, 1100), seen(27, 1000), seen(28, 1200))
        val f = FlowMeter.read(slow, offer(500), now, null)
        assertEquals(0.0, f.perHour, 0.0)
        assertNull(f.hint)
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
