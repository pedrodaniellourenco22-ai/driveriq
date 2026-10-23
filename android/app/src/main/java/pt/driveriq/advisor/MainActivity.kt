package pt.driveriq.advisor

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.io.File
import java.util.concurrent.Executors

/** Setup and test screen. Everything the driver needs to switch the advisor on. */
class MainActivity : Activity() {
    private val bg = Executors.newSingleThreadExecutor()
    private lateinit var status: TextView
    private lateinit var result: TextView
    private lateinit var prefs: Prefs

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun text(s: String, size: Float = 15f, color: Int = Color.parseColor("#E5E7EB")) = TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(color)
        setPadding(0, dp(6), 0, dp(6))
    }

    private fun input(hint: String, numeric: Boolean, value: String = "") = EditText(this).apply {
        this.hint = hint
        setText(value)
        setTextColor(Color.WHITE)
        setHintTextColor(Color.parseColor("#6B7280"))
        inputType = if (numeric) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL else InputType.TYPE_CLASS_TEXT
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(24), dp(16), dp(32))
        }
        col.addView(text("DriverIQ — conselheiro de propostas", 22f, Color.WHITE))
        col.addView(text("Lê a proposta da Uber/Bolt e mostra se compensa nas próximas 2 horas, com base no teu histórico. Só lê o ecrã: nunca aceita nem recusa nada.", 13f, Color.parseColor("#9CA3AF")))

        status = text("")
        col.addView(status)
        col.addView(button("1. Ativar a leitura das propostas (Acessibilidade)") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        col.addView(button("2. Permitir localização (para saber onde estás)") {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 1)
        })
        col.addView(button("Recarregar o modelo") { bg.execute { Engine.reload(this); runOnUiThread { refresh() } } })

        col.addView(Switch(this).apply {
            text = "Mostrar o cartão por cima da Uber/Bolt"
            setTextColor(Color.WHITE)
            isChecked = prefs.overlayEnabled
            setOnCheckedChangeListener { _, v -> prefs.overlayEnabled = v }
        })
        col.addView(Switch(this).apply {
            text = "Modo de captura (guardar o texto das propostas para afinar a leitura)"
            setTextColor(Color.WHITE)
            isChecked = prefs.captureMode
            setOnCheckedChangeListener { _, v -> prefs.captureMode = v; refresh() }
        })

        col.addView(text("Custo por km (combustível/energia e desgaste), em €", 13f))
        val cost = input("0,13", true, if (prefs.costPerKmCents >= 0) (prefs.costPerKmCents / 100).toString() else "")
        col.addView(cost)
        col.addView(button("Guardar custo por km") {
            val v = cost.text.toString().replace(',', '.').toDoubleOrNull()
            prefs.costPerKmCents = if (v == null || v < 0 || v > 2) -1.0 else v * 100
            refresh()
        })

        col.addView(text("Onde rende mais agora", 18f, Color.WHITE))
        val ranking = text("", 14f)
        col.addView(ranking)
        col.addView(button("Calcular para esta hora") {
            ranking.text = "A calcular…"
            bg.execute {
                val m = Engine.model(this)
                val s = m?.let {
                    val now = Zones.situation(Zone("", "", ""))
                    val cost = prefs.costPerKmCents.takeIf { c -> c >= 0 } ?: it.defaultCostPerKmCents
                    val ranked = Advisor.rankZones(it.after, now, SimOptions(costPerKmCents = cost, emptyKmPerTrip = it.emptyKmPerTrip, runs = 1000))
                    "Livre agora (${now.band.replace('-', ' ')}, ${if (now.day == "util") "dia útil" else "fim de semana"}), próximas 2 h, já sem o custo dos km:\n" +
                        ranked.take(8).joinToString("\n") { r -> "• ${r.zoneLabel}: ~${Engine.eur(r.forecast.net50)} (${r.samples} casos)" }
                } ?: (Engine.loadError ?: "Sem modelo.")
                runOnUiThread { ranking.text = s }
            }
        })

        col.addView(text("Testar uma proposta", 18f, Color.WHITE))
        val value = input("Valor que recebes (€), ex. 7,50", true)
        val pickupMin = input("Minutos até à recolha", true, "5")
        val pickupKm = input("Km até à recolha", true, "1,5")
        val tripMin = input("Minutos da viagem", true, "20")
        val tripKm = input("Km da viagem", true, "8")
        val dest = input("Destino (morada ou localidade), ex. Sintra", false)
        val here = input("Onde estás (opcional), ex. 1600-226 Lisboa", false)
        listOf(value, pickupMin, pickupKm, tripMin, tripKm, dest, here).forEach { col.addView(it) }
        result = text("", 14f)
        col.addView(button("Calcular") {
            val n = { e: EditText -> e.text.toString().replace(',', '.').toDoubleOrNull() }
            val cents = n(value)?.let { Math.round(it * 100).toInt() }
            if (cents == null || cents <= 0) {
                result.text = "Indica o valor da proposta."
                return@button
            }
            val offer = ParsedOffer("teste", cents, n(pickupMin), n(pickupKm), n(tripMin), n(tripKm), here.text.toString().ifBlank { null }?.let { if (it.contains(',')) it else "x, $it" }, dest.text.toString().let { if (it.contains(',')) it else "x, $it" })
            result.text = "A calcular…"
            bg.execute {
                val v = Engine.advise(this, offer)
                runOnUiThread {
                    result.text = v?.let { describe(it) } ?: (Engine.loadError ?: "Sem modelo.")
                    v?.let { OfferReaderService.instance?.showTest(it) }
                }
            }
        })
        col.addView(result)

        col.addView(text("Notas", 18f, Color.WHITE))
        col.addView(text("• O conselho compara aceitar (receber esta viagem e continuar a partir do destino) com recusar (continuar onde estás), nas próximas 2 horas, descontando o custo dos km.\n• É uma estimativa com base no que te aconteceu antes, não uma certeza.\n• A leitura das propostas é provisória até termos exemplos reais (modo de captura).", 13f, Color.parseColor("#9CA3AF")))

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B0F17"))
            addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun describe(v: AdviceView): String {
        val a = v.advice
        val light = mapOf("verde" to "🟢 Compensa", "amarelo" to "🟡 No limite", "vermelho" to "🔴 Não compensa").getOrElse(a.light) { "⚪ Sem dados" }
        return buildString {
            appendLine(light)
            appendLine("Destino: ${v.destination?.let { "${it.freguesia ?: it.zone.locality} (${it.zone.label})" } ?: "desconhecido"} · Onde estás: ${v.current?.let { "${it.freguesia ?: it.zone.locality} (${it.zone.label})" } ?: "desconhecido"}")
            appendLine("Aceitar — próximas 2 h: ${Engine.eur(a.accept.p25)} a ${Engine.eur(a.accept.p75)} (típico ${Engine.eur(a.accept.p50)}, ~${a.accept.km50} km, líquido ${Engine.eur(a.accept.net50)})")
            appendLine("Recusar — próximas 2 h: ${Engine.eur(a.decline.p25)} a ${Engine.eur(a.decline.p75)} (típico ${Engine.eur(a.decline.p50)}, ~${a.decline.km50} km, líquido ${Engine.eur(a.decline.net50)})")
            appendLine("No destino: espera típica ${Math.round(a.accept.firstWait50)} min · nova viagem em ≤10 min ${Math.round(a.accept.pNextWithin10 * 100)}% · parado >30 min ${Math.round(a.accept.pWaitOver30 * 100)}%" + (a.accept.pReturn?.let { " · volta a ${v.current?.zone?.label ?: "onde estás"} ${Math.round(it * 100)}%" } ?: ""))
            if (a.stuckRisk) appendLine("⚠️ Cuidado: zona sem retorno")
            append("Base: ${a.accept.evidence.samples} fins de viagem (${a.accept.evidence.level}); custo ${Engine.eur(Math.round(v.costPerKmCents))}/km")
        }
    }

    private fun refresh() {
        bg.execute {
            val m = Engine.model(this)
            val captures = File(getExternalFilesDir(null), "captures").listFiles()?.sumOf { f -> f.readLines().size } ?: 0
            val s = buildString {
                appendLine(if (OfferReaderService.instance != null) "✅ Leitura das propostas ativa" else "❌ Leitura das propostas desligada (passo 1)")
                appendLine(if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) "✅ Localização permitida" else "⚠️ Sem localização (usa a morada de recolha)")
                appendLine(m?.let { "✅ Modelo: ${it.after.size} fins de viagem de ${it.trips} viagens (gerado ${it.generatedAt.take(10)})" } ?: "❌ ${Engine.loadError}")
                append("Capturas guardadas: $captures")
            }
            runOnUiThread { status.text = s }
        }
    }
}
