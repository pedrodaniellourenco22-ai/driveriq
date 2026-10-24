package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** The phone may separate the number from "€" or "min" with a narrow no-break space (U+202F) or a thin space (U+2009), not only a plain space. */
class NarrowSpaceTest {
    private val narrow = 0x202f.toChar().toString()
    private val thin = 0x2009.toChar().toString()

    private fun texts(sep: String) = listOf(
        "UberX", "11,00${sep}€", "Após dedução de taxa de serviço", "4${sep}min (1.2${sep}km) de distância", "Avenida Helen Keller, 1400-081 Lisboa",
        "Viagem de 22${sep}min (13${sep}km)", "Rua A 1, Lisboa", "Aceitar",
    )

    @Test fun anOfferWithNarrowSpacesIsReadLikeOneWithPlainSpaces() {
        val plain = OfferParser.parse("uber", texts(" "))
        assertNotNull(plain)
        for (sep in listOf(narrow, thin)) {
            val p = OfferParser.parse("uber", texts(sep))
            assertNotNull(p)
            assertEquals(plain!!.earningsCents, p!!.earningsCents)
            assertEquals(plain.tripKm, p.tripKm)
            assertEquals(plain.tripMin, p.tripMin)
        }
    }
}
