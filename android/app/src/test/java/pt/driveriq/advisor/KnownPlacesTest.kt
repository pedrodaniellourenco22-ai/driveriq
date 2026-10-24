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
        assertEquals("Aeroporto de Lisboa", KnownPlaces.find("Terminal 1, Aeroporto de Lisboa (LIS), 1700-111 Lisboa, PT")?.name)
    }

    @Test
    fun otherAddressesAreNot() {
        assertNull(KnownPlaces.find("Rua do Aeroporto, Faro"))
        assertNull(KnownPlaces.find("Avenida Helen Keller, 1400-081 Lisboa"))
        assertNull(KnownPlaces.find(null))
    }
}
