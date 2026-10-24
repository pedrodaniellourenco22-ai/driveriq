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
import android.widget.RadioButton
import android.widget.RadioGroup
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
    private lateinit var preview: LinearLayout
    private lateinit var dayBox: TextView
    private lateinit var dayButton: Button
    private lateinit var pauseButton: Button
    private lateinit var historyBox: TextView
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

        col.addView(Switch(this).apply {
            text = "DriverIQ ligado hoje"
            textSize = 18f
            setTextColor(Color.WHITE)
            isChecked = prefs.enabled
            setOnCheckedChangeListener { _, on ->
                prefs.enabled = on
                if (!on) OfferReaderService.instance?.hideCard()
            }
        })
        col.addView(text("Desligado: não lê propostas nem mostra cartões. O conselho do dia chega na mesma. Também podes ligar/desligar nos atalhos rápidos do Android (botão DriverIQ).", 12f, Color.parseColor("#9CA3AF")))

        col.addView(text("Conselho do dia", 18f, Color.WHITE))
        val planBox = text("A preparar…", 14f)
        col.addView(planBox)
        val planTime = input("Hora do conselho diário, ex. 06:00", false, prefs.planTime)
        col.addView(planTime)
        col.addView(button("Guardar hora do conselho") {
            prefs.planTime = planTime.text.toString().trim()
            DayPlan.schedule(this)
        })
        val planMap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(planMap)
        bg.execute {
            val plan = DayPlan.today(this)
            val outlines = Engine.model(this)?.outlines.orEmpty()
            runOnUiThread {
                if (plan != null) {
                    planBox.text = plan.heading() + "\n" + plan.text()
                    planMap.removeAllViews()
                    planMap.addView(PlanMap.MapView(this, plan, outlines))
                }
            }
        }
        DayPlan.schedule(this)

        status = text("")
        col.addView(status)
        // The working day: km by GPS, gross from the apps, charging and net.
        col.addView(text("O teu dia", 18f, Color.WHITE))
        dayBox = text("", 15f, Color.WHITE)
        col.addView(dayBox)
        val kmByHand = input("Km do dia pelo conta-km (opcional, ao terminar)", true)
        col.addView(kmByHand)
        dayButton = button("") {
            if (Workday.isRunning(this)) {
                WorkdayService.stop(this, kmByHand.text.toString().replace(',', '.').toDoubleOrNull())
                kmByHand.setText("")
            } else {
                bg.execute { DayPlan.notify(this) }
                val need = listOf(Manifest.permission.ACCESS_FINE_LOCATION) + if (android.os.Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()
                val missing = need.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 2) else WorkdayService.start(this)
            }
            refresh()
        }
        col.addView(dayButton)
        pauseButton = button("") {
            if (Workday.isPaused(this)) Workday.resume(this) else Workday.pause(this)
            refresh()
        }
        col.addView(pauseButton)
        col.addView(text("As portagens das pontes 25 de Abril e Vasco da Gama (entrada em Lisboa) somam-se sozinhas pelo GPS. Aqui só outras.", 13f, Color.parseColor("#9CA3AF")))
        val extraToll = input("Outra portagem paga agora (€)", true)
        col.addView(extraToll)
        col.addView(button("Somar portagem ao dia") {
            val c = extraToll.text.toString().replace(',', '.').toDoubleOrNull()?.let { Math.round(it * 100).toInt() } ?: 0
            if (c > 0 && Workday.isRunning(this)) Workday.addToll(this, c)
            extraToll.setText("")
            refresh()
        })
        col.addView(text("Histórico de ganhos", 18f, Color.WHITE))
        historyBox = text("", 13f)
        col.addView(historyBox)

        col.addView(button("1. Ativar a leitura das propostas (Acessibilidade)") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        col.addView(button("2. Permitir localização (para saber onde estás)") {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 1)
        })
        col.addView(button("Recarregar o modelo") { bg.execute { Engine.reload(this); runOnUiThread { refresh() } } })

        col.addView(text("Tamanho do cartão", 13f, Color.parseColor("#9CA3AF")))
        col.addView(RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
            listOf("completo" to "Completo", "resumido" to "Resumido", "bola" to "Só a bola").forEach { (level, label) ->
                addView(RadioButton(this@MainActivity).apply {
                    text = label
                    setTextColor(Color.WHITE)
                    isChecked = prefs.cardLevel == level
                    setOnClickListener { prefs.cardLevel = level }
                })
            }
        })
        col.addView(text("Posição da bola", 13f, Color.parseColor("#9CA3AF")))
        col.addView(RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
            listOf("esquerda" to "Esquerda", "centro" to "Centro", "direita" to "Direita").forEach { (pos, label) ->
                addView(RadioButton(this@MainActivity).apply {
                    text = label
                    setTextColor(Color.WHITE)
                    isChecked = prefs.dotPosition == pos
                    setOnClickListener { prefs.dotPosition = pos }
                })
            }
        })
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

        col.addView(text("As tuas regras", 18f, Color.WHITE))
        val euros = { cents: Int -> if (cents > 0) String.format("%.2f", cents / 100.0).replace('.', ',') else "" }
        val cents = { e: EditText -> e.text.toString().replace(',', '.').toDoubleOrNull()?.let { Math.round(it * 100).toInt() } ?: 0 }
        col.addView(text("Mínimos (0 ou vazio = sem mínimo). Por defeito: as tuas 10% piores viagens. Abaixo disto fica vermelho, exceto em dia fraco.", 13f, Color.parseColor("#9CA3AF")))
        val minKm = input("Mínimo €/km, ex. 0,43", true, euros(prefs.minPerKmCents))
        val minHour = input("Mínimo €/hora, ex. 12,80", true, euros(prefs.minPerHourCents))
        col.addView(minKm)
        col.addView(minHour)
        col.addView(text("Regresso a casa: a partir desta hora, contam os km que a proposta te poupa (ou acrescenta) até casa.", 13f, Color.parseColor("#9CA3AF")))
        val home = input("Casa (morada ou código postal), ex. 2840 Seixal", false, prefs.homeAddress)
        val homeFrom = input("Hora de regresso a casa (vazio = desligado), ex. 15:00", false, prefs.homeFrom)
        col.addView(home)
        col.addView(homeFrom)
        col.addView(text("Objetivo do dia: perto dele (90%), as zonas sem retorno descem um nível.", 13f, Color.parseColor("#9CA3AF")))
        val goal = input("Objetivo do dia em € (vazio = desligado), ex. 150", true, euros(prefs.dailyGoalCents))
        col.addView(goal)
        col.addView(text("Carro: consumo e preço do carregamento (para o líquido do dia).", 13f, Color.parseColor("#9CA3AF")))
        val car = Workday.car(this)
        val kwh = input("Consumo kWh/100 km, ex. 14", true, String.format("%.1f", car.kwhPer100).replace('.', ','))
        val price = input("Preço €/kWh, ex. 0,41", true, String.format("%.2f", car.centsPerKwh / 100).replace('.', ','))
        col.addView(kwh)
        col.addView(price)
        val sp = getSharedPreferences("driveriq", MODE_PRIVATE)
        val p25 = input("Portagem Ponte 25 de Abril (€)", true, euros(Tolls.price(this, Tolls.PONTE_25_ABRIL)))
        val pvg = input("Portagem Ponte Vasco da Gama (€)", true, euros(Tolls.price(this, Tolls.VASCO_DA_GAMA)))
        val dailyToll = input("Outra portagem fixa por dia (€, normalmente vazio)", true, euros(sp.getInt("dailyToll", 0)))
        col.addView(p25)
        col.addView(pvg)
        col.addView(dailyToll)
        col.addView(button("Guardar regras") {
            prefs.minPerKmCents = cents(minKm)
            prefs.minPerHourCents = cents(minHour)
            prefs.homeAddress = home.text.toString().trim()
            prefs.homeFrom = homeFrom.text.toString().trim()
            prefs.dailyGoalCents = cents(goal)
            val num = { e: EditText -> e.text.toString().replace(',', '.').toDoubleOrNull() }
            getSharedPreferences("driveriq", MODE_PRIVATE).edit().apply {
                num(kwh)?.takeIf { it in 5.0..40.0 }?.let { putFloat("kwhPer100", it.toFloat()) }
                num(price)?.takeIf { it in 0.0..2.0 }?.let { putFloat("centsPerKwh", (it * 100).toFloat()) }
                putInt("dailyToll", cents(dailyToll))
                putInt("toll_" + Tolls.PONTE_25_ABRIL.id, cents(p25))
                putInt("toll_" + Tolls.VASCO_DA_GAMA.id, cents(pvg))
            }.apply()
            refresh()
        })
        col.addView(Switch(this).apply {
            text = "Vibrar com o conselho (verde: 1 curta · amarelo: 2 curtas · vermelho: 1 longa)"
            setTextColor(Color.WHITE)
            isChecked = prefs.vibrate
            setOnCheckedChangeListener { _, v -> prefs.vibrate = v }
        })
        col.addView(Switch(this).apply {
            text = "Som com o conselho"
            setTextColor(Color.WHITE)
            isChecked = prefs.sound
            setOnCheckedChangeListener { _, v -> prefs.sound = v }
        })

        col.addView(text("O dia de hoje", 18f, Color.WHITE))
        col.addView(text("Automático: compara as propostas da última hora e o €/km com o teu normal a esta hora (aprende em ~3 dias). Num dia fraco as esperas contam mais, e uma viagem longa bem paga passa mais facilmente a verde.", 13f, Color.parseColor("#9CA3AF")))
        val dayNow = text("", 14f)
        col.addView(RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
            listOf("auto" to "Automático", "fraco" to "Fraco", "normal" to "Normal", "forte" to "Forte").forEach { (mode, label) ->
                addView(RadioButton(this@MainActivity).apply {
                    text = label
                    setTextColor(Color.WHITE)
                    isChecked = prefs.dayMode == mode
                    setOnClickListener {
                        prefs.dayMode = mode
                        bg.execute { DayMeter.today(this@MainActivity, mode).let { d -> runOnUiThread { dayNow.text = "${d.label} · ${d.detail}" } } }
                    }
                })
            }
        })
        col.addView(dayNow)
        bg.execute { DayMeter.today(this, prefs.dayMode).let { d -> runOnUiThread { dayNow.text = "${d.label} · ${d.detail}" } } }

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
        preview = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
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
                    preview.removeAllViews()
                    result.text = if (v == null) Engine.loadError ?: "Sem modelo." else ""
                    // The same card the driver sees over Uber/Bolt.
                    v?.let { showPreview(it, step = mapOf("bola" to 0, "completo" to 2).getOrElse(prefs.cardLevel) { 1 }) }
                }
            }
        })
        col.addView(result)
        col.addView(preview)

        col.addView(text("Notas", 18f, Color.WHITE))
        col.addView(text("• O conselho compara aceitar (receber esta viagem e continuar a partir do destino) com recusar (continuar onde estás), durante a viagem mais 1 hora depois de chegares, descontando o custo dos km.\n• É uma estimativa com base no que te aconteceu antes, não uma certeza.\n• A leitura das propostas é provisória até termos exemplos reais (modo de captura).", 13f, Color.parseColor("#9CA3AF")))

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B0F17"))
            addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    /** The card as the driver sees it (0 = dot, 1 = summary, 2 = complete); a tap goes one step further. */
    private fun showPreview(v: AdviceView, step: Int) {
        preview.removeAllViews()
        val card = AdviceCard(this, 0)
        preview.addView(
            when (step) {
                0 -> card.buildDot(v) { showPreview(v, 1) }
                1 -> card.build(v, false) { showPreview(v, 2) }
                else -> card.build(v, true) { preview.removeAllViews() }
            },
        )
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 2 && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            WorkdayService.start(this)
            refresh()
        }
    }

    private fun eur(c: Int) = Engine.eur(c.toLong())

    private fun dayText(d: DaySummary): String = listOf(
        "Bruto ${eur(d.grossCents)}  ·  ${String.format("%.0f km", d.km)}  ·  ${String.format("%.1f h", d.hours).replace('.', ',')} a trabalhar" + if (d.pausedMs > 0) " (pausas ${d.pausedMs / 60000} min)" else "",
        "− Carregamentos ${eur(d.chargingCents)}  − Portagens ${eur(d.tollsCents)}",
        "= Líquido ${eur(d.netCents)}",
        "Líquido real (também sem pneus e desvalorização) ${eur(d.realNetCents)}",
    ).joinToString("\n")

    private fun totalsText(t: Totals) = "bruto " + eur(t.grossCents) + " · " + String.format("%.0f km", t.km) + " · líquido " + eur(t.netCents) + " · real " + eur(t.realNetCents)

    private fun refreshDay() {
        val running = Workday.isRunning(this)
        dayButton.text = if (running) "Terminar o dia" else "Começar o dia"
        pauseButton.visibility = if (running) android.view.View.VISIBLE else android.view.View.GONE
        pauseButton.text = if (Workday.isPaused(this)) "Retomar o trabalho" else "Pausa (almoço, descanso)"
        dayBox.text = Workday.current(this)?.let { dayText(it) } ?: "Carrega em Começar o dia para contar os km (GPS) e ver o líquido."
        val days = Workday.history(this)
        historyBox.text = if (days.isEmpty()) "Ainda sem dias terminados." else buildString {
            appendLine("Últimos dias")
            for (d in days.takeLast(7).reversed()) appendLine("• " + d.date + ": " + totalsText(Workday.totals(listOf(d))))
            appendLine("Semanas")
            for ((k, t) in Workday.byWeek(days).take(4)) appendLine("• " + k + " (" + t.days + " dias): " + totalsText(t))
            appendLine("Meses")
            for ((k, t) in Workday.byMonth(days).take(6)) appendLine("• " + k + " (" + t.days + " dias): " + totalsText(t))
        }
    }

    private fun refresh() {
        refreshDay()
        bg.execute {
            val m = Engine.model(this)
            val captures = File(getExternalFilesDir(null), "captures").listFiles()?.sumOf { f -> f.readLines().size } ?: 0
            val s = buildString {
                appendLine(if (OfferReaderService.instance != null) "✅ Leitura das propostas ativa" else "❌ Leitura das propostas desligada (passo 1)")
                appendLine(if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) "✅ Localização permitida" else "⚠️ Sem localização (usa a morada de recolha)")
                appendLine(m?.let { "✅ Modelo: ${it.after.size} fins de viagem de ${it.trips} viagens (gerado ${it.generatedAt.take(10)})" } ?: "❌ ${Engine.loadError}")
                appendLine("Capturas guardadas: $captures")
                append(Engine.timings(this@MainActivity)?.let { (med, p90) -> "Tempo até ao cartão: $med ms (9 em 10 até $p90 ms)" } ?: "Tempo até ao cartão: ainda sem propostas")
            }
            runOnUiThread { status.text = s }
        }
    }
}
