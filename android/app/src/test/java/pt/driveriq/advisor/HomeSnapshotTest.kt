package pt.driveriq.advisor

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * Pictures of the home page. The money and the history are made-up example days; the advice of
 * the day comes from the real model when DRIVERIQ_MODEL points to it (personal data, outside the
 * repository), else the page is drawn without it.
 */
class HomeSnapshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    private val car = CarCosts()

    private fun day(date: String, startH: Int, endH: Double, km: Double, gross: Int, tolls: Int = 190, pausedMin: Int = 60): DaySummary {
        val d = LocalDate.parse(date)
        val start = d.atTime(startH, 0).atZone(ZoneId.of("Europe/Lisbon")).toInstant().toEpochMilli()
        val end = start + ((endH - startH) * 3_600_000).toLong()
        return DaySummary.of(d, start, end, km, gross, car, tolls).copy(pausedMs = pausedMin * 60_000L)
    }

    private val history = listOf(
        day("2026-10-05", 6, 16.5, 312.0, 15840), day("2026-10-06", 6, 15.0, 268.0, 13120), day("2026-10-07", 6, 17.0, 341.0, 17650),
        day("2026-10-08", 6, 15.5, 287.0, 14210), day("2026-10-09", 6, 16.0, 305.0, 16480), day("2026-10-11", 7, 15.0, 251.0, 11930),
        day("2026-10-12", 6, 16.0, 298.0, 15020), day("2026-10-13", 6, 15.0, 262.0, 12760), day("2026-10-14", 6, 16.5, 319.0, 16930),
        day("2026-10-15", 6, 15.0, 270.0, 13540), day("2026-10-16", 6, 17.0, 336.0, 18210), day("2026-10-18", 7, 14.5, 244.0, 10870),
        day("2026-10-19", 6, 16.0, 301.0, 15390), day("2026-10-20", 6, 15.5, 284.0, 14460), day("2026-10-21", 6, 16.0, 296.0, 15110),
        day("2026-10-22", 6, 15.0, 259.0, 12980), day("2026-10-23", 6, 16.5, 322.0, 17120),
        day("2026-09-07", 6, 16.0, 300.0, 14900), day("2026-09-14", 6, 16.0, 295.0, 15100), day("2026-09-21", 6, 15.0, 270.0, 13300),
    ).sortedBy { it.date }

    private val today = day("2026-10-24", 6, 13.2, 198.0, 9850, pausedMin = 0)

    private val realPlan: Pair<DayPlan.Plan, List<Outline>>? by lazy {
        val path = System.getenv("DRIVERIQ_MODEL") ?: return@lazy null
        if (!File(path).exists()) return@lazy null
        val m = AdvisorModel.parse(File(path).readText())
        val date = LocalDate.parse(System.getenv("DRIVERIQ_PLAN_DATES")?.split(",")?.first() ?: "2026-10-25")
        DayPlan.compute(m.after, date, m.defaultCostPerKmCents, m.emptyKmPerTrip, runs = 600).copy(goalCents = 8000) to m.outlines
    }

    private fun home(s: HomeState) = HomeView(paparazzi.context, HomeActions()).build(s)

    private fun click(v: View, label: String): Boolean {
        if (v is TextView && v.text.toString() == label) return v.performClick()
        if (v is ViewGroup) for (i in 0 until v.childCount) if (click(v.getChildAt(i), label)) return true
        return false
    }

    /** Only some parts of the page (header 0, switch 1, today 2, plan 3, history 4), so each picture stays sharp. */
    private fun parts(v: View, vararg keep: Int): View {
        val col = v as LinearLayout
        for (i in col.childCount - 1 downTo 0) if (i !in keep) col.removeViewAt(i)
        return col
    }

    private val running = HomeState(true, today = today, running = true, goalCents = 8000, plan = realPlan?.first, outlines = realPlan?.second.orEmpty(), history = history)

    @Test
    fun inicio_diaACorrer() {
        paparazzi.snapshot(parts(home(running), 0, 1, 2))
    }

    @Test
    fun inicio_desligadoDiaPorComecar() {
        paparazzi.snapshot(parts(home(HomeState(false, problems = listOf("Leitura das propostas desligada"), history = history)), 0, 1, 2, 3))
    }

    @Test
    fun conselhoDoDia() {
        if (realPlan == null) return
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_5.copy(screenHeight = 2850))
        paparazzi.snapshot(parts(home(running), 3))
    }

    @Test
    fun historico_dias() {
        paparazzi.snapshot(parts(home(running), 4))
    }

    @Test
    fun historico_semanas() {
        val v = home(running)
        click(v, "Semanas")
        paparazzi.snapshot(parts(v, 4))
    }

    @Test
    fun historico_meses() {
        val v = home(running)
        click(v, "Meses")
        paparazzi.snapshot(parts(v, 4))
    }
}
