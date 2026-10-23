# DriverIQ — Conselheiro de propostas (visão do produto)

Decidido com o product owner a 23/10/2026. Esta passa a ser a funcionalidade central do DriverIQ.
Custos e €/km já são cobertos por apps como a GigU; o DriverIQ diferencia-se pelo **depois da viagem**.

## A pergunta que responde

> "Recebi esta proposta. Se a aceitar, vou acabar em X. Quanto tempo vou esperar lá pela próxima
> viagem, e quantos km vou fazer sem passageiro até ela? Contando com isso, compensa?"

## Como decide

Para uma proposta com valor `V`, tempo até à recolha `t_recolha`, duração da viagem `t_viagem` e destino `D`:

- `espera(D, hora, dia)` — tempo esperado no destino até à próxima viagem (aprendido do histórico).
- `vazio(D, hora, dia)` — km e tempo esperados sem passageiro até à próxima recolha (aprendido do histórico).
- **€/hora efetivo** = `V / (t_recolha + t_viagem + espera + t_vazio)`.
- Compara com a referência do motorista (a sua média recente ou um objetivo que define) e mostra
  **Verde / Amarelo / Vermelho**, com o motivo numa frase ("Destino fraco a esta hora: ~25 min de espera").

## De onde vêm os dados (sem inventar)

| Dado | Fonte |
|---|---|
| Proposta (valor, recolha, destino, km, minutos) | Leitura do ecrã da app Uber/Bolt no Android (só leitura) |
| Fim de cada viagem (local e hora) | Leitura do ecrã + GPS |
| Próxima recolha (local e hora) | Leitura do ecrã + GPS |
| Espera e km vazios por zona/hora | **Calculados** do histórico: fim da viagem N → início da viagem N+1 |
| Histórico inicial | Exportação de dados pessoais (RGPD) da Uber e da Bolt, a confirmar o conteúdo |

- Sem dados suficientes para uma zona e hora, o conselho é **"Sem dados suficientes"**, nunca um palpite
  apresentado como facto. Mostra sempre o tamanho da amostra.
- Os valores aprendidos são estimativas e são sempre apresentados como tal.

## Restrições

- A app **nunca aceita nem recusa** propostas: só mostra um aviso sobreposto. A decisão é do motorista.
- A janela de decisão é curta: o conselho tem de aparecer em menos de 1–2 segundos e ser legível num relance.
- Requer a app Android instalada (leitura de ecrã, sobreposição e GPS em segundo plano).

## Ordem de construção

1. App Android base: turno, GPS em segundo plano, leitura do ecrã e registo automático das viagens.
2. Registo da espera e dos km vazios entre viagens, por zona e hora.
3. Arranque com o histórico (exportação RGPD ou ecrãs de histórico).
4. Modelo de espera/vazio por zona, hora e dia, com confiança.
5. Sobreposição com o conselho no momento da proposta.
6. Mais tarde: dados agregados e anónimos de vários motoristas, para zonas onde um só motorista tem pouca amostra.
