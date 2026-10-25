package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class BalanceTest {
    @Test fun theCarLosesValueInAStraightLineBetweenPurchaseAndSale() {
        val car = CarProfile()
        // worth 28 000 € at 72 000 km, expected 23 300 € at 160 000 km: 4 700 € over 88 000 km = 5,34 c/km
        assertEquals(5.341, car.depreciationCentsPerKm, 0.001)
        assertEquals(2_800_000, car.valueAt(72_000.0))
        assertEquals(2_330_000, car.valueAt(160_000.0))
        // at 100 000 km: 28 000 km further, 1 495,5 € lost
        assertEquals(2_650_455, CarProfile(odometerKm = 100_000.0).valueNowCents)
        assertEquals(88_000, car.kmLeft)
    }

    @Test fun theCarAdviceFollowsTheKmLeft() {
        assertEquals("ok", Balance.carAdvice(CarProfile(odometerKm = 72_000.0)).level)
        assertEquals("atencao", Balance.carAdvice(CarProfile(odometerKm = 150_000.0)).level)
        assertEquals("vender", Balance.carAdvice(CarProfile(odometerKm = 158_000.0)).level)
        assertEquals("passou", Balance.carAdvice(CarProfile(odometerKm = 161_000.0)).level)
        assertEquals("Faltam 88 000 km para os 160 000 km.", Balance.carAdvice(CarProfile(odometerKm = 72_000.0)).text)
    }

    @Test fun aMonthIsComparedWithTheOtherJob() {
        assertEquals("verde", Balance.verdict(150_000, 140_000))
        assertEquals("amarelo", Balance.verdict(130_000, 140_000))
        assertEquals("vermelho", Balance.verdict(100_000, 140_000))
        assertEquals("sem-referencia", Balance.verdict(100_000, 0))
    }

    private fun month(date: String, days: Int, gross: Int): List<DaySummary> =
        (1..days).map { DaySummary.of(LocalDate.parse(date).plusDays(it - 1L), 0L, 3_600_000L * 10, 200.0, gross, CarCosts()) }

    @Test fun threeShortMonthsInARowAreATrendButAShortMonthIsNot() {
        // real net of a day of 100 € gross with the km costs only: 100 − 13,56 − 12 = 74,44 €; 20 days: 1 488,8 €; 10 days: 744 €
        val days = month("2026-06-01", 20, 10_000) + month("2026-07-01", 20, 7_000) + month("2026-08-01", 20, 7_000) + month("2026-09-01", 5, 3_000) + month("2026-10-01", 3, 3_000)
        val months = Balance.months(days, 140_000, currentKey = "2026-10")
        assertEquals(listOf("2026-10", "2026-09", "2026-08", "2026-07", "2026-06"), months.map { it.key })
        assertEquals(true, months.first().current)
        // september has 5 days: it does not count (holidays); august and july fall short; june does not
        assertEquals(2, Balance.belowStreak(months, 140_000))
        assertEquals(0, Balance.belowStreak(months, 0))
    }
}
