package pt.driveriq.advisor

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

/** Launcher icon options as they look on the phone's menu (rounded square and round masks). */
class IconSnapshotTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    private fun tile(res: Int, shape: Int, big: Int): ImageView {
        val ctx = paparazzi.context
        val dp = ctx.resources.displayMetrics.density
        return ImageView(ctx).apply {
            setImageDrawable(LayerDrawable(arrayOf(ctx.getDrawable(R.drawable.ic_launcher_background_dark), ctx.getDrawable(res))))
            clipToOutline = true
            background = GradientDrawable().apply { this.shape = shape; cornerRadius = big * 0.26f * dp }
            layoutParams = LinearLayout.LayoutParams((big * dp).toInt(), (big * dp).toInt()).apply { setMargins((8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt(), (4 * dp).toInt()) }
        }
    }

    @Test fun options() {
        val ctx = paparazzi.context
        val dp = ctx.resources.displayMetrics.density
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#20242B"))
            setPadding((12 * dp).toInt(), (30 * dp).toInt(), (12 * dp).toInt(), (30 * dp).toInt())
            for ((res, name) in listOf(R.drawable.ic_logo_a to "A · antes", R.drawable.ic_logo_a2 to "A2 · mais brilho")) {
                addView(TextView(ctx).apply { text = name; setTextColor(Color.WHITE); textSize = 14f; setPadding((8 * dp).toInt(), (10 * dp).toInt(), 0, 0) })
                addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(tile(res, GradientDrawable.RECTANGLE, 150))
                    addView(tile(res, GradientDrawable.OVAL, 90))
                    addView(tile(res, GradientDrawable.RECTANGLE, 56))
                })
            }
        }
        paparazzi.snapshot(root)
    }
}
