package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class KnownPlacesTest {
    @Test
    fun theAirportIsFoundWhateverTheSpelling() {
        assertNotNull(KnownPlaces.find("Terminal 1 - Partidas - Kiss&Fly, Aeroporto de Lisboa (LIS)"))
        assertNotNull(KnownPlaces.find("Aeroporto Humberto Delgado, Lisboa"))
        assertNotNull(KnownPlaces.find("Lisbon Airport, Terminal 2"))
        assertEquals("Aeroporto de Lisboa, Terminal 1", KnownPlaces.find("Terminal 1, Aeroporto de Lisboa (LIS), 1700-111 Lisboa, PT")?.name)
    }

    @Test
    fun eachTerminalIsItsOwnPlaceAndTheAirportWithoutTerminalIsBetweenThem() {
        val t1 = KnownPlaces.find("Terminal 1, Aeroporto de Lisboa (LIS), 1700-111 Lisboa, PT")!!
        val t2 = KnownPlaces.find("Terminal 2, Aeroporto de Lisboa (LIS), 1700-111 Lisboa, PT")!!
        val any = KnownPlaces.find("Aeroporto de Lisboa, Lisboa")!!
        assertEquals("Aeroporto de Lisboa, Terminal 1", t1.name)
        assertEquals("Aeroporto de Lisboa, Terminal 2", t2.name)
        assertEquals("Aeroporto de Lisboa", any.name)
        // About 0.9 km apart: far enough for 0.35 km circles not to overlap
        assertEquals(true, Places.distanceKm(t1.lat, t1.lng, t2.lat, t2.lng) > 0.7)
        assertEquals(true, any.radiusKm > t1.radiusKm)
        assertEquals("Aeroporto de Lisboa, Terminal 1", KnownPlaces.find("Terminal 1 - Partidas - Kiss&Fly, Aeroporto de Lisboa (LIS)")?.name)
        assertNull(KnownPlaces.find("Terminal 2, Porto Santo"))
    }

    @Test
    fun otherAddressesAreNot() {
        assertNull(KnownPlaces.find("Rua do Aeroporto, Faro"))
        assertNull(KnownPlaces.find("Avenida Helen Keller, 1400-081 Lisboa"))
        assertNull(KnownPlaces.find(null))
    }
}
