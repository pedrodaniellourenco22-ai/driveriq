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

### Refinamento (23/10/2026): probabilidade de ganho nas próximas 2 horas

Em vez de um €/hora médio, o conselho principal é uma **previsão de ganho num horizonte (por omissão 2 h)**:

- Para a zona de destino, a hora e o tipo de dia, o histórico dá distribuições de: espera até à próxima
  viagem, valor dessa viagem, duração e destino seguinte.
- **Simulação (Monte Carlo):** encadear muitas vezes esperas e viagens sorteadas dessas distribuições a partir
  do destino, até completar o horizonte. Resultado: intervalo provável de ganho (ex. percentis 25–75) e
  probabilidade de atingir um valor ("≈ 7 em 10 de apanhar viagem em < 10 min, normalmente 8–14 €").
- Simular também o cenário **recusar e ficar onde estou**, e mostrar os dois lado a lado.
- **Pouca amostra:** agrupar zonas (concelho/bairro) e faixas horárias, aproximar à média da cidade quando
  a amostra é pequena, mostrar sempre o número de viagens usado, e responder "Sem dados" quando não há base.
- O modelo só conhece zonas onde o motorista já trabalhou; dados agregados e anónimos de vários motoristas
  resolvem isto numa fase posterior.

### Sazonalidade

- Cada viagem é marcada com a **época**: verão (julho–meados de setembro), período escolar, Natal/Ano Novo
  (mais tarde: Páscoa e grandes eventos).
- A simulação dá **mais peso a viagens da mesma época** do momento da proposta.
- Sem dados da época atual, usa o restante histórico e **avisa** ("baseado em dados fora do verão").
- Aprender o verão exige histórico de um verão: por isso a recolha vai até ao início do histórico disponível,
  complementada pela exportação RGPD.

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
