package pt.driveriq.advisor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The bottom navigation bar, the same on every screen: four places, always in reach of the thumb.
 * Início (switch and the money of the day), Conselho (the advice of the day on the map), Ganhos
 * (history) and Definições. The active one is lit green with a pill behind its icon.
 */
class NavBar(private val context: Context, private val selected: Int, private val onSelect: (Int) -> Unit) {
    companion object {
        const val HOME = 0
        const val ROUTE = 1
        const val OFFERS = 2
        const val EARNINGS = 3
        const val SETTINGS = 4

        /** Not in the bar: opened from the home page (the personal trips). */
        const val PERSONAL = 5
        private val LABELS = listOf("Início", "Conselho", "Propostas", "Ganhos", "Definições")
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).roundToInt()

    /** Line icons drawn in code (no image files). */
    private class Glyph(context: Context, private val kind: Int, private val color: Int) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }

        override fun onDraw(c: Canvas) {
            val s = width.toFloat()
            p.color = color
            p.strokeWidth = s * 0.09f
            when (kind) {
                HOME -> {
                    c.drawPath(Path().apply {
                        moveTo(s * 0.12f, s * 0.48f); lineTo(s * 0.5f, s * 0.14f); lineTo(s * 0.88f, s * 0.48f)
                        moveTo(s * 0.22f, s * 0.42f); lineTo(s * 0.22f, s * 0.84f); lineTo(s * 0.78f, s * 0.84f); lineTo(s * 0.78f, s * 0.42f)
                    }, p)
                    c.drawPath(Path().apply { moveTo(s * 0.42f, s * 0.84f); lineTo(s * 0.42f, s * 0.6f); lineTo(s * 0.58f, s * 0.6f); lineTo(s * 0.58f, s * 0.84f) }, p)
                }
                ROUTE -> {
                    // Two stops joined by a winding path.
                    c.drawCircle(s * 0.22f, s * 0.78f, s * 0.09f, p)
                    c.drawCircle(s * 0.78f, s * 0.22f, s * 0.09f, p)
                    c.drawPath(Path().apply {
                        moveTo(s * 0.3f, s * 0.74f)
                        cubicTo(s * 0.75f, s * 0.8f, s * 0.2f, s * 0.45f, s * 0.7f, s * 0.28f)
                    }, p.apply { pathEffect = android.graphics.DashPathEffect(floatArrayOf(s * 0.1f, s * 0.08f), 0f) })
                    p.pathEffect = null
                }
                OFFERS -> {
                    // A list: three lines with a dot each.
                    for (i in 0..2) {
                        val y = s * (0.24f + i * 0.26f)
                        c.drawCircle(s * 0.18f, y, s * 0.04f, p)
                        c.drawLine(s * 0.34f, y, s * 0.86f, y, p)
                    }
                }
                EARNINGS -> {
                    c.drawLine(s * 0.2f, s * 0.84f, s * 0.2f, s * 0.58f, p)
                    c.drawLine(s * 0.5f, s * 0.84f, s * 0.5f, s * 0.36f, p)
                    c.drawLine(s * 0.8f, s * 0.84f, s * 0.8f, s * 0.16f, p)
                }
                else -> {
                    c.drawCircle(s / 2, s / 2, s * 0.15f, p)
                    for (i in 0 until 8) {
                        val a = Math.toRadians(i * 45.0)
                        c.drawLine(s / 2 + (cos(a) * s * 0.27f).toFloat(), s / 2 + (sin(a) * s * 0.27f).toFloat(), s / 2 + (cos(a) * s * 0.4f).toFloat(), s / 2 + (sin(a) * s * 0.4f).toFloat(), p)
                    }
                    c.drawCircle(s / 2, s / 2, s * 0.27f, p)
                }
            }
        }
    }

    fun build(): View {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#0F131A"))
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        // A thin line above, like the cards.
        val wrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(View(context).apply { setBackgroundColor(Color.parseColor("#232833")) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, max(1, dp(1) / 2)))
            addView(bar)
        }
        for (i in LABELS.indices) {
            val on = i == selected
            val color = if (on) Color.parseColor("#4ADE80") else Color.parseColor("#6B7280")
            val item = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setOnClickListener { if (!on) onSelect(i) }
                contentDescription = LABELS[i]
            }
            // The pill behind the icon marks where you are.
            val pill = LinearLayout(context).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    setColor(if (on) Color.parseColor("#1E3B2C") else Color.TRANSPARENT)
                }
                addView(Glyph(context, i, color), LinearLayout.LayoutParams(dp(24), dp(24)))
            }
            item.addView(pill, LinearLayout.LayoutParams(dp(52), dp(32)))
            item.addView(TextView(context).apply {
                text = LABELS[i]
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTextColor(color)
                if (on) typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(0, dp(2), 0, 0)
            })
            bar.addView(item, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        return wrap
    }
}
