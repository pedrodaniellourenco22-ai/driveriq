package pt.driveriq.advisor

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test
import java.time.LocalTime

/** The card of an Uber Exclusivo offer near the minimum share: the gold "ACEITA" tag (an example, not a real offer). */
class ExclusiveSnapshotTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    private fun fc(net: Long) = Forecast(0, 0, 0, 0, 0.0, net, 0.4, 0.7, 0.2, 12.0, listOf(NextShare("Lisboa", 0.6)), null, Evidence("rua", 30))

    private fun view(): AdviceView {
        val offer = ParsedOffer("uber", 505, 5.0, 1.1, 11.0, 2.7, "R. da Palmeira 23, Lisboa", "Rua Correia Teles 36, Lisboa", exclusive = true)
        val base = AdviceView(offer, Advice("vermelho", fc(900), fc(1300), false), Engine.Located(Zone("1250", "Lisboa", "Lisboa"), freguesia = "Campo de Ourique"), null, 15.0, 16.0, LocalTime.of(11, 56))
        val guard = ExclusiveGuard(50, 5, 10)
        return base.copy(verdict = Rules.apply(base, DriverRules(0, 0), 600, null, false, guard))
    }

    /** A weak day and a 30 € offer paying 0,38 €/km (79 km): never green, and the card says what is at stake. */
    private fun weakDayView(): AdviceView {
        val offer = ParsedOffer("uber", 3000, 5.0, 1.5, 70.0, 77.5, "Avenida da República 50, Lisboa", "Estação de Autocarros, Leiria")
        val day = DayView(DayLevel.FRACO, "Dia fraco", "2 propostas/h (normal 6)", 1.7)
        val base = AdviceView(offer, Advice("verde", fc(2400), fc(1500), false), Engine.Located(Zone("2400", "Leiria", "Leiria")), null, 15.0, 75.0, LocalTime.of(11, 15), day)
        return base.copy(verdict = Rules.apply(base, DriverRules(43, 1280), 600, null, false))
    }

    private fun screen(level: String, weak: Boolean = false): View {
        val ctx = paparazzi.context
        val dp = ctx.resources.displayMetrics.density
        val v = if (weak) weakDayView() else view()
        val card = AdviceCard(ctx, 0)
        val dot = level == "bola"
        return FrameLayout(ctx).apply {
            setBackgroundColor(Color.parseColor("#20242B"))
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((16 * dp).toInt(), (20 * dp).toInt(), (16 * dp).toInt(), (20 * dp).toInt())
                background = GradientDrawable().apply { setColor(Color.parseColor("#0F1115")); cornerRadius = 20 * dp }
                addView(TextView(ctx).apply { text = "UberX Exclusivo · 5,05 €"; setTextColor(Color.parseColor("#E5E7EB")); textSize = 16f })
            }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (190 * dp).toInt(), Gravity.BOTTOM))
            val content = when (level) { "bola" -> card.buildDot(v) {}; "medio" -> card.buildCompact(v) {}; else -> card.build(v, false) {} }
            addView(content, FrameLayout.LayoutParams(if (dot) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, if (dot) Gravity.TOP or Gravity.CENTER_HORIZONTAL else Gravity.TOP).apply { setMargins((12 * dp).toInt(), (40 * dp).toInt(), (12 * dp).toInt(), 0) })
        }
    }

    @Test fun bola() = paparazzi.snapshot(screen("bola"))
    @Test fun medio() = paparazzi.snapshot(screen("medio"))
    @Test fun grande() = paparazzi.snapshot(screen("grande"))
    @Test fun diaFracoBarataMedio() = paparazzi.snapshot(screen("medio", weak = true))
    @Test fun diaFracoBarataGrande() = paparazzi.snapshot(screen("grande", weak = true))
}
