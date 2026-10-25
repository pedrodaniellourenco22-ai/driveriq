package pt.driveriq.advisor

import java.time.LocalTime

/** An example offer with its advice, to show the card where it will sit (the settings "ver por cima" and "arrastar"). */
object SampleOffer {
    private fun forecast(netCents: Int) = Forecast(0, 0, 0, 0, 0.0, netCents.toLong(), 0.4, 0.7, 0.1, 10.0, emptyList(), null, Evidence("rua", 20))

    fun view(): AdviceView = AdviceView(
        offer = ParsedOffer("uber", 1250, 5.0, 1.5, 20.0, 8.0, null, "Rua Exemplo 1, Sintra"),
        advice = Advice("verde", forecast(1600), forecast(1000), false),
        destination = null,
        current = null,
        costPerKmCents = 15.0,
        offerMin = 25.0,
        arrival = LocalTime.of(10, 0),
    )
}
