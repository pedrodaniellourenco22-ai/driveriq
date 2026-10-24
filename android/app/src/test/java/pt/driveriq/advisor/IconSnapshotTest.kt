package pt.driveriq.advisor

import android.graphics.Color
import android.graphics.drawable.LayerDrawable
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

/** The launcher icon as it looks on the phone's menu (square, rounded and round masks). */
class IconSnapshotTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    @Test fun icon() {
        val ctx = paparazzi.context
        val dp = ctx.resources.displayMetrics.density
        fun icon(shape: Int): FrameLayout = FrameLayout(ctx).apply {
            val bg = android.graphics.drawable.GradientDrawable().apply { setColor(Color.TRANSPARENT) }
            addView(ImageView(ctx).apply {
                setImageDrawable(LayerDrawable(arrayOf(ctx.getDrawable(R.drawable.ic_launcher_background), ctx.getDrawable(R.drawable.ic_launcher_foreground))))
                clipToOutline = true
                background = android.graphics.drawable.GradientDrawable().apply { this.shape = shape; cornerRadius = 22 * dp }
            }, FrameLayout.LayoutParams((84 * dp).toInt(), (84 * dp).toInt()))
        }
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#20242B"))
            setPadding((20 * dp).toInt(), (40 * dp).toInt(), (20 * dp).toInt(), (40 * dp).toInt())
            for ((s, n) in listOf(android.graphics.drawable.GradientDrawable.RECTANGLE to "arredondado", android.graphics.drawable.GradientDrawable.OVAL to "redondo")) {
                addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = android.view.Gravity.CENTER_HORIZONTAL
                    addView(icon(s))
                    addView(TextView(ctx).apply { text = "DriverIQ"; setTextColor(Color.WHITE); textSize = 12f; gravity = android.view.Gravity.CENTER })
                }, LinearLayout.LayoutParams((110 * dp).toInt(), -2))
            }
        }
        paparazzi.snapshot(row)
    }
}
