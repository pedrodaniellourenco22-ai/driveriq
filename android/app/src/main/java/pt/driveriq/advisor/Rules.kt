package pt.driveriq.advisor

import kotlin.math.abs

/** The driver's own rules, set in the app. Amounts in cents. */
data class DriverRules(
    /** Minimums; 0 turns a minimum off. Defaults: the driver's 10% worst trips (0,43 €/km, 12,80 €/h). */
    val minPerKmCents: Int = 43,
    val minPerHourCents: Int = 1280,
    /** Home and the time from which offers are judged as the way home ("18:30"); null = off. */
    val home: Engine.Located? = null,
    val homeFromMinute: Int? = null,
    /** Earnings goal for the day; 0 = off. */
    val dailyGoalCents: Int = 0,
)

/** A short remark shown on the card. [warn] ones are drawn in red/amber. */
data class Note(val text: String, val warn: Boolean)

/** The engine's verdict after the driver's rules, with the remarks that explain the changes. */
data class Verdict(val light: String, val gainCents: Long, val notes: List<Note>)

/**
 * Applies the driver's rules on top of the advisor's comparison:
 * - minimums: below the €/km or €/h minimum the offer turns red, except on a slow day (only a note);
 * - way home: after the chosen time, the empty km saved (or added) on the way home count, at the cost per km;
 * - daily goal: once 90% of it is made, a destination where one often gets stuck drops one level;
 * - dynamic pricing: noted when the offer shows it.
 */
object Rules {
    /** Road distance from a straight line (Lisbon streets and bridges). */
    const val ROAD_FACTOR = 1.3
    private const val MARGIN_CENTS = 200

    private fun lower(light: String) = when (light) {
        "verde" -> "amarelo"
        "amarelo" -> "vermelho"
        else -> light
    }

    private fun lightFor(gain: Long, declineNet: Long): String {
        val margin = maxOf(MARGIN_CENTS.toDouble(), declineNet * 0.1)
        return if (gain >= margin) "verde" else if (gain <= -margin) "vermelho" else "amarelo"
    }

    private fun eur(cents: Number) = String.format("%.2f €", cents.toDouble() / 100).replace('.', ',')

    fun apply(
        v: AdviceView,
        rules: DriverRules,
        minuteOfDay: Int,
        earnedTodayCents: Int?,
        surge: Boolean,
    ): Verdict {
        val a = v.advice
        val notes = mutableListOf<Note>()
        var gain = a.accept.net50 - a.decline.net50
        var light = a.light
        if (light == "sem-dados") return Verdict(light, gain, notes)

        // Way home: km to home from the destination against from here, both by road, at the cost per km.
        val home = rules.home
        val here = v.current
        val dest = v.destination
        if (home?.lat != null && home.lng != null && rules.homeFromMinute != null && minuteOfDay >= rules.homeFromMinute &&
            here?.lat != null && here.lng != null && dest?.lat != null && dest.lng != null
        ) {
            val fromHere = Places.distanceKm(here.lat, here.lng, home.lat, home.lng) * ROAD_FACTOR
            val fromDest = Places.distanceKm(dest.lat, dest.lng, home.lat, home.lng) * ROAD_FACTOR
            val saved = Math.round((fromHere - fromDest) * v.costPerKmCents)
            gain += saved
            light = lightFor(gain, a.decline.net50)
            notes += if (saved >= 0) {
                Note("Regresso a casa: ficas a ${Math.round(fromDest)} km de casa (poupas ${eur(saved)})", false)
            } else {
                Note("Afasta-te de casa: mais ${Math.round(-saved / v.costPerKmCents)} km de volta (−${eur(abs(saved))})", true)
            }
        }

        // Minimums
        val o = v.offer
        val km = (o.tripKm ?: 0.0) + (o.pickupKm ?: 0.0)
        val perKm = if (km > 0) o.earningsCents / km else null
        val perHour = if (v.offerMin > 0) o.earningsCents / (v.offerMin / 60) else null
        val belowKm = rules.minPerKmCents > 0 && perKm != null && perKm < rules.minPerKmCents
        val belowHour = rules.minPerHourCents > 0 && perHour != null && perHour < rules.minPerHourCents
        if (belowKm || belowHour) {
            val what = listOfNotNull(
                if (belowKm) "${eur(perKm!!)}/km (mín. ${eur(rules.minPerKmCents)})" else null,
                if (belowHour) "${eur(perHour!!)}/h (mín. ${eur(rules.minPerHourCents)})" else null,
            ).joinToString(" e ")
            if (v.day?.level == DayLevel.FRACO) {
                notes += Note("Abaixo do teu mínimo: $what — mas o dia está fraco", true)
            } else {
                light = "vermelho"
                notes += Note("Abaixo do teu mínimo: $what", true)
            }
        }

        // Daily goal: near it, avoid ending up stuck far away
        if (rules.dailyGoalCents > 0 && earnedTodayCents != null) {
            if (earnedTodayCents >= rules.dailyGoalCents * 0.9 && a.stuckRisk) {
                light = lower(light)
                notes += Note("Perto do objetivo do dia: melhor evitar zonas sem retorno", true)
            }
        }

        if (surge) notes += Note("⚡ Tarifa dinâmica nesta proposta", false)
        return Verdict(light, gain, notes)
    }
}
