package pt.driveriq.advisor

/**
 * Well-known places that offers name without a postal code ("Terminal 1 - Partidas - Kiss&Fly, Aeroporto de
 * Lisboa (LIS)"): they get their real point, so the advisor looks at what happened after the driver's past
 * drop-offs there (within 1 km), not at the average of the whole municipality. The airport is the one
 * that matters most: after it, 16% of the driver's past drop-offs got a trip within 10 minutes and 53% waited
 * more than 30 (Lisbon as a whole: 41% and 15%).
 */
object KnownPlaces {
    data class Spot(val name: String, val pattern: Regex, val lat: Double, val lng: Double)

    val all = listOf(
        Spot("Aeroporto de Lisboa", Regex("""aeroporto\s+(de\s+)?lisboa|aeroporto\s+humberto\s+delgado|lisbon\s+airport""", RegexOption.IGNORE_CASE), 38.7742, -9.1342),
    )

    fun find(address: String?): Spot? = if (address.isNullOrBlank()) null else all.firstOrNull { it.pattern.containsMatchIn(address) }
}
