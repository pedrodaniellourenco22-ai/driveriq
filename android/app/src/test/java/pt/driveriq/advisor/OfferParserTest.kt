package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// Offer screens below are plausible examples, not captured ones: replace them with real
// captures (capture mode) as soon as they exist.
class OfferParserTest {
    @Test
    fun readsAnUberStyleOffer() {
        val o = OfferParser.parse(
            "uber",
            listOf("Comfort", "7,85 €", "★ 4,92", "4 min (1.3 km) de distância", "Rua do Ouro, 1100-060 Lisboa", "Viagem de 15 min (8.2 km)", "Rua Alfredo Keil, 2620-001 Odivelas", "Aceitar"),
        )!!
        assertEquals(785, o.earningsCents)
        assertEquals(4.0, o.pickupMin!!, 0.0)
        assertEquals(1.3, o.pickupKm!!, 0.0)
        assertEquals(15.0, o.tripMin!!, 0.0)
        assertEquals(8.2, o.tripKm!!, 0.0)
        assertEquals("Rua do Ouro, 1100-060 Lisboa", o.pickupAddress)
        assertEquals("Rua Alfredo Keil, 2620-001 Odivelas", o.destinationAddress)
    }

    @Test
    fun readsABoltStyleOfferWithKmBeforeMinutes() {
        val o = OfferParser.parse(
            "bolt",
            listOf("€9.80", "1,2 km · 4 min", "Av. da República, Lisboa", "12 km · 22 min", "Rua das Flores, 2710-100 Sintra", "Aceitar pedido"),
        )!!
        assertEquals(980, o.earningsCents)
        assertEquals(4.0, o.pickupMin!!, 0.0)
        assertEquals(12.0, o.tripKm!!, 0.0)
        assertEquals(22.0, o.tripMin!!, 0.0)
        assertEquals("Rua das Flores, 2710-100 Sintra", o.destinationAddress)
    }

    @Test
    fun readsHoursInLongTrips() {
        val o = OfferParser.parse("uber", listOf("23,40 €", "6 min (2.0 km)", "1 h 5 min (41.5 km)", "Aceitar"))!!
        assertEquals(65.0, o.tripMin!!, 0.0)
        assertEquals(41.5, o.tripKm!!, 0.0)
    }

    @Test
    fun ignoresRatesTipsAndScreensWithoutAnOffer() {
        assertNull(OfferParser.parse("uber", listOf("Ganhos de hoje", "54,20 €", "Ficar online")))
        val o = OfferParser.parse("uber", listOf("1,05 €/km", "Gratificação 2,00 €", "6,10 €", "5 min (2 km)", "Viagem 12 min (6 km)"))!!
        assertEquals(610, o.earningsCents)
    }

    @Test
    fun readsARealUberOfferWithOnlyPlaceNamesAndTheEarningsBubbleAbove() {
        // From a real screenshot: "5,52 € Hoje" is today's earnings, 4,39 € is the offer; addresses are just "Lisboa".
        val o = OfferParser.parse(
            "uber",
            listOf("5,52 €", "Hoje", "Uber", "Comfort", "Exclusivo", "4,39 €", "Após dedução de taxa de serviço", "8 min (4.5 km) de distância", "Lisboa", "Viagem de 1 min (0.2 km)", "Lisboa", "Aceitar"),
        )!!
        assertEquals(439, o.earningsCents)
        assertEquals(8.0, o.pickupMin!!, 0.0)
        assertEquals(4.5, o.pickupKm!!, 0.0)
        assertEquals(1.0, o.tripMin!!, 0.0)
        assertEquals(0.2, o.tripKm!!, 0.0)
        assertEquals("x, Lisboa", o.pickupAddress)
        assertEquals("x, Lisboa", o.destinationAddress)
    }

    @Test
    fun readsAnUberElectricOfferWithABlankPickupTimeAndDoubledUnits() {
        // From a real screenshot: "€ 13,49", "$(duration) min (20 km)", "22 minutos min (21.7 km km)" and a "Selecionar" button.
        val o = OfferParser.parse(
            "uber",
            listOf("Electric", "€ 13,49", "Após dedução de taxa de serviço", "$(duration) min (20 km) de distância", "Avenida Doutor Desidério Cambournac, Sintra",
                "Viagem de 22 minutos min (21.7 km km)", "Estrada de Benfica 795, Lisboa", "< de 1 km do carregamento rápido", "Selecionar"),
        )!!
        assertEquals(1349, o.earningsCents)
        assertNull(o.pickupMin)
        assertEquals(20.0, o.pickupKm!!, 0.0)
        assertEquals(22.0, o.tripMin!!, 0.0)
        assertEquals(21.7, o.tripKm!!, 0.0)
        assertEquals("Avenida Doutor Desidério Cambournac, Sintra", o.pickupAddress)
        assertEquals("Estrada de Benfica 795, Lisboa", o.destinationAddress)
    }

    @Test
    fun aRouteBubbleOnTheMapIsNotThePickup() {
        // From a real Bolt screenshot: "4.5 km · 9 min" on the map is the route, above the price; the legs are under it.
        val o = OfferParser.parse(
            "bolt",
            listOf("Recusar", "4.5 km · 9 min", "Bolt", "4,17 € (Líquidos, incluindo impostos)", "Antonio", "6 min • 2.3 km", "Rua Francisco Sanches 120, Lisboa",
                "9 min • 4.5 km", "Terminal 1 - Partidas - Kiss&Fly, Aeroporto de Lisboa (LIS)", "Aceitar"),
        )!!
        assertEquals(417, o.earningsCents)
        assertEquals(6.0, o.pickupMin!!, 0.0)
        assertEquals(2.3, o.pickupKm!!, 0.0)
        assertEquals(9.0, o.tripMin!!, 0.0)
        assertEquals(4.5, o.tripKm!!, 0.0)
    }

    @Test
    fun theOfferPriceIsNotTheBreakdownUnderIt() {
        // From a real screenshot: "+1,03 € incluídos para recolha" and "10% Regalia Pro incluída" sit under the price.
        val o = OfferParser.parse(
            "uber",
            listOf("UberX Priority", "Exclusivo", "5,05 €", "Após dedução de taxa de serviço", "10% Regalia Pro incluída", "+1,03 € incluídos para recolha",
                "5 min (1.1 km) de distância", "R. da Palmeira 23, 1200-311 Lisboa, Portugal, Lisbon", "Viagem de 11 min (2.7 km)", "Rua Correia Teles 36, Lisboa", "Aceitar"),
        )!!
        assertEquals(505, o.earningsCents)
        assertEquals(5.0, o.pickupMin!!, 0.0)
        assertEquals(11.0, o.tripMin!!, 0.0)
        assertEquals(2.7, o.tripKm!!, 0.0)
        assertEquals("R. da Palmeira 23, 1200-311 Lisboa, Portugal, Lisbon", o.pickupAddress)
        assertEquals("Rua Correia Teles 36, Lisboa", o.destinationAddress)
    }

    @Test
    fun readsAnEnglishBoltOfferWithTollSurgeAndAStop() {
        // From a real screenshot of the English app: "Toll Fee • €3.20", "1.09x High demand", "1 stop".
        val o = OfferParser.parse(
            "bolt",
            listOf("Decline", "Bolt", "Toll Fee • €3.20", "1.09x High demand", "€49.32 (NET, tax included)", "Gianfranco", "2 min • 0.5 km", "Chão do Loureiro, Castelo São Jorge", "1 stop", "87 min • 83.2 km", "Hotel Florescente, Rua das Portas de Santo Antão 99, Lisbon", "Accept"),
        )!!
        assertEquals(4932, o.earningsCents)
        assertEquals(320, o.tollCents)
        assertEquals(true, o.surge)
        assertEquals(2.0, o.pickupMin!!, 0.0)
        assertEquals(87.0, o.tripMin!!, 0.0)
        assertEquals(83.2, o.tripKm!!, 0.0)
        assertEquals("Hotel Florescente, Rua das Portas de Santo Antão 99, Lisbon", o.destinationAddress)
    }

    @Test
    fun readsTheTollABoltOfferShows() {
        val o = OfferParser.parse(
            "bolt",
            listOf("Bolt", "Portagem • 2,20 €", "22,98 € (Líquidos, incluindo impostos)", "2 min • 0.8 km", "R. Dom Dinis 7, Amadora 2720-163", "44 min • 54.1 km", "Atlantic Ferris, Doca do Comércio, Setúbal", "Aceitar"),
        )!!
        assertEquals(2298, o.earningsCents)
        assertEquals(220, o.tollCents)
        assertNull(OfferParser.parse("uber", listOf("UberX", "4,39 €", "8 min (4.5 km) de distância", "Lisboa", "Viagem de 1 min (0.2 km)", "Lisboa", "Aceitar"))!!.tollCents)
    }
}
