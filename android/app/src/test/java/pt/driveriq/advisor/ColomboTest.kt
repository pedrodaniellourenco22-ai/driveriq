package pt.driveriq.advisor

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

class ColomboTest {
    @Test fun report() {
        val path = System.getenv("DRIVERIQ_MODEL")
        assumeTrue(path != null && File(path).exists())
        val m = AdvisorModel.parse(File(path!!).readText())
        val colombo = 38.7540 to -9.1885
        val benfica = 38.7480 to -9.2000
        val out = StringBuilder()
        val near = m.after.filter { a -> val la = a.lat; val lo = a.lng; la != null && lo != null && Places.distanceKm(colombo.first, colombo.second, la, lo) <= 0.8 }
        out.appendLine("fins de viagem a ≤800 m do Colombo: ${near.size} · freguesias: ${near.groupingBy { it.freguesia }.eachCount()}")
        val dist = Places.distanceKm(benfica.first, benfica.second, colombo.first, colombo.second) * Rules.ROAD_FACTOR
        out.appendLine("distância de Benfica ao Colombo por estrada: %.1f km".format(dist))
        for ((label, hour, date) in listOf(Triple("terça 10:00", 10, "2026-10-27"), Triple("terça 18:00", 18, "2026-10-27"), Triple("sexta 20:00", 20, "2026-10-30"), Triple("sábado 14:00", 14, "2026-10-31"))) {
            val clock = ZonedDateTime.of(LocalDate.parse(date), LocalTime.of(hour, 0), Zones.LISBON)
            val z = Zones(m.zones)
            fun sit(p: Pair<Double, Double>): Situation {
                val n = m.places.nearest(p.first, p.second)!!
                return Engine.situation(Engine.Located(z.fromAddress("x, ${n.cp7} ${n.concelho ?: ""}")!!, p.first, p.second, m.parishAt(p.first, p.second) ?: n.freguesia), clock)
            }
            val opts = SimOptions(horizonMin = 60.0, runs = 2000, costPerKmCents = m.defaultCostPerKmCents, emptyKmPerTrip = m.emptyKmPerTrip, radiusKm = 0.8)
            val here = Advisor.forecast(m.after, sit(benfica), opts = opts)
            val there = Advisor.forecast(m.after, sit(colombo), opts = opts)
            val minutes = Math.round(dist * (m.normalMinPerKm(Zones.timeBand(hour)) ?: 2.4)).toInt()
            val gain = Math.round(there.net50 * (60 - minutes) / 60.0 - dist * m.defaultCostPerKmCents - here.net50)
            out.appendLine("$label: aqui ${here.net50 / 100.0} € (${here.evidence.level} ${here.evidence.samples}, viagem em 10 min ${(here.pNextWithin10 * 100).toInt()}%) · Colombo ${there.net50 / 100.0} € (${there.evidence.level} ${there.evidence.samples}, ${(there.pNextWithin10 * 100).toInt()}%) · ~$minutes min · ganho ${gain / 100.0} €")
        }
        File("build/colombo.txt").writeText(out.toString())
    }
}
