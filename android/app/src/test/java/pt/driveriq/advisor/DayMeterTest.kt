package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

class DayMeterTest {
    private val zone = Zones.LISBON
    private fun at(day: LocalDate, h: Int, m: Int) = ZonedDateTime.of(day, LocalTime.of(h, m), zone)
    private fun seen(t: ZonedDateTime, cents: Int = 800, km: Double = 10.0) = DayMeter.Seen(t.toInstant().toEpochMilli(), "uber", cents, km, 20.0)

    // Wednesday 22 October 2026, 8:00; usual days: the three Wednesdays before, active 6:30–9:30.
    private val today = LocalDate.of(2026, 10, 21)
    private val usualDays = listOf(14L, 7L, 21L).map { today.minusDays(it) }

    /** On each usual day: one offer at 6:30 and 9:30 (active around 8h) and [perHour] offers between 7:00 and 8:00. */
    private fun usual(perHour: Int) = usualDays.flatMap { d ->
        listOf(seen(at(d, 6, 30)), seen(at(d, 9, 30))) + (0 until perHour).map { seen(at(d, 7, 2 + it * (55 / perHour)), cents = 900, km = 10.0) }
    }

    @Test
    fun slowDayStretchesWaits() {
        val todays = listOf(seen(at(today, 6, 30)), seen(at(today, 7, 10), 600), seen(at(today, 7, 35), 600), seen(at(today, 7, 55), 600))
        val d = DayMeter.read(usual(8) + todays, "auto", at(today, 8, 0))
        assertEquals(DayLevel.FRACO, d.level)
        assertEquals(2.0, d.waitFactor, 1e-9) // 3/h against 8/h, capped at 2x
    }

    @Test
    fun busyDayShortensWaits() {
        val todays = listOf(seen(at(today, 6, 30))) + (0 until 12).map { seen(at(today, 7, 3 + it * 4)) }
        val d = DayMeter.read(usual(8) + todays, "auto", at(today, 8, 0))
        assertEquals(DayLevel.FORTE, d.level)
        assertEquals(8.0 / 12.0, d.waitFactor, 1e-9)
    }

    @Test
    fun learnsBeforeComparing() {
        val todays = listOf(seen(at(today, 6, 30)), seen(at(today, 7, 30)))
        assertEquals(DayLevel.A_APRENDER, DayMeter.read(todays, "auto", at(today, 8, 0)).level)
        assertEquals(DayLevel.A_APRENDER, DayMeter.read(usual(8) + listOf(seen(at(today, 7, 50))), "auto", at(today, 8, 0)).level)
    }

    @Test
    fun manualChoiceWins() {
        assertEquals(1.5, DayMeter.read(emptyList(), "fraco", at(today, 8, 0)).waitFactor, 1e-9)
        assertEquals(DayLevel.FORTE, DayMeter.read(emptyList(), "forte", at(today, 8, 0)).level)
    }
}
