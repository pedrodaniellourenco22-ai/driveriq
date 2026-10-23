package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DayPlanTest {
    private fun drop(label: String, hour: Int, wait: Double, cents: Int) = AfterDropoff(
        zone = label.take(4), zoneLabel = label, band = Zones.timeBand(hour), day = "util", season = "escolar", waitMin = wait,
        next = Next(cents, 15, 6.0, label.take(4), label), hour = hour, weekday = 3, month = 11,
    )

    // Lisboa: quick, good trips all day; Amadora good in the morning; Sintra slow.
    private val history = (6..20).flatMap { h ->
        List(4) { drop("Lisboa", h, 4.0, 900) } + List(4) { drop("Amadora", h, if (h < 11) 5.0 else 25.0, 800) } + List(4) { drop("Sintra", h, 40.0, 700) }
    }

    @Test
    fun recommendsTheZonesThatPayMostThroughTheDay() {
        val plan = DayPlan.compute(history, LocalDate.of(2026, 11, 11), 13.0, 6.0, runs = 300)
        assertEquals("Quarta-feira, 11 de novembro", plan.title)
        assertEquals("Lisboa", plan.overall.first())
        assertTrue("Sintra" !in plan.overall.take(2))
        assertEquals("Amadora", plan.slots.first().best[1].first) // second best in the morning
        assertTrue(plan.text().startsWith("Hoje compensa mais: Lisboa"))
    }
}
