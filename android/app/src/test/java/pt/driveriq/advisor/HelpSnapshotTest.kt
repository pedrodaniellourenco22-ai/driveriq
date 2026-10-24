package pt.driveriq.advisor

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HelpSnapshotTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    @Test fun cheatSheet() = paparazzi.snapshot(HelpActivity.build(paparazzi.context))

    @Test fun coversWhatTheDriverNeeds() {
        val all = HelpContent.sections.joinToString(" ") { it.title + " " + it.lines.joinToString(" ") }
        for (word in listOf("verde", "Roxo", "Exclusivo", "Esperar", "Avançar", "zona melhor", "Estado", "atualizar.sh", "nunca os tapa")) assertTrue("missing: $word", all.contains(word, ignoreCase = true))
        assertTrue(HelpContent.sections.all { it.lines.isNotEmpty() })
    }
}
