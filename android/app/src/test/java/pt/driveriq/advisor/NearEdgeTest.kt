package pt.driveriq.advisor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NearEdgeTest {
    private fun f(net: Long) = Forecast(0, 0, 0, 0, 0.0, net, 0.4, 0.7, 0.1, 10.0, emptyList(), null, Evidence("rua", 20))
    private fun advice(accept: Long, decline: Long, light: String = "amarelo") = Advice(light, f(accept), f(decline), false)

    @Test fun withinAnEuroOfTheGreenLimitIsOnTheEdge() {
        // decline 1000 c: margin = max(150, 100) = 150; gain 200 is 50 c from green
        assertTrue(Engine.nearColourEdge(advice(1200, 1000)))
        assertTrue(Engine.nearColourEdge(advice(850, 1000))) // gain -150: exactly the red limit
    }

    @Test fun farFromBothLimitsIsNot() {
        assertFalse(Engine.nearColourEdge(advice(1000, 1000))) // gain 0, limits at +150 and -150
        assertFalse(Engine.nearColourEdge(advice(2500, 1000, "verde")))
    }

    @Test fun theMarginGrowsWithTheValueOfStaying() {
        // decline 5000 c: margin 500; gain 450 is on the edge, gain 250 is not
        assertTrue(Engine.nearColourEdge(advice(5450, 5000)))
        assertFalse(Engine.nearColourEdge(advice(5250, 5000)))
    }

    @Test fun noDataIsNeverOnTheEdge() {
        assertFalse(Engine.nearColourEdge(advice(1200, 1000, "sem-dados")))
    }
}
