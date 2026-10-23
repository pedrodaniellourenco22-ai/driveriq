package pt.driveriq.advisor

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The small card shown over Uber/Bolt. It never takes focus and only covers the top of the
 * screen (offers and their buttons are at the bottom); a tap hides it.
 */
class AdviceCard(private val context: Context, private val windowType: Int) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var view: View? = null
    private val hide = Runnable { dismiss() }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).toInt()

    private fun line(text: String, sizeSp: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    fun show(v: AdviceView) {
        handler.post {
            dismiss()
            val a = v.advice
            val (label, accent) = when (a.light) {
                "verde" -> "🟢 Compensa" to Color.parseColor("#22C55E")
                "amarelo" -> "🟡 No limite" to Color.parseColor("#EAB308")
                "vermelho" -> "🔴 Não compensa" to Color.parseColor("#EF4444")
                else -> "⚪ Sem dados suficientes" to Color.parseColor("#9CA3AF")
            }
            val o = v.offer
            val tripKm = o.tripKm
            val perKm = if (tripKm != null && tripKm > 0) " · ${Engine.eur(Math.round(o.earningsCents / (tripKm + (o.pickupKm ?: 0.0))))}/km" else ""
            val box = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(10), dp(14), dp(10))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#EE111827"))
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(2), accent)
                }
                addView(line(label, 20f, accent, bold = true))
                addView(line("${Engine.eur(o.earningsCents.toLong())}$perKm → ${v.destination?.let { d -> d.freguesia ?: d.zone.locality } ?: "destino desconhecido"}", 15f, Color.WHITE))
                addView(line("Próx. 2 h — aceitar: ~${Engine.eur(a.accept.net50)} · recusar: ~${Engine.eur(a.decline.net50)}", 14f, Color.WHITE))
                addView(line("(já com ${Engine.eur(Math.round(v.costPerKmCents))}/km de custo; ~${a.accept.km50} km vs ~${a.decline.km50} km)", 12f, Color.parseColor("#D1D5DB")))
                if (a.stuckRisk) addView(line("⚠️ Cuidado: zona sem retorno — ${Math.round(a.accept.pWaitOver30 * 100)}% das vezes ficaste mais de 30 min parado", 14f, Color.parseColor("#F97316"), bold = true))
                val back = a.accept.pReturn?.let { " · volta a ${v.current?.zone?.label ?: "onde estás"}: ${Math.round(it * 100)}%" } ?: ""
                addView(line("Lá: espera típica ${Math.round(a.accept.firstWait50)} min · nova em ≤10 min: ${Math.round(a.accept.pNextWithin10 * 100)}%$back", 12f, Color.parseColor("#D1D5DB")))
                val ev = a.accept.evidence
                val weak = ev.samples < 10 || ev.level == "geral"
                val where = mapOf("rua" to "nesta rua (até 1 km)", "freguesia" to "nesta freguesia", "zona" to "neste código postal", "localidade" to "neste concelho", "geral" to "em todo o histórico").getOrElse(ev.level) { ev.level }
                addView(line("Base: ${ev.samples} fins de viagem $where" + if (weak) " — pouca evidência" else "", 12f, if (weak) Color.parseColor("#FBBF24") else Color.parseColor("#9CA3AF")))
                if (v.destination == null) addView(line("Não percebi o destino: conselho geral.", 12f, Color.parseColor("#FBBF24")))
                setOnClickListener { dismiss() }
            }
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP
                x = 0
                y = dp(48)
                horizontalMargin = 0.03f
            }
            try {
                wm.addView(box, lp)
                view = box
                handler.postDelayed(hide, 25_000)
            } catch (_: Exception) {
            }
        }
    }

    fun dismiss() {
        handler.removeCallbacks(hide)
        view?.let { runCatching { wm.removeView(it) } }
        view = null
    }

    val showing: Boolean get() = view != null
}
