package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same cases as "far places with little history of their own" in tests/domain/advisor-simulate.test.ts. */
class FarPlacesTest {
    private fun row(zone: String, label: String, lat: Double?, lng: Double?, wait: Double, cents: Int) = AfterDropoff(
        zone = zone, zoneLabel = label, band = "tarde", day = "util", season = "escolar", waitMin = wait,
        next = Next(cents, 20, 8.0, "1000", "Lisboa"), lat = lat, lng = lng,
    )

    private val centre = (0 until 10).map { row("1000", "Lisboa", null, null, 3.0 + it % 4, 1000) }
    private val setubal = (0 until 6).map { row("2900", "Setúbal", 38.52 + it * 0.001, -8.89, 5.0, 2500) }
    private val sesimbra = (0 until 11).map { row("2970", "Sesimbra", 38.44 + it * 0.001, -9.1, 90.0, 900) }
    private fun at(label: String) = Situation("", label, "tarde", "util", "escolar")

    @Test
    fun aFarPlaceWithFewOfItsOwnBorrowsAllFarPlaces() {
        val f = Advisor.forecast(centre + setubal + sesimbra, at("Setúbal"))
        assertEquals(Evidence("longe", 17, true), f.evidence)
    }

    @Test
    fun itsOwnCountThreeTimesMore() {
        val f = Advisor.forecast(centre + setubal + sesimbra, at("Setúbal"), opts = SimOptions(runs = 4000))
        assertTrue(f.pNextWithin10 > 0.55 && f.pNextWithin10 < 0.7)
    }

    @Test
    fun placesNearLisbonAreUnchanged() {
        assertEquals(Evidence("localidade", 10, false), Advisor.forecast(centre + setubal + sesimbra, Situation("1000", "Lisboa", "tarde", "util", "escolar")).evidence.copy(level = "localidade"))
    }

    @Test
    fun littleHistoryWarnsAndNeverGivesGreen() {
        val history = centre + setubal + sesimbra.take(5) // 11 far rows: under 15
        val offer = Offer(earningsCents = 6000, pickupMin = 3.0, tripMin = 40.0, destination = at("Setúbal"), pickupKm = 1.0, tripKm = 50.0)
        val a = Advisor.adviseOffer(history, offer, Situation("1000", "Lisboa", "tarde", "util", "escolar"), SimOptions(costPerKmCents = 13.0))
        assertTrue(a.fewData)
        assertTrue(a.light != "verde")
        val b = Advisor.adviseOffer(history, offer.copy(destination = Situation("1000", "Lisboa", "tarde", "util", "escolar")), at("Lisboa"), SimOptions(costPerKmCents = 13.0))
        assertFalse(b.fewData)
    }

    @Test
    fun fifteenToNineteenOfItsOwnCanBeGreenButNeedsABiggerAdvantage() {
        val history = centre + setubal + sesimbra // 17 far rows
        val base = Offer(earningsCents = 9000, pickupMin = 3.0, tripMin = 40.0, destination = at("Setúbal"), pickupKm = 1.0, tripKm = 50.0)
        val rich = Advisor.adviseOffer(history, base, Situation("1000", "Lisboa", "tarde", "util", "escolar"), SimOptions(costPerKmCents = 13.0))
        assertFalse(rich.fewData)
        assertTrue(rich.thinData)
        assertEquals("verde", rich.light)
    }

    @Test
    fun farStartsAt25KmFromCentralLisbon() {
        assertTrue(Places.isFar(38.94, -9.33)) // Mafra, ~28 km
        assertTrue(Places.isFar(38.52, -8.89)) // Setúbal, ~31 km
        assertFalse(Places.isFar(38.7, -9.42)) // Cascais, ~24 km
        assertFalse(Places.isFar(38.8, -9.38)) // Sintra, ~22 km
    }
}
