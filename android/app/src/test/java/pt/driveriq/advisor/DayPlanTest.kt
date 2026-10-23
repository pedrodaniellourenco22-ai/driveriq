package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DayPlanTest {
    private fun drop(label: String, hour: Int, wait: Double, cents: Int, next: String = label, lat: Double, lng: Double) = AfterDropoff(
        zone = label.take(4), zoneLabel = label, band = Zones.timeBand(hour), day = "util", season = "escolar", waitMin = wait,
        next = Next(cents, 15, 6.0, next.take(4), next), hour = hour, weekday = 3, month = 11, lat = lat, lng = lng,
    )

    // Lisboa is good except 9–12, when it is dead; Amadora (8 km away) is excellent 9–12 and trips from
    // Lisboa between 8 and 11 often go there; Sintra is slow all day.
    private val history = (6..20).flatMap { h ->
        List(40) { drop("Lisboa", h, if (h in 9..11) 50.0 else 3.0, 900, next = if (h in 8..10 && it % 2 == 0) "Amadora" else "Lisboa", lat = 38.72, lng = -9.14) } +
            List(40) { drop("Amadora", h, if (h in 9..11) 2.0 else 40.0, if (h in 9..11) 1400 else 600, lat = 38.75, lng = -9.23) } +
            List(40) { drop("Sintra", h, 45.0, 700, lat = 38.80, lng = -9.38) }
    }

    @Test
    fun plansARouteThroughTheDay() {
        val plan = DayPlan.compute(history, LocalDate.of(2026, 11, 11), 13.0, 6.0, runs = 300, goalCents = 15000)
        assertEquals("Quarta-feira, 11 de novembro · meta 150 €", plan.heading())
        val route = plan.blocks.map { if (it.lunch) "almoço" else it.zone }
        assertEquals("Lisboa", route.first())
        assertTrue(route.toString(), route.indexOf("Amadora") in 1 until route.indexOf("almoço"))
        assertTrue(route.toString(), "Sintra" !in route)
        assertEquals("Lisboa", route.last())
        // Half the trips leaving Lisboa between 8 and 11 go to Amadora: the plan says to accept those.
        assertEquals(plan.text(), "aceita viagens para Amadora", plan.blocks[route.indexOf("Amadora")].note)
        val text = plan.text()
        assertTrue(text, text.startsWith("06:00–"))
        assertTrue(text, text.contains("13:00–14:30  Almoço"))
    }

    @Test
    fun shortensParishNames() {
        assertEquals("Algés/Linda-a-Velha", DayPlan.shortParish("União das freguesias de Algés, Linda-a-Velha e Cruz Quebrada-Dafundo"))
        assertEquals("Sintra", DayPlan.shortParish("União das freguesias de Sintra (Santa Maria e São Miguel, São Martinho e São Pedro de Penaferrim)"))
        assertEquals("Campo de Ourique", DayPlan.shortParish("Campo de Ourique"))
    }
}
