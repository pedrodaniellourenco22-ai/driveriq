package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TaxReserveTest {
    private val plan = ExpensePlan()
    private fun day(date: String, gross: Int) = DaySummary.of(LocalDate.parse(date), 0L, 3_600_000L * 10, 200.0, gross, CarCosts(), plan = plan)

    @Test fun quartersStartInJanuaryAprilJulyAndOctober() {
        assertEquals(LocalDate.parse("2026-10-01"), TaxReserve.quarterStart(LocalDate.parse("2026-12-31")))
        assertEquals(LocalDate.parse("2026-07-01"), TaxReserve.quarterStart(LocalDate.parse("2026-09-30")))
        assertEquals(LocalDate.parse("2026-01-01"), TaxReserve.quarterStart(LocalDate.parse("2026-02-15")))
        assertEquals("jul–set", TaxReserve.label(LocalDate.parse("2026-07-01")))
        assertTrue(TaxReserve.declarationMonth(LocalDate.parse("2026-10-01")))
        assertFalse(TaxReserve.declarationMonth(LocalDate.parse("2026-11-01")))
    }

    @Test fun theReserveAddsTheTaxesOfTheDaysOfTheQuarter() {
        val days = listOf(day("2026-07-02", 10_000), day("2026-09-30", 10_000), day("2026-10-01", 10_000))
        val r = TaxReserve.reserve(days, LocalDate.parse("2026-07-01"))
        // two days of 100 €: 14,98 € of social security and 6 € of IRS each
        assertEquals(2 * 1498, r.socialCents)
        assertEquals(2 * 600, r.irsCents)
        assertEquals(r.socialCents + r.irsCents, r.totalCents)
        assertEquals(0, TaxReserve.reserve(days, LocalDate.parse("2026-01-01")).totalCents)
    }

    @Test fun theReminderSaysWhatToSetAsideOrNothingWithoutDays() {
        val days = listOf(day("2026-09-01", 20_000))
        val text = TaxReserve.reminderText(days, LocalDate.parse("2026-07-01"), socialOn = true)!!
        assertTrue(text.startsWith("Trimestre jul–set: pôr de lado cerca de "))
        assertTrue(text.contains("Segurança Social"))
        assertTrue(TaxReserve.reminderText(days, LocalDate.parse("2026-07-01"), socialOn = false)!!.contains("isento de Segurança Social"))
        assertNull(TaxReserve.reminderText(days, LocalDate.parse("2026-04-01"), socialOn = true))
    }

    @Test fun theEndOfDayNoteHasTheRealNetTheHoursAndThePerHour() {
        val d = DaySummary.of(LocalDate.parse("2026-10-21"), 0L, 3_600_000L * 8, 150.0, 12_000, CarCosts(), tollsCents = 190, plan = plan)
        val (title, details) = DayEnd.text(d)
        assertTrue(title.startsWith("Líquido real "))
        assertTrue(title.contains("em 8 h"))
        assertTrue(title.contains("€/h"))
        assertTrue(details.contains("Faturado 120,00"))
        assertEquals("1 h 10 min", DayEnd.hoursText(70.0 / 60))
        assertEquals("45 min", DayEnd.hoursText(0.75))
    }
}
