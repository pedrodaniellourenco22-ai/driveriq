package pt.driveriq.advisor

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The Kotlin advisor must give exactly the numbers of the TypeScript one (app/scripts/advisor-golden.ts). */
class AdvisorGoldenTest {
    private val golden = JSONObject(javaClass.classLoader!!.getResource("advisor-golden.json")!!.readText())
    private val history = golden.getJSONArray("history").let { a -> (0 until a.length()).map { AdvisorModel.afterFromObject(a.getJSONObject(it)) } }

    private fun sit(o: JSONObject) = Situation(
        o.getString("zone"), o.getString("zoneLabel"), o.getString("band"), o.getString("day"), o.getString("season"),
        if (o.has("minuteOfDay")) o.getInt("minuteOfDay") else null,
        if (o.has("weekday")) o.getInt("weekday") else null,
        if (o.has("month")) o.getInt("month") else null,
        if (o.has("lat")) o.getDouble("lat") else null,
        if (o.has("lng")) o.getDouble("lng") else null,
        if (o.has("freguesia") && !o.isNull("freguesia")) o.getString("freguesia") else null,
        if (o.has("freguesias")) o.getJSONArray("freguesias").let { a -> (0 until a.length()).map { a.getString(it) } } else emptyList(),
    )

    private val d = SimOptions()

    private fun opts(o: JSONObject) = SimOptions(
        horizonMin = o.optDouble("horizonMin", d.horizonMin),
        runs = o.optInt("runs", d.runs),
        seed = o.optInt("seed", d.seed),
        minSamples = o.optInt("minSamples", d.minSamples),
        costPerKmCents = o.optDouble("costPerKmCents", d.costPerKmCents),
        emptyKmPerTrip = o.optDouble("emptyKmPerTrip", d.emptyKmPerTrip),
        returnToLabel = if (o.has("returnToLabel")) o.getString("returnToLabel") else null,
        radiusKm = o.optDouble("radiusKm", d.radiusKm),
        waitFactor = o.optDouble("waitFactor", d.waitFactor),
        waitedMin = o.optDouble("waitedMin", d.waitedMin),
        acceptRadiusKm = if (o.has("acceptRadiusKm")) o.getDouble("acceptRadiusKm") else null,
    )

    private fun check(expected: JSONObject, actual: Forecast, what: String) {
        assertEquals("$what runs", expected.getInt("runs"), actual.runs)
        assertEquals("$what p25", expected.getLong("p25"), actual.p25)
        assertEquals("$what p50", expected.getLong("p50"), actual.p50)
        assertEquals("$what p75", expected.getLong("p75"), actual.p75)
        assertEquals("$what km50", expected.getDouble("km50"), actual.km50, 1e-9)
        assertEquals("$what net50", expected.getLong("net50"), actual.net50)
        assertEquals("$what pNextWithin10", expected.getDouble("pNextWithin10"), actual.pNextWithin10, 1e-12)
        assertEquals("$what pNextWithin20", expected.getDouble("pNextWithin20"), actual.pNextWithin20, 1e-12)
        assertEquals("$what pWaitOver30", expected.getDouble("pWaitOver30"), actual.pWaitOver30, 1e-12)
        val top = expected.getJSONArray("nextTop")
        assertEquals("$what nextTop size", top.length(), actual.nextTop.size)
        for (k in 0 until top.length()) {
            assertEquals("$what nextTop $k", top.getJSONObject(k).getString("zoneLabel"), actual.nextTop[k].zoneLabel)
            assertEquals("$what nextTop $k share", top.getJSONObject(k).getDouble("share"), actual.nextTop[k].share, 1e-12)
        }
        assertEquals("$what firstWait50", expected.getDouble("firstWait50"), actual.firstWait50, 1e-12)
        if (expected.isNull("pReturn")) assertNull("$what pReturn", actual.pReturn) else assertEquals("$what pReturn", expected.getDouble("pReturn"), actual.pReturn!!, 1e-12)
        val ev = expected.getJSONObject("evidence")
        assertEquals("$what level", ev.getString("level"), actual.evidence.level)
        assertEquals("$what samples", ev.getInt("samples"), actual.evidence.samples)
        assertEquals("$what far", ev.getBoolean("far"), actual.evidence.far)
    }

    @Test
    fun forecastsMatchTypeScript() {
        val cases = golden.getJSONArray("forecasts")
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val up = c.getJSONObject("upfront")
            val f = Advisor.forecast(history, sit(c.getJSONObject("start")), up.getDouble("cents"), up.getDouble("minutes"), up.optDouble("km", 0.0), opts(c.getJSONObject("opts")))
            check(c.getJSONObject("expected"), f, "forecast $i")
        }
    }

    @Test
    fun adviceMatchesTypeScript() {
        val cases = golden.getJSONArray("advices")
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val o = c.getJSONObject("offer")
            val offer = Offer(
                earningsCents = o.getInt("earningsCents"),
                pickupMin = o.getDouble("pickupMin"),
                tripMin = o.getDouble("tripMin"),
                destination = sit(o.getJSONObject("destination")),
                pickupKm = if (o.has("pickupKm")) o.getDouble("pickupKm") else null,
                tripKm = if (o.has("tripKm")) o.getDouble("tripKm") else null,
                returnTollCents = if (o.has("returnTollCents")) o.getInt("returnTollCents") else null,
            )
            val a = Advisor.adviseOffer(history, offer, sit(c.getJSONObject("current")), opts(c.getJSONObject("opts")))
            val e = c.getJSONObject("expected")
            assertEquals("advice $i light", e.getString("light"), a.light)
            assertEquals("advice $i stuckRisk", e.getBoolean("stuckRisk"), a.stuckRisk)
            assertEquals("advice $i fewData", e.getBoolean("fewData"), a.fewData)
            assertEquals("advice $i noZone", e.getBoolean("noZone"), a.noZone)
            assertEquals("advice $i roundTrip", e.getBoolean("roundTrip"), a.roundTrip)
            assertEquals("advice $i returnToll", e.getInt("returnTollCents"), a.returnTollCents)
            assertEquals("advice $i tollEstimated", e.getBoolean("tollEstimated"), a.tollEstimated)
            check(e.getJSONObject("accept"), a.accept, "advice $i accept")
            check(e.getJSONObject("decline"), a.decline, "advice $i decline")
        }
    }

    @Test
    fun zoneRankingMatchesTypeScript() {
        val r = golden.getJSONObject("ranking")
        val at = r.getJSONObject("at")
        val ranked = Advisor.rankZones(history, sit(at.put("zone", "").put("zoneLabel", "")), opts(r.getJSONObject("opts")), r.getInt("minZoneSamples"))
        val expected = r.getJSONArray("expected")
        assertEquals(expected.length(), ranked.size)
        for (i in 0 until expected.length()) {
            val e = expected.getJSONObject(i)
            assertEquals(e.getString("zoneLabel"), ranked[i].zoneLabel)
            assertEquals(e.getInt("samples"), ranked[i].samples)
            check(e.getJSONObject("forecast"), ranked[i].forecast, "rank $i")
        }
    }

    @Test
    fun zonesMatchTypeScript() {
        val zones = Zones(
            ZoneTables(
                cp4Ranges = listOf(
                    Triple(1495, 1499, "Oeiras"), Triple(1675, 1689, "Odivelas"), Triple(1885, 1886, "Loures"), Triple(1000, 1999, "Lisboa"),
                    Triple(2605, 2605, "Sintra"), Triple(2750, 2759, "Cascais"), Triple(2770, 2779, "Oeiras"),
                ),
                overrides = mapOf("2775" to "Cascais"),
                nameAliases = mapOf("queluz" to "Sintra", "lisboa" to "Lisboa"),
            ),
        )
        val cases = golden.getJSONArray("addresses")
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val z = zones.fromAddress(c.getString("address"))
            if (c.isNull("expected")) {
                assertNull(c.getString("address"), z)
                continue
            }
            val e = c.getJSONObject("expected")
            assertEquals(c.getString("address"), Zone(e.getString("cp4"), e.getString("label"), e.getString("locality")), z)
        }
    }
}
