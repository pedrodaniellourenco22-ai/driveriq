package pt.driveriq.advisor

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * Writes the daily advice computed from a real model file (personal data, outside the repository)
 * to build/plano.txt. Runs only when DRIVERIQ_MODEL points to that file.
 */
class RealPlanPreview {
    @Test
    fun writesThePlanForSomeDays() {
        val path = System.getenv("DRIVERIQ_MODEL")
        assumeTrue(path != null && File(path).exists())
        val m = AdvisorModel.parse(File(path!!).readText())
        val dates = System.getenv("DRIVERIQ_PLAN_DATES")?.split(",") ?: listOf("2026-11-11", "2026-11-14", "2026-11-16")
        val out = dates.joinToString("\n\n") { d ->
            val plan = DayPlan.compute(m.after, LocalDate.parse(d), m.defaultCostPerKmCents, m.emptyKmPerTrip, runs = 1000)
            plan.heading() + "\n" + plan.text()
        }
        File("build/plano.txt").writeText(out)
    }
}
