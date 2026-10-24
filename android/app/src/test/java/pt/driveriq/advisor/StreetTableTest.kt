package pt.driveriq.advisor

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** The Kotlin street table must give exactly what the TypeScript one gives (app/scripts/street-golden.ts). */
class StreetTableTest {
    private val golden = JSONObject(javaClass.classLoader!!.getResource("street-golden.json")!!.readText())
    private val parishes = golden.getJSONArray("parishes").let { a -> (0 until a.length()).map { a.getString(it) } }
    private val encoded = golden.getJSONArray("encoded").let { a -> (0 until a.length()).map { a.getString(it) } }

    private fun cand(o: JSONObject) = ParishCand(o.getString("parish"), if (o.isNull("lat")) null else o.getDouble("lat"), if (o.isNull("lng")) null else o.getDouble("lng"))

    @Test
    fun resolvesEveryEntryAndDoorNumberLikeTypeScript() {
        val cases = golden.getJSONArray("resolved")
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val number = if (c.isNull("number")) null else c.getInt("number")
            val entry = StreetTable.decode(encoded[c.getInt("entry")], parishes)
            val got = StreetTable.resolve(entry, number)
            val what = "entry ${c.getInt("entry")} number $number"
            if (c.isNull("expected")) {
                assertEquals(what, null, got)
                continue
            }
            val e = c.getJSONObject("expected")
            assertEquals("$what how", e.getString("how"), got!!.how)
            val ec = e.getJSONArray("candidates")
            assertEquals("$what candidates", (0 until ec.length()).map { cand(ec.getJSONObject(it)) }, got.candidates)
        }
    }

    @Test
    fun rulesOutParishesFartherThanTheTripLikeTypeScript() {
        val cands = golden.getJSONArray("cands").let { a -> (0 until a.length()).map { cand(a.getJSONObject(it)) } }
        val filters = golden.getJSONArray("filters")
        for (i in 0 until filters.length()) {
            val f = filters.getJSONObject(i)
            val from = f.optJSONObject("from")
            val tripKm = if (f.isNull("tripKm")) null else f.getDouble("tripKm")
            val got = StreetTable.filterByTrip(cands, from?.getDouble("lat"), from?.getDouble("lng"), tripKm)
            val ec = f.getJSONArray("expected")
            assertEquals("filter $i", (0 until ec.length()).map { cand(ec.getJSONObject(it)) }, got)
        }
    }
}
