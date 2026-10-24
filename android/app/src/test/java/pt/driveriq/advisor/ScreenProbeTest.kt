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
    fun withBothAppsOnScreenTheCardUsesTheStripFreeOfBothSheets() {
        // Bolt: Recusar down to 120, sheet from 1290. Uber: nothing at the top, sheet from 1100.
        val bolt = ScreenProbe.band("bolt", 120, 1290, h, sb, density)
        val uber = ScreenProbe.band("uber", null, 1100, h, sb, density)
        val both = ScreenProbe.common(listOf(bolt, uber))!!
        assertEquals(maxOf(bolt.topPx, uber.topPx), both.topPx)
        assertEquals(minOf(bolt.bottomPx, uber.bottomPx), both.bottomPx)
        assertEquals(null, ScreenProbe.common(emptyList()))
    }

    @Test
    fun theBandNeverHasANegativeHeight() {
        val b = ScreenProbe.band("bolt", 900, 800, h, sb, density)
        assertEquals(0, b.heightPx)
    }
}
