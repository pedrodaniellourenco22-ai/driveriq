package pt.driveriq.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenProbeTest {
    private val density = 2.625f // Pixel 5
    private val h = 2340
    private val sb = 63

    @Test
    fun theCardStaysBelowBoltsRecusarAndAboveTheSheet() {
        val recusarBottom = 300 // px
        val sheetTop = 1290
        val b = ScreenProbe.band("bolt", recusarBottom, sheetTop, h, sb, density)
        val gap = (8 * density).toInt()
        assertEquals(recusarBottom + gap, b.topPx)
        assertEquals(sheetTop - gap, b.bottomPx)
    }

    @Test
    fun withoutRecusarFoundBoltKeepsClearOfItAnyway() {
        val b = ScreenProbe.band("bolt", null, 1290, h, sb, density)
        assertTrue(b.topPx >= (h * 0.15).toInt())
    }

    @Test
    fun uberHasNoRecusarSoTheCardStartsUnderTheStatusBar() {
        val b = ScreenProbe.band("uber", null, 1200, h, sb, density)
        assertEquals(sb + (8 * density).toInt(), b.topPx)
    }

    @Test
    fun withoutTheSheetFoundTheBottomIsAFixedFractionOfTheScreen() {
        val b = ScreenProbe.band("uber", null, null, h, sb, density)
        assertTrue(b.bottomPx <= (h * 0.46).toInt())
    }

    @Test
    fun theBandNeverHasANegativeHeight() {
        val b = ScreenProbe.band("bolt", 900, 800, h, sb, density)
        assertEquals(0, b.heightPx)
    }
}
