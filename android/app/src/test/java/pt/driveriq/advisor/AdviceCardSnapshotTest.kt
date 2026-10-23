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

/**
 * Pictures of the advice card as Android draws it, over a stand-in for the driver app's offer
 * screen. Run `./gradlew recordPaparazziDebug`; images land in app/src/test/snapshots/images.
 * The numbers are examples from the advisor (Lisbon, a Wednesday in October).
 */
class AdviceCardSnapshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    private fun forecast(net: Long, p10: Double, p20: Double, over30: Double, wait: Double, next: List<Pair<String, Double>>, level: String, samples: Int) =
        Forecast(0, 0, 0, 0, 0.0, net, p10, p20, over30, wait, next.map { NextShare(it.first, it.second) }, null, Evidence(level, samples))

    private fun view(light: String, stuck: Boolean, cents: Int, pickupKm: Double, tripKm: Double, offerMin: Double, arrival: String, parish: String, concelho: String, accept: Forecast, declineNet: Long) =
        AdviceView(
            offer = ParsedOffer("uber", cents, null, pickupKm, null, tripKm, null, null),
            advice = Advice(light, accept, forecast(declineNet, 0.0, 0.0, 0.0, 0.0, emptyList(), "localidade", 0), stuck),
            destination = Engine.Located(Zone("0000", concelho, concelho), freguesia = parish),
            current = null,
            costPerKmCents = 13.0,
            offerMin = offerMin,
            arrival = LocalTime.parse(arrival),
        )

    /** The card on a dark "map" with a neutral offer sheet at the bottom, like on the phone. */
    private fun screen(v: AdviceView, expanded: Boolean = false): View {
        val ctx = paparazzi.context
        val dp = ctx.resources.displayMetrics.density
        return FrameLayout(ctx).apply {
            setBackgroundColor(Color.parseColor("#20242B"))
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((16 * dp).toInt(), (20 * dp).toInt(), (16 * dp).toInt(), (20 * dp).toInt())
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#0F1115"))
                    cornerRadius = 20 * dp
                }
                addView(TextView(ctx).apply {
                    text = "Proposta da plataforma"
                    setTextColor(Color.parseColor("#E5E7EB"))
                    textSize = 16f
                })
                addView(TextView(ctx).apply {
                    text = "(ecrã da Uber/Bolt — botões Aceitar/Recusar)"
                    setTextColor(Color.parseColor("#6B7280"))
                    textSize = 13f
                })
            }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (190 * dp).toInt(), Gravity.BOTTOM))
            addView(AdviceCard(ctx, 0).build(v, expanded) {}, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP).apply {
                setMargins((12 * dp).toInt(), (40 * dp).toInt(), (12 * dp).toInt(), 0)
            })
        }
    }

    @Test
    fun campoDeOurique_compensa() = paparazzi.snapshot(
        screen(view("verde", false, 550, 1.2, 5.0, 18.0, "10:18", "Campo de Ourique", "Lisboa",
            forecast(1309, 0.4705, 0.7545, 0.1285, 11.0, listOf("Lisboa" to 0.60, "Amadora" to 0.11, "Loures" to 0.10), "rua", 65), 939)),
    )

    private val venteira get() = view("amarelo", true, 700, 1.5, 9.0, 23.0, "15:23", "Venteira", "Amadora",
            forecast(1172, 0.3705, 0.5095, 0.4615, 19.0, listOf("Lisboa" to 0.47, "Amadora" to 0.32, "Sintra" to 0.07), "rua", 28), 1151)

    @Test
    fun venteira_noLimite_semRetorno() = paparazzi.snapshot(screen(venteira))

    @Test
    fun venteira_detalhes() = paparazzi.snapshot(screen(venteira, expanded = true))

    @Test
    fun cascais_compensa_semRetorno() = paparazzi.snapshot(
        screen(view("verde", true, 1450, 1.5, 25.0, 40.0, "10:40", "União das freguesias de Cascais e Estoril", "Cascais",
            forecast(1773, 0.147, 0.4555, 0.4765, 27.5, listOf("Lisboa" to 0.49, "Cascais" to 0.15, "Amadora" to 0.14), "freguesia", 28), 1288)),
    )
}
