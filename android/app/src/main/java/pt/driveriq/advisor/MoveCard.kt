package pt.driveriq.advisor

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The "zona melhor" notice over the driver apps while the driver is parked: the map with where he is and where to go. It exists only
 * while no offer is on screen: the reader service hides it the instant one appears (so it can never sit on Recusar or the offer
 * sheet), it never takes focus, a tap hides it, and it goes by itself after [SHOW_MS].
 */
class MoveCard(private val context: Context, private val windowType: Int) {
    private val wm by lazy { context.getSystemService(Context.WINDOW_SERVICE) as WindowManager }
    private val handler = Handler(Looper.getMainLooper())
    private var view: View? = null
    private val hideLater = Runnable { hide() }

    private fun dp(v: Int) = (v * context.resources.displayMetrics.density).toInt()

    /** The card's content, for the screen and for the pictures in the tests. */
    fun build(s: MoveSuggestion, hereLat: Double, hereLng: Double, herePlace: String?, outlines: List<Outline>, idleMin: Int, onTap: () -> Unit): View {
        val density = context.resources.displayMetrics.density
        val widthPx = (context.resources.displayMetrics.widthPixels * 0.94).toInt().coerceAtLeast((300 * density).toInt())
        val picture = MoveMap.bitmap(s, hereLat, hereLng, herePlace, outlines, density, widthPx, (widthPx * 0.62).toInt())
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = GradientDrawable().apply { setColor(Color.parseColor("#F21C1F26")); cornerRadius = dp(18).toFloat(); setStroke(dp(2), Color.parseColor("#4ADE80")) }
            addView(ImageView(context).apply {
                setImageBitmap(picture)
                scaleType = ImageView.ScaleType.FIT_CENTER
                clipToOutline = true
                background = GradientDrawable().apply { cornerRadius = dp(15).toFloat() }
            }, LinearLayout.LayoutParams(-1, -2))
            addView(TextView(context).apply {
                text = "Parado há $idleMin min · toca para fechar"
                textSize = 11f
                setTextColor(Color.parseColor("#9CA3AF"))
                gravity = Gravity.CENTER
                setPadding(0, dp(4), 0, dp(4))
            }, LinearLayout.LayoutParams(-1, -2))
            setOnClickListener { onTap() }
        }
    }

    /** Shows the card in the upper part of the screen (never takes focus or touches). */
    fun show(s: MoveSuggestion, hereLat: Double, hereLng: Double, herePlace: String?, outlines: List<Outline>, idleMin: Int) {
        handler.post {
            hide()
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT, windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP
                y = (context.resources.displayMetrics.heightPixels * 0.12).toInt()
                horizontalMargin = 0.03f
            }
            val v = build(s, hereLat, hereLng, herePlace, outlines, idleMin) { hide() }
            view = v
            runCatching { wm.addView(v, lp) }
            handler.postDelayed(hideLater, SHOW_MS)
        }
    }

    /** Removes the card (also called the moment an offer appears). */
    fun hide() {
        handler.removeCallbacks(hideLater)
        view?.let { runCatching { wm.removeView(it) } }
        view = null
    }

    companion object {
        const val SHOW_MS = 15_000L
    }
}
