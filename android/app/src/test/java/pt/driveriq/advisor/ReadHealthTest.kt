package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadHealthTest {
    @Test fun aScreenWithAmountTimeAndButtonLooksLikeAnOffer() {
        assertTrue(ReadHealth.looksLikeOffer(listOf("UberX", "11,00 €", "4 min (1.2 km)", "Aceitar")))
        assertTrue(ReadHealth.looksLikeOffer(listOf("Recusar", "€4.17", "6 min", "Bolt")))
        assertFalse(ReadHealth.looksLikeOffer(listOf("Ganhos de hoje", "45,30 €", "Ver detalhes"))) // no time, no button
        assertFalse(ReadHealth.looksLikeOffer(listOf("Aceitar", "Menu"))) // no amount
    }

    @Test fun theAlarmComesTheSecondTimeAndOnlyOncePerDay() {
        val (d1, a1) = ReadHealth.next(null, "2026-10-24")
        assertFalse(a1)
        val (d2, a2) = ReadHealth.next(d1, "2026-10-24")
        assertTrue(a2)
        assertEquals(2, d2.failed)
        val (d3, a3) = ReadHealth.next(d2, "2026-10-24")
        assertFalse(a3)
        assertEquals(3, d3.failed)
    }

    @Test fun aNewDayStartsAtZero() {
        val (d, alert) = ReadHealth.next(ReadHealth.Day("2026-10-23", 5, true), "2026-10-24")
        assertEquals(ReadHealth.Day("2026-10-24", 1, false), d)
        assertFalse(alert)
    }

    @Test fun theAgeOfTheModelInDays() {
        val now = java.time.ZonedDateTime.parse("2026-10-24T12:00:00+01:00")
        assertEquals(10L, ReadHealth.modelAgeDays("2026-10-14T10:00:00.000Z", now))
        assertNull(ReadHealth.modelAgeDays("not a date", now))
    }
}
