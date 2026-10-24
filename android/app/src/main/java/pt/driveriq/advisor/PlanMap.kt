package pt.driveriq.advisor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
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
import kotlin.math.sqrt

/** A parish outline: rings of points as flat [lat, lng, lat, lng, …]. */
data class Outline(val name: String, val concelho: String, val rings: List<DoubleArray>)

/**
 * The day's plan on a map drawn by the app (no internet): parish outlines as land with the names of
 * the municipalities, the places of the day as glowing numbered pins in the order of the plan, and
 * the route between them, each stretch in the colour of the place it goes to. The notification
 * picture adds a legend with the hours; in the app the list under the map does that.
 */
object PlanMap {
    private val COLORS = listOf("#22C55E", "#3B82F6", "#FACC15", "#EC4899", "#8B5CF6", "#14B8A6", "#F97316").map { Color.parseColor(it) }
    private const val LAT_SCALE = 0.7804 // cos(38.7°): keeps Lisbon's proportions

    fun colorOf(index: Int) = COLORS[index % COLORS.size]

    private fun hhmm(m: Int) = String.format("%02d:%02d", m / 60, m % 60)

    private fun alpha(color: Int, a: Int) = Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))

    /** Draws the map (and the legend when [legend]) on [canvas] of [w]×[h] px. */
    fun draw(canvas: Canvas, w: Int, h: Int, plan: DayPlan.Plan, outlines: List<Outline>, density: Float, legend: Boolean = true) {
        val dp = { v: Float -> v * density }
        val stops = plan.blocks.filter { !it.lunch && it.lat != null && it.lng != null }
        canvas.drawColor(Color.parseColor("#0E131B"))
        val legendH = if (legend) (dp(22f) * stops.size + dp(16f)).toInt() else 0
        val mapH = h - legendH
        if (stops.isEmpty()) return

        // Area: the places of the day, with a margin; same scale on both axes.
        var minLat = stops.minOf { it.lat!! } - 0.05
        var maxLat = stops.maxOf { it.lat!! } + 0.06
        var minLng = stops.minOf { it.lng!! } - 0.07
        var maxLng = stops.maxOf { it.lng!! } + 0.07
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
        val land = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1A202A"); style = Paint.Style.FILL }
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#283040"); style = Paint.Style.STROKE; strokeWidth = dp(0.7f) }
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

        val points = stops.map { x(it.lng!!) to y(it.lat!!) }
        val taken = mutableListOf<RectF>()

        // Municipality names, where they do not sit on a place of the day.
        val town = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#6B7585"); textSize = dp(12f); textAlign = Paint.Align.CENTER }
        for ((name, os) in outlines.groupBy { it.concelho }) {
            if (name.isBlank()) continue
            var sx = 0.0; var sy = 0.0; var n = 0
            for (o in os) for (r in o.rings) {
                var i = 0
                while (i < r.size) { sx += r[i + 1]; sy += r[i]; n++; i += 2 }
            }
            if (n == 0) continue
            val tx = x(sx / n)
            val ty = y(sy / n)
            if (tx < dp(30f) || tx > w - dp(30f) || ty < dp(16f) || ty > mapH - dp(10f)) continue
            if (points.any { (px, py) -> (px - tx) * (px - tx) + (py - ty) * (py - ty) < dp(46f) * dp(46f) }) continue
            canvas.drawText(name, tx, ty, town)
        }

        // Route: one curved, glowing, dashed stretch per move, in the colour of where it goes.
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(7f); strokeCap = Paint.Cap.ROUND; maskFilter = BlurMaskFilter(dp(5f), BlurMaskFilter.Blur.NORMAL) }
        val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(2.5f); strokeCap = Paint.Cap.ROUND; pathEffect = DashPathEffect(floatArrayOf(dp(7f), dp(5f)), 0f) }
        for (k in 1 until points.size) {
            val (ax, ay) = points[k - 1]
            val (bx, by) = points[k]
            val len = sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay))
            if (len < dp(4f)) continue
            // Bend to one side so a way back does not lie on the way out.
            val bend = 0.18f * len
            val cx = (ax + bx) / 2 + (by - ay) / len * bend
            val cy = (ay + by) / 2 - (bx - ax) / len * bend
            val path = Path().apply { moveTo(ax, ay); quadTo(cx, cy, bx, by) }
            glow.color = alpha(colorOf(k), 90)
            dash.color = colorOf(k)
            canvas.drawPath(path, glow)
            canvas.drawPath(path, dash)
        }

        // Pins: a glowing dot on the place and a numbered badge above it; one badge per place ("1·5").
        val groups = stops.indices.groupBy { k -> Math.round(stops[k].lat!! * 200) to Math.round(stops[k].lng!! * 200) }.values
        val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = BlurMaskFilter(dp(6f), BlurMaskFilter.Blur.NORMAL) }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = dp(1.5f) }
        val stem = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = dp(1.5f) }
        val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = dp(13f); typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER; setShadowLayer(dp(1.5f), 0f, dp(0.5f), Color.argb(140, 0, 0, 0)) }
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = dp(11.5f); typeface = Typeface.DEFAULT_BOLD }
        val labelBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(225, 14, 19, 27) }
        val labelLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1f) }
        // Badges first, so labels can keep clear of all of them.
        val badges = groups.map { members ->
            val (px, py) = points[members.first()]
            val r = dp(if (members.size > 1) 15f else 13f)
            val bx = min(max(px, r + dp(4f)), w - r - dp(4f))
            val by = max(py - dp(26f), r + dp(4f))
            taken += RectF(bx - r, by - r, bx + r, by + r)
            Triple(members, bx to by, r)
        }
        for ((members, b, r) in badges) {
            val color = colorOf(members.first())
            val (px, py) = points[members.first()]
            val (bx, by) = b
            halo.color = alpha(color, 110)
            canvas.drawCircle(px, py, dp(9f), halo)
            stem.color = color
            canvas.drawLine(px, py, bx, by + r, stem)
            fill.color = Color.WHITE
            canvas.drawCircle(px, py, dp(4f), fill)
            fill.color = color
            canvas.drawCircle(px, py, dp(2.5f), fill)
            halo.color = alpha(color, 140)
            canvas.drawCircle(bx, by, r + dp(3f), halo)
            fill.color = color
            canvas.drawCircle(bx, by, r, fill)
            canvas.drawCircle(bx, by, r, ring)
            canvas.drawText(members.joinToString("·") { "${it + 1}" }, bx, by + num.textSize / 3, num)

            // Short place name in a pill: to the right of the badge, else below, left or above.
            val name = stops[members.first()].parish ?: stops[members.first()].zone
            val tw = label.measureText(name)
            val pw = tw + dp(14f)
            val ph = dp(20f)
            val options = listOf(
                RectF(bx + r + dp(4f), by - ph / 2, bx + r + dp(4f) + pw, by + ph / 2),
                RectF(bx - pw / 2, py + dp(8f), bx + pw / 2, py + dp(8f) + ph),
                RectF(bx - r - dp(4f) - pw, by - ph / 2, bx - r - dp(4f), by + ph / 2),
                RectF(bx - pw / 2, by - r - dp(4f) - ph, bx + pw / 2, by - r - dp(4f)),
            )
            val fits = { o: RectF -> o.left >= dp(2f) && o.right <= w - dp(2f) && o.top >= dp(2f) && o.bottom <= mapH - dp(2f) && taken.none { RectF.intersects(it, o) } }
            val pill = options.firstOrNull(fits) ?: options[1].apply {
                offset(min(0f, w - dp(2f) - right) + max(0f, dp(2f) - left), 0f)
            }
            taken += pill
            labelLine.color = alpha(color, 160)
            canvas.drawRoundRect(pill, dp(6f), dp(6f), labelBg)
            canvas.drawRoundRect(pill, dp(6f), dp(6f), labelLine)
            canvas.drawText(name, pill.left + dp(7f), pill.centerY() + label.textSize / 3, label)
        }

        // Compass in the corner.
        val cx = dp(24f)
        val cy = mapH - dp(24f)
        canvas.drawCircle(cx, cy, dp(15f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(200, 14, 19, 27) })
        canvas.drawCircle(cx, cy, dp(15f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#3A4352"); style = Paint.Style.STROKE; strokeWidth = dp(1f) })
        canvas.drawPath(Path().apply { moveTo(cx, cy - dp(9f)); lineTo(cx + dp(5f), cy + dp(7f)); lineTo(cx, cy + dp(4f)); lineTo(cx - dp(5f), cy + dp(7f)); close() },
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E5E7EB") })
        canvas.drawText("N", cx, cy - dp(19f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#9CA3AF"); textSize = dp(10f); typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER })
        canvas.restore()
        if (!legend) return

        // Legend: number, hours, place, €/h.
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E5E7EB"); textSize = dp(13f) }
        val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        var ly = mapH + dp(20f)
        num.textSize = dp(10f)
        stops.forEachIndexed { k, b ->
            dot.color = colorOf(k)
            canvas.drawCircle(dp(14f), ly - dp(4.5f), dp(7f), dot)
            canvas.drawText("${k + 1}", dp(14f), ly - dp(1f), num)
            val where = b.zone + (b.parish?.let { " ($it)" } ?: "")
            val line = "${hhmm(b.from)}–${hhmm(b.to)}  $where · ~${b.grossPerHourCents / 100} €/h"
            // Long names shrink to fit the width instead of being cut.
            text.textSize = dp(13f)
            val room = w - dp(34f)
            if (text.measureText(line) > room) text.textSize = dp(13f) * room / text.measureText(line)
            canvas.drawText(line, dp(28f), ly, text)
            ly += dp(22f)
        }
    }

    /** The map as a picture (for the morning notification). */
    fun bitmap(plan: DayPlan.Plan, outlines: List<Outline>, density: Float, widthPx: Int = (360 * density).toInt(), heightPx: Int = (420 * density).toInt()): Bitmap =
        Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888).also { draw(Canvas(it), widthPx, heightPx, plan, outlines, density) }

    /** The map as a view (in the app); [legend] false when a list of the stops goes under it. */
    class MapView(context: Context, private val plan: DayPlan.Plan, private val outlines: List<Outline>, private val legend: Boolean = true) : View(context) {
        init {
            setLayerType(LAYER_TYPE_SOFTWARE, null) // the glow (blur) needs it
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            val stops = plan.blocks.count { !it.lunch && it.lat != null }
            val d = resources.displayMetrics.density
            setMeasuredDimension(w, (w * if (legend) 0.95 else 0.85).toInt() + if (legend) (22 * d * stops + 16 * d).toInt() else 0)
        }

        override fun onDraw(canvas: Canvas) = draw(canvas, width, height, plan, outlines, resources.displayMetrics.density, legend)
    }
}
