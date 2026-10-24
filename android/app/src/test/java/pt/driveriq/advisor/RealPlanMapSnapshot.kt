package pt.driveriq.advisor

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * Picture of the day's plan on the map, from a real model file (personal data, outside the
 * repository). Runs only when DRIVERIQ_MODEL points to it; DRIVERIQ_PLAN_DATES picks the day.
 */
class RealPlanMapSnapshot {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    @Test
    fun planMap() {
        val path = System.getenv("DRIVERIQ_MODEL")
        assumeTrue(path != null && File(path).exists())
        val m = AdvisorModel.parse(File(path!!).readText())
        val day = System.getenv("DRIVERIQ_PLAN_DATES")?.split(",")?.first() ?: "2026-10-25"
        val plan = DayPlan.compute(m.after, LocalDate.parse(day), m.defaultCostPerKmCents, m.emptyKmPerTrip, runs = 600)
        paparazzi.snapshot(PlanMap.MapView(paparazzi.context, plan, m.outlines))
    }
}
