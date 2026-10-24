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
        // 900 € for 80 000 km = 1,125 c/km; with 4,5 c depreciation and 0,4 c cleaning: 6,025 c/km. 300 km: 18,08 €
        val plan = ExpensePlan()
        assertEquals(1.125, plan.tyreCentsPerKm, 1e-9)
        assertEquals(6.025, plan.wearCentsPerKm, 1e-9)
        assertEquals(1808, plan.dayCosts(300.0, 0).wearCents)
        // 28 000 € paid at 16 000 km, about 21 500 € at 160 000 km: 6 500 € over 144 000 km = 4,5 c/km
        assertEquals(4.5, (28_000 - 21_500) * 100.0 / (160_000 - 16_000), 0.02)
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
