package pt.driveriq.advisor

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

/** The "zona melhor" notice as a heads-up notification (a stand-in drawn like Android's; the numbers are an example). */
class MoveNoticeSnapshotTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    @Test fun notice() {
        val ctx = paparazzi.context
        val dp = ctx.resources.displayMetrics.density
        val s = MoveSuggestion("Carnide", "Lisboa", 260, 1.6, 3, 774, 1034, 0.30, 0.55)
        fun tv(t: String, sp: Float, c: Int, bold: Boolean = false) = TextView(ctx).apply { text = t; textSize = sp; setTextColor(c); if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD) }
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * dp).toInt(), (12 * dp).toInt(), (16 * dp).toInt(), (14 * dp).toInt())
            background = GradientDrawable().apply { setColor(Color.parseColor("#2B2F36")); cornerRadius = 24 * dp }
            addView(tv("DriverIQ · agora", 12f, Color.parseColor("#9CA3AF")))
            addView(tv("Zona melhor: ${s.parish}, ${s.zoneLabel}", 16f, Color.WHITE, true), LinearLayout.LayoutParams(-2, -2).apply { topMargin = (4 * dp).toInt() })
            addView(tv(IdleWatcher.text(s, 6), 14f, Color.parseColor("#D1D5DB")), LinearLayout.LayoutParams(-2, -2).apply { topMargin = (4 * dp).toInt() })
        }
        val root = FrameLayout(ctx).apply {
            setBackgroundColor(Color.parseColor("#20242B"))
            addView(TextView(ctx).apply { text = "(ecrã da Uber, sem propostas — simulação)"; setTextColor(Color.parseColor("#6B7280")); gravity = Gravity.CENTER }, FrameLayout.LayoutParams(-1, -1))
            addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins((12 * dp).toInt(), (40 * dp).toInt(), (12 * dp).toInt(), 0) })
        }
        paparazzi.snapshot(root)
    }
}
