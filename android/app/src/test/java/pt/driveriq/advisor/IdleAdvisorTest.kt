package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class IdleAdvisorTest {
    // Two parishes 3 km apart: "Lenta" (long waits, poor trips) and "Rapida" (short waits, good trips).
    private fun row(parish: String, lat: Double, lng: Double, wait: Double, cents: Int, i: Int) = AfterDropoff(
        zone = "1000", zoneLabel = "Lisboa", band = "manha", day = "util", season = "escolar", waitMin = wait,
        next = Next(earningsCents = cents, durationMin = 15, distanceKm = 6.0, zone = "1000", zoneLabel = "Lisboa", freguesia = parish),
        hour = 10, weekday = 2, month = 10, lat = lat + (i % 5) * 0.0005, lng = lng, freguesia = parish,
    )

    private val history = (0 until 30).map { row("Lenta", 38.700, -9.150, 40.0 + i(it), 600, it) } + (0 until 30).map { row("Rapida", 38.727, -9.150, 3.0 + i(it) / 4, 1400, it) }
    private fun i(n: Int) = (n % 5).toDouble()

    private fun at(parish: String, lat: Double) = Situation("1000", "Lisboa", "manha", "util", "escolar", 10 * 60, 2, 10, lat, -9.150, parish)

    @Test fun suggestsTheBusyParishWhenParkedInTheSlowOne() {
        val s = IdleAdvisor.suggest(history, at("Lenta", 38.700), 13.0, 6.0, 2.0)
        assertNotNull(s)
        assertEquals("Rapida", s!!.parish)
        org.junit.Assert.assertTrue(s.gainCents >= IdleAdvisor.MIN_GAIN_CENTS)
        org.junit.Assert.assertTrue(s.minutes <= IdleAdvisor.MAX_TRAVEL_MIN)
        org.junit.Assert.assertTrue(s.pThere10 > s.pHere10)
    }

    @Test fun saysNothingWhenAlreadyInTheBusyParish() {
        assertNull(IdleAdvisor.suggest(history, at("Rapida", 38.727), 13.0, 6.0, 2.0))
    }

    @Test fun saysNothingWhenTheBetterPlaceIsTooFarToDriveTo() {
        // 3.9 km by road at 4 min/km = 16 min: over the limit
        assertNull(IdleAdvisor.suggest(history, at("Lenta", 38.700), 13.0, 6.0, 4.0))
    }

    @Test fun saysNothingWithoutAPointOrData() {
        assertNull(IdleAdvisor.suggest(history, at("Lenta", 38.700).copy(lat = null), 13.0, 6.0, 2.0))
        assertNull(IdleAdvisor.suggest(emptyList(), at("Lenta", 38.700), 13.0, 6.0, 2.0))
    }

    // --- when the parked driver is told, and told again
    private val min = 60_000L
    private fun due(now: Long, idle: Int?, onScreen: Boolean = false, goneAt: Long = 0, tripAt: Long = 0, shownAt: Long = 0) = IdleGate.due(now, idle, onScreen, goneAt, tripAt, shownAt)

    @Test fun speaksAfterFiveMinutesParkedAndNotBefore() {
        org.junit.Assert.assertTrue(due(10 * min, 5))
        org.junit.Assert.assertFalse(due(10 * min, 4))
        org.junit.Assert.assertFalse(due(10 * min, null))
    }

    @Test fun staysQuietWhileAnOfferIsOnScreenOrJustLeft() {
        org.junit.Assert.assertFalse(due(10 * min, 8, onScreen = true))
        org.junit.Assert.assertFalse(due(10 * min, 8, goneAt = 10 * min - 10_000))
        org.junit.Assert.assertTrue(due(10 * min, 8, goneAt = 10 * min - 25_000))
    }

    @Test fun staysQuietRightAfterATrip() {
        org.junit.Assert.assertFalse(due(10 * min, 8, tripAt = 9 * min))
        org.junit.Assert.assertTrue(due(10 * min, 8, tripAt = 6 * min))
    }

    @Test fun comesBackEveryFiveMinutesWhileStillParkedEvenAfterADeclinedOffer() {
        val shown = 20 * min
        org.junit.Assert.assertFalse(due(24 * min, 9, shownAt = shown))
        // an offer came and was declined at 22 min: nothing resets, the notice is due again at 25 min
        org.junit.Assert.assertTrue(due(25 * min + 5_000, 10, goneAt = 22 * min, shownAt = shown))
    }
}
