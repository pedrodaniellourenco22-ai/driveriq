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

    private fun view(light: String, stuck: Boolean, cents: Int, pickupKm: Double, tripKm: Double, offerMin: Double, arrival: String, parish: String, concelho: String, accept: Forecast, declineNet: Long, day: DayView? = null) =
        AdviceView(
            offer = ParsedOffer("uber", cents, 5.0, pickupKm, offerMin - 5, tripKm, null, null),
            advice = Advice(light, accept, forecast(declineNet, 0.0, 0.0, 0.0, 0.0, emptyList(), "localidade", 0), stuck),
            destination = Engine.Located(Zone("0000", concelho, concelho), freguesia = parish),
            current = null,
            costPerKmCents = 13.0,
            offerMin = offerMin,
            arrival = LocalTime.parse(arrival),
            day = day,
        )

    /** The card on a dark "map" with a neutral offer sheet at the bottom, like on the phone. */
    private fun screen(v: AdviceView, expanded: Boolean = false, dot: Boolean = false, compact: Boolean = false): View {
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
            val card = AdviceCard(ctx, 0)
            addView(if (dot) card.buildDot(v) {} else if (compact) card.buildCompact(v) {} else card.build(v, expanded) {}, FrameLayout.LayoutParams(if (dot) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, if (dot) Gravity.TOP or Gravity.CENTER_HORIZONTAL else Gravity.TOP).apply {
                setMargins((12 * dp).toInt(), (40 * dp).toInt(), (12 * dp).toInt(), 0)
            })
        }
    }

    private val diaFraco = DayView(DayLevel.FRACO, "Dia fraco", "3 propostas/h (normal 7) · 0,62 €/km (normal 0,78)", 1.7)
    private val diaNormal = DayView(DayLevel.NORMAL, "Dia normal", "7 propostas/h (normal 7) · 0,79 €/km (normal 0,78)", 1.0)

    @Test
    fun oeiras_20euros_1h04_diaFraco() = paparazzi.snapshot(
        screen(view("verde", true, 2000, 1.5, 24.0, 69.0, "09:09", "Parque das Nações", "Lisboa",
            forecast(2130, 0.0925, 0.4655, 0.493, 28.9, listOf("Lisboa" to 0.638, "Loures" to 0.1515, "Amadora" to 0.062), "rua", 61), 1350, diaFraco)),
    )

    @Test
    fun oeiras_20euros_1h40_diaNormal() = paparazzi.snapshot(
        screen(view("amarelo", false, 2000, 1.5, 24.0, 105.0, "09:45", "Parque das Nações", "Lisboa",
            forecast(2389, 0.167, 0.568, 0.205, 17.0, listOf("Lisboa" to 0.644, "Loures" to 0.1515, "Amadora" to 0.059), "rua", 61), 2342, diaNormal)),
    )

    @Test
    fun oeiras_detalhes() = paparazzi.snapshot(
        screen(view("verde", false, 2000, 1.5, 24.0, 69.0, "09:09", "Campo de Ourique", "Lisboa",
            forecast(2592, 0.417, 0.7925, 0.0845, 11.5, listOf("Lisboa" to 0.5955, "Amadora" to 0.143, "Oeiras" to 0.1), "rua", 65), 1789, diaNormal), expanded = true),
    )

    @Test
    fun regressoACasa_comparaBolt() = paparazzi.snapshot(
        screen(
            view("amarelo", false, 1300, 1.5, 21.0, 35.0, "19:05", "Seixal, Arrentela e Aldeia de Paio Pires", "Seixal",
                forecast(1501, 0.224, 0.4555, 0.306, 25.0, listOf("Seixal" to 0.68, "Almada" to 0.24), "rua", 8), 1500, diaNormal)
                .copy(
                    verdict = Verdict("verde", 380, listOf(Note("Regresso a casa: ficas a 3 km de casa (poupas 2,79 €)", false), Note("⚡ Tarifa dinâmica nesta proposta", false))),
                    earnedTodayCents = 13240,
                    goalCents = 15000,
                    other = OtherOffer("bolt", 120),
                ),
        ),
    )

    private val venteira get() = view("amarelo", true, 700, 1.5, 9.0, 23.0, "15:23", "Venteira", "Amadora",
        forecast(1172, 0.3705, 0.5095, 0.4615, 19.0, listOf("Lisboa" to 0.47, "Amadora" to 0.32, "Sintra" to 0.07), "rua", 28), 1151, diaNormal)

    @Test
    fun resumido_venteira() = paparazzi.snapshot(screen(venteira))

    @Test
    fun bola_umaProposta() = paparazzi.snapshot(screen(venteira, dot = true))

    @Test
    fun bola_duasPlataformas() = paparazzi.snapshot(
        screen(venteira.copy(offer = venteira.offer.copy(platform = "bolt"), other = OtherOffer("uber", 380, "verde")), dot = true),
    )

    // A trip of 30 € or more is purple whatever the verdict: here the advice is amber ("No limite").
    private val grande get() = venteira.copy(offer = venteira.offer.copy(earningsCents = 3250), big = true)

    @Test
    fun viagemGrande_roxo() = paparazzi.snapshot(screen(grande))

    @Test
    fun viagemGrande_roxo_bola() = paparazzi.snapshot(screen(grande, dot = true))

    /**
     * A stand-in for the driver app with the things the card must not cover: Bolt's Recusar button at the top
     * right and the offer sheet at the bottom. The card goes where ScreenProbe.band says, scrolling if taller.
     */
    private fun inBand(v: AdviceView, platform: String, recusarBottomDp: Int?, sheetTopDp: Int, dot: Boolean = false, compact: Boolean = false): View {
        val ctx = paparazzi.context
        val d = ctx.resources.displayMetrics.density
        val screenH = (891 * d).toInt()
        val band = ScreenProbe.band(platform, recusarBottomDp?.let { (it * d).toInt() }, (sheetTopDp * d).toInt(), screenH, (24 * d).toInt(), d)
        return FrameLayout(ctx).apply {
            setBackgroundColor(Color.parseColor("#20242B"))
            addView(TextView(ctx).apply {
                text = "Recusar"; setTextColor(Color.WHITE); textSize = 15f; gravity = Gravity.CENTER
                background = GradientDrawable().apply { setColor(Color.parseColor("#0F1115")); cornerRadius = 40 * d }
            }, FrameLayout.LayoutParams((130 * d).toInt(), (44 * d).toInt(), Gravity.TOP or Gravity.END).apply { setMargins(0, (36 * d).toInt(), (16 * d).toInt(), 0) })
            addView(TextView(ctx).apply {
                text = "Proposta da plataforma (Aceitar)"; setTextColor(Color.parseColor("#E5E7EB")); textSize = 16f; setPadding((16 * d).toInt(), (20 * d).toInt(), 0, 0)
                background = GradientDrawable().apply { setColor(Color.parseColor("#0F1115")); cornerRadius = 20 * d }
            }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, screenH - (sheetTopDp * d).toInt(), Gravity.BOTTOM))
            val card = AdviceCard(ctx, 0)
            val content = if (dot) card.buildDot(v) {} else if (compact) card.buildCompact(v) {} else card.build(v, false) {}
            val box = if (dot) content else MaxHeightScrollView(ctx, maxOf(band.heightPx, (120 * d).toInt())).apply { addView(content) }
            addView(box, FrameLayout.LayoutParams(if (dot) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, if (dot) Gravity.TOP or Gravity.END else Gravity.TOP).apply {
                setMargins((12 * d).toInt(), band.topPx, (12 * d).toInt(), 0)
            })
        }
    }

    @Test
    fun faixaLivre_bolt() = paparazzi.snapshot(inBand(venteira, "bolt", recusarBottomDp = 84, sheetTopDp = 485))

    @Test
    fun faixaLivre_uber() = paparazzi.snapshot(inBand(venteira, "uber", recusarBottomDp = null, sheetTopDp = 438))

    @Test
    fun faixaLivre_bolaDireita_bolt() = paparazzi.snapshot(inBand(venteira, "bolt", recusarBottomDp = 84, sheetTopDp = 485, dot = true))

    @Test
    fun theSummaryCardFitsBetweenRecusarAndTheSheet() {
        val ctx = paparazzi.context
        val d = ctx.resources.displayMetrics.density
        val card = AdviceCard(ctx, 0).build(venteira, false) {}
        card.measure(View.MeasureSpec.makeMeasureSpec((387 * d).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        // The Bolt band is about 390 dp (from 92 to 477 dp of 891): the summary has to fit it without scrolling.
        org.junit.Assert.assertTrue("summary is " + (card.measuredHeight / d) + " dp", card.measuredHeight / d <= 340)
    }

    @Test
    fun compacto_bolt_entreRecusarEFolha() = paparazzi.snapshot(inBand(venteira, "bolt", recusarBottomDp = 84, sheetTopDp = 485, compact = true))

    @Test
    fun compacto_verde() = paparazzi.snapshot(inBand(oeirasVerdeCompacto, "bolt", recusarBottomDp = 84, sheetTopDp = 485, compact = true))

    @Test
    fun compacto_vermelho() = paparazzi.snapshot(inBand(venteira.copy(verdict = Verdict("vermelho", -250, listOf(Note("Abaixo do teu mínimo: 0,32 €/km (mín. 0,43 €)", true)), 43, 1280)), "bolt", recusarBottomDp = 84, sheetTopDp = 485, compact = true))

    @Test
    fun compacto_roxo() = paparazzi.snapshot(inBand(grande, "bolt", recusarBottomDp = 84, sheetTopDp = 485, compact = true))

    private val oeirasVerdeCompacto get() = view("verde", false, 2000, 1.5, 24.0, 69.0, "09:09", "Campo de Ourique", "Lisboa",
        forecast(2592, 0.417, 0.7925, 0.0845, 11.5, listOf("Lisboa" to 0.5955, "Amadora" to 0.143, "Oeiras" to 0.1), "rua", 65), 1789, diaNormal)

    @Test
    fun theCompactCardIsAboutHalfTheSummary() {
        val ctx = paparazzi.context
        val d = ctx.resources.displayMetrics.density
        val spec = View.MeasureSpec.makeMeasureSpec((387 * d).toInt(), View.MeasureSpec.EXACTLY)
        val any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        val compact = AdviceCard(ctx, 0).buildCompact(venteira) {}.apply { measure(spec, any) }
        val summary = AdviceCard(ctx, 0).build(venteira, false) {}.apply { measure(spec, any) }
        org.junit.Assert.assertTrue("compact is " + (compact.measuredHeight / d) + " dp", compact.measuredHeight / d <= 190)
        org.junit.Assert.assertTrue(compact.measuredHeight < summary.measuredHeight * 0.65)
    }
}
