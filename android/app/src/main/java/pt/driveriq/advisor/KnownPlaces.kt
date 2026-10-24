package pt.driveriq.advisor

/**
 * Well-known places that offers name without a postal code ("Terminal 1 - Partidas - Kiss&Fly, Aeroporto de
 * Lisboa (LIS)"): they get their real point, so the advisor looks at what happened after the driver's past
 * drop-offs there, not at the average of the whole municipality. The airport is the one that matters most:
 * after Terminal 1, 12% of the driver's past drop-offs got a trip within 10 minutes (next hour: 8.55 € gross);
 * after Terminal 2, 0% (7.45 €); Lisbon as a whole: 41% (10 €).
 */
object KnownPlaces {
    /** [radiusKm]: how far around the point the past drop-offs count (the two terminals are 0.9 km apart: each its own). */
    data class Spot(val name: String, val pattern: Regex, val lat: Double, val lng: Double, val radiusKm: Double)

    private const val AIRPORT = """aeroporto\s+(de\s+)?lisboa|aeroporto\s+humberto\s+delgado|lisbon\s+airport|\(LIS\)"""

    // The points are the means of the GPS points of the driver's own drop-offs at each terminal (19 and 7 trips). Terminal 2 first:
    // an address that names it also names the airport.
    val all = listOf(
        Spot("Aeroporto de Lisboa, Terminal 2", Regex("""(?=.*terminal\s*2)(?=.*($AIRPORT))""", setOf(RegexOption.IGNORE_CASE)), 38.76355, -9.13721, 0.35),
        Spot("Aeroporto de Lisboa, Terminal 1", Regex("""(?=.*terminal\s*1)(?=.*($AIRPORT))""", setOf(RegexOption.IGNORE_CASE)), 38.76827, -9.12918, 0.35),
        // The airport without a terminal: between the two.
        Spot("Aeroporto de Lisboa", Regex(AIRPORT, RegexOption.IGNORE_CASE), 38.76591, -9.13320, 1.0),
    )

    fun find(address: String?): Spot? = if (address.isNullOrBlank()) null else all.firstOrNull { it.pattern.containsMatchIn(address) }
}
