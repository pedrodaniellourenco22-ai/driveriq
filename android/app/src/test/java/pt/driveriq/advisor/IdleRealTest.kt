package pt.driveriq.advisor

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** What "para onde ir quando estou parado" says on the real model for a few places and times (build/zona-melhor.txt). */
class IdleRealTest {
    private val spots = listOf(
        "Amadora (Venteira)" to (38.7600 to -9.2200), "Cascais (Estoril)" to (38.7050 to -9.3980), "Oeiras (Algés)" to (38.7020 to -9.2330),
        "Sintra (Rio de Mouro)" to (38.7640 to -9.3210), "Lisboa (Benfica)" to (38.7480 to -9.2000), "Lisboa (Baixa)" to (38.7110 to -9.1370),
        "Seixal (Amora)" to (38.6090 to -9.1400), "Odivelas" to (38.7920 to -9.1830),
    )

    @Test fun report() {
        val path = System.getenv("DRIVERIQ_MODEL")
        assumeTrue(path != null && File(path).exists())
        val m = AdvisorModel.parse(File(path!!).readText())
        val zones = Zones(m.zones)
        val out = StringBuilder()
        for ((label, hour, date) in listOf(Triple("terça 10:00", 10, "2026-10-27"), Triple("sexta 20:00", 20, "2026-10-30"), Triple("sábado 14:00", 14, "2026-10-31"))) {
            val clock = ZonedDateTime.of(LocalDate.parse(date), LocalTime.of(hour, 0), Zones.LISBON)
            out.appendLine("== $label")
            for ((name, p) in spots) {
                val near = m.places.nearest(p.first, p.second) ?: continue
                val zone = zones.fromAddress("x, ${near.cp7} ${near.concelho ?: ""}") ?: continue
                val here = Engine.Located(zone, p.first, p.second, m.parishAt(p.first, p.second) ?: near.freguesia)
                val t = System.nanoTime()
                val s = IdleAdvisor.suggest(m.after, Engine.situation(here, clock), m.defaultCostPerKmCents, m.emptyKmPerTrip, m.normalMinPerKm(Zones.timeBand(hour)))
                val ms = (System.nanoTime() - t) / 1_000_000
                IdleAdvisor.options(m.after, Engine.situation(here, clock), m.defaultCostPerKmCents, m.emptyKmPerTrip, m.normalMinPerKm(Zones.timeBand(hour)))?.let { (stay, opts) -> out.appendLine("    aqui ~${stay.net50 / 100.0} € · perto: " + opts.sortedByDescending { it.gainCents }.take(4).joinToString { "${it.parish.take(18)} ${it.gainCents / 100.0}€ ${it.minutes}min" }.ifEmpty { "nada a ≤10 min com histórico" } + " · min/km ${m.normalMinPerKm(Zones.timeBand(hour))}") }
                out.appendLine("${name.padEnd(24)} [${here.freguesia}] → " + (s?.let { IdleWatcher.text(it, 6) } ?: "ficar aqui") + "  (${ms} ms)")
            }
        }
        File("build/zona-melhor.txt").writeText(out.toString())
    }
}
