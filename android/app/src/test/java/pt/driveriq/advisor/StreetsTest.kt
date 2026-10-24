package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The same examples as tests/domain/advisor-streets.test.ts: both copies must read a street the same way. */
class StreetsTest {
    @Test
    fun turnsAbbreviationsAndNoiseIntoOneForm() {
        assertEquals("rua doutor julio matos", Streets.normalizeStreet("R. Dr. Júlio de Matos 12"))
        assertEquals("avenida nossa senhora rosario", Streets.normalizeStreet("Av. Nossa Sra. do Rosario"))
        assertEquals("rua sao joao deus", Streets.normalizeStreet("R. S. João de Deus"))
        assertEquals("rua quinta ladeira", Streets.normalizeStreet("R. Q.ta da Ladeira"))
        assertEquals("rua comandante augusto castilho", Streets.normalizeStreet("R. Cmte. Augusto Castilho"))
        assertEquals("rua major neutel abreu", Streets.normalizeStreet("R. Maj. Neutel de Abreu"))
    }

    @Test
    fun readsTheStreetAndNumber() {
        assertEquals(Streets.Parsed("rua correia teles", 36), Streets.parseStreet("Rua Correia Teles 36, Lisboa"))
        assertEquals(Streets.Parsed("avenida cruzeiro seixas", null), Streets.parseStreet("Av. Cruzeiro Seixas, 5 e 7, Loja 30 / Piso 0, 2650 Amadora, PT"))
        assertEquals("rua correia teles|lisboa", Streets.key("Rua Correia Teles 36, Lisboa", "Lisboa"))
        assertEquals("rua adriano correia oliveira", Streets.parseStreet("Rua de Adriano Corrêia de Oliveira, 2810 Almada, PRT")?.street)
        assertEquals("travessa boa hora ajuda", Streets.parseStreet("Tv. da Boa Hora à Ajuda, Lisboa, Portugal")?.street)
    }

    @Test
    fun refusesWhatIsNotAStreet() {
        assertNull(Streets.parseStreet("Lisbon, Portugal"))
        assertNull(Streets.parseStreet("N10, 2900 Setúbal, PRT"))
        assertNull(Streets.parseStreet("2840 Seixal"))
        assertNull(Streets.parseStreet(null))
    }

    private val whole = mapOf("rua correia teles|lisboa" to StreetHit("Estrela", 38.7151, -9.1651), "rua longa|lisboa" to StreetHit("Alvalade", null, null))
    private val byNumber = mapOf("avenida liberdade|lisboa" to listOf(Stretch("I", 1, 99, 38.72, -9.14, "Santo António"), Stretch("I", 101, 199, 38.74, -9.15, "Avenidas Novas")))

    @Test
    fun placesAStreetAsAWholeOrOnlyByItsParish() {
        assertEquals(StreetHit("Estrela", 38.7151, -9.1651), Streets.place(whole, byNumber, "Rua Correia Teles 36, Lisboa", "Lisboa"))
        assertEquals(StreetHit("Alvalade", null, null), Streets.place(whole, byNumber, "Rua Longa 3, Lisboa", "Lisboa"))
        assertNull(Streets.place(whole, byNumber, "Rua Correia Teles 36, Sintra", "Sintra"))
    }

    @Test
    fun placesAStreetThatCrossesParishesByDoorNumber() {
        assertEquals("Santo António", Streets.place(whole, byNumber, "Av. da Liberdade 51, Lisboa", "Lisboa")?.freguesia)
        assertEquals("Avenidas Novas", Streets.place(whole, byNumber, "Av. da Liberdade 151, Lisboa", "Lisboa")?.freguesia)
        // an even number is not in an odd stretch; without a number nothing is said
        assertNull(Streets.place(whole, byNumber, "Av. da Liberdade 50, Lisboa", "Lisboa"))
        assertNull(Streets.place(whole, byNumber, "Av. da Liberdade, Lisboa", "Lisboa"))
    }
}
