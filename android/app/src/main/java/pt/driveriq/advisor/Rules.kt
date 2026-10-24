package pt.driveriq.advisor

import kotlin.math.abs
import kotlin.math.roundToInt

/** The driver's own rules, set in the app. Amounts in cents. */
data class DriverRules(
    /** Minimums; 0 turns a minimum off. Defaults: the driver's 10% worst trips (0,43 €/km) and the 15,00 €/h the driver wants on a normal day. */
    val minPerKmCents: Int = 43,
    val minPerHourCents: Int = 1500,
    /** Home and the time from which offers are judged as the way home ("18:30"); null = off. */
    val home: Engine.Located? = null,
    val homeFromMinute: Int? = null,
    /** Earnings goal for the day; 0 = off. */
    val dailyGoalCents: Int = 0,
    /** Minute of the day to be home by (null = off) and the usual minutes per km. */
    val homeDeadlineMinute: Int? = null,
    val minPerKm: Double = 2.0,
)

/** A short remark shown on the card. [warn] ones are drawn in red/amber. */
data class Note(val text: String, val warn: Boolean)

/**
 * The engine's verdict after the driver's rules, with the remarks that explain the changes, and
 * today's minimums (cents per km and per hour; 0 = off) with why they moved from the base ones.
 */
data class Verdict(
    val light: String,
    val gainCents: Long,
    val notes: List<Note>,
    val minKmToday: Int = 0,
    val minHourToday: Int = 0,
    val minWhy: String? = null,
    /** An Uber Exclusivo offer near the minimum share: the card says, loudly, to accept it to keep the category. */
    val keepCategory: Boolean = false,
)

/**
 * Applies the driver's rules on top of the advisor's comparison:
 * - minimums of the day: the base €/km and €/h minimums follow what the apps pay today (offers of
 *   the last 2 hours against the usual) and how busy the day is (+25% busy, −10% slow), within
 *   85%–130% of the base. Below them the offer turns red — except on a slow day, when the advisor's
 *   own verdict stands (it already counts the longer waits) and the card says why;
 * - way home: after the chosen time, the empty km saved (or added) on the way home count, at the cost per km;
 * - daily goal: once 90% of it is made, a destination where one often gets stuck drops one level;
 * - dynamic pricing: noted when the offer shows it.
 */
object Rules {
    /** Road distance from a straight line (Lisbon streets and bridges). */
    const val ROAD_FACTOR = 1.3

    /**
     * The minimum per hour hardly moves with the day: the bad trips are the long ones whatever the day, and a lower hourly minimum
     * means more waiting. 15,00 €/h on a normal or weak day, 18,00 on a busy one, and only a very weak day (no trips at all) lets it
     * down a little.
     */
    fun hourFactor(day: DayView?): Double = when {
        day == null -> 1.0
        day.level == DayLevel.FORTE -> BUSY_HOUR_FACTOR
        day.level == DayLevel.FRACO && day.waitFactor >= VERY_WEAK_WAIT_FACTOR -> VERY_WEAK_HOUR_FACTOR
        else -> 1.0
    }

    /** The hourly minimum on a busy day: 15,00 → 18,00 €/h. */
    const val BUSY_HOUR_FACTOR = 18.0 / 15.0

    /** The hourly minimum on a very weak day: −10% (15,00 → 13,50 €/h). */
    const val VERY_WEAK_HOUR_FACTOR = 0.9

    /** A busy day raises the minimums by this much (with the usual pay: 0,54 €/km for the default; the minimum per hour does not follow, see [hourFactor])... */
    const val BUSY_BOOST = 1.25

    /** ...and at most to this (0,65 €/km for the default). */
    const val BUSY_CAP = 1.5

    /** Waits this many times longer than usual make the day very weak (DayMeter limits the factor to 2). */
    const val VERY_WEAK_WAIT_FACTOR = 2.0

    private fun hhmm(minutes: Double) = String.format("%02d:%02d", (minutes.toInt() / 60) % 24, minutes.toInt() % 60)

    private fun lower(light: String) = when (light) {
        "verde" -> "amarelo"
        "amarelo" -> "vermelho"
        else -> light
    }

    private fun lightFor(gain: Long, declineNet: Long, stuck: Boolean = false): String {
        val margin = maxOf(Advisor.MIN_MARGIN_CENTS, declineNet * 0.1)
        val greenMargin = if (stuck) maxOf(Advisor.STUCK_GREEN_MARGIN_CENTS, margin) else margin
        return if (gain >= greenMargin) "verde" else if (gain <= -margin) "vermelho" else "amarelo"
    }

    private fun eur(cents: Number) = String.format("%.2f €", cents.toDouble() / 100).replace('.', ',')

    fun apply(
        v: AdviceView,
        rules: DriverRules,
        minuteOfDay: Int,
        earnedTodayCents: Int?,
        surge: Boolean,
        guard: ExclusiveGuard? = null,
    ): Verdict {
        val a = v.advice
        val notes = mutableListOf<Note>()
        var gain = a.accept.net50 - a.decline.net50
        var light = a.light
        if (light == "sem-dados") {
            // No data for the advice, but the Uber category still matters: the alert and the share are shown all the same.
            if (guard != null) {
                notes += Note(if (guard.risky) guard.note() + ": aceita esta para não perder a categoria" else guard.note(), guard.risky)
            }
            return Verdict(light, gain, notes, keepCategory = guard?.risky == true)
        }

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
            light = lightFor(gain, a.decline.net50, a.stuckRisk)
            notes += if (saved >= 0) {
                Note("Regresso a casa: ficas a ${Math.round(fromDest)} km de casa (poupas ${eur(saved)})", false)
            } else {
                Note("Afasta-te de casa: mais ${Math.round(-saved / v.costPerKmCents)} km de volta (−${eur(abs(saved))})", true)
            }
        }

        // Minimums of the day
        val (factor, why) = dayFactor(v.day)
        val minKm = (rules.minPerKmCents * factor).roundToInt()
        val minHour = (rules.minPerHourCents * hourFactor(v.day)).roundToInt()
        val o = v.offer
        val km = (o.tripKm ?: 0.0) + (o.pickupKm ?: 0.0)
        val perKm = if (km > 0) o.earningsCents / km else null
        val perHour = if (v.offerMin > 0) o.earningsCents / (v.offerMin / 60) else null
        val belowKm = minKm > 0 && perKm != null && perKm < minKm
        val belowHour = minHour > 0 && perHour != null && perHour < minHour
        if (belowKm || belowHour) {
            val what = listOfNotNull(
                if (belowKm) "${eur(perKm!!)}/km (mín. ${eur(minKm)})" else null,
                if (belowHour) "${eur(perHour!!)}/h (mín. ${eur(minHour)})" else null,
            ).joinToString(" e ")
            if (v.day?.level == DayLevel.FRACO) {
                // Little work in the city: waiting is worth less and the advisor already counts the longer waits, so its colour stands (green
                // stays green). The note says what the trip adds over staying, to weigh against the low pay.
                val over = (if (gain >= 0) "+" else "−") + eur(abs(gain))
                notes += Note(
                    if (light == "vermelho") "Abaixo do teu mínimo: $what" else "Paga pouco: $what, mas hoje há pouco trabalho. Face a ficar: $over.",
                    light == "vermelho",
                )
            } else {
                light = "vermelho"
                notes += Note("Abaixo do teu mínimo: $what", true)
            }
        }

        // Time limit: be home by the set time (the way home from the destination by road at the usual pace).
        if (rules.homeDeadlineMinute != null && home?.lat != null && home.lng != null) {
            val arrival = minuteOfDay + v.offerMin
            val backKm = if (dest?.lat != null && dest.lng != null) Places.distanceKm(dest.lat, dest.lng, home.lat, home.lng) * ROAD_FACTOR
            else (if (here?.lat != null && here.lng != null) Places.distanceKm(here.lat, here.lng, home.lat, home.lng) * ROAD_FACTOR else 0.0) + (o.tripKm ?: 0.0) // destination unknown: here to home plus the trip, an upper bound
            val homeAt = arrival + backKm * rules.minPerKm
            if (homeAt > rules.homeDeadlineMinute) {
                light = lower(light)
                notes += Note("Chegas a casa só às ${hhmm(homeAt)} (queres estar às ${hhmm(rules.homeDeadlineMinute.toDouble())})", true)
            }
        }

        // Daily goal: near it, avoid ending up stuck far away
        if (rules.dailyGoalCents > 0 && earnedTodayCents != null) {
            if (earnedTodayCents >= rules.dailyGoalCents * 0.9 && a.stuckRisk) {
                light = lower(light)
                notes += Note("Perto do objetivo do dia: melhor evitar zonas sem retorno", true)
            }
        }

        // A far destination with no history at all: accepting was counted as going there and coming back empty.
        if (a.roundTrip) {
            notes += Note("Sem histórico em " + (v.destination?.zone?.label ?: "este destino") + ": contei a ida e a volta vazia", true)
            if (a.returnTollCents > 0) notes += Note("Portagem da volta: " + eur(a.returnTollCents) + (if (a.tollEstimated) " (estimada)" else " (a da proposta)"), true)
        }

        // A far destination known from few past drop-offs: never green, and say why.
        if (a.thinData) notes += Note("Histórico curto neste destino (${a.accept.evidence.samples} viagens): o verde pede mais ganho", true)
        if (a.fewData) {
            if (light == "verde") light = "amarelo"
            notes += Note("Pouco histórico neste destino (${a.accept.evidence.samples} viagens)", true)
        }

        // Uber Exclusivo: keep enough of them accepted to keep the category. Near the minimum, a red is lifted to amber and the driver
        // is told to accept; otherwise the share is only shown.
        if (guard != null) {
            if (guard.risky) {
                if (light == "vermelho") light = "amarelo"
                notes += Note(guard.note() + ": aceita esta para não perder a categoria", true)
            } else if (guard.offered > 0) {
                notes += Note(guard.note(), false)
            }
        }

        if (surge) notes += Note("⚡ Tarifa dinâmica nesta proposta", false)
        return Verdict(light, gain, notes, minKm, minHour, why, keepCategory = guard?.risky == true)
    }

    /**
     * How much today's minimums move from the base: what the apps pay today against the usual (the
     * lower of €/km and €/h), then +25% on a busy day (up to +50%) or −10% on a slow one, within 85%–130%.
     */
    fun dayFactor(day: DayView?): Pair<Double, String?> {
        if (day == null) return 1.0 to null
        val pay = listOfNotNull(day.payKm, day.payHour).minOrNull()?.coerceIn(0.85, 1.3)
        // A weak day lowers the minimums by 5% only; a very weak one (waits twice as long as usual) by 15%. The pay of the apps
        // moves them on the other days.
        val veryWeak = day.level == DayLevel.FRACO && day.waitFactor >= VERY_WEAK_WAIT_FACTOR
        val f = when (day.level) {
            DayLevel.FRACO -> if (veryWeak) 0.85 else 0.95
            DayLevel.FORTE -> ((pay ?: 1.0) * BUSY_BOOST).coerceIn(0.85, BUSY_CAP)
            else -> (pay ?: 1.0).coerceIn(0.85, 1.3)
        }
        if (abs(f - 1) < 0.01) return 1.0 to null
        val parts = listOfNotNull(
            when (day.level) {
                DayLevel.FORTE -> "dia forte"
                DayLevel.FRACO -> if (veryWeak) "dia muito fraco" else "dia fraco"
                else -> null
            },
            pay?.takeIf { day.level != DayLevel.FRACO }?.let { p -> "apps a pagar ${if (p >= 1) "+" else "−"}${(abs(p - 1) * 100).roundToInt()}%" },
        )
        return f to parts.joinToString(", ")
    }
}
