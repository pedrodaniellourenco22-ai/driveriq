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

/** Setup, rules and a test offer. The day, the plan and the history are on the home page. */
class SettingsActivity : Activity() {
    private val bg = Executors.newSingleThreadExecutor()
    private lateinit var status: TextView
    private lateinit var result: TextView
    private lateinit var preview: LinearLayout
    private lateinit var prefs: Prefs

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun text(s: String, size: Float = 15f, color: Int = Color.parseColor("#E5E7EB")) = TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(color)
        setPadding(0, dp(6), 0, dp(6))
    }

    /** A group of settings that opens and closes with a tap on its title; added to the screen at once, closed. */
    private fun section(title: String, subtitle: String): LinearLayout {
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = android.view.View.GONE
            setPadding(dp(4), dp(4), dp(4), dp(12))
        }
        val head = text("▸  $title", 17f, Color.parseColor("#4ADE80")).apply {
            setPadding(dp(12), dp(14), dp(12), dp(2))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val sub = text(subtitle, 12f, Color.parseColor("#9CA3AF")).apply { setPadding(dp(12), 0, dp(12), dp(10)) }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = android.graphics.drawable.GradientDrawable().apply { setColor(Color.parseColor("#141A24")); cornerRadius = dp(14).toFloat() }
            addView(head)
            addView(sub)
            addView(body)
            setOnClickListener { }
        }
        val toggle = android.view.View.OnClickListener {
            val open = body.visibility != android.view.View.VISIBLE
            body.visibility = if (open) android.view.View.VISIBLE else android.view.View.GONE
            head.text = (if (open) "▾  " else "▸  ") + title
        }
        head.setOnClickListener(toggle)
        sub.setOnClickListener(toggle)
        sectionHost.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        return body
    }

    private lateinit var sectionHost: LinearLayout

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
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(24), dp(16), dp(32))
        }
        sectionHost = root
        var col: LinearLayout = root
        col.addView(text("Definições", 22f, Color.WHITE))
        col.addView(text("O DriverIQ lê a proposta da Uber/Bolt e mostra se compensa, com base no teu histórico. Só lê o ecrã: nunca aceita nem recusa nada. Também podes ligar/desligar nos atalhos rápidos do Android (botão DriverIQ).", 13f, Color.parseColor("#9CA3AF")))

        col.addView(text("Estado", 18f, Color.WHITE))
        status = text("")
        col.addView(status)
        col.addView(button("Recarregar o modelo") { bg.execute { Engine.reload(this); runOnUiThread { refresh() } } })

        val secCard = section("Cartão e sons", "Tamanho do cartão, posição da bola, vibração e som")
        val secRules = section("As tuas regras", "Mínimos, Exclusivo da Uber, casa, objetivo do dia, viagem grande")
        val secCar = section("Carro, custos e portagens", "Custo por km, consumo, preço da eletricidade, portagens")
        val secDay = section("Dia e avisos", "Dia de hoje, conselho diário, GPS e zona melhor")
        val secAddr = section("Moradas", "Procura de moradas na internet")
        val secPerm = section("Permissões e leitura", "Acessibilidade, localização, bateria, captura de ecrãs")
        val secTools = section("Ferramentas", "Onde rende mais agora, testar uma proposta, notas")
        val secHelp = section("Ajuda", "Cábula: como a app funciona")
        secHelp.addView(button("📖 Abrir a cábula") { startActivity(Intent(this, HelpActivity::class.java)) })

        col = secCard
        col.addView(text("Escolhe quanto queres ver sobre a proposta. Toca no cartão para passares de um nível ao seguinte.", 13f, Color.parseColor("#9CA3AF")))
        col.addView(RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            listOf("bola" to "Bola (só a cor)", "compacto" to "Médio (metade da altura)", "resumido" to "Grande", "completo" to "Completo").forEach { (level, label) ->
                addView(RadioButton(this@SettingsActivity).apply {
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
                addView(RadioButton(this@SettingsActivity).apply {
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

        col = secDay
        col.addView(text("Conselho do dia", 15f, Color.WHITE))
        val planTime = input("Hora do conselho diário, ex. 06:00", false, prefs.planTime)
        col.addView(planTime)
        col.addView(button("Guardar hora do conselho") {
            prefs.planTime = planTime.text.toString().trim()
            DayPlan.schedule(this)
        })

        col = secCar
        col.addView(text("Portagens", 15f, Color.WHITE))
        col.addView(text("As portagens das pontes 25 de Abril e Vasco da Gama (entrada em Lisboa) somam-se sozinhas pelo GPS. Aqui só outras.", 13f, Color.parseColor("#9CA3AF")))
        val extraToll = input("Outra portagem paga agora (€)", true)
        col.addView(extraToll)
        col.addView(button("Somar portagem ao dia") {
            val c = extraToll.text.toString().replace(',', '.').toDoubleOrNull()?.let { Math.round(it * 100).toInt() } ?: 0
            if (c > 0 && Workday.isRunning(this)) Workday.addToll(this, c)
            extraToll.setText("")
            refresh()
        })

        col = secPerm
        col.addView(button("1. Ativar a leitura das propostas (Acessibilidade)") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        col.addView(button("2. Permitir localização (para saber onde estás)") {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 1)
        })
        col.addView(button("3. Bateria: não restringir a app") { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) })
        col.addView(button("4. Definições da app (arranque automático, notificações)") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName")))
        })
        col.addView(Switch(this).apply {
            text = "Modo de captura (guardar o texto das propostas para afinar a leitura)"
            setTextColor(Color.WHITE)
            isChecked = prefs.captureMode
            setOnCheckedChangeListener { _, v -> prefs.captureMode = v; refresh() }
        })

        col = secDay
        col.addView(Switch(this).apply {
            text = "Ligar o GPS sozinho quando abro a Uber ou a Bolt"
            setTextColor(Color.WHITE)
            isChecked = prefs.autoGps
            setOnCheckedChangeListener { _, v -> prefs.autoGps = v }
        })
        col.addView(text("Fica ligado enquanto as apps estão abertas e desliga 20 min depois de as fechares. Sem o dia de trabalho começado, não conta km nem portagens.", 12f, Color.parseColor("#9CA3AF")))
        col.addView(Switch(this).apply {
            text = "Avisar de uma zona melhor quando estou parado"
            setTextColor(Color.WHITE)
            isChecked = prefs.idleAdvice
            setOnCheckedChangeListener { _, v -> prefs.idleAdvice = v }
        })
        col.addView(text("Depois de 5 min parado, sem proposta, se outra freguesia a menos de 10 min render pelo menos 2 € mais na próxima hora. Funciona com o dia de trabalho ligado (usa o GPS).", 12f, Color.parseColor("#9CA3AF")))

        col = secAddr
        col.addView(Switch(this).apply {
            text = "Procurar moradas desconhecidas na internet"
            setTextColor(Color.WHITE)
            isChecked = prefs.geocoder
            setOnCheckedChangeListener { _, v -> prefs.geocoder = v }
        })
        col.addView(text("Só quando a rua não está no modelo. O serviço de moradas do telemóvel (normalmente a Google) recebe o texto da morada da proposta, sem valores nem nomes, e a resposta fica guardada no telemóvel. Desligado, a morada conta só ao nível do concelho.", 12f, Color.parseColor("#9CA3AF")))

        col = secCar
        col.addView(text("Custo por km (combustível/energia e desgaste), em €", 13f))
        val cost = input("0,13", true, if (prefs.costPerKmCents >= 0) (prefs.costPerKmCents / 100).toString() else "")
        col.addView(cost)
        col.addView(button("Guardar custo por km") {
            val v = cost.text.toString().replace(',', '.').toDoubleOrNull()
            prefs.costPerKmCents = if (v == null || v < 0 || v > 2) -1.0 else v * 100
            refresh()
        })

        col = secRules
        val euros = { cents: Int -> if (cents > 0) String.format("%.2f", cents / 100.0).replace('.', ',') else "" }
        val cents = { e: EditText -> e.text.toString().replace(',', '.').toDoubleOrNull()?.let { Math.round(it * 100).toInt() } ?: 0 }
        col.addView(text("Mínimos (0 ou vazio = sem mínimo). Por defeito: as tuas 10% piores viagens. Abaixo disto fica vermelho, exceto em dia fraco.", 13f, Color.parseColor("#9CA3AF")))
        val minKm = input("Mínimo €/km, ex. 0,43", true, euros(prefs.minPerKmCents))
        val minHour = input("Mínimo €/hora, ex. 12,80", true, euros(prefs.minPerHourCents))
        col.addView(minKm)
        col.addView(minHour)
        col.addView(text("Uber \"Exclusivo\": para manter a categoria tens de aceitar uma parte destas propostas. Perto do mínimo, o vermelho passa a amarelo e a nota diz para aceitar. 0 = desligado.", 13f, Color.parseColor("#9CA3AF")))
        val exclusiveMin = input("Mínimo de Exclusivo a aceitar, em % (ex. 10)", true, prefs.exclusiveMinPct.toString())
        col.addView(exclusiveMin)
        val home = input("Casa (morada ou código postal), ex. 2840 Seixal", false, prefs.homeAddress)
        val homeFrom = input("A partir de que horas, ex. 15:00", false, prefs.homeFrom)
        val homeBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text("A partir da hora indicada, contam os km que a proposta te poupa (ou acrescenta) até casa. Antes dessa hora, e com o interruptor desligado, não conta.", 13f, Color.parseColor("#9CA3AF")))
            addView(home)
            addView(homeFrom)
            visibility = if (prefs.homeReturn) android.view.View.VISIBLE else android.view.View.GONE
        }
        col.addView(Switch(this).apply {
            text = "Regresso a casa"
            setTextColor(Color.WHITE)
            isChecked = prefs.homeReturn
            setOnCheckedChangeListener { _, v ->
                prefs.homeReturn = v
                homeBox.visibility = if (v) android.view.View.VISIBLE else android.view.View.GONE
            }
        })
        col.addView(homeBox)
        col.addView(text("Objetivo do dia: perto dele (90%), as zonas sem retorno descem um nível.", 13f, Color.parseColor("#9CA3AF")))
        val goal = input("Objetivo do dia em € (vazio = desligado), ex. 150", true, euros(prefs.dailyGoalCents))
        col.addView(goal)
        col.addView(text("Objetivo só de hoje: vale até ao fim do dia (ex. hoje 150, amanhã volta ao de cima). Avisos aos 50%, 80% e 100%.", 13f, Color.parseColor("#9CA3AF")))
        val goalToday = input("Objetivo de hoje em € (vazio = o de cima)", true, if (prefs.goalCents() != prefs.dailyGoalCents) euros(prefs.goalCents()) else "")
        col.addView(goalToday)
        col.addView(text("Hora para estar em casa: uma proposta que te faça chegar depois dela desce um nível e avisa.", 13f, Color.parseColor("#9CA3AF")))
        val deadline = input("Estar em casa às (ex. 14:00; vazio = desligado)", false, prefs.homeDeadline)
        col.addView(deadline)
        col.addView(text("Viagem grande: a partir deste valor, o aviso começa com um som e uma vibração só dela (mais fortes), seguidos do som da cor.", 13f, Color.parseColor("#9CA3AF")))
        val bigTrip = input("Valor da viagem grande em € (vazio = desligado), ex. 30", true, euros(prefs.bigTripCents))
        col.addView(bigTrip)
        col = secCar
        col.addView(text("Carro: consumo e preço do carregamento (para o líquido do dia).", 13f, Color.parseColor("#9CA3AF")))
        val car = Workday.car(this)
        val kwh = input("Consumo kWh/100 km, ex. 14", true, String.format("%.1f", car.kwhPer100).replace('.', ','))
        val price = input("Preço €/kWh, ex. 0,44", true, String.format("%.2f", car.centsPerKwh / 100).replace('.', ','))
        col.addView(kwh)
        col.addView(price)
        val sp = getSharedPreferences("driveriq", MODE_PRIVATE)
        val p25 = input("Portagem Ponte 25 de Abril (€)", true, euros(Tolls.price(this, Tolls.PONTE_25_ABRIL)))
        val pvg = input("Portagem Ponte Vasco da Gama (€)", true, euros(Tolls.price(this, Tolls.VASCO_DA_GAMA)))
        val dailyToll = input("Outra portagem fixa por dia (€, normalmente vazio)", true, euros(sp.getInt("dailyToll", 0)))
        col.addView(p25)
        col.addView(pvg)
        col.addView(dailyToll)
        col = secRules
        col.addView(button("Guardar regras") {
            prefs.minPerKmCents = cents(minKm)
            prefs.minPerHourCents = cents(minHour)
            prefs.exclusiveMinPct = exclusiveMin.text.toString().trim().toIntOrNull()?.coerceIn(0, 100) ?: 10
            prefs.homeAddress = home.text.toString().trim()
            prefs.homeFrom = homeFrom.text.toString().trim()
            prefs.dailyGoalCents = cents(goal)
            prefs.goalTodayCents = cents(goalToday)
            prefs.homeDeadline = deadline.text.toString().trim()
            prefs.bigTripCents = cents(bigTrip)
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
        col = secCard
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

        col = secDay
        col.addView(text("O dia de hoje", 15f, Color.WHITE))
        col.addView(text("Automático: compara as propostas da última hora e o €/km com o teu normal a esta hora (aprende em ~3 dias). Num dia fraco as esperas contam mais, e uma viagem longa bem paga passa mais facilmente a verde.", 13f, Color.parseColor("#9CA3AF")))
        val dayNow = text("", 14f)
        col.addView(RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
            listOf("auto" to "Automático", "fraco" to "Fraco", "normal" to "Normal", "forte" to "Forte").forEach { (mode, label) ->
                addView(RadioButton(this@SettingsActivity).apply {
                    text = label
                    setTextColor(Color.WHITE)
                    isChecked = prefs.dayMode == mode
                    setOnClickListener {
                        prefs.dayMode = mode
                        bg.execute { DayMeter.today(this@SettingsActivity, mode).let { d -> runOnUiThread { dayNow.text = "${d.label} · ${d.detail}" } } }
                    }
                })
            }
        })
        col.addView(dayNow)
        bg.execute { DayMeter.today(this, prefs.dayMode).let { d -> runOnUiThread { dayNow.text = "${d.label} · ${d.detail}" } } }

        col = secTools
        col.addView(text("Onde rende mais agora", 15f, Color.WHITE))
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

        col.addView(text("Testar uma proposta", 15f, Color.WHITE))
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
                    v?.let { showPreview(it, step = mapOf("bola" to 0, "compacto" to 1, "resumido" to 2, "completo" to 3).getOrElse(prefs.cardLevel) { 1 }) }
                }
            }
        })
        col.addView(result)
        col.addView(preview)

        col.addView(text("Notas", 15f, Color.WHITE))
        col.addView(text("• O conselho compara aceitar (receber esta viagem e continuar a partir do destino) com recusar (continuar onde estás), durante a viagem mais 1 hora depois de chegares, descontando o custo dos km.\n• É uma estimativa com base no que te aconteceu antes, não uma certeza.\n• A leitura das propostas é provisória até termos exemplos reais (modo de captura).", 13f, Color.parseColor("#9CA3AF")))

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B0F17"))
            addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F131A"))
            fitsSystemWindows = true
            addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(NavBar(this@SettingsActivity, NavBar.SETTINGS) { tab ->
                startActivity(Intent(this@SettingsActivity, MainActivity::class.java).putExtra("tab", tab).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                finish()
            }.build())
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
                1 -> card.buildCompact(v) { showPreview(v, 2) }
                2 -> card.build(v, false) { showPreview(v, 3) }
                else -> card.build(v, true) { preview.removeAllViews() }
            },
        )
    }

    private fun refresh() {
        bg.execute {
            val m = Engine.model(this)
            val captures = File(getExternalFilesDir(null), "captures").listFiles()?.sumOf { f -> f.readLines().size } ?: 0
            val s = buildString {
                appendLine(if (OfferReaderService.instance != null) "✅ Leitura das propostas ativa" else "❌ Leitura das propostas desligada (passo 1)")
                appendLine(if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) "✅ Localização permitida" else "⚠️ Sem localização (usa a morada de recolha)")
                appendLine(m?.let { "✅ Modelo: ${it.after.size} fins de viagem de ${it.trips} viagens (gerado ${it.generatedAt.take(10)})" } ?: "❌ ${Engine.loadError}")
                ReadHealth.checks(this@SettingsActivity, m).forEach { appendLine(it) }
                m?.let { appendLine("Moradas: ${it.places.size} códigos postais · ${it.streetTable.size} ruas no modelo") }
                appendLine("Capturas guardadas: $captures")
                appendLine(Engine.timings(this@SettingsActivity)?.let { (med, p90) -> "Tempo até ao cartão: $med ms (9 em 10 até $p90 ms)" } ?: "Tempo até ao cartão: ainda sem propostas")
                append(Engine.phases(this@SettingsActivity)?.let { (read, advise, total) -> "Por fases (mediana): ler o ecrã $read ms · calcular $advise ms · total $total ms" } ?: "Por fases: ainda sem propostas")
            }
            runOnUiThread { status.text = s }
        }
    }
}
