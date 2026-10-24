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
}
