package pt.driveriq.advisor

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/** The "zona melhor" notice as an expanded notification (a stand-in drawn like Android's; the numbers are an example, the map is real). */
class MoveNoticeSnapshotTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    @Test fun notice() {
        val path = System.getenv("DRIVERIQ_MODEL")
        assumeTrue(path != null && File(path).exists())
        val outlines = AdvisorModel.parse(File(path!!).readText()).outlines
        val ctx = paparazzi.context
        val dp = ctx.resources.displayMetrics.density
        // Example: parked in Benfica, the better place is Carnide (numbers made up to show the look).
        val s = MoveSuggestion("Carnide", "Lisboa", 38.7545, -9.1890, 260, 1.6, 3, 774, 1034, 0.30, 0.55)
        val picture = MoveMap.bitmap(s, 38.7480, -9.2000, "Benfica", outlines, dp)
        fun tv(t: String, sp: Float, c: Int, bold: Boolean = false) = TextView(ctx).apply { text = t; textSize = sp; setTextColor(c); if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD) }
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((14 * dp).toInt(), (12 * dp).toInt(), (14 * dp).toInt(), (14 * dp).toInt())
            background = GradientDrawable().apply { setColor(Color.parseColor("#2B2F36")); cornerRadius = 24 * dp }
            addView(tv("DriverIQ · agora", 12f, Color.parseColor("#4ADE80")))
            addView(tv("Zona melhor: ${s.parish}, ${s.zoneLabel}", 16f, Color.WHITE, true), LinearLayout.LayoutParams(-2, -2).apply { topMargin = (4 * dp).toInt() })
            addView(tv(IdleWatcher.text(s, 6), 13f, Color.parseColor("#D1D5DB")), LinearLayout.LayoutParams(-2, -2).apply { topMargin = (4 * dp).toInt(); bottomMargin = (10 * dp).toInt() })
            addView(ImageView(ctx).apply { setImageBitmap(picture); scaleType = ImageView.ScaleType.FIT_CENTER; clipToOutline = true; background = GradientDrawable().apply { cornerRadius = 14 * dp } }, LinearLayout.LayoutParams(-1, (picture.height / (picture.width.toFloat() / (362 * dp))).toInt()))
        }
        val root = FrameLayout(ctx).apply {
            setBackgroundColor(Color.parseColor("#20242B"))
            addView(TextView(ctx).apply { text = "(ecrã da Uber, sem propostas — simulação)"; setTextColor(Color.parseColor("#6B7280")); gravity = Gravity.CENTER }, FrameLayout.LayoutParams(-1, -1))
            addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins((10 * dp).toInt(), (36 * dp).toInt(), (10 * dp).toInt(), 0) })
        }
        paparazzi.snapshot(root)
    }

    /** The card over the driver app while parked and without an offer (it disappears the moment one appears). */
    @Test fun overlay() {
        val path = System.getenv("DRIVERIQ_MODEL")
        assumeTrue(path != null && File(path).exists())
        val outlines = AdvisorModel.parse(File(path!!).readText()).outlines
        val ctx = paparazzi.context
        val dp = ctx.resources.displayMetrics.density
        val s = MoveSuggestion("Carnide", "Lisboa", 38.7545, -9.1890, 260, 1.6, 3, 774, 1034, 0.30, 0.55)
        val root = FrameLayout(ctx).apply {
            setBackgroundColor(Color.parseColor("#20242B"))
            addView(TextView(ctx).apply { text = "(ecrã da Uber, sem propostas — simulação)"; setTextColor(Color.parseColor("#6B7280")); gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; setPadding(0, 0, 0, (80 * dp).toInt()) }, FrameLayout.LayoutParams(-1, -1))
            addView(MoveCard(ctx, 0).build(s, 38.7480, -9.2000, "Benfica", outlines, 6) {}, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins((12 * dp).toInt(), (110 * dp).toInt(), (12 * dp).toInt(), 0) })
        }
        paparazzi.snapshot(root)
    }
}
