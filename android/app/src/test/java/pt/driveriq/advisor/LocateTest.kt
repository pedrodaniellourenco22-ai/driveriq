package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Where an address is, from the model alone (Engine.locateOffline), and how a trip's length narrows a street in several parishes. */
class LocateTest {
    private val tables = ZoneTables(listOf(Triple(1000, 1999, "Lisboa")), emptyMap(), mapOf("lisboa" to "Lisboa", "rio de mouro" to "Sintra"))
    private val zones = Zones(tables)

    // Estrela has an outline around its postal code; Santo António and Avenidas Novas are two parishes a street crosses.
    private val model = AdvisorModel(
        generatedAt = "", trips = 0, after = emptyList(), zones = tables, defaultCostPerKmCents = 13.0, emptyKmPerTrip = 6.0,
        places = PlaceIndex(listOf(PostalPlace("1350-092", 38.7151, -9.1651, "Estrela", "Lisboa"))),
        outlines = listOf(Outline("Estrela", "Lisboa", listOf(doubleArrayOf(38.70, -9.18, 38.70, -9.15, 38.73, -9.15, 38.73, -9.18)))),
        parishNames = listOf("Estrela", "Santo António", "Avenidas Novas"),
        streetTable = mapOf(
            "rua correia teles|lisboa" to "W,0:38.7151:-9.1651",
            "avenida liberdade|lisboa" to "S,1:38.72:-9.14;2:38.74:-9.15",
            "praceta antonio gedeao|sintra" to "W,0:38.76479:-9.32104",
        ),
    )

    private fun locate(address: String) = Engine.locateOffline(model, zones, address)

    @Test
    fun aPostalCodeOnTheAddressComesFirst() {
        val l = locate("Rua Qualquer 1, 1350-092 Lisboa")!!
        assertEquals("cp7", l.source)
        assertEquals("Estrela", l.freguesia)
        assertEquals(38.7151, l.lat!!, 1e-9)
    }

    @Test
    fun aStreetWithoutPostalCodeIsPlacedByTheTable() {
        val l = locate("Rua Correia Teles 36, Lisboa")!!
        assertEquals("rua", l.source)
        assertEquals("Estrela", l.freguesia)
        assertEquals(38.7151, l.lat!!, 1e-9)
    }

    @Test
    fun aStreetInTwoParishesGivesBothAsCandidates() {
        val l = locate("Av. da Liberdade, Lisboa")!!
        assertEquals("candidatas", l.source)
        assertNull(l.freguesia)
        assertEquals(listOf("Santo António", "Avenidas Novas"), l.candidates.map { it.parish })
        assertEquals(listOf("Santo António", "Avenidas Novas"), Engine.situation(l).freguesias)
    }

    @Test
    fun aLocalityWrittenInPlaceOfTheMunicipalityFindsTheStreet() {
        val l = locate("Praceta António Gedeão 3, Rio de Mouro")!!
        assertEquals("rua", l.source)
        assertEquals("Sintra", l.zone.label)
    }

    @Test
    fun anUnknownStreetIsOnlyTheMunicipality() {
        val l = locate("Rua Desconhecida Nova 5, Lisboa")!!
        assertEquals("concelho", l.source)
        assertNull(l.freguesia)
        assertNull(l.lat)
    }

    @Test
    fun theParishOfAPointComesFromTheOutline() {
        assertEquals("Estrela", model.parishAt(38.71, -9.16))
        assertNull(model.parishAt(38.80, -9.16))
    }

    private fun offer(tripKm: Double?, pickupKm: Double? = null) =
        ParsedOffer("uber", 1000, 4.0, pickupKm, 20.0, tripKm, "Rua A, Lisboa", "Av. da Liberdade, Lisboa")

    @Test
    fun aShortTripRulesOutTheParishThatIsTooFar() {
        val dest = locate("Av. da Liberdade, Lisboa")
        val pickup = Engine.Located(zones.fromAddress("x, 1100-001 Lisboa")!!, 38.7205, -9.1405) // right by Santo António
        // 1 km: Avenidas Novas is ~2.3 km away from the pickup, so it cannot be where the trip ends.
        val narrowed = Engine.narrowByTrip(dest, offer(1.0), pickup, null)!!
        assertEquals("Santo António", narrowed.freguesia)
        assertEquals("viagem", narrowed.source)
        assertEquals(emptyList<ParishCand>(), narrowed.candidates)
        assertEquals(38.72, narrowed.lat!!, 1e-9)
    }

    @Test
    fun aLongTripKeepsBoth() {
        val dest = locate("Av. da Liberdade, Lisboa")
        val pickup = Engine.Located(zones.fromAddress("x, 1100-001 Lisboa")!!, 38.7205, -9.1405)
        val kept = Engine.narrowByTrip(dest, offer(10.0), pickup, null)!!
        assertEquals(2, kept.candidates.size)
        assertEquals("candidatas", kept.source)
    }

    @Test
    fun withoutAPickupPointTheDriverIsUsedWithTheDistanceToThePickup() {
        val dest = locate("Av. da Liberdade, Lisboa")
        val here = Engine.Located(zones.fromAddress("x, 1100-001 Lisboa")!!, 38.7205, -9.1405)
        // From the driver the trip may start up to pickupKm farther away: 1 + 0.2 + the slack is still short of Avenidas Novas ...
        assertEquals("Santo António", Engine.narrowByTrip(dest, offer(1.0, 0.2), null, here)!!.freguesia)
        // ... but with a long way to the pickup it no longer rules it out.
        assertEquals(2, Engine.narrowByTrip(dest, offer(1.0, 3.0), null, here)!!.candidates.size)
    }

    @Test
    fun aPlaceWithOneParishIsLeftAsItIs() {
        val l = locate("Rua Correia Teles 36, Lisboa")
        assertEquals(l, Engine.narrowByTrip(l, offer(0.1), null, null))
    }
}
