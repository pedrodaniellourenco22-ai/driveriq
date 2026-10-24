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
    fun knowsTheAbbreviationsBoltUsesForTheTypeOfStreet() {
        assertEquals("praceta canquelifa", Streets.normalizeStreet("PCT de Canquelifá"))
        assertEquals("azinhaga lameiros", Streets.normalizeStreet("Az Lameiros"))
        assertEquals("bairro general afonso botelho", Streets.normalizeStreet("Br Gen Afonso Botelho"))
        assertEquals("impasse joaquim eleuterio gaspar gomes", Streets.normalizeStreet("Imp Joaquim Eleutério Gaspar Gomes"))
        assertEquals("campo grande", Streets.normalizeStreet("Cpo Grande"))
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

    @Test
    fun readsADoorNumberWithALetter() {
        assertEquals(Streets.Parsed("rua correia teles", 36), Streets.parseStreet("Rua Correia Teles 36A, Lisboa"))
    }

    @Test
    fun looksAStreetUpInTheCompactTable() {
        val parishes = listOf("Estrela", "Santo António", "Avenidas Novas")
        val table = mapOf(
            "rua correia teles|lisboa" to "W,0:38.7151:-9.1651",
            "avenida liberdade|lisboa" to "S,1:38.72:-9.14;2:38.74:-9.15#N,I:1:99:1:38.72:-9.14;I:101:199:2:38.74:-9.15",
        )
        val whole = Streets.resolve(table, parishes, "Rua Correia Teles 36, Lisboa", "Lisboa")!!
        assertEquals("rua", whole.how)
        assertEquals(listOf(ParishCand("Estrela", 38.7151, -9.1651)), whole.candidates)
        assertEquals("Avenidas Novas", Streets.resolve(table, parishes, "Av. da Liberdade 151, Lisboa", "Lisboa")!!.candidates[0].parish)
        assertEquals("candidatas", Streets.resolve(table, parishes, "Av. da Liberdade, Lisboa", "Lisboa")!!.how)
        assertNull(Streets.resolve(table, parishes, "Rua Correia Teles 36, Sintra", "Sintra"))
    }
}
