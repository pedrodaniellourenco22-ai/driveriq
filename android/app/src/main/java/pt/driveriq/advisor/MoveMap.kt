package pt.driveriq.advisor

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The picture of the "zona melhor" notice: the map around the driver (parish outlines, no internet), where he is, the parish to go to
 * lit in green, an arrow between them with the distance and the minutes, and the gain on top.
 */
object MoveMap {
    private const val LAT_SCALE = 0.7804
    private val GREEN = Color.parseColor("#4ADE80")
    private val BLUE = Color.parseColor("#3B82F6")

    private fun alpha(c: Int, a: Int) = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

    fun bitmap(s: MoveSuggestion, hereLat: Double, hereLng: Double, herePlace: String?, outlines: List<Outline>, density: Float, widthPx: Int = (360 * density).toInt(), heightPx: Int = (290 * density).toInt()): Bitmap =
        Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888).also { draw(Canvas(it), widthPx, heightPx, s, hereLat, hereLng, herePlace, outlines, density) }

    fun draw(canvas: Canvas, w: Int, h: Int, s: MoveSuggestion, hereLat: Double, hereLng: Double, herePlace: String?, outlines: List<Outline>, density: Float) {
        val dp = { v: Float -> v * density }
        canvas.drawColor(Color.parseColor("#0E131B"))
        val bannerH = dp(40f).toInt()
        val footH = dp(30f).toInt()
        val mapTop = bannerH
        val mapH = h - bannerH - footH

        // Area around both places, at least ~3 km high, same scale on both axes.
        var minLat = minOf(hereLat, s.lat) - 0.006
        var maxLat = max(hereLat, s.lat) + 0.006
        var minLng = minOf(hereLng, s.lng) - 0.009
        var maxLng = max(hereLng, s.lng) + 0.009
        if (maxLat - minLat < 0.020) {
            val g = (0.020 - (maxLat - minLat)) / 2
            minLat -= g
            maxLat += g
        }
        val aspect = w.toDouble() / mapH
        val spanX = (maxLng - minLng) * LAT_SCALE
        val spanY = maxLat - minLat
        if (spanX / spanY < aspect) {
            val g = (spanY * aspect / LAT_SCALE - (maxLng - minLng)) / 2
            minLng -= g
            maxLng += g
        } else {
            val g = (spanX / aspect - spanY) / 2
            minLat -= g
            maxLat += g
        }
        val x = { lng: Double -> ((lng - minLng) / (maxLng - minLng) * w).toFloat() }
        val y = { lat: Double -> mapTop + ((maxLat - lat) / (maxLat - minLat) * mapH).toFloat() }

        canvas.save()
        canvas.clipRect(0f, mapTop.toFloat(), w.toFloat(), (mapTop + mapH).toFloat())
        val land = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1A202A"); style = Paint.Style.FILL }
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2C3546"); style = Paint.Style.STROKE; strokeWidth = dp(0.8f) }
        val fillGo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(GREEN, 70); style = Paint.Style.FILL }
        val lineGo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GREEN; style = Paint.Style.STROKE; strokeWidth = dp(2f) }
        val name = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#7A8597"); textSize = dp(9.5f); textAlign = Paint.Align.CENTER }
        for (o in outlines) for (r in o.rings) {
            if (r.size < 6) continue
            val path = Path().apply {
                moveTo(x(r[1]), y(r[0]))
                var i = 2
                while (i < r.size) {
                    lineTo(x(r[i + 1]), y(r[i]))
                    i += 2
                }
                close()
            }
            val go = o.name == s.parish
            canvas.drawPath(path, if (go) fillGo else land)
            canvas.drawPath(path, if (go) lineGo else border)
        }
        // Parish names near the middle of the picture.
        for (o in outlines) {
            var sx = 0.0
            var sy = 0.0
            var n = 0
            for (r in o.rings) {
                var i = 0
                while (i < r.size) {
                    sx += r[i + 1]
                    sy += r[i]
                    n++
                    i += 2
                }
            }
            if (n == 0) continue
            val tx = x(sx / n)
            val ty = y(sy / n)
            if (tx < dp(30f) || tx > w - dp(30f) || ty < mapTop + dp(10f) || ty > mapTop + mapH - dp(6f)) continue
            canvas.drawText(DayPlan.shortParish(o.name).take(16), tx, ty, name)
        }

        // The way: a glowing dashed curve with an arrowhead.
        val ax = x(hereLng)
        val ay = y(hereLat)
        val bx = x(s.lng)
        val by = y(s.lat)
        val len = max(1f, sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay)))
        val cx = (ax + bx) / 2 + (by - ay) / len * 0.14f * len
        val cy = (ay + by) / 2 - (bx - ax) / len * 0.14f * len
        val curve = Path().apply {
            moveTo(ax, ay)
            quadTo(cx, cy, bx, by)
        }
        canvas.drawPath(curve, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(GREEN, 110); style = Paint.Style.STROKE; strokeWidth = dp(8f); strokeCap = Paint.Cap.ROUND; maskFilter = BlurMaskFilter(dp(6f), BlurMaskFilter.Blur.NORMAL) })
        canvas.drawPath(curve, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GREEN; style = Paint.Style.STROKE; strokeWidth = dp(3f); strokeCap = Paint.Cap.ROUND; pathEffect = DashPathEffect(floatArrayOf(dp(9f), dp(6f)), 0f) })
        val ang = atan2((by - cy).toDouble(), (bx - cx).toDouble())
        val head = Path().apply {
            val tipX = bx - (dp(14f) * cos(ang)).toFloat()
            val tipY = by - (dp(14f) * sin(ang)).toFloat()
            moveTo(tipX, tipY)
            lineTo((tipX - dp(11f) * cos(ang - 0.5)).toFloat(), (tipY - dp(11f) * sin(ang - 0.5)).toFloat())
            lineTo((tipX - dp(11f) * cos(ang + 0.5)).toFloat(), (tipY - dp(11f) * sin(ang + 0.5)).toFloat())
            close()
        }
        canvas.drawPath(head, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GREEN; style = Paint.Style.FILL })

        // Where the driver is: blue rings and a white core.
        for ((rad, a) in listOf(dp(20f) to 40, dp(13f) to 80)) canvas.drawCircle(ax, ay, rad, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(BLUE, a) })
        canvas.drawCircle(ax, ay, dp(6.5f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        canvas.drawCircle(ax, ay, dp(4.5f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = BLUE })
        // Where to go: a green glowing pin.
        canvas.drawCircle(bx, by, dp(16f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(GREEN, 120); maskFilter = BlurMaskFilter(dp(8f), BlurMaskFilter.Blur.NORMAL) })
        canvas.drawCircle(bx, by, dp(9f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GREEN })
        canvas.drawCircle(bx, by, dp(3.5f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0E131B") })

        // Labels with a dark plate behind them.
        fun label(text: String, px: Float, py: Float, color: Int) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; textSize = dp(11f); typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
            val tw = p.measureText(text)
            val plate = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.argb(215, 14, 19, 27) }
            canvas.drawRoundRect(px - tw / 2 - dp(6f), py - dp(12f), px + tw / 2 + dp(6f), py + dp(5f), dp(7f), dp(7f), plate)
            canvas.drawText(text, px, py, p)
        }
        label("Estás aqui" + (herePlace?.let { " · " + DayPlan.shortParish(it).take(14) } ?: ""), ax, ay + dp(34f), Color.WHITE)
        label("Vai para ${DayPlan.shortParish(s.parish).take(16)}", bx, by - dp(22f), GREEN)
        label(String.format(Locale("pt", "PT"), "%.1f km · ~%d min", s.km, s.minutes), (ax + bx) / 2 + (cy - (ay + by) / 2) * 0.5f, (ay + by) / 2 + dp(4f) - (cx - (ax + bx) / 2) * 0.5f, Color.parseColor("#E5E7EB"))
        canvas.restore()

        // Banner on top: the gain, in green.
        val banner = Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), 0f, Color.parseColor("#14532D"), Color.parseColor("#166534"), Shader.TileMode.CLAMP) }
        canvas.drawRect(0f, 0f, w.toFloat(), bannerH.toFloat(), banner)
        canvas.drawText("▲ ZONA MELHOR", dp(14f), dp(26f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GREEN; textSize = dp(12f); typeface = Typeface.DEFAULT_BOLD })
        canvas.drawText("+" + Engine.eur(s.gainCents) + " na próxima hora", w - dp(14f), dp(27f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = dp(17f); typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.RIGHT })

        // Footer: the chance of a trip in 10 minutes, here against there.
        canvas.drawRect(0f, (h - footH).toFloat(), w.toFloat(), h.toFloat(), Paint().apply { color = Color.parseColor("#141A24") })
        val foot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#9CA3AF"); textSize = dp(11.5f) }
        canvas.drawText("Viagem em 10 min", dp(14f), h - dp(10f), foot)
        canvas.drawText("aqui ${Math.round(s.pHere10 * 100)}%", w * 0.50f, h - dp(10f), Paint(foot).apply { color = Color.parseColor("#93C5FD"); typeface = Typeface.DEFAULT_BOLD })
        canvas.drawText("→  lá ${Math.round(s.pThere10 * 100)}%", w * 0.72f, h - dp(10f), Paint(foot).apply { color = GREEN; typeface = Typeface.DEFAULT_BOLD })
    }
}
