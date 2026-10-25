package pt.driveriq.advisor

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class PersonalTest {
    private fun trip(date: String, km: Double, note: String? = null) = PersonalTrip(LocalDate.parse(date), 1L, 2L, km, note)

    @Test fun aTripSurvivesItsJson() {
        val t = PersonalTrip(LocalDate.parse("2026-10-24"), 1_000L, 2_000L, 12.5, "Supermercado", manual = true)
        assertEquals(t, PersonalTrip.fromJson(JSONObject(t.toJson().toString())))
        val noNote = trip("2026-10-24", 3.0)
        assertNull(PersonalTrip.fromJson(JSONObject(noNote.toJson().toString())).note)
    }

    @Test fun theKmAreAddedByMonth() {
        val trips = listOf(trip("2026-10-03", 10.0), trip("2026-10-20", 25.5), trip("2026-11-01", 7.0))
        assertEquals(mapOf("2026-10" to 35.5, "2026-11" to 7.0), Personal.monthKm(trips))
    }

    @Test fun theCostIsTheEnergyTheDepreciationAndTheTyresAndCleaningOnly() {
        val plan = ExpensePlan() // depreciation 5,3 c/km, tyres 1,125 c/km, cleaning 0,08 c/km
        val car = CarCosts() // 14 kWh/100 km, 10% losses, 44 c/kWh
        val c = Personal.costs(100.0, plan, car)
        // 100 km: 14 kWh × 1,10 × 0,44 € = 6,78 €; depreciation 5,30 €; tyres and cleaning 1,21 €
        assertEquals(678, c.energyCents)
        assertEquals(530, c.depreciationCents)
        assertEquals(121, c.wearCents)
        assertEquals(678 + 530 + 121, c.totalCents)
        // what was really paid for the charging replaces the estimate
        assertEquals(1_000, Personal.costs(100.0, plan, car, realCharging = 1_000).energyCents)
    }

    @Test fun thePersonalKmComeOffTheOdometerKmToGiveTheWorkKm() {
        val work = Personal.workKms(mapOf("2026-10" to 5_000.0, "2026-11" to 4_000.0), mapOf("2026-10" to 300.0, "2026-11" to 5_000.0))
        assertEquals(4_700.0, work["2026-10"]!!, 1e-9)
        assertEquals(0.0, work["2026-11"]!!, 1e-9) // never negative
        // a month without personal trips is untouched
        assertEquals(1_234.0, Personal.workKms(mapOf("2026-09" to 1_234.0), emptyMap())["2026-09"]!!, 1e-9)
    }
}
