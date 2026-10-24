package pt.driveriq.advisor

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** One block of the cheat sheet: a title and short lines. */
data class HelpSection(val icon: String, val title: String, val lines: List<String>)

/** What the cheat sheet says: how the app works, in the order the driver meets it. Kept as data so it can be checked and drawn in tests. */
object HelpContent {
    val sections: List<HelpSection> = listOf(
        HelpSection("👀", "O essencial", listOf(
            "A app só LÊ o ecrã da Uber e da Bolt e mostra um cartão por cima. Não toca, não aceita, não recusa: decides sempre tu.",
            "Compara o que ganhas se aceitares com o que ganhas se ficares à espera, usando o teu próprio histórico.",
        )),
        HelpSection("🚦", "As cores", listOf(
            "🟢 Verde: aceitar rende mais do que ficar à espera.",
            "🟡 Amarelo: quase igual; escolhe tu.",
            "🔴 Vermelho: ficar rende mais, ou a viagem paga abaixo dos teus mínimos.",
            "🟣 Roxo: viagem grande (a partir do valor que definires), com som e vibração próprios.",
            "O número (+2,40 €) é o quanto a mais (ou a menos) deves ganhar nas próximas horas face a ficar parado.",
        )),
        HelpSection("🔘", "Bola, médio e completo", listOf(
            "Bola: só a cor, a mais pequena. Médio: valor, €/h, €/km, destino e uma nota. Completo: todos os números.",
            "Toca no cartão para passar ao seguinte. O tamanho de partida escolhe-se em Definições.",
            "O cartão fica abaixo do Recusar da Bolt e acima da folha da proposta; nunca os tapa.",
        )),
        HelpSection("🔎", "As notas do cartão", listOf(
            "⏸ Esperar (branco) / ▶ Avançar (azul): só informativo. Compara esta proposta com as últimas das duas apps (3 a 20 min).",
            "Trânsito X% mais lento: os minutos por km desta viagem contra o normal a esta hora.",
            "⚠ Sem retorno: nesse destino, pelo menos 25% das vezes ficaste mais de 30 min parado.",
            "Pouco histórico / Ida e volta: o destino quase não aparece no teu histórico; o cartão conta a volta vazia.",
            "Abaixo do mínimo: paga menos de 0,43 €/km ou 15,00 €/h (o €/km ajusta-se ao dia; o €/h quase não). Regresso a casa: conta os km até casa.",
            "Dia fraco / forte: lido pelas propostas por hora, face ao normal. Num dia forte o mínimo por km sobe 25% (até 50% se as apps pagarem muito bem: 0,65 €/km). Num dia fraco desce 5% (15% se for muito fraco, com esperas a dobrar) e as esperas contam mais. O mínimo por hora (15 €/h) sobe a 18 num dia forte e só desce 10% num dia muito fraco.",
            "Histórico curto: um destino longe com 15 a 19 viagens tuas pode ser verde, mas só com um ganho bem maior.",
        )),
        HelpSection("🧮", "Como decide", listOf(
            "Procura no teu histórico fins de viagem parecidos com o destino (a rua, a freguesia, o código postal…), na mesma hora e dia da semana.",
            "Simula as próximas horas 1000 a 3000 vezes, a aceitar e a recusar: esperas, o que vem depois, km e custo (15 c/km) e portagens.",
            "É uma previsão, não uma certeza. Uma diferença pequena (menos de 1,50 €, ou 10% do valor de ficar) conta como empate: amarelo.",
        )),
        HelpSection("⭐", "Uber Exclusivo", listOf(
            "Para manter a categoria tens de aceitar uma parte das propostas Exclusivo (10 em 100). A app conta as últimas 100.",
            "Perto do mínimo, aparece a etiqueta cor-de-rosa ⭐ ACEITA · categoria (e uma estrela na bola), e um vermelho passa a amarelo. É só um aviso: se não aceitares, a app continua a funcionar igual. Muda o mínimo em Definições.",
        )),
        HelpSection("🅿️", "Parado: zona melhor", listOf(
            "Depois de 5 min parado, sem proposta, se outra freguesia a menos de 10 min render 2 € ou mais, aparece um cartão com o mapa.",
            "Volta de 5 em 5 min enquanto estiveres parado. Desaparece no instante em que chega uma proposta.",
            "Precisa do GPS, que se liga sozinho quando abres a Uber ou a Bolt.",
        )),
        HelpSection("📍", "Moradas", listOf(
            "Por ordem: código postal → rua na tabela (freguesia ou freguesias) → serviço de moradas do telemóvel (pode desligar-se) → só o concelho.",
            "Quando a rua existe em várias freguesias, o comprimento da viagem elimina as que ficam longe.",
        )),
        HelpSection("🗂", "Os separadores", listOf(
            "Início: ligar a leitura e o dia de trabalho. Conselho: onde estar ao longo do dia, no mapa. Ganhos: por semana e por mês, já com todas as despesas e os impostos descontados (líquido real). No fim dos Ganhos, o Balanço compara cada mês com o que ganharias noutro trabalho e diz quantos km faltam para vender o carro. Propostas: o registo e se foi boa ou má escolha.",
            "Ganhos: histórico por dia, semana e mês. Definições: grupos que abrem com um toque (Cartão, Regras, Carro, Dia e avisos, Moradas, Permissões, Ferramentas, Ajuda) e o Estado.",
        )),
        HelpSection("🚗", "Dia de trabalho", listOf(
            "O botão «Começar o dia» conta km e portagens e calcula o líquido. O aviso de zona melhor funciona mesmo sem ele.",
        )),
        HelpSection("🛠", "Se algo não funciona", listOf(
            "Definições → Estado: ✅ está bem, ⚠️ precisa de ti (acessibilidade, localização, bateria, modelo antigo).",
            "«A Uber mudou o ecrã?»: a app viu propostas que não consegue ler. Avisa-me, para eu ajustar a leitura.",
            "Modelo com mais de 14 dias: no PC corre o atualizar.sh com o telemóvel ligado por USB.",
        )),
        HelpSection("⚖️", "Limites", listOf(
            "A app não vê o que outros motoristas fazem nem sabe qual será a próxima proposta: diz o provável.",
            "Aprende com o teu histórico; precisa de semanas de uso para melhorar as sugestões de esperar e avançar.",
        )),
    )
}

/** The cheat sheet screen: everything about how the app works, in cards, to look things up. */
class HelpActivity : Activity() {
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Cábula"
        setContentView(build(this))
    }

    companion object {
        /** The screen's content, also used for the pictures in the tests. */
        fun build(context: Context): View {
            val dp = { v: Int -> (v * context.resources.displayMetrics.density).toInt() }
            fun text(t: String, sp: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
                text = t
                textSize = sp
                setTextColor(color)
                if (bold) setTypeface(typeface, Typeface.BOLD)
            }
            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(24), dp(14), dp(24))
                addView(text("Cábula · como a DriverIQ funciona", 20f, Color.WHITE, true))
                addView(text("Tudo o que a app faz, por ordem. Toca no que quiseres rever.", 13f, Color.parseColor("#9CA3AF")), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4); bottomMargin = dp(12) })
            }
            for (s in HelpContent.sections) {
                val body = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    for (l in s.lines) addView(text(l, 14f, Color.parseColor("#D1D5DB")), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
                }
                val card = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), dp(12), dp(14), dp(14))
                    background = GradientDrawable().apply { setColor(Color.parseColor("#1C1F26")); cornerRadius = dp(14).toFloat(); setStroke(dp(1), Color.parseColor("#2E333D")) }
                    addView(text("${s.icon}  ${s.title}", 16f, Color.parseColor("#4ADE80"), true))
                    addView(body)
                    // A tap folds and unfolds the card.
                    setOnClickListener { body.visibility = if (body.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
                }
                col.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
            }
            return ScrollView(context).apply {
                setBackgroundColor(Color.parseColor("#0F1115"))
                addView(col)
            }
        }
    }
}
