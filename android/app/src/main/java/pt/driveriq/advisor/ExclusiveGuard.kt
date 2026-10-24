package pt.driveriq.advisor

/**
 * Uber keeps the driver's category (Comfort) only if a minimum share of the "Exclusivo" offers is accepted (the driver says about 10 in
 * 100). This counts the last [WINDOW] Exclusivo offers whose outcome is known and tells when declining one more would be risky.
 * The count starts when the app begins to log the tag, and the exact rule of the platform is the driver's to set (minimum % in Settings).
 */
data class ExclusiveGuard(val offered: Int, val accepted: Int, val minPct: Int) {
    val ratePct: Double get() = if (offered == 0) 0.0 else accepted * 100.0 / offered

    /** Fewest offers needed before the rate means anything. */
    val enough: Boolean get() = offered >= MIN_OFFERS

    /**
     * Declining this one is risky when, even with it accepted, the share is within [BUFFER_PCT] points of the minimum: the driver
     * is told to accept, and a red verdict is lifted to amber. With too few offers counted, the guard only informs.
     */
    val risky: Boolean get() = enough && ratePct < minPct + BUFFER_PCT

    /** The driver's own words for the note on the card. */
    fun note(): String = "Exclusivo: aceitaste $accepted de $offered (${"%.0f".format(ratePct)}%, mín. $minPct%)"

    companion object {
        const val WINDOW = 100
        const val MIN_OFFERS = 20
        const val BUFFER_PCT = 3.0

        /** From the offers log: the last [WINDOW] Uber Exclusivo offers with a known outcome. */
        fun of(decisions: List<Decision>, minPct: Int): ExclusiveGuard {
            val last = decisions.filter { it.exclusive && it.outcome != null }.sortedBy { it.at }.takeLast(WINDOW)
            return ExclusiveGuard(last.size, last.count { it.outcome == "aceite" }, minPct)
        }
    }
}
