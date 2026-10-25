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
        return DaySummary.of(d, start, end, km, gross, car, tolls, ExpensePlan()).copy(pausedMs = pausedMin * 60_000L)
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

    /** A tab with the navigation bar under it, as on the phone (the page is cut to [heightDp] so it stays sharp). */
    private fun screen(s: HomeState, tab: Int, heightDp: Int = 0): View {
        val page = HomeView(paparazzi.context, HomeActions()).build(s, tab)
        val d = paparazzi.context.resources.displayMetrics.density
        return LinearLayout(paparazzi.context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(android.graphics.Color.parseColor("#0B0F17"))
            addView(page, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, if (heightDp > 0) (heightDp * d).toInt() else LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(NavBar(paparazzi.context, tab) {}.build())
        }
    }

    private fun click(v: View, label: String): Boolean {
        if (v is TextView && v.text.toString() == label) return v.performClick()
        if (v is ViewGroup) for (i in 0 until v.childCount) if (click(v.getChildAt(i), label)) return true
        return false
    }

    private val running = HomeState(true, today = today, running = true, goalCents = 8000, plan = realPlan?.first, outlines = realPlan?.second.orEmpty(), history = history, jobCents = 140_000, car = CarProfile(), dayGoalCents = 10_000, monthGoalCents = 200_000)

    @Test
    fun inicio_diaACorrer() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_5.copy(screenHeight = 2300))
        paparazzi.snapshot(screen(running, NavBar.HOME))
    }

    @Test
    fun inicio_desligadoDiaPorComecar() {
        paparazzi.snapshot(screen(HomeState(false, problems = listOf("Leitura das propostas desligada"), history = history, plan = realPlan?.first, outlines = realPlan?.second.orEmpty()), NavBar.HOME, 740))
    }

    private val realWeek: List<WeekDay> by lazy {
        val path = System.getenv("DRIVERIQ_MODEL") ?: return@lazy emptyList()
        if (!File(path).exists()) return@lazy emptyList()
        AdvisorModel.parse(File(path).readText()).week
    }

    /** The typical week (Conselho), from the real model when there is one. */
    @Test
    fun semanaTipo() {
        if (realWeek.isEmpty()) return
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_5.copy(screenHeight = 3300))
        paparazzi.snapshot(screen(running.copy(plan = null, week = realWeek), NavBar.ROUTE))
    }

    @Test
    fun percurso() {
        if (realPlan == null) return
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_5.copy(screenHeight = 2850))
        paparazzi.snapshot(screen(running, NavBar.ROUTE))
    }

    @Test
    fun ganhos_dias() {
        val v = screen(running, NavBar.EARNINGS, 900)
        click(v, "Dias")
        paparazzi.snapshot(v)
    }

    /** A week with the totals the driver put in (Uber and Bolt show them by week). */
    @Test
    fun ganhos_semanaComFaturado() {
        val v = screen(running.copy(weeklyActuals = mapOf("2026-S43" to WeekEntry(uberCents = 40_288, boltCents = 73_169))), NavBar.EARNINGS, 1100)
        open(v, "Semana 43")
        paparazzi.snapshot(v)
    }

    /** The start of the month: the app asks for the odometer, and the month shows the real km next to the GPS ones. */
    @Test
    fun ganhos_kmCarro() {
        val v = screen(running.copy(odometerDue = true, carKm = 76_800.0, monthKm = mapOf("2026-10" to 4_800.0)), NavBar.EARNINGS, 1200)
        click(v, "Meses")
        open(v, "Outubro 2026")
        paparazzi.snapshot(v)
    }

    private val personalTrips = listOf(
        PersonalTrip(LocalDate.parse("2026-09-20"), 1L, 1L, 18.0, "Fim de semana", manual = true),
        PersonalTrip(LocalDate.parse("2026-10-03"), day("2026-10-03", 9, 9.5, 0.0, 0).startedAt, day("2026-10-03", 9, 9.5, 0.0, 0).endedAt ?: 0L, 12.4, "Supermercado"),
        PersonalTrip(LocalDate.parse("2026-10-17"), day("2026-10-17", 18, 19.0, 0.0, 0).startedAt, day("2026-10-17", 18, 19.0, 0.0, 0).endedAt ?: 0L, 46.0, "Jantar fora"),
        PersonalTrip(LocalDate.parse("2026-10-22"), 3L, 3L, 8.0, null, manual = true),
    )

    /** The personal trips page (apart from the earnings), and the card on the home page. */
    @Test
    fun pessoal_pagina() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_5.copy(screenHeight = 2900))
        paparazzi.snapshot(screen(running.copy(personalTrips = personalTrips, monthKm = mapOf("2026-10" to 4_720.0)), NavBar.PERSONAL))
    }

    @Test
    fun pessoal_aCorrer() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_5.copy(screenHeight = 1500))
        paparazzi.snapshot(screen(running.copy(personalRunning = true, personalSince = personalTrips[2].startedAt, personalKm = 3.4, personalTrips = personalTrips), NavBar.PERSONAL))
    }

    /** A month opened: the button for what was really paid for charging; and one with the amount already put in. */
    @Test
    fun ganhos_mesAberto() {
        val v = screen(running, NavBar.EARNINGS, 1100)
        click(v, "Meses")
        open(v, "Outubro 2026")
        paparazzi.snapshot(v)
    }

    @Test
    fun ganhos_mesComValorReal() {
        val v = screen(running.copy(actualCharging = mapOf("2026-10" to 17_900), extraTolls = mapOf("2026-10" to 4_560)), NavBar.EARNINGS, 1100)
        click(v, "Meses")
        open(v, "Outubro 2026")
        paparazzi.snapshot(v)
    }

    /** The balance at the end of Ganhos: the month against another job, and the car. */
    @Test
    fun ganhos_balanco() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_5.copy(screenHeight = 3900))
        paparazzi.snapshot(screen(running, NavBar.EARNINGS))
    }

    @Test
    fun ganhos_semanas() {
        paparazzi.snapshot(screen(running, NavBar.EARNINGS, 900))
    }

    /** The first week opened: every line taken off the invoiced. */
    @Test
    fun ganhos_semanaAberta() {
        val v = screen(running, NavBar.EARNINGS, 1100)
        open(v, "Semana 43")
        paparazzi.snapshot(v)
    }

    @Test
    fun ganhos_meses() {
        val v = screen(running, NavBar.EARNINGS, 900)
        click(v, "Meses")
        paparazzi.snapshot(v)
    }

    private fun offer(hour: Int, minute: Int, platform: String, cents: Int, pMin: Double, pKm: Double, tMin: Double, tKm: Double, zone: String, parish: String, light: String, gain: Long, outcome: String?, byHand: Boolean = false, surge: Boolean = false): Decision {
        val at = LocalDate.parse("2026-10-24").atTime(hour, minute).atZone(ZoneId.of("Europe/Lisbon")).toInstant().toEpochMilli()
        return Decision("$at-$platform", at, platform, cents, pMin, pKm, tMin, tKm, zone, zone, parish, "%02d:%02d".format(hour, minute), light, gain, "Dia normal", surge, outcome, byHand)
    }

    private val decisions = listOf(
        offer(7, 10, "uber", 880, 4.0, 1.2, 18.0, 7.5, "Lisboa", "Alvalade", "verde", 410, "aceite")
            .copy(pNext10 = 0.72, stayCents = 1450, real = RealOutcome(true, waitMin = 4, nextHourCents = 1720, realNetCents = 2280, good = true), confirmed = true),
        offer(7, 52, "bolt", 1240, 6.0, 2.0, 26.0, 11.0, "Oeiras", "Algés", "verde", 520, "aceite"),
        offer(8, 31, "uber", 450, 5.0, 1.8, 12.0, 4.1, "Lisboa", "Benfica", "vermelho", -180, "recusada"),
        offer(8, 40, "uber", 1530, 7.0, 2.4, 31.0, 14.2, "Sintra", "Algueirão-Mem Martins", "verde", 690, "recusada"),
        offer(9, 22, "bolt", 760, 5.0, 1.6, 15.0, 5.8, "Amadora", "Falagueira-Venda Nova", "amarelo", 40, "aceite"),
        offer(10, 5, "uber", 1090, 6.0, 2.1, 22.0, 9.4, "Lisboa", "Misericórdia", "verde", 380, "aceite", surge = true),
        offer(10, 48, "uber", 520, 8.0, 3.2, 14.0, 5.0, "Odivelas", "Odivelas", "vermelho", -260, "aceite")
            .copy(pNext10 = 0.31, stuck = true, stayCents = 1610, real = RealOutcome(true, waitMin = 38, nextHourCents = 640, realNetCents = 1050, good = false), confirmed = true),
        offer(11, 30, "bolt", 980, 4.0, 1.4, 19.0, 7.9, "Lisboa", "Ajuda", "amarelo", 90, null),
    )

    @Test
    fun propostas() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_5.copy(screenHeight = 2700))
        paparazzi.snapshot(screen(running.copy(decisions = decisions), NavBar.OFFERS))
    }

    /** An offer with what the PC found (outcomes.json), opened to show the details. */
    @Test
    fun propostas_resultado() {
        val v = screen(running.copy(decisions = decisions), NavBar.OFFERS, 900)
        open(v, "Odivelas · Odivelas")
        paparazzi.snapshot(v)
    }

    /** Clicks the row that holds the text [label] (the row, not the text, listens). */
    private fun open(v: View, label: String): Boolean {
        if (v is TextView && v.text.toString() == label) {
            var p: View? = v
            while (p != null && !p.hasOnClickListeners()) p = p.parent as? View
            return p?.performClick() ?: false
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) if (open(v.getChildAt(i), label)) return true
        return false
    }

    @Test
    fun propostas_vazio() {
        paparazzi.snapshot(screen(running, NavBar.OFFERS, 500))
    }
}
