package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class WeekPlanTest {
    private fun day(weekday: Int, perHour: Int, hours: List<Pair<Int, Int>>) =
        WeekDay(weekday, 20, 10_000, 10.0, perHour, 6 * 60 + 30, 18 * 60 + 40, hours.map { (h, c) -> HourStat(h, c, 20) })

    // 06–09h strong (13, 14, 13, 12 €), 10–12h less, 13h dead, 15–18h in between with 17–18h strong
    private val monday = day(
        1, 1100,
        listOf(6 to 1300, 7 to 1400, 8 to 1300, 9 to 1200, 10 to 900, 11 to 900, 12 to 600, 13 to 200, 14 to 700, 15 to 900, 16 to 1000, 17 to 1250, 18 to 1300, 19 to 800),
    )

    @Test fun findsTheBestMorningAndAfternoonWindows() {
        val m = WeekPlan.morning(monday)!!
        assertEquals(6, m.from)
        assertEquals(10, m.to)
        assertEquals(1300, m.centsPerHour) // (13 + 14 + 13 + 12) / 4 = 13 €
        val a = WeekPlan.afternoon(monday)!!
        assertEquals(16, a.from)
        assertEquals(19, a.to)
        assertEquals(1183, a.centsPerHour) // (10 + 12,5 + 13) / 3
    }

    @Test fun aWindowNeedsDataForEveryHour() {
        val gap = day(2, 900, listOf(6 to 1300, 7 to 1300, 9 to 1300, 10 to 1300)) // 08h missing
        assertNull(WeekPlan.morning(gap))
        assertNull(WeekPlan.afternoon(gap))
    }

    @Test fun ranksTheDaysByWhatTheyPayPerHour() {
        val week = listOf(day(3, 950, emptyList()), day(6, 1180, emptyList()), day(1, 1130, emptyList()))
        assertEquals(listOf(6, 1, 3), WeekPlan.ranking(week).map { it.weekday })
    }

    @Test fun theMorningLineSaysHowStrongTheDayIsAndWhenToStart() {
        val hours = listOf(6 to 1300, 7 to 1400, 8 to 1300, 9 to 1200, 10 to 900, 14 to 700, 15 to 900, 16 to 1000, 17 to 1250, 18 to 1300)
        val week = listOf(day(1, 1100, hours), day(2, 900, hours), day(3, 950, hours), day(4, 1000, hours), day(6, 1200, hours))
        val line = WeekPlan.todayLine(week, 6)!!
        assertEquals("Sábado: dos dias mais fortes por hora (~12 €/h). Melhor: manhã 06–10h e tarde 16–19h. Arranque sugerido 06:00.", line)
        assertEquals(true, WeekPlan.todayLine(week, 2)!!.contains("dos dias mais fracos"))
        assertEquals(true, WeekPlan.todayLine(week, 4)!!.contains("um dia médio"))
        assertNull(WeekPlan.todayLine(week, 0)) // no data for Sunday
    }

    /** With the real model (personal data, outside the repository) the week is there and every weekday has its hours. */
    @Test fun theRealModelCarriesTheWeek() {
        val path = System.getenv("DRIVERIQ_MODEL") ?: return
        if (!File(path).exists()) return
        val week = AdvisorModel.parse(File(path).readText()).week
        assertEquals(7, week.size)
        for (d in week) {
            assertNotNull(WeekPlan.morning(d))
            assertEquals(true, d.grossPerHourCents in 500..2000)
        }
    }
}
