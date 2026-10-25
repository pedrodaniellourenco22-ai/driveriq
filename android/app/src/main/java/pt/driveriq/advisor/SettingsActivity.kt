package pt.driveriq.advisor

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.concurrent.Executors

/**
 * Setup, rules and a test offer. The day, the plan and the history are on the home page.
 *
 * Every number has its own name, unit and a line saying what it does; each group saves its own fields.
 */
class SettingsActivity : Activity() {
    private val bg = Executors.newSingleThreadExecutor()
    private lateinit var status: LinearLayout
    private lateinit var result: TextView
    private lateinit var preview: LinearLayout
    /** The last test offer calculated: shown over the other apps on request. */
    private var lastTest: AdviceView? = null
    private lateinit var prefs: Prefs
    private lateinit var sectionHost: LinearLayout

    // Palette (the same dark look as the home page).
    private val cText = Color.parseColor("#E5E7EB")
    private val cMuted = Color.parseColor("#9CA3AF")
    private val cHint = Color.parseColor("#6B7280")
    private val cCard = Color.parseColor("#141A24")
    private val cInput = Color.parseColor("#1B2330")
    private val cStroke = Color.parseColor("#263143")
    private val cTile = Color.parseColor("#1E2A3A")
    private val cAccent = Color.parseColor("#4ADE80")
    private val cAccentDim = Color.parseColor("#2F7A4C")
    private val cSelected = Color.parseColor("#17301F")
    private val cAmber = Color.parseColor("#FBBF24")
    private val cRed = Color.parseColor("#F87171")
    private val cOnAccent = Color.parseColor("#06210F")

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun rounded(fill: Int, radius: Int = 14, stroke: Int? = null, strokeDp: Int = 1) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        if (stroke != null) setStroke(dp(strokeDp), stroke)
    }

    private fun lp(top: Int = 0, bottom: Int = 0, w: Int = -1, h: Int = -2) = LinearLayout.LayoutParams(w, h).apply { setMargins(0, dp(top), 0, dp(bottom)) }

    private fun text(s: String, size: Float = 14f, color: Int = cText, bold: Boolean = false) = TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(color)
        setLineSpacing(0f, 1.15f)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun saved(what: String = "Guardado") = Toast.makeText(this, "✓ $what", Toast.LENGTH_SHORT).show()

    // ---------------------------------------------------------------- building blocks

    /** A group of settings in a card, closed; opens and closes with a tap on its header. Returns the body to fill. */
    private fun section(icon: String, title: String, subtitle: String): LinearLayout {
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(16), 0, dp(16), dp(18))
        }
        val chevron = text("›", 24f, cMuted)
        val tile = TextView(this).apply {
            text = icon
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            gravity = Gravity.CENTER
            background = rounded(cTile, 12)
        }
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(title, 16f, Color.WHITE, bold = true))
            addView(text(subtitle, 12f, cMuted), lp(top = 2))
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(14), dp(16), dp(14))
            addView(tile, LinearLayout.LayoutParams(dp(42), dp(42)))
            addView(titles, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(12) })
            addView(chevron)
        }
        if (startOpen || openOnly == title) {
            body.visibility = View.VISIBLE
            chevron.rotation = 90f
        }
        head.setOnClickListener {
            val open = body.visibility != View.VISIBLE
            body.visibility = if (open) View.VISIBLE else View.GONE
            chevron.rotation = if (open) 90f else 0f
        }
        body.addView(View(this).apply { setBackgroundColor(cStroke) }, lp(bottom = 4, h = dp(1)))
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cCard, 18, cStroke)
            addView(head)
            addView(body)
        }
        sectionHost.addView(card, lp(top = 12))
        return body
    }

    /** A small title inside a group. */
    private fun LinearLayout.heading(s: String) = addView(text(s, 15f, cAccent, bold = true), lp(top = 22))

    /** A line of explanation. */
    private fun LinearLayout.help(s: String, top: Int = 6) = addView(text(s, 12.5f, cMuted), lp(top = top))

    /** A boxed note that must not be missed. */
    private fun LinearLayout.note(s: String) = addView(
        text(s, 12.5f, cText).apply {
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(cTile, 12)
        },
        lp(top = 12),
    )

    /** The input box with its unit at the right. */
    private fun box(unit: String?, hint: String, numeric: Boolean, value: String): Pair<LinearLayout, EditText> {
        val edit = EditText(this).apply {
            this.hint = hint
            setText(value)
            setTextColor(Color.WHITE)
            setHintTextColor(cHint)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            background = null
            setPadding(0, 0, 0, 0)
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_DONE
            inputType = if (numeric) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL else InputType.TYPE_CLASS_TEXT
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), 0, dp(14), 0)
            background = rounded(cInput, 12, cStroke)
            addView(edit, LinearLayout.LayoutParams(0, dp(50), 1f))
            if (unit != null) addView(text(unit, 14f, cMuted), LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) })
        }
        edit.setOnFocusChangeListener { _, focused -> row.background = rounded(cInput, 12, if (focused) cAccent else cStroke, if (focused) 2 else 1) }
        return row to edit
    }

    /** A named number or text, with its unit and what it does. */
    private fun LinearLayout.field(label: String, info: String?, unit: String?, hint: String, numeric: Boolean, value: String = ""): EditText {
        addView(text(label, 14f, Color.WHITE, bold = true), lp(top = 18))
        val (row, edit) = box(unit, hint, numeric, value)
        addView(row, lp(top = 6))
        if (info != null) help(info, top = 6)
        return edit
    }

    /** Two numbers of the same thing side by side (minutes and km, for instance). */
    private fun LinearLayout.pair(label: String, info: String?, unitA: String, valueA: String, unitB: String, valueB: String): Pair<EditText, EditText> {
        addView(text(label, 14f, Color.WHITE, bold = true), lp(top = 18))
        val (rowA, a) = box(unitA, "0", true, valueA)
        val (rowB, b) = box(unitB, "0", true, valueB)
        addView(
            LinearLayout(this@SettingsActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(rowA, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
                addView(rowB, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(6) })
            },
            lp(top = 6),
        )
        if (info != null) help(info, top = 6)
        return a to b
    }

    /** An on/off choice with what it does. */
    private fun LinearLayout.toggle(title: String, desc: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val sw = Switch(this@SettingsActivity).apply {
            isChecked = checked
            trackTintList = ColorStateList(states, intArrayOf(cAccentDim, Color.parseColor("#374151")))
            thumbTintList = ColorStateList(states, intArrayOf(cAccent, Color.parseColor("#9CA3AF")))
            setOnCheckedChangeListener { _, v -> onChange(v) }
        }
        val words = LinearLayout(this@SettingsActivity).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(title, 14f, Color.WHITE, bold = true))
            if (desc != null) addView(text(desc, 12.5f, cMuted), lp(top = 3))
        }
        val row = LinearLayout(this@SettingsActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(words, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(12) })
            addView(sw)
            setOnClickListener { sw.toggle() }
        }
        addView(row, lp(top = 18))
    }

    /** One choice out of several, each with a line of explanation. Picking one clears the others. */
    private fun LinearLayout.options(items: List<Triple<String, String, String>>, current: String, onPick: (String) -> Unit) {
        val rows = mutableListOf<Triple<String, LinearLayout, TextView>>()
        fun paint(selected: String) = rows.forEach { (key, row, mark) ->
            val on = key == selected
            row.background = rounded(if (on) cSelected else cInput, 12, if (on) cAccent else cStroke, if (on) 2 else 1)
            mark.text = if (on) "●" else "○"
            mark.setTextColor(if (on) cAccent else cHint)
        }
        for ((key, title, desc) in items) {
            val mark = text("○", 18f, cHint)
            val words = LinearLayout(this@SettingsActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(title, 14f, Color.WHITE, bold = true))
                addView(text(desc, 12.5f, cMuted), lp(top = 2))
            }
            val row = LinearLayout(this@SettingsActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(11), dp(14), dp(11))
                addView(mark, LinearLayout.LayoutParams(dp(26), -2))
                addView(words, LinearLayout.LayoutParams(0, -2, 1f))
                setOnClickListener {
                    paint(key)
                    onPick(key)
                }
            }
            rows += Triple(key, row, mark)
            addView(row, lp(top = 8))
        }
        paint(current)
    }

    /** A short row of buttons, one picked at a time. */
    private fun LinearLayout.segmented(items: List<Pair<String, String>>, current: String, onPick: (String) -> Unit) {
        val cells = mutableListOf<Pair<String, TextView>>()
        fun paint(selected: String) = cells.forEach { (key, cell) ->
            val on = key == selected
            cell.background = if (on) rounded(cAccent, 10) else null
            cell.setTextColor(if (on) cOnAccent else cText)
            cell.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
        }
        val strip = LinearLayout(this@SettingsActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = rounded(cInput, 14, cStroke)
        }
        for ((key, label) in items) {
            val cell = text(label, 13.5f).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, dp(10))
                setOnClickListener {
                    paint(key)
                    onPick(key)
                }
            }
            cells += key to cell
            strip.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
        }
        paint(current)
        addView(strip, lp(top = 8))
    }

    /** A named slider with its value and unit; [onChange] gets the value while it is dragged. */
    private fun LinearLayout.slider(label: String, unit: String, min: Int, max: Int, value: Int, onChange: (Int) -> Unit): SeekBar {
        val shown = text("${value} $unit", 13f, cAccent, bold = true)
        val head = LinearLayout(this@SettingsActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(text(label, 14f, Color.WHITE, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
            addView(shown)
        }
        addView(head, lp(top = 16))
        val bar = SeekBar(this@SettingsActivity).apply {
            this.max = max - min
            progress = value - min
            progressTintList = ColorStateList.valueOf(cAccent)
            thumbTintList = ColorStateList.valueOf(cAccent)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    shown.text = "${progress + min} $unit"
                    if (fromUser) onChange(progress + min)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar) {}
                override fun onStopTrackingTouch(seekBar: SeekBar) {}
            })
        }
        addView(bar, lp(top = 4))
        return bar
    }

    private fun primary(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(cOnAccent)
        background = rounded(cAccent, 12)
        stateListAnimator = null
        minHeight = dp(50)
        setOnClickListener { onClick() }
    }

    private fun secondary(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
        setTextColor(cText)
        background = rounded(cInput, 12, cStroke)
        stateListAnimator = null
        minHeight = dp(48)
        setOnClickListener { onClick() }
    }

    private fun LinearLayout.save(label: String, onClick: () -> Unit) = addView(primary(label, onClick), lp(top = 22))

    /** A tappable row that opens something, with a line saying what for. */
    private fun LinearLayout.action(title: String, desc: String, onClick: () -> Unit) {
        val words = LinearLayout(this@SettingsActivity).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(title, 14f, Color.WHITE, bold = true))
            addView(text(desc, 12.5f, cMuted), lp(top = 2))
        }
        val row = LinearLayout(this@SettingsActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(cInput, 12, cStroke)
            addView(words, LinearLayout.LayoutParams(0, -2, 1f))
            addView(text("›", 22f, cMuted))
            setOnClickListener { onClick() }
        }
        addView(row, lp(top = 10))
    }

    private fun euros(cents: Int) = if (cents > 0) String.format("%.2f", cents / 100.0).replace('.', ',') else ""

    // ---------------------------------------------------------------- the screen

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setScreen(buildContent())
    }

    /** The groups open from the start (for the snapshot test). */
    internal var startOpen = false

    /** Only the group with this title starts open (for the snapshot test). */
    internal var openOnly: String? = null

    /** All the content of the screen; the test builds it without an Activity window. */
    internal fun buildContent(): LinearLayout {
        prefs = Prefs(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(24), dp(16), dp(32))
        }
        sectionHost = root
        root.addView(text("Definições", 26f, Color.WHITE, bold = true))
        root.addView(
            text("O DriverIQ lê a proposta da Uber ou da Bolt e diz se compensa, com base no teu histórico. Só lê o ecrã: nunca aceita nem recusa nada. Podes ligar e desligar no atalho rápido \"DriverIQ\" do Android.", 13f, cMuted),
            lp(top = 6, bottom = 4),
        )

        // The state, always in view.
        status = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val stateCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cCard, 18, cStroke)
            setPadding(dp(16), dp(14), dp(16), dp(16))
            addView(text("Estado", 17f, Color.WHITE, bold = true))
            addView(status, lp(top = 8))
            addView(secondary("Recarregar o modelo") { bg.execute { Engine.reload(this@SettingsActivity); runOnUiThread { refresh() } } }, lp(top = 12))
            addView(text("Usa depois de o PC atualizar o modelo (a atualização semanal).", 12f, cMuted), lp(top = 6))
        }
        root.addView(stateCard, lp(top = 14))

        val secCard = section("🎛️", "Cartão e sons", "Tamanho do cartão, posição da bola, vibração e som")
        val secPos = section("📐", "Posição do cartão", "Onde ficam a bola e os cartões, a altura e a largura")
        val secRules = section("📏", "As tuas regras", "Mínimos, Exclusivo da Uber, casa, objetivo do dia, viagem grande")
        val secCar = section("🚗", "Carro, custos e portagens", "Custo por km, consumo, preço da eletricidade, portagens")
        val secExp = section("🧾", "Despesas e impostos", "Seguro, pneus, desvalorização, recibos verdes e outras despesas")
        val secBal = section("⚖️", "Balanço: trabalho e carro", "O que ganharias noutro trabalho e quando vender o carro")
        val secDay = section("🌅", "Dia e avisos", "Dia de hoje, conselho diário, GPS e zona melhor")
        val secAddr = section("📍", "Moradas", "Procura de moradas na internet")
        val secPerm = section("🔑", "Permissões e leitura", "Acessibilidade, localização, bateria, captura de ecrãs")
        val secTools = section("🧰", "Ferramentas", "Onde rende mais agora, testar uma proposta")
        val secHelp = section("📖", "Ajuda", "Cábula: como a app funciona")
        secHelp.help("Tudo o que a app faz, numa página.")
        secHelp.save("Abrir a cábula") { startActivity(Intent(this, HelpActivity::class.java)) }

        // ---- Cartão e sons
        secCard.heading("Quanto queres ver")
        secCard.help("Toca no cartão, quando aparecer, para passares ao nível seguinte.")
        secCard.options(
            listOf(
                Triple("bola", "Bola", "Só um círculo com a cor. Quase não tapa nada."),
                Triple("compacto", "Médio", "Valor, ganho face a ficar e cor, em meia altura."),
                Triple("resumido", "Grande", "Mais detalhe: €/h, €/km, destino e hora de chegada."),
                Triple("completo", "Completo", "Tudo: previsões, próximas viagens e notas."),
            ),
            prefs.cardLevel,
        ) { prefs.cardLevel = it }
        secCard.heading("Onde fica a bola")
        secCard.segmented(listOf("esquerda" to "Esquerda", "centro" to "Centro", "direita" to "Direita"), prefs.dotPosition) { prefs.dotPosition = it }
        secCard.heading("Avisos")
        secCard.toggle("Mostrar o cartão por cima da Uber/Bolt", "Desligado: a app lê e regista, mas não mostra nada.", prefs.overlayEnabled) { prefs.overlayEnabled = it }
        secCard.toggle("Vibrar com o conselho", "Verde: 1 curta · amarelo: 2 curtas · vermelho: 1 longa.", prefs.vibrate) { prefs.vibrate = it }
        secCard.toggle("Som com o conselho", "Um som diferente para cada cor.", prefs.sound) { prefs.sound = it }

        // ---- Posição do cartão
        secPos.note("Por defeito o cartão procura sozinho o sítio livre, por baixo dos botões da Uber e da Bolt. Aqui podes fixar onde fica cada nível, por exemplo por baixo do aviso de rua do Waze, sem tapar a proposta da Uber.")
        secPos.heading("Ver e arrastar")
        secPos.help("Toca em arrastar, abre o Waze, a Uber ou a Bolt e põe o cartão com o dedo onde quiseres: o sítio onde o largas fica guardado para o nível que estás a ver. Cada toque no cartão passa ao nível seguinte (bola, médio, grande, completo).")
        secPos.addView(
            secondary("Arrastar o cartão com o dedo (2 min)") {
                val service = OfferReaderService.instance
                if (service == null) {
                    Toast.makeText(this, "A leitura das propostas está desligada: liga a Acessibilidade.", Toast.LENGTH_LONG).show()
                } else {
                    service.showTest(SampleOffer.view(), adjust = true)
                    moveTaskToBack(true)
                }
            },
            lp(top = 12),
        )
        secPos.addView(
            secondary("Ver por cima da app (25 s)") {
                val service = OfferReaderService.instance
                if (service == null) {
                    Toast.makeText(this, "A leitura das propostas está desligada: liga a Acessibilidade.", Toast.LENGTH_LONG).show()
                } else {
                    service.showTest(SampleOffer.view())
                    moveTaskToBack(true)
                }
            },
            lp(top = 8),
        )
        for ((key, label) in listOf("bola" to "Bola", "compacto" to "Médio", "resumido" to "Grande", "completo" to "Completo")) {
            secPos.heading(label)
            var top = prefs.cardTopDp(key)
            var topBar: SeekBar? = null
            secPos.toggle("Posição automática", "Fica no sítio livre da proposta (por baixo do Recusar da Bolt).", top < 0) { auto ->
                if (auto) {
                    top = -1
                    prefs.setCardTopDp(key, -1)
                } else {
                    top = topBar?.progress ?: 140
                    prefs.setCardTopDp(key, top)
                }
                topBar?.isEnabled = !auto
            }
            topBar = secPos.slider("Distância ao topo", "dp", 0, 700, if (top >= 0) top else 140) { v -> if (top >= 0) { top = v; prefs.setCardTopDp(key, v) } }
            topBar.isEnabled = top >= 0
            if (key == "bola") {
                secPos.help("A bola fica do lado escolhido em \"Onde fica a bola\" (Cartão e sons).")
            } else {
                secPos.slider("Largura", "%", 40, 100, prefs.cardWidthPct(key).coerceIn(40, 100)) { v -> prefs.setCardWidthPct(key, v) }
                secPos.help("94% é o normal (de ponta a ponta). Mais estreito, escolhes o lado:")
                secPos.segmented(listOf("esquerda" to "Esquerda", "centro" to "Centro", "direita" to "Direita"), prefs.cardSide(key)) { prefs.setCardSide(key, it) }
            }
        }
        secPos.save("Voltar tudo ao automático") {
            for (k in listOf("bola", "compacto", "resumido", "completo")) {
                prefs.setCardTopDp(k, -1)
                prefs.setCardWidthPct(k, 94)
                prefs.setCardSide(k, "centro")
            }
            Toast.makeText(this, "Posições automáticas. Abre o grupo outra vez para ver.", Toast.LENGTH_SHORT).show()
        }

        // ---- As tuas regras
        secRules.heading("Mínimos")
        secRules.help("Se uma proposta pagar menos do que isto, fica vermelha (em dia fraco o mínimo desce um pouco e a cor do conselho mantém-se). Deixa vazio ou 0 para não ter mínimo.")
        val minKm = secRules.field("Mínimo por quilómetro", "Conta os km da recolha e da viagem. Por defeito 0,43 €/km. É este que muda com o dia: sobe 25% num dia forte e desce 5% num dia fraco.", "€/km", "0,43", true, euros(prefs.minPerKmCents))
        val minHour = secRules.field("Mínimo por hora", "Conta o tempo da recolha e da viagem. Por defeito 15,00 €/h num dia normal. Quase não muda com o dia: 18 num dia forte e só desce 10% num dia muito fraco. As viagens más são as longas, e baixá-lo é esperar mais.", "€/h", "15,00", true, euros(prefs.minPerHourCents))
        secRules.heading("Uber Exclusivo")
        val exclusiveMin = secRules.field(
            "Aceitar pelo menos", "A Uber pede-te que aceites uma parte das propostas Exclusivo para manteres a categoria. Perto deste valor, o vermelho passa a amarelo e a app diz para aceitar. 0 = desligado.",
            "%", "10", true, prefs.exclusiveMinPct.toString(),
        )
        secRules.heading("Regresso a casa")
        val homeBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = if (prefs.homeReturn) View.VISIBLE else View.GONE }
        val homeAddr = homeBox.field("A tua casa", "Morada ou código postal.", null, "ex. 2840 Seixal", false, prefs.homeAddress)
        val homeFrom = homeBox.field("A partir de que horas", "Antes desta hora, o regresso a casa não conta. Depois, contam os km que a proposta te poupa (ou acrescenta) até casa.", "hh:mm", "15:00", false, prefs.homeFrom)
        secRules.toggle("Contar o regresso a casa", "Liga para as propostas terem em conta o caminho até casa.", prefs.homeReturn) {
            prefs.homeReturn = it
            homeBox.visibility = if (it) View.VISIBLE else View.GONE
        }
        secRules.addView(homeBox)
        secRules.heading("Metas do dia")
        val goal = secRules.field("Objetivo do dia", "O que queres fazer num dia normal. Perto dele (90%), as zonas sem retorno descem um nível. Vazio = desligado.", "€", "150", true, euros(prefs.dailyGoalCents))
        val goalToday = secRules.field(
            "Objetivo só de hoje", "Vale até ao fim do dia; amanhã volta ao de cima. Recebes avisos aos 50%, 80% e 100%. Vazio = usa o de cima.",
            "€", "100", true, if (prefs.goalCents() != prefs.dailyGoalCents) euros(prefs.goalCents()) else "",
        )
        val monthGoal = secRules.field("Objetivo do mês", "O líquido real que queres fazer no mês. Os Ganhos mostram quanto já fizeste. Vazio = desligado.", "€", "2000", true, euros(prefs.monthGoalCents))
        val deadline = secRules.field("Estar em casa às", "Uma proposta que te faça chegar depois desta hora desce um nível e avisa. Vazio = desligado.", "hh:mm", "14:00", false, prefs.homeDeadline)
        secRules.heading("Viagem grande")
        val bigTrip = secRules.field("A partir de", "Acima deste valor o aviso toca um som e uma vibração só dele (mais fortes) e o cartão fica roxo. Vazio = desligado.", "€", "30", true, euros(prefs.bigTripCents))
        secRules.save("Guardar regras") {
            val cents = { e: EditText -> e.text.toString().replace(',', '.').toDoubleOrNull()?.let { Math.round(it * 100).toInt() } ?: 0 }
            prefs.minPerKmCents = cents(minKm)
            prefs.minPerHourCents = cents(minHour)
            prefs.exclusiveMinPct = exclusiveMin.text.toString().trim().toIntOrNull()?.coerceIn(0, 100) ?: 10
            prefs.homeAddress = homeAddr.text.toString().trim()
            prefs.homeFrom = homeFrom.text.toString().trim()
            prefs.dailyGoalCents = cents(goal)
            prefs.goalTodayCents = cents(goalToday)
            prefs.monthGoalCents = cents(monthGoal)
            prefs.homeDeadline = deadline.text.toString().trim()
            prefs.bigTripCents = cents(bigTrip)
            saved("Regras guardadas")
            refresh()
        }

        // ---- Carro, custos e portagens
        secCar.heading("Custo de cada km")
        val cost = secCar.field(
            "Custo por km", "Quanto te custa cada km: energia, desgaste, pneus. É descontado ao ganho de cada proposta. Vazio = usa o valor do modelo (0,15 €/km).",
            "€/km", "0,15", true, if (prefs.costPerKmCents >= 0) String.format("%.2f", prefs.costPerKmCents / 100).replace('.', ',') else "",
        )
        secCar.heading("Carro")
        secCar.help("Só servem para calcular o líquido do dia.")
        val car = Workday.car(this)
        val kwh = secCar.field("Consumo", "Quanta energia gasta o carro em 100 km.", "kWh/100 km", "14", true, String.format("%.1f", car.kwhPer100).replace('.', ','))
        val price = secCar.field("Preço da eletricidade", "Média do que pagas nos carregamentos, com impostos.", "€/kWh", "0,44", true, String.format("%.2f", car.centsPerKwh / 100).replace('.', ','))
        secCar.heading("Portagens")
        secCar.help("Quando o GPS vê que passaste numa ponte, o valor soma-se ao dia sozinho (com o dia de trabalho começado).")
        val sp = getSharedPreferences("driveriq", MODE_PRIVATE)
        val p25 = secCar.field("Ponte 25 de Abril", null, "€", "2,05", true, euros(Tolls.price(this, Tolls.PONTE_25_ABRIL)))
        val pvg = secCar.field("Ponte Vasco da Gama", null, "€", "3,25", true, euros(Tolls.price(this, Tolls.VASCO_DA_GAMA)))
        val dailyToll = secCar.field("Outra portagem fixa por dia", "Uma que pagues todos os dias. Normalmente vazio.", "€", "0,00", true, euros(sp.getInt("dailyToll", 0)))
        secCar.save("Guardar custos, carro e portagens") {
            val num = { e: EditText -> e.text.toString().replace(',', '.').toDoubleOrNull() }
            val cents = { e: EditText -> num(e)?.let { Math.round(it * 100).toInt() } ?: 0 }
            val v = num(cost)
            prefs.costPerKmCents = if (v == null || v < 0 || v > 2) -1.0 else v * 100
            sp.edit().apply {
                num(kwh)?.takeIf { it in 5.0..40.0 }?.let { putFloat("kwhPer100", it.toFloat()) }
                num(price)?.takeIf { it in 0.0..2.0 }?.let { putFloat("centsPerKwh", (it * 100).toFloat()) }
                putInt("dailyToll", cents(dailyToll))
                putInt("toll_" + Tolls.PONTE_25_ABRIL.id, cents(p25))
                putInt("toll_" + Tolls.VASCO_DA_GAMA.id, cents(pvg))
            }.apply()
            saved("Guardado")
            refresh()
        }
        secCar.heading("Outra portagem agora")
        secCar.help("Passaste numa portagem que a app não conhece? Soma-a ao dia (só com o dia de trabalho começado).")
        val extraToll = secCar.field("Valor da portagem", null, "€", "0,00", true)
        secCar.addView(
            secondary("Somar ao dia") {
                val c = extraToll.text.toString().replace(',', '.').toDoubleOrNull()?.let { Math.round(it * 100).toInt() } ?: 0
                if (c > 0 && Workday.isRunning(this)) {
                    Workday.addToll(this, c)
                    saved("Somado ao dia")
                } else {
                    Toast.makeText(this, "Começa o dia na página inicial para somar portagens.", Toast.LENGTH_SHORT).show()
                }
                extraToll.setText("")
                refresh()
            },
            lp(top = 12),
        )

        // ---- Despesas e impostos
        val exp = ExpensePlan.load(this)
        val comma = { v: Double -> String.format("%.1f", v).replace('.', ',') }
        secExp.note("O líquido do dia desconta tudo isto ao que faturas, para veres o que sobra mesmo. São estimativas: muda-as quando souberes os valores certos.")
        secExp.heading("Seguro do carro")
        val insurance = secExp.field("Valor do seguro", "Por agora uma estimativa (perto de 1000 €). Muda quando souberes o valor certo.", "€", "1000", true, euros(exp.insuranceCents))
        var insuranceYear = exp.insurancePerYear
        secExp.segmented(listOf("ano" to "Por ano", "mes" to "Por mês"), if (insuranceYear) "ano" else "mes") { insuranceYear = it == "ano" }
        val workDays = secExp.field("Dias que trabalhas por mês", "Serve para repartir o seguro e as outras despesas pelos dias de trabalho.", "dias", "24", true, exp.workDaysPerMonth.toString())
        secExp.heading("Pneus")
        val tyres = secExp.field("Preço dos 4 pneus", null, "€", "900", true, euros(exp.tyresCents))
        val tyreLife = secExp.field("Duração dos pneus", "Quantos km fazem antes de os trocar. Os teus fazem, no mínimo, 80 000 km.", "km", "80000", true, exp.tyreLifeKm.toString())
        secExp.heading("Desvalorização e limpeza")
        val deprec = secExp.field("Desvalorização do carro", "O que o carro perde de valor por cada km. Vale 28 000 € aos 72 000 km e esperas vender por 23 300 € aos 160 000 km (daqui a uns 15 meses): 5,3 c/km.", "c/km", "5,3", true, comma(exp.depreciationCentsPerKm))
        val cleaning = secExp.field("Limpeza e pequenas reparações", "Lavagens, consumíveis, arranjos pequenos. Uma lavagem de 1 € a cada 1 200 km são 0,08 c/km.", "c/km", "0,08", true, String.format("%.2f", exp.cleaningCentsPerKm).replace('.', ','))
        secExp.heading("Recibos verdes")
        secExp.note("Segurança Social dos independentes: 21,4% sobre 70% do que faturas, ou seja cerca de 15% do faturado, paga por trimestre. No 1.º ano de atividade estás isento. IRS: no regime simplificado só parte do que faturas é tributada; o valor abaixo é uma estimativa do que pôr de lado. IVA: isento até 15 000 € de faturação por ano. Confirma tudo com o teu contabilista.")
        var socialOn = exp.socialSecurity
        secExp.toggle("Pôr de lado a Segurança Social", "Desconta 14,98% do faturado. Desliga durante o 1.º ano de atividade (isento).", socialOn) { socialOn = it }
        val irs = secExp.field("Pôr de lado para o IRS", "Parte do faturado a reservar. Depende do regime e do teu contabilista (no 1.º ano costuma ser pouco). Por defeito 6%.", "%", "6", true, comma(exp.irsPct))
        secExp.heading("Outras despesas")
        secExp.help("Despesas que não estão previstas: lavagens, telemóvel, inspeção, multas, o que for.")
        val others = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val summary = text("", 12.5f, cText).apply {
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(cTile, 12)
        }
        fun periodWord(p: String) = when (p) { "dia" -> "por dia"; "ano" -> "por ano"; else -> "por mês" }
        fun refreshSummary() {
            val p = ExpensePlan.load(this)
            summary.text = "Por dia de trabalho: seguro " + Engine.eur(Math.round(p.insurancePerDayCents)) + " + outras " + Engine.eur(Math.round(p.otherPerDayCents)) +
                ".\nPor km: " + comma(p.wearCentsPerKm) + " c (pneus " + comma(p.tyreCentsPerKm) + " + desvalorização " + comma(p.depreciationCentsPerKm) + " + limpeza " + comma(p.cleaningCentsPerKm) +
                ").\nImpostos: " + comma(p.socialShare * 100) + "% (Segurança Social) + " + comma(p.irsPct) + "% (IRS) do faturado."
        }
        fun renderOthers() {
            others.removeAllViews()
            val list = ExpensePlan.load(this).other
            if (list.isEmpty()) others.addView(text("Ainda sem outras despesas.", 12.5f, cMuted), lp(top = 8))
            list.forEachIndexed { i, o ->
                val words = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(text(o.name, 14f, Color.WHITE, bold = true))
                    addView(text(Engine.eur(o.cents.toLong()) + " " + periodWord(o.period), 12.5f, cMuted))
                }
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                    background = rounded(cInput, 12, cStroke)
                    addView(words, LinearLayout.LayoutParams(0, -2, 1f))
                    addView(text("Remover", 13f, cRed, bold = true).apply {
                        setPadding(dp(8), dp(8), 0, dp(8))
                        setOnClickListener {
                            val p = ExpensePlan.load(this@SettingsActivity)
                            ExpensePlan.save(this@SettingsActivity, p.copy(other = p.other.filterIndexed { j, _ -> j != i }))
                            renderOthers()
                            refreshSummary()
                        }
                    })
                }
                others.addView(row, lp(top = 8))
            }
        }
        secExp.addView(others)
        renderOthers()
        val otherName = secExp.field("Nome da despesa", null, null, "ex. Lavagem", false)
        val otherValue = secExp.field("Valor", null, "€", "0,00", true)
        var otherPeriod = "mes"
        secExp.segmented(listOf("dia" to "Por dia", "mes" to "Por mês", "ano" to "Por ano"), otherPeriod) { otherPeriod = it }
        secExp.addView(
            secondary("Adicionar despesa") {
                val name = otherName.text.toString().trim()
                val cents = otherValue.text.toString().replace(',', '.').toDoubleOrNull()?.let { Math.round(it * 100).toInt() } ?: 0
                if (name.isEmpty() || cents <= 0) {
                    Toast.makeText(this, "Indica o nome e o valor.", Toast.LENGTH_SHORT).show()
                } else {
                    val p = ExpensePlan.load(this)
                    ExpensePlan.save(this, p.copy(other = p.other + OtherExpense(name, cents, otherPeriod)))
                    otherName.setText("")
                    otherValue.setText("")
                    renderOthers()
                    refreshSummary()
                    saved("Despesa adicionada")
                }
            },
            lp(top = 12),
        )
        secExp.heading("Resumo")
        secExp.addView(summary, lp(top = 8))
        refreshSummary()
        secExp.save("Guardar despesas") {
            val num = { e: EditText -> e.text.toString().replace(',', '.').toDoubleOrNull() }
            val cents = { e: EditText -> num(e)?.let { Math.round(it * 100).toInt() } ?: 0 }
            val old = ExpensePlan.load(this)
            ExpensePlan.save(
                this,
                old.copy(
                    insuranceCents = cents(insurance),
                    insurancePerYear = insuranceYear,
                    workDaysPerMonth = (num(workDays)?.toInt() ?: old.workDaysPerMonth).coerceIn(1, 31),
                    tyresCents = cents(tyres),
                    tyreLifeKm = (num(tyreLife)?.toInt() ?: old.tyreLifeKm).coerceAtLeast(1000),
                    depreciationCentsPerKm = (num(deprec) ?: old.depreciationCentsPerKm).coerceIn(0.0, 50.0),
                    cleaningCentsPerKm = (num(cleaning) ?: old.cleaningCentsPerKm).coerceIn(0.0, 50.0),
                    socialSecurity = socialOn,
                    irsPct = (num(irs) ?: old.irsPct).coerceIn(0.0, 60.0),
                ),
            )
            refreshSummary()
            saved("Despesas guardadas")
        }

        // ---- Balanço: trabalho e carro
        val profile = CarStore.load(this)
        secBal.note("Dois sinais no fim da página Ganhos, só para te ajudarem a decidir: cada mês contra o que ganharias noutro trabalho, e o carro contra o dia em que o queres vender. A decisão é sempre tua.")
        secBal.heading("Noutro trabalho")
        val job = secBal.field("Líquido por mês", "O que ganharias, líquido, por mês noutro trabalho. Cada mês da página Ganhos é comparado com este valor. Vazio = sem comparação.", "€", "1400", true, euros(prefs.jobCents))
        secBal.heading("O carro")
        val odo = secBal.field("Quilómetros do carro", "Os do conta-quilómetros. A app soma sozinha os km dos dias de trabalho; se andares com o carro sem trabalhar, corrige aqui.", "km", "72000", true, Math.round(profile.odometerKm).toString())
        val buy = secBal.field("Valor do carro agora", "O que o carro vale hoje no mercado, aos km da linha de baixo. Só conta o que vem daqui para a frente: confirma num site de usados.", "€", "28000", true, euros(profile.buyPriceCents))
        val buyKm = secBal.field("Km a que vale esse valor", "Os km do carro nesse momento.", "km", "72000", true, profile.buyKm.toString())
        val sell = secBal.field("Valor esperado de venda", "O preço por que contas vender nos km da linha de baixo. Mais depressa chegares lá, mais vale (carro mais novo).", "€", "23300", true, euros(profile.sellValueCents))
        val sellKm = secBal.field("Vender aos", "Os km em que contas vender, por exemplo o fim da garantia (confirma o do teu modelo).", "km", "160000", true, profile.sellKm.toString())
        val balSummary = text("", 12.5f, cText).apply {
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(cTile, 12)
        }
        fun refreshBal(p: CarProfile) {
            balSummary.text = "Desvalorização: " + comma(p.depreciationCentsPerKm) + " c/km.\nValor estimado hoje: " + Engine.eur(p.valueNowCents.toLong()) + ".\n" + Balance.carAdvice(p).text
        }
        secBal.addView(balSummary, lp(top = 16))
        refreshBal(profile)
        secBal.save("Guardar balanço") {
            val num = { e: EditText -> e.text.toString().replace(',', '.').toDoubleOrNull() }
            val cents = { e: EditText -> num(e)?.let { Math.round(it * 100).toInt() } ?: 0 }
            val old = CarStore.load(this)
            val bk = num(buyKm)?.toInt() ?: old.buyKm
            val sk = num(sellKm)?.toInt() ?: old.sellKm
            if (sk <= bk) {
                Toast.makeText(this, "A venda tem de ser a mais km do que a compra.", Toast.LENGTH_SHORT).show()
                return@save
            }
            val p = CarProfile(num(odo) ?: old.odometerKm, cents(buy), bk, cents(sell), sk)
            CarStore.save(this, p)
            prefs.jobCents = cents(job)
            // The depreciation of the expenses follows the car.
            getSharedPreferences("driveriq", MODE_PRIVATE).edit().putFloat("deprec", p.depreciationCentsPerKm.toFloat()).apply()
            deprec.setText(comma(p.depreciationCentsPerKm))
            refreshBal(p)
            refreshSummary()
            saved("Balanço guardado")
        }

        // ---- Dia e avisos
        secDay.heading("Conselho do dia")
        val planTime = secDay.field("Hora do aviso", "A app envia-te uma notificação com o conselho do dia a esta hora.", "hh:mm", "06:00", false, prefs.planTime)
        secDay.save("Guardar a hora") {
            prefs.planTime = planTime.text.toString().trim()
            DayPlan.schedule(this)
            saved("Hora guardada")
        }
        secDay.heading("GPS e zona melhor")
        secDay.toggle(
            "Ligar o GPS sozinho", "Quando abres a Uber ou a Bolt. Desliga 20 min depois de as fecharem. Sem o dia de trabalho começado, não conta km nem portagens.",
            prefs.autoGps,
        ) { prefs.autoGps = it }
        secDay.toggle(
            "Avisar de uma zona melhor", "Depois de 5 min parado, sem proposta: se outra freguesia a menos de 10 min render pelo menos 2 € mais na hora seguinte, a app diz-te. Usa o GPS.",
            prefs.idleAdvice,
        ) { prefs.idleAdvice = it }
        secDay.heading("O dia de hoje")
        secDay.help("Automático compara as propostas da última hora com o teu normal a esta hora (aprende em cerca de 3 dias). Num dia fraco as esperas contam mais e uma viagem longa bem paga passa mais facilmente a verde. Deixa em Automático, a não ser que o dia seja fora do normal.")
        val dayNow = text("", 13.5f, cAccent, bold = true)
        secDay.segmented(listOf("auto" to "Automático", "fraco" to "Fraco", "normal" to "Normal", "forte" to "Forte"), prefs.dayMode) { mode ->
            prefs.dayMode = mode
            bg.execute { DayMeter.today(this, mode).let { d -> runOnUiThread { dayNow.text = "${d.label} · ${d.detail}" } } }
        }
        secDay.addView(dayNow, lp(top = 10))
        bg.execute { DayMeter.today(this, prefs.dayMode).let { d -> runOnUiThread { dayNow.text = "${d.label} · ${d.detail}" } } }

        // ---- Moradas
        secAddr.toggle(
            "Procurar moradas desconhecidas na internet",
            "Só quando a rua não está no modelo. O serviço de moradas do telemóvel (normalmente a Google) recebe o texto da morada da proposta, sem valores nem nomes, e a resposta fica guardada no telemóvel. Desligado: só se usa o concelho.",
            prefs.geocoder,
        ) { prefs.geocoder = it }

        // ---- Permissões e leitura
        secPerm.help("Faz estes passos pela ordem, só uma vez.")
        secPerm.action("1 · Ativar a leitura das propostas", "Acessibilidade: liga o serviço \"DriverIQ — leitura das propostas\".") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        secPerm.action("2 · Permitir a localização", "Para a app saber onde estás: \"Enquanto a app está em uso\", com precisão.") {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 1)
        }
        secPerm.action("3 · Bateria sem restrições", "Para o Android não fechar a app a meio do turno.") { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        secPerm.action("4 · Definições da app", "Arranque automático, notificações e \"pausar atividade\" (tem de estar desligado).") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName")))
        }
        secPerm.heading("Captura de ecrãs")
        secPerm.toggle(
            "Modo de captura", "Guarda o texto completo dos ecrãs das propostas, para afinar a leitura. Pode incluir nomes de passageiros: fica só no telemóvel e vem para o teu PC na atualização semanal.",
            prefs.captureMode,
        ) { prefs.captureMode = it; refresh() }

        // ---- Ferramentas
        secTools.heading("Onde rende mais agora")
        secTools.help("As zonas que mais rendem nas próximas 2 horas, para a hora e o dia de agora.")
        val ranking = text("", 13.5f)
        secTools.addView(
            secondary("Calcular para esta hora") {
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
            },
            lp(top = 12),
        )
        secTools.addView(ranking, lp(top = 10))

        secTools.heading("Testar uma proposta")
        secTools.help("Escreve os dados de uma proposta (como a Uber ou a Bolt os mostram) e vê o cartão que a app mostraria.")
        val value = secTools.field("Valor da proposta", "O que recebes, já com a taxa tirada.", "€", "7,50", true)
        val (pickupMin, pickupKm) = secTools.pair("Até à recolha", "Quanto demoras a chegar ao passageiro: \"5 min (1,5 km) de distância\".", "min", "5", "km", "1,5")
        val (tripMin, tripKm) = secTools.pair("A viagem", "Do passageiro ao destino: \"20 min (8 km)\".", "min", "20", "km", "8")
        val dest = secTools.field("Destino", "Morada completa ou só a localidade.", null, "ex. Sintra", false)
        val here = secTools.field("Onde estás (opcional)", "Vazio: a app usa o GPS.", null, "ex. 1600-226 Lisboa", false)
        result = text("", 13.5f, cAmber)
        preview = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        secTools.save("Calcular") {
            val n = { e: EditText -> e.text.toString().replace(',', '.').toDoubleOrNull() }
            val cents = n(value)?.let { Math.round(it * 100).toInt() }
            if (cents == null || cents <= 0) {
                result.text = "Indica o valor da proposta."
                return@save
            }
            val offer = ParsedOffer("teste", cents, n(pickupMin), n(pickupKm), n(tripMin), n(tripKm), here.text.toString().ifBlank { null }?.let { if (it.contains(',')) it else "x, $it" }, dest.text.toString().let { if (it.contains(',')) it else "x, $it" })
            result.text = "A calcular…"
            bg.execute {
                val v = Engine.advise(this, offer)
                runOnUiThread {
                    preview.removeAllViews()
                    result.text = if (v == null) Engine.loadError ?: "Sem modelo." else ""
                    // The same card the driver sees over Uber/Bolt.
                    lastTest = v
                    v?.let { showPreview(it, step = mapOf("bola" to 0, "compacto" to 1, "resumido" to 2, "completo" to 3).getOrElse(prefs.cardLevel) { 1 }) }
                }
            }
        }
        secTools.addView(
            secondary("Mostrar por cima da Uber/Bolt (25 s)") {
                val v = lastTest
                val service = OfferReaderService.instance
                when {
                    v == null -> result.text = "Primeiro toca em Calcular."
                    service == null -> result.text = "A leitura das propostas está desligada: liga a Acessibilidade."
                    else -> {
                        service.showTest(v)
                        moveTaskToBack(true) // to the home screen: open the Uber or the Bolt, the card stays on top for 25 s
                    }
                }
            },
            lp(top = 10),
        )
        secTools.addView(result, lp(top = 8))
        secTools.addView(preview, lp(top = 8))
        secTools.heading("Notas")
        secTools.help("• O conselho compara aceitar (receber esta viagem e continuar a partir do destino) com recusar (continuar onde estás), durante a viagem mais 1 hora depois de chegares, descontando o custo dos km.\n• É uma estimativa com base no que te aconteceu antes, não uma certeza.\n• A leitura das propostas é provisória até termos exemplos reais (modo de captura).")

        return root
    }

    private fun setScreen(root: LinearLayout) {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B0F17"))
            isFillViewport = true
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

    /**
     * The card as the driver sees it over the Uber/Bolt, at the level [step] (0 = dot, 1 = medium, 2 = large, 3 = complete). The four
     * levels are buttons above it, so the dot (the smallest) can be seen before any real trip; a tap on the card goes one level further.
     */
    internal fun showPreview(v: AdviceView, step: Int) {
        preview.removeAllViews()
        preview.segmented(listOf("0" to "Bola", "1" to "Médio", "2" to "Grande", "3" to "Completo"), step.toString()) { showPreview(v, it.toInt()) }
        val card = AdviceCard(this, 0)
        val shown = when (step) {
            0 -> card.buildDot(v) { showPreview(v, 1) }
            1 -> card.buildCompact(v) { showPreview(v, 2) }
            2 -> card.build(v, false) { showPreview(v, 3) }
            else -> card.build(v, true) { showPreview(v, 0) }
        }
        val side = when (prefs.dotPosition) {
            "esquerda" -> Gravity.START
            "direita" -> Gravity.END
            else -> Gravity.CENTER_HORIZONTAL
        }
        // The dot is small: it sits where the driver chose; the others take the whole width.
        preview.addView(shown, LinearLayout.LayoutParams(if (step == 0) -2 else -1, -2).apply { topMargin = dp(12); gravity = side })
        preview.addView(text(if (step == 0) "A bola mostra só a cor do conselho e fica " + (when (prefs.dotPosition) { "esquerda" -> "à esquerda"; "direita" -> "à direita"; else -> "ao centro" }) + ". Toca nela para veres o nível seguinte." else "Toca no cartão para passares ao nível seguinte.", 12f, cMuted), lp(top = 8))
    }

    /** One line of the state: a coloured dot (✅ green, ⚠️ amber, ❌ red) and its words. */
    private fun statusRow(line: String): View {
        val (color, words) = when {
            line.startsWith("✅") -> cAccent to line.removePrefix("✅")
            line.startsWith("⚠") -> cAmber to line.removePrefix("⚠")
            line.startsWith("❌") -> cRed to line.removePrefix("❌")
            else -> cHint to line
        }
        val dot = View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) } }
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(dot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { topMargin = dp(7); rightMargin = dp(10) })
            addView(text(words.trimStart('️', ' '), 13.5f, if (color == cHint) cMuted else cText), LinearLayout.LayoutParams(0, -2, 1f))
        }
    }

    private fun refresh() {
        bg.execute {
            val m = Engine.model(this)
            val captures = File(getExternalFilesDir(null), "captures").listFiles()?.sumOf { f -> f.readLines().size } ?: 0
            val lines = mutableListOf<String>()
            lines += if (OfferReaderService.instance != null) "✅ Leitura das propostas ativa" else "❌ Leitura das propostas desligada (passo 1 em Permissões)"
            lines += if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) "✅ Localização permitida" else "⚠️ Sem localização (usa a morada de recolha)"
            lines += m?.let { "✅ Modelo: ${it.after.size} fins de viagem de ${it.trips} viagens (gerado ${it.generatedAt.take(10)})" } ?: "❌ ${Engine.loadError}"
            lines += ReadHealth.checks(this@SettingsActivity, m)
            m?.let { lines += "Moradas: ${it.places.size} códigos postais · ${it.streetTable.size} ruas no modelo" }
            lines += "Capturas guardadas: $captures"
            lines += Engine.timings(this@SettingsActivity)?.let { (med, p90) -> "Tempo até ao cartão: $med ms (9 em 10 até $p90 ms)" } ?: "Tempo até ao cartão: ainda sem propostas"
            lines += Engine.phases(this@SettingsActivity)?.let { (read, advise, total) -> "Por fases (mediana): ler o ecrã $read ms · calcular $advise ms · total $total ms" } ?: "Por fases: ainda sem propostas"
            runOnUiThread {
                status.removeAllViews()
                lines.flatMap { it.lines() }.filter { it.isNotBlank() }.forEach { status.addView(statusRow(it), lp(top = 3)) }
            }
        }
    }
}
