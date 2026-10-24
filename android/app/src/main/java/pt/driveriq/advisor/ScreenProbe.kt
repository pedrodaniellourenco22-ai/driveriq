package pt.driveriq.advisor

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.max
import kotlin.math.min

/** The strip of the screen the card may use, in px from the top of the screen. */
data class FreeBand(val topPx: Int, val bottomPx: Int) {
    val heightPx: Int get() = bottomPx - topPx
}

/**
 * Where on the screen the card can go without covering the driver app: below Bolt's "Recusar" button
 * (top right) and above the offer sheet at the bottom (where Aceitar is). The two are read from the
 * screen itself, so it follows each app's layout; when they cannot be found, fixed fractions of the
 * screen are used (Bolt: never above 18% of the height, the sheet starts after 46%).
 */
object ScreenProbe {
    /** Bolt's card never starts above this fraction of the screen height (Recusar ends near 10.5%). */
    const val BOLT_MIN_TOP = 0.18

    /** The band from the positions of the two things to keep clear (null = not found). Pure, for the tests. */
    fun band(platform: String, recusarBottomPx: Int?, sheetTopPx: Int?, screenH: Int, statusBarPx: Int, density: Float): FreeBand {
        val gap = (8 * density).toInt()
        var top = statusBarPx + gap
        // Bolt: well clear of Recusar (20 dp under it) and never above 18% of the screen, found or not: covering it is the worst mistake.
        if (platform == "bolt") top = max(top, max(recusarBottomPx?.let { it + (20 * density).toInt() } ?: 0, (screenH * BOLT_MIN_TOP).toInt()))
        else if (recusarBottomPx != null) top = max(top, recusarBottomPx + gap)
        val bottom = min((screenH * 0.62).toInt(), (sheetTopPx ?: (screenH * 0.46).toInt()) - gap)
        return FreeBand(top, max(top, bottom))
    }

    /** The strip free of every offer sheet on screen at once (Uber and Bolt together): the tightest top and bottom. Null when none is known. */
    fun common(bands: List<FreeBand>): FreeBand? {
        if (bands.isEmpty()) return null
        val top = bands.maxOf { it.topPx }
        return FreeBand(top, max(top, bands.minOf { it.bottomPx }))
    }

    private val acceptWords = Regex("""^(aceitar|selecionar|accept|select)\b""", RegexOption.IGNORE_CASE)
    private val declineWord = Regex("""^(recusar|decline)\b""", RegexOption.IGNORE_CASE)

    /**
     * Finds Aceitar and Recusar while the screen is being read for the offer (one walk of the tree serves both): call [visit] on each
     * node, then ask for the [band].
     */
    class Collector(private val screenW: Int, private val screenH: Int) {
        private var accept: AccessibilityNodeInfo? = null
        private var recusarBottom: Int? = null
        private var acceptTop: Int? = null
        private val r = Rect()

        fun visit(n: AccessibilityNodeInfo) {
            val t = (n.text ?: n.contentDescription)?.toString()?.trim().orEmpty()
            if (t.isEmpty() || t.length >= 24) return
            n.getBoundsInScreen(r)
            if (accept == null && acceptWords.containsMatchIn(t) && r.top > screenH * 0.4) {
                accept = n
                acceptTop = r.top
            }
            if (declineWord.containsMatchIn(t) && r.bottom < screenH * 0.3) recusarBottom = max(recusarBottom ?: 0, r.bottom)
        }

        /** Where the two buttons were found (px from the top), to keep with a capture and prove the card keeps clear of them. */
        fun found(): Pair<Int?, Int?> = recusarBottom to acceptTop

        fun band(platform: String, statusBarPx: Int, density: Float): FreeBand {
            // The offer sheet is the biggest view around the Aceitar button that is not (almost) the whole screen.
            var sheetTop: Int? = null
            var p = accept?.parent
            var steps = 0
            while (p != null && steps < 8) {
                p.getBoundsInScreen(r)
                if (r.height() <= screenH * 0.6 && r.width() >= screenW * 0.7) sheetTop = r.top else if (r.height() > screenH * 0.6) break
                p = p.parent
                steps++
            }
            if (sheetTop == null) accept?.let {
                it.getBoundsInScreen(r)
                sheetTop = r.top - (300 * density).toInt() // a sheet is taller than its button: assume about 300 dp above it
            }
            return ScreenProbe.band(platform, recusarBottom, sheetTop, screenH, statusBarPx, density)
        }
    }

}
