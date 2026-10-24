package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class ParishLookupTest {
    // Rings are lat, lng, lat, lng, …
    private fun square(latFrom: Double, latTo: Double, lngFrom: Double, lngTo: Double) =
        doubleArrayOf(latFrom, lngFrom, latFrom, lngTo, latTo, lngTo, latTo, lngFrom)

    private val west = Outline("Oeste", "Lisboa", listOf(square(38.70, 38.72, -9.20, -9.18)))
    private val east = Outline("Este", "Lisboa", listOf(square(38.70, 38.72, -9.18, -9.16)))
    private val lookup = ParishLookup(listOf(west, east))

    @Test
    fun saysWhichOutlineHoldsThePoint() {
        assertEquals("Oeste", lookup.at(38.71, -9.19)?.name)
        assertEquals("Este", lookup.at(38.71, -9.17)?.name)
    }

    @Test
    fun saysNothingOutsideAllOutlines() {
        assertNull(lookup.at(38.75, -9.19))
        assertNull(lookup.at(38.71, -9.30))
    }

    @Test
    fun theSmallerOutlineWinsWhereTwoOverlap() {
        val big = Outline("Grande", "Lisboa", listOf(square(38.60, 38.80, -9.30, -9.10)))
        val small = Outline("Pequena", "Lisboa", listOf(square(38.70, 38.72, -9.20, -9.18)))
        assertEquals("Pequena", ParishLookup(listOf(big, small)).at(38.71, -9.19)?.name)
        assertEquals("Grande", ParishLookup(listOf(small, big)).at(38.65, -9.25)?.name)
    }

    @Test
    fun anOutlineMayHaveSeveralRings() {
        val two = Outline("Duas", "Lisboa", listOf(square(38.70, 38.72, -9.20, -9.18), square(38.80, 38.82, -9.20, -9.18)))
        assertEquals("Duas", ParishLookup(listOf(two)).at(38.81, -9.19)?.name)
    }

    /**
     * The outlines of the real model name the parishes the way the history and the street table do (so a parish found from a point
     * joins the same past drop-offs), and mostly agree with the parish the history gives for the same point. They cannot agree
     * always: the history's parish is that of the address's postal code, the point's is where the point really is (a border street).
     */
    @Test
    fun agreesWithTheParishOfTheHistory() {
        val path = System.getenv("DRIVERIQ_MODEL")
        assumeTrue(path != null && File(path).exists())
        val m = AdvisorModel.parse(File(path!!).readText())
        val named = m.outlines.map { it.name }.toSet()
        assertEquals("parishes without an outline", emptyList<String>(), m.parishNames.filter { it !in named })
        var n = 0
        var same = 0
        val wrong = LinkedHashMap<String, Int>()
        for (a in m.after) {
            val lat = a.lat ?: continue
            val lng = a.lng ?: continue
            if (a.freguesia == null) continue
            n++
            val p = m.parishAt(lat, lng)
            if (p == a.freguesia) same++ else wrong.merge("${a.freguesia} -> $p", 1, Int::plus)
        }
        File("build/freguesia-poligonos.txt").writeText(
            "pontos $n · a mesma freguesia que o histórico: $same (${"%.1f".format(100.0 * same / maxOf(1, n))}%)\n" +
                wrong.entries.sortedByDescending { it.value }.take(15).joinToString("\n") { "${it.value}x ${it.key}" },
        )
        assertTrue("only $same of $n points in the parish of the history", same >= n * 0.85)
    }
}
