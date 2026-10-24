package pt.driveriq.advisor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import kotlin.math.max
import kotlin.math.min

/** A parish outline: rings of points as flat [lat, lng, lat, lng, …]. */
data class Outline(val name: String, val concelho: String, val rings: List<DoubleArray>)

/**
 * The day's plan on a map drawn by the app (no internet): parish outlines as land, the places of the
 * day as numbered circles in the order of the plan, joined by the route, and a legend with the hours.
 */
object PlanMap {
    private val COLORS = listOf("#4ADE80", "#60A5FA", "#FACC15", "#F472B6", "#A78BFA", "#2DD4BF", "#FB923C").map { Color.parseColor(it) }
    private const val LAT_SCALE = 0.7804 // cos(38.7°): keeps Lisbon's proportions

    fun colorOf(index: Int) = COLORS[index % COLORS.size]

    private fun hhmm(m: Int) = String.format("%02d:%02d", m / 60, m % 60)

    /** Draws the map and the legend on [canvas] of [w]×[h] px. */
    fun draw(canvas: Canvas, w: Int, h: Int, plan: DayPlan.Plan, outlines: List<Outline>, density: Float) {
        val dp = { v: Float -> v * density }
        val stops = plan.blocks.withIndex().filter { !it.value.lunch && it.value.lat != null && it.value.lng != null }
        canvas.drawColor(Color.parseColor("#14171C"))
        val legendH = (dp(22f) * stops.size + dp(16f)).toInt()
        val mapH = h - legendH
        if (stops.isEmpty()) return

        // Area: the places of the day, with a margin; same scale on both axes.
        var minLat = stops.minOf { it.value.lat!! } - 0.05
        var maxLat = stops.maxOf { it.value.lat!! } + 0.05
        var minLng = stops.minOf { it.value.lng!! } - 0.07
        var maxLng = stops.maxOf { it.value.lng!! } + 0.07
        val spanX = (maxLng - minLng) * LAT_SCALE
        val spanY = maxLat - minLat
        val aspect = w.toDouble() / mapH
        if (spanX / spanY < aspect) {
            val grow = (spanY * aspect / LAT_SCALE - (maxLng - minLng)) / 2
            minLng -= grow; maxLng += grow
        } else {
            val grow = (spanX / aspect - spanY) / 2
            minLat -= grow; maxLat += grow
        }
        val x = { lng: Double -> ((lng - minLng) / (maxLng - minLng) * w).toFloat() }
        val y = { lat: Double -> ((maxLat - lat) / (maxLat - minLat) * mapH).toFloat() }

        // Land: parish outlines (the river and the sea stay dark).
        val land = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#262B34"); style = Paint.Style.FILL }
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#3A414D"); style = Paint.Style.STROKE; strokeWidth = dp(0.8f) }
        canvas.save()
        canvas.clipRect(0f, 0f, w.toFloat(), mapH.toFloat())
        for (o in outlines) for (r in o.rings) {
            if (r.size < 6) continue
            val path = Path()
            path.moveTo(x(r[1]), y(r[0]))
            var i = 2
            while (i < r.size) {
                path.lineTo(x(r[i + 1]), y(r[i]))
                i += 2
            }
            path.close()
            canvas.drawPath(path, land)
            canvas.drawPath(path, border)
        }

        // Route between the places, in the order of the day.
        val route = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(170, 255, 255, 255); style = Paint.Style.STROKE; strokeWidth = dp(2f)
            pathEffect = DashPathEffect(floatArrayOf(dp(6f), dp(5f)), 0f)
        }
        val path = Path()
        stops.forEachIndexed { k, s -> if (k == 0) path.moveTo(x(s.value.lng!!), y(s.value.lat!!)) else path.lineTo(x(s.value.lng!!), y(s.value.lat!!)) }
        canvas.drawPath(path, route)

        // Numbered circles; places visited more than once show every number ("1·5").
        val groups = stops.withIndex().groupBy { (_, s) -> Math.round(s.value.lat!! * 200) to Math.round(s.value.lng!! * 200) }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = dp(2f) }
        val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#111318"); textSize = dp(13f); typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = dp(12f); typeface = Typeface.DEFAULT_BOLD }
        val labelBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(200, 20, 23, 28) }
        for ((_, members) in groups) {
            val first = members.first()
            val cx = x(first.value.value.lng!!)
            val cy = y(first.value.value.lat!!)
            val text = members.joinToString("·") { (k, _) -> "${k + 1}" }
            val r = dp(if (members.size > 1) 15f else 13f)
            fill.color = colorOf(first.index)
            canvas.drawCircle(cx, cy, r, fill)
            canvas.drawCircle(cx, cy, r, ring)
            canvas.drawText(text, cx, cy + num.textSize / 3, num)
            // Short place name under the circle (kept inside the map)
            val name = first.value.value.parish ?: first.value.value.zone
            val tw = label.measureText(name)
            val lx = min(max(cx - tw / 2, dp(4f)), w - tw - dp(4f))
            val ly = cy + r + dp(14f)
            canvas.drawRoundRect(RectF(lx - dp(4f), ly - dp(11f), lx + tw + dp(4f), ly + dp(4f)), dp(4f), dp(4f), labelBg)
            canvas.drawText(name, lx, ly, label)
        }
        canvas.restore()

        // Legend: number, hours, place, €/h.
        val legend = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E5E7EB"); textSize = dp(13f) }
        val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        var ly = mapH + dp(20f)
        stops.forEachIndexed { k, s ->
            val b = s.value
            dot.color = colorOf(k)
            canvas.drawCircle(dp(14f), ly - dp(4.5f), dp(7f), dot)
            num.textSize = dp(10f)
            canvas.drawText("${k + 1}", dp(14f), ly - dp(1f), num)
            val where = b.zone + (b.parish?.let { " ($it)" } ?: "")
            canvas.drawText("${hhmm(b.from)}–${hhmm(b.to)}  $where · ~${b.grossPerHourCents / 100} €/h", dp(28f), ly, legend)
            ly += dp(22f)
        }
    }

    /** The map as a picture (for the morning notification). */
    fun bitmap(plan: DayPlan.Plan, outlines: List<Outline>, density: Float, widthPx: Int = (360 * density).toInt(), heightPx: Int = (420 * density).toInt()): Bitmap =
        Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888).also { draw(Canvas(it), widthPx, heightPx, plan, outlines, density) }

    /** The map as a view (in the app). */
    class MapView(context: Context, private val plan: DayPlan.Plan, private val outlines: List<Outline>) : View(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            val stops = plan.blocks.count { !it.lunch && it.lat != null }
            val d = resources.displayMetrics.density
            setMeasuredDimension(w, max((w * 0.95).toInt(), 0) + (22 * d * stops + 16 * d).toInt())
        }

        override fun onDraw(canvas: Canvas) = draw(canvas, width, height, plan, outlines, resources.displayMetrics.density)
    }

}
