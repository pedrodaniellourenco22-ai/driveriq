package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class OdometerTest {
    private fun r(date: String, km: Double) = Odometer.Reading(LocalDate.parse(date), km)

    @Test fun aReadingAroundThe1stIsTheEndOfTheMonthBeforeAndTheStartOfTheNew() {
        val readings = listOf(r("2026-10-01", 72_000.0), r("2026-11-02", 76_800.0), r("2026-12-01", 81_500.0))
        assertEquals(4_800.0, Odometer.monthKm(readings, YearMonth.of(2026, 10))!!, 1e-9) // 1 Oct to 2 Nov
        assertEquals(4_700.0, Odometer.monthKm(readings, YearMonth.of(2026, 11))!!, 1e-9) // 2 Nov to 1 Dec
        assertEquals(mapOf("2026-10" to 4_800.0, "2026-11" to 4_700.0), Odometer.monthKms(readings))
    }

    @Test fun withoutBothReadingsThereAreNoKm() {
        assertNull(Odometer.monthKm(listOf(r("2026-10-01", 72_000.0)), YearMonth.of(2026, 10)))
        assertNull(Odometer.monthKm(emptyList(), YearMonth.of(2026, 10)))
        // a reading too far from the 1st does not count for it
        assertNull(Odometer.monthKm(listOf(r("2026-10-01", 72_000.0), r("2026-11-10", 76_800.0)), YearMonth.of(2026, 10)))
        // and readings that do not grow are not a month
        assertNull(Odometer.monthKm(listOf(r("2026-10-01", 72_000.0), r("2026-11-01", 71_000.0)), YearMonth.of(2026, 10)))
    }

    @Test fun theReminderComesOnTheFirstThreeDaysUntilAReadingIsPutIn() {
        assertTrue(Odometer.due(emptyList(), LocalDate.parse("2026-11-01")))
        assertTrue(Odometer.due(emptyList(), LocalDate.parse("2026-11-03")))
        assertFalse(Odometer.due(emptyList(), LocalDate.parse("2026-11-04"))) // later days: no more reminders
        // a reading put in on the last day of the month before also answers it
        assertFalse(Odometer.due(listOf(r("2026-10-31", 76_700.0)), LocalDate.parse("2026-11-01")))
        assertFalse(Odometer.due(listOf(r("2026-11-01", 76_800.0)), LocalDate.parse("2026-11-02")))
    }
}
