package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class WorkdayTest {
    @Test
    fun turnsTheDaysKmIntoChargingAndNet() {
        // 300 km: 300 × 14/100 kWh × 1,10 × 0,44 €/kWh = 20,33 €; other costs 300 × 6,4 c = 19,20 €
        val d = DaySummary.of(LocalDate.of(2026, 10, 21), 0L, 3_600_000L * 13, 300.0, 15000, CarCosts())
        assertEquals(2033, d.chargingCents)
        assertEquals(15000 - 2033, d.netCents)
        assertEquals(15000 - 2033 - 1920, d.realNetCents)
        assertEquals(13.0, d.hours, 1e-9)
        // Tolls paid by the driver come off the net too
        val withTolls = DaySummary.of(LocalDate.of(2026, 10, 21), 0L, null, 300.0, 15000, CarCosts(), tollsCents = 390)
        assertEquals(15000 - 2033 - 390, withTolls.netCents)
        assertEquals(15000 - 2033 - 390 - 1920, withTolls.realNetCents)
    }

    @Test
    fun groupsByWeekAndMonth() {
        val day = { date: String, gross: Int -> DaySummary.of(LocalDate.parse(date), 0L, 3_600_000L, 100.0, gross, CarCosts()) }
        val days = listOf(day("2026-09-28", 10000), day("2026-10-01", 12000), day("2026-10-06", 9000))
        assertEquals(listOf("2026-S41", "2026-S40"), Workday.byWeek(days).map { it.first })
        assertEquals(22000, Workday.byWeek(days)[1].second.grossCents)
        assertEquals(listOf("2026-10" to 21000, "2026-09" to 10000), Workday.byMonth(days).map { it.first to it.second.grossCents })
    }

    @Test
    fun theChargingPaidInAMonthReplacesTheEstimate() {
        val day = { date: String -> DaySummary.of(LocalDate.parse(date), 0L, 3_600_000L, 200.0, 10000, CarCosts()) }
        val days = listOf(day("2026-09-01"), day("2026-09-02"), day("2026-10-01"))
        val estimated = Workday.byMonth(days).first { it.first == "2026-09" }.second
        val real = Workday.byMonth(days, mapOf("2026-09" to 2000)).first { it.first == "2026-09" }.second
        assertEquals(false, estimated.chargingReal)
        assertEquals(true, real.chargingReal)
        assertEquals(2000, real.chargingCents)
        // the net moves by the difference between the estimate and what was paid
        assertEquals(estimated.realNetCents + estimated.chargingCents - 2000, real.realNetCents)
        assertEquals(estimated.netCents + estimated.chargingCents - 2000, real.netCents)
        // the other months keep their estimate
        assertEquals(false, Workday.byMonth(days, mapOf("2026-09" to 2000)).first { it.first == "2026-10" }.second.chargingReal)
    }

    @Test
    fun theTollsOfTheMonthComeOffTheNet() {
        val day = { date: String -> DaySummary.of(LocalDate.parse(date), 0L, 3_600_000L, 200.0, 10000, CarCosts()) }
        val days = listOf(day("2026-09-01"), day("2026-09-02"), day("2026-10-01"))
        val plain = Workday.byMonth(days).first { it.first == "2026-09" }.second
        val withTolls = Workday.byMonth(days, extraTolls = mapOf("2026-09" to 4560)).first { it.first == "2026-09" }.second
        assertEquals(4560, withTolls.viaVerdeCents)
        assertEquals(plain.realNetCents - 4560, withTolls.realNetCents)
        assertEquals(plain.netCents - 4560, withTolls.netCents)
        // the other months and the bridges counted by the GPS are untouched
        assertEquals(0, Workday.byMonth(days, extraTolls = mapOf("2026-09" to 4560)).first { it.first == "2026-10" }.second.viaVerdeCents)
        assertEquals(plain.tollsCents, withTolls.tollsCents)
        // both the real charging and the tolls can be in the same month
        val both = Workday.byMonth(days, mapOf("2026-09" to 2000), mapOf("2026-09" to 4560)).first { it.first == "2026-09" }.second
        assertEquals(plain.realNetCents + plain.chargingCents - 2000 - 4560, both.realNetCents)
    }

    @Test
    fun theWeeklyTotalsPutInReplaceWhatTheDaysRead() {
        val plan = ExpensePlan(socialSecurity = true, irsPct = 6.0, insuranceCents = 0, depreciationCentsPerKm = 0.0, cleaningCentsPerKm = 0.0, tyresCents = 0)
        val day = { date: String, gross: Int -> DaySummary.of(LocalDate.parse(date), 0L, 3_600_000L * 10, 100.0, gross, CarCosts(), plan = plan) }
        // 2026-10-19 and 2026-10-20 are in week 43; 2026-10-27 is in week 44
        val days = listOf(day("2026-10-19", 10_000), day("2026-10-20", 5_000), day("2026-10-27", 8_000))
        val week = Workday.weekKey(LocalDate.parse("2026-10-19"))
        assertEquals("2026-S43", week)
        val out = Workday.applyWeekly(days, mapOf(week to WeekEntry(uberCents = 12_000, boltCents = 6_000)), plan)
        // 18 000 shared 2 : 1 over the two days, and the total is exact
        assertEquals(listOf(12_000, 6_000), out.take(2).map { it.grossCents })
        assertEquals(18_000, out.take(2).sumOf { it.grossCents })
        // the taxes follow the new amount: 14,98% and 6% of 120 €
        assertEquals(Math.round(12_000 * plan.socialShare).toInt(), out[0].costs.socialCents)
        assertEquals(720, out[0].costs.irsCents)
        assertEquals(out[0].grossCents - out[0].chargingCents - out[0].tollsCents - out[0].costs.totalCents, out[0].realNetCents)
        // another week is untouched, and so is everything without entries
        assertEquals(days[2], out[2])
        assertEquals(days, Workday.applyWeekly(days, emptyMap(), plan))
        // an entry for a week with no day changes nothing
        assertEquals(days, Workday.applyWeekly(days, mapOf("2026-S10" to WeekEntry(uberCents = 5_000)), plan))
    }

    @Test
    fun theKmOfTheMonthFromTheOdometerReplaceTheGpsOnes() {
        val plan = ExpensePlan()
        val day = { date: String -> DaySummary.of(LocalDate.parse(date), 0L, 3_600_000L * 10, 100.0, 10000, CarCosts(), plan = plan) }
        val days = listOf(day("2026-09-01"), day("2026-09-02"))
        val gps = Workday.byMonth(days).first().second
        assertEquals(200.0, gps.km, 1e-9)
        // the odometer says 300 km: the charging and the wear scale by 1,5
        val real = Workday.byMonth(days, actualKm = mapOf("2026-09" to 300.0)).first().second
        assertEquals(300.0, real.km, 1e-9)
        assertEquals(true, real.kmReal)
        assertEquals(Math.round(gps.chargingCents * 1.5).toInt(), real.chargingCents)
        assertEquals(Math.round(gps.costs.wearCents * 1.5).toInt(), real.costs.wearCents)
        val moreKmCost = (real.chargingCents - gps.chargingCents) + (real.costs.wearCents - gps.costs.wearCents)
        assertEquals(gps.realNetCents - moreKmCost, real.realNetCents)
        // the charging really paid still wins over the estimate
        val both = Workday.byMonth(days, mapOf("2026-09" to 2500), actualKm = mapOf("2026-09" to 300.0)).first().second
        assertEquals(2500, both.chargingCents)
        // taxes do not depend on the km
        assertEquals(gps.costs.socialCents, real.costs.socialCents)
    }

    @Test
    fun theChargingOfADayPutInReplacesTheEstimate() {
        val d = DaySummary.of(LocalDate.of(2026, 10, 21), 0L, 3_600_000L * 10, 200.0, 12_000, CarCosts(), plan = ExpensePlan())
        val real = d.withCharging(1_000)
        assertEquals(1_000, real.chargingCents)
        assertEquals(d.netCents + d.chargingCents - 1_000, real.netCents)
        assertEquals(d.realNetCents + d.chargingCents - 1_000, real.realNetCents)
        assertEquals(d.grossCents, real.grossCents)
    }

    @Test
    fun chargesTheBridgesOnlyIntoLisbon() {
        // 25 de Abril: Almada (south) to Alcântara (north) pays; the way back does not.
        assertEquals(Tolls.PONTE_25_ABRIL, Tolls.crossed(38.684, -9.177, 38.694, -9.176))
        assertEquals(null, Tolls.crossed(38.694, -9.176, 38.684, -9.177))
        // Vasco da Gama: Montijo side (east) to Sacavém (west) pays.
        assertEquals(Tolls.VASCO_DA_GAMA, Tolls.crossed(38.745, -9.02, 38.748, -9.04))
        assertEquals(null, Tolls.crossed(38.748, -9.04, 38.745, -9.02))
        // Driving north elsewhere in Lisbon crosses that latitude for free.
        assertEquals(null, Tolls.crossed(38.684, -9.10, 38.694, -9.10))
    }
}
