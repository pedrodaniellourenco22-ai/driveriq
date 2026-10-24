package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GeocodeStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun hit(lat: Double) = GeocodeStore.Hit(lat, -9.1, "1600-226", "Lisboa")

    @Test
    fun remembersAnAddressWhateverItsSpacingAndCase() {
        val s = GeocodeStore(tmp.newFile())
        s.put("Rua  Correia Teles 36, Lisboa", hit(38.7))
        assertEquals(38.7, s.get("rua correia teles 36,   LISBOA")!!.lat, 0.0)
        assertNull(s.get("Rua Correia Teles 37, Lisboa"))
    }

    @Test
    fun survivesARestart() {
        val f = tmp.newFile()
        GeocodeStore(f).put("Avenida X 1, Setúbal", GeocodeStore.Hit(38.5, -8.9, null, "Setúbal"))
        val again = GeocodeStore(f).get("Avenida X 1, Setúbal")!!
        assertEquals(38.5, again.lat, 0.0)
        assertNull(again.postalCode)
        assertEquals("Setúbal", again.locality)
    }

    @Test
    fun keepsOnlyTheNewest() {
        val s = GeocodeStore(tmp.newFile(), max = 3)
        for (i in 1..5) s.put("Rua Numero $i", hit(i.toDouble()))
        assertEquals(3, s.size())
        assertNull(s.get("Rua Numero 1"))
        assertEquals(5.0, s.get("Rua Numero 5")!!.lat, 0.0)
    }

    @Test
    fun anAddressAskedAgainStaysFresh() {
        val s = GeocodeStore(tmp.newFile(), max = 2)
        s.put("a", hit(1.0))
        s.put("b", hit(2.0))
        s.put("a", hit(1.5)) // asked again: the newest now
        s.put("c", hit(3.0)) // pushes out "b", not "a"
        assertEquals(1.5, s.get("a")!!.lat, 0.0)
        assertNull(s.get("b"))
    }
}
