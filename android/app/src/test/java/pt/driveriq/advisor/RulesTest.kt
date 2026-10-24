package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class RulesTest {
    private fun forecast(net: Long, stuck: Double = 0.1) =
        Forecast(0, 0, 0, 0, 0.0, net, 0.4, 0.7, stuck, 10.0, emptyList(), null, Evidence("rua", 20))

    private fun place(lat: Double, lng: Double) = Engine.Located(Zone("0000", "X", "X"), lat, lng, null)

    private val seixal = place(38.62, -9.10)
    private val lisboa = place(38.74, -9.15)
    private val almada = place(38.67, -9.16)

    private fun view(cents: Int, km: Double, minutes: Double, accept: Long, decline: Long, light: String, stuck: Boolean = false, dest: Engine.Located? = almada, day: DayView? = null) =
        AdviceView(
            offer = ParsedOffer("uber", cents, 5.0, 1.0, minutes - 5, km - 1.0, null, null),
            advice = Advice(light, forecast(accept, if (stuck) 0.5 else 0.1), forecast(decline), stuck),
            destination = dest,
            current = lisboa,
            costPerKmCents = 13.0,
            offerMin = minutes,
            arrival = LocalTime.of(19, 0),
            day = day,
        )

    private val noRules = DriverRules(minPerKmCents = 0, minPerHourCents = 0)

    @Test
    fun belowTheMinimumTurnsRedExceptOnASlowDay() {
        val v = view(400, 10.0, 20.0, 1500, 1200, "verde") // 0,40 €/km
        val r = Rules.apply(v, DriverRules(minPerKmCents = 43, minPerHourCents = 0), 600, null, false)
        assertEquals("vermelho", r.light)
        assertTrue(r.notes.single().text.startsWith("Abaixo do teu mínimo: 0,40 €/km"))
        // On a slow day the minimum drops 5% (0,41 €/km): 0,36 €/km is still below it, but the advisor already counts the lack of work, so its
        // green stands; the note says what the trip adds over staying (+3,00 €).
        val slow = Rules.apply(view(360, 10.0, 20.0, 1500, 1200, "verde", day = DayView(DayLevel.FRACO, "Dia fraco", "", 1.7)), DriverRules(minPerKmCents = 43, minPerHourCents = 0), 600, null, false)
        assertEquals("verde", slow.light)
        assertEquals("Paga pouco: 0,36 €/km (mín. 0,41 €), mas hoje há pouco trabalho. Face a ficar: +3,00 €.", slow.notes.single().text)
    }

    @Test
    fun minimumsFollowTheDay() {
        val busy = DayView(DayLevel.FORTE, "Dia forte", "", 0.7, payKm = 1.12, payHour = 1.2)
        assertEquals(1.12 * 1.25, Rules.dayFactor(busy).first, 1e-9)
        // with the usual pay a busy day is +25% (0,54 €/km and 16,00 €/h); it never goes past +50% (0,65 €/km)
        assertEquals(1.25, Rules.dayFactor(DayView(DayLevel.FORTE, "Dia forte", "", 0.7, payKm = 1.0, payHour = 1.0)).first, 1e-9)
        assertEquals(1.5, Rules.dayFactor(DayView(DayLevel.FORTE, "Dia forte", "", 0.7, payKm = 1.3, payHour = 1.3)).first, 1e-9)
        assertEquals("dia forte, apps a pagar +12%", Rules.dayFactor(busy).second)
        // a weak day lowers them 5% (whatever the apps pay); a very weak one, with waits twice as long, 15%
        assertEquals(0.95, Rules.dayFactor(DayView(DayLevel.FRACO, "", "", 1.5, payKm = 0.8)).first, 1e-9)
        assertEquals(0.85, Rules.dayFactor(DayView(DayLevel.FRACO, "", "", 2.0)).first, 1e-9)
        assertEquals("dia muito fraco", Rules.dayFactor(DayView(DayLevel.FRACO, "", "", 2.0)).second)
        assertEquals(1.0, Rules.dayFactor(DayView(DayLevel.NORMAL, "", "", 1.0)).first, 1e-9)
        // 0,47 €/km is above the base 0,43 but below today's 0,60 on a busy, well-paid day
        val r = Rules.apply(view(470, 10.0, 20.0, 1500, 1200, "verde", day = busy), DriverRules(minPerKmCents = 43, minPerHourCents = 0), 600, null, false)
        assertEquals("vermelho", r.light)
        assertEquals(60, r.minKmToday)
    }

    @Test
    fun hourMinimumBarelyMovesWithTheDay() {
        // 15,00 €/h on a normal or weak day, 16,00 on a busy one; only a very weak day (waits twice as long) lets it down 10%
        assertEquals(16.0 / 15.0, Rules.hourFactor(DayView(DayLevel.FORTE, "", "", 0.7, payKm = 1.3, payHour = 1.3)), 1e-9)
        assertEquals(1.0, Rules.hourFactor(DayView(DayLevel.NORMAL, "", "", 1.0)), 1e-9)
        assertEquals(1.0, Rules.hourFactor(DayView(DayLevel.FRACO, "", "", 1.5)), 1e-9)
        assertEquals(0.9, Rules.hourFactor(DayView(DayLevel.FRACO, "", "", 2.0)), 1e-9)
        assertEquals(1.0, Rules.hourFactor(null), 1e-9)
        assertEquals(1500, DriverRules().minPerHourCents)
        assertEquals(1600, (DriverRules().minPerHourCents * Rules.hourFactor(DayView(DayLevel.FORTE, "", "", 0.7))).toInt())
    }

    @Test
    fun onTheWayHomeTheKmSavedCount() {
        // 1,20 € better than staying; Almada is ~8 km closer to home (Seixal) than Lisbon: +1,08 €.
        val v = view(800, 8.0, 25.0, 1570, 1450, "amarelo", dest = almada)
        val before = Rules.apply(v, noRules.copy(home = seixal, homeFromMinute = 18 * 60 + 30), 18 * 60, null, false)
        assertEquals("amarelo", before.light) // not yet time
        val after = Rules.apply(v, noRules.copy(home = seixal, homeFromMinute = 18 * 60 + 30), 19 * 60, null, false)
        assertEquals("verde", after.light)
        assertTrue(after.gainCents > 50)
        assertTrue(after.notes.single().text.startsWith("Regresso a casa"))
        val away = Rules.apply(view(800, 8.0, 25.0, 1500, 1450, "amarelo", dest = place(38.80, -9.20)), noRules.copy(home = seixal, homeFromMinute = 0), 19 * 60, null, false)
        assertTrue(away.notes.single().text.startsWith("Afasta-te de casa"))
    }

    @Test
    fun nearTheGoalAZoneWithoutReturnDropsOneLevel() {
        val v = view(1500, 20.0, 30.0, 2500, 1500, "verde", stuck = true)
        val r = Rules.apply(v, noRules.copy(dailyGoalCents = 15000), 600, 13800, true)
        assertEquals("amarelo", r.light)
        assertEquals(listOf("Perto do objetivo do dia: melhor evitar zonas sem retorno", "⚡ Tarifa dinâmica nesta proposta"), r.notes.map { it.text })
        assertEquals("verde", Rules.apply(v, noRules.copy(dailyGoalCents = 15000), 600, 9000, false).light)
    }

    @Test
    fun readsTodaysEarningsFromAHomeScreen() {
        assertEquals(5420, TodayEarnings.parse(listOf("Página inicial", "Ganhos de hoje", "54,20 €", "Ficar online")))
        assertNull(TodayEarnings.parse(listOf("Página inicial", "Ficar online")))
    }

    @Test
    fun noticesDynamicPricing() {
        val o = OfferParser.parse("uber", listOf("Tarifa dinâmica", "9,80 €", "4 min (1.3 km)", "Viagem de 15 min (8.2 km)", "Aceitar"))!!
        assertTrue(o.surge)
    }
}
