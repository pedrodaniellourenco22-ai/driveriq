package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpensesTest {
    @Test fun theInsuranceIsSharedOverTheDaysWorked() {
        // 1000 € a year over 24 days a month × 12 = 288 days: 3,47 € a day
        assertEquals(347, ExpensePlan().dayCosts(0.0, 0).insuranceCents)
        // 80 € a month over 24 days: 3,33 € a day
        assertEquals(333, ExpensePlan(insuranceCents = 8_000, insurancePerYear = false).dayCosts(0.0, 0).insuranceCents)
    }

    @Test fun theTyresAreSharedOverTheKm() {
        // 900 € for 80 000 km = 1,125 c/km; with 5,3 c depreciation and 0,08 c cleaning (1 € per 1 200 km): 6,505 c/km. 300 km: 19,52 €
        val plan = ExpensePlan()
        assertEquals(1.125, plan.tyreCentsPerKm, 1e-9)
        assertEquals(6.505, plan.wearCentsPerKm, 1e-9)
        assertEquals(1952, plan.dayCosts(300.0, 0).wearCents)
        // worth 28 000 € at 72 000 km, 23 300 € expected at 160 000 km: 4 700 € over 88 000 km = 5,3 c/km
        assertEquals(5.3, (28_000 - 23_300) * 100.0 / (160_000 - 72_000), 0.05)
    }

    @Test fun theSocialSecurityIs214PercentOfSeventyPercentOfWhatIsInvoiced() {
        // 21,4% × 70% = 14,98% of 150 € = 22,47 €; IRS 6% = 9 €
        val c = ExpensePlan().dayCosts(0.0, 15_000)
        assertEquals(2247, c.socialCents)
        assertEquals(900, c.irsCents)
        assertEquals(2247 + 900, c.taxCents)
        // the first year is exempt: nothing is set aside for the social security
        assertEquals(0, ExpensePlan(socialSecurity = false).dayCosts(0.0, 15_000).socialCents)
    }

    @Test fun otherExpensesCountByDayMonthOrYear() {
        val plan = ExpensePlan(
            workDaysPerMonth = 20,
            other = listOf(OtherExpense("Lavagem", 500, "dia"), OtherExpense("Telemóvel", 2_000, "mes"), OtherExpense("Inspeção", 24_000, "ano")),
        )
        // 5 € + 20 €/20 days = 1 € + 240 €/(20×12) = 1 €
        assertEquals(700, plan.dayCosts(0.0, 0).otherCents)
    }

    @Test fun theTotalAddsEverything() {
        val c = ExpensePlan(other = listOf(OtherExpense("x", 100, "dia"))).dayCosts(100.0, 10_000)
        assertEquals(c.wearCents + c.insuranceCents + c.otherCents + c.socialCents + c.irsCents, c.totalCents)
        assertTrue(c.totalCents > 0)
    }

    @Test fun otherExpensesSurviveTheJson() {
        val list = listOf(OtherExpense("Seguro de saúde", 3_500, "mes"), OtherExpense("Multa", 6_000, "dia"))
        val back = ExpensePlan.parseOther(ExpensePlan().toJson(list))
        assertEquals(list, back)
        assertEquals(emptyList<OtherExpense>(), ExpensePlan.parseOther("not json"))
        assertEquals(emptyList<OtherExpense>(), ExpensePlan.parseOther(null))
    }
}
