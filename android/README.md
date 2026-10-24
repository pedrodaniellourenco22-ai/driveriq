# DriverIQ Android — conselheiro de propostas

App Android (Kotlin, sem bibliotecas extra) que **lê** a proposta da Uber Driver / Bolt Driver e mostra
um cartão por cima: 🟢 compensa · 🟡 no limite · 🔴 não compensa, com o ganho provável nas próximas
2 horas se aceitar vs. se recusar, já descontando o custo dos km.

- **Só leitura.** O serviço de acessibilidade não faz gestos nem ações: não aceita, não recusa, não toca.
- **Sem internet para o cálculo.** O modelo (o teu histórico) vem do PC num ficheiro. A internet só é usada
  pelo geocoder do telemóvel (Google recebe o texto da morada) quando a rua não está na tabela do modelo; a
  resposta fica guardada no telemóvel (`geocoder-cache.json`) e há um interruptor nas definições para o desligar.
- **Onde fica uma morada** (`Engine.locateOffline`, por esta ordem): sítio conhecido (terminais do aeroporto) →
  código postal da morada (ponto e freguesia) → rua na tabela do modelo (`StreetTable`: a freguesia, ou o
  conjunto de freguesias onde a rua existe, e os troços por número de porta) → só o concelho. Quando a rua está em
  várias freguesias, o comprimento da viagem corta as que ficam longe de mais (`narrowByTrip`) e o histórico de
  todas as que sobram forma o grupo de comparação (nível `freguesias`). A freguesia de um ponto (GPS, geocoder)
  vem dos contornos do modelo (`ParishLookup`). Cada proposta guarda no registo como foi colocada (`loc`).
- **O motor é uma cópia exata** de `domain/advisor/simulate.ts`: `AdvisorGoldenTest` compara com resultados
  gerados por `scripts/advisor-golden.ts`. Se mudar o motor em TypeScript, gere de novo os resultados e
  ajuste o Kotlin.

## Compilar (no PC)

Ferramentas em `DriverIQ/.toolchain` (JDK 17, Android SDK 35, Gradle 8.9):

```bash
export JAVA_HOME="C:/Users/isabe/Desktop/Video/DriverIQ/.toolchain/jdk"
./gradlew testDebugUnitTest assembleDebug
```

O APK fica em `app/build/outputs/apk/debug/app-debug.apk`.

## Instalar e copiar o modelo (telemóvel ligado por USB)

```bash
# 1) modelo a partir da base de dados local (dados pessoais: fica fora do git)
npx tsx --require dotenv/config scripts/export-advisor-model.ts --email <email> --out ../data/advisor-model.json
# 2) instalar a app e copiar o modelo
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb push ../data/advisor-model.json /sdcard/Android/data/pt.driveriq.advisor/files/advisor-model.json
```

No telemóvel: abrir **DriverIQ** → "Ativar a leitura das propostas" → Acessibilidade → DriverIQ → ligar.
Depois "Permitir localização".

## Modo de captura

Ligado por defeito: cada ecrã da Uber/Bolt que pareça uma proposta é guardado em
`/sdcard/Android/data/pt.driveriq.advisor/files/captures/capturas-AAAA-MM-DD.jsonl`.
Para afinar a leitura com exemplos reais:

```bash
adb pull /sdcard/Android/data/pt.driveriq.advisor/files/captures ../data/captures
```

As regras de leitura (`OfferParser.kt`) são provisórias até termos essas capturas.
