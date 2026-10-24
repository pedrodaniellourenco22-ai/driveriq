package pt.driveriq.advisor

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * One offer the driver saw, with the advice given and what happened. Kept only on the phone
 * (files/decisions.jsonl) so the driver can see afterwards whether each choice was a good one.
 */
data class Decision(
    val id: String,
    val at: Long,
    val platform: String,
    val cents: Int,
    val pickupMin: Double?,
    val pickupKm: Double?,
    val tripMin: Double?,
    val tripKm: Double?,
    val destination: String?,
    /** Where the trip ends: municipality and parish, when known. */
    val zone: String?,
    val parish: String?,
    /** Lisbon time of arrival, "HH:mm". */
    val arrival: String?,
    /** The light shown (verde, amarelo, vermelho). */
    val light: String,
    /** What the advisor expected to gain by accepting rather than staying, in cents. */
    val gainCents: Long,
    val dayLabel: String?,
    val surge: Boolean,
    /** "aceite", "recusada" or null while unknown. */
    val outcome: String? = null,
    /** True when the driver set the outcome by hand (else it was guessed from the screens). */
    val byHand: Boolean = false,
    /** Confirmed by the real trip histories on the PC: what the trip really paid (cents) and lasted (min). */
    val confirmed: Boolean = false,
    val realCents: Int? = null,
    val realMin: Double? = null,
    /** Chance (0–1) of the next trip within 10 min of arriving at the destination. */
    val pNext10: Double? = null,
    /** The card warned "zona sem retorno" (often stuck there >30 min). */
    val stuck: Boolean = false,
    /** What staying put was expected to make (decline.net50), in cents. */
    val stayCents: Long? = null,
    /** What the PC found afterwards (files/outcomes.json); never written to decisions.jsonl. */
    val real: RealOutcome? = null,
    /**
     * How the destination was placed: "cp7" (postal code on the offer), "rua" / "numero" / "freguesia" / "candidatas" (the street in the
     * model's table), "viagem" (candidates narrowed by the trip length), "geocoder", "conhecido" (an airport terminal), or "concelho":
     * nothing finer than the municipality, the address the PC lists to be resolved (tools/collect/moradas-por-resolver.mjs).
     */
    val locSource: String? = null,
    /** What the flow of recent offers suggested: "esperar", "avancar" or null (informative; judged against what the driver did). */
    val flowHint: String? = null,
    /** The offer carried the Uber "Exclusivo" tag. */
    val exclusive: Boolean = false,
) {
    val totalKm: Double? get() = listOfNotNull(pickupKm, tripKm).takeIf { it.isNotEmpty() }?.sum()
    val totalMin: Double? get() = listOfNotNull(pickupMin, tripMin).takeIf { it.isNotEmpty() }?.sum()
    val perKm: Double? get() = totalKm?.takeIf { it > 0 }?.let { cents / 100.0 / it }
    val perHour: Double? get() = totalMin?.takeIf { it > 0 }?.let { cents / 100.0 / (it / 60) }
    val date: LocalDate get() = Instant.ofEpochMilli(at).atZone(ZoneId.of("Europe/Lisbon")).toLocalDate()

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("at", at).put("p", platform).put("c", cents)
        .put("pmin", pickupMin).put("pkm", pickupKm).put("tmin", tripMin).put("tkm", tripKm)
        .put("dest", destination).put("zone", zone).put("parish", parish).put("arr", arrival)
        .put("light", light).put("gain", gainCents).put("day", dayLabel).put("surge", surge)
        .put("out", outcome).put("hand", byHand).put("conf", confirmed).put("rc", realCents).put("rmin", realMin)
        .put("p10", pNext10).put("stuck", stuck).put("stay", stayCents).put("loc", locSource).put("flow", flowHint).put("ex", exclusive)
        // Derived, for reading the log on the PC.
        .put("ekm", perKm?.let { Math.round(it * 100) / 100.0 }).put("eh", perHour?.let { Math.round(it * 10) / 10.0 })

    companion object {
        private fun JSONObject.dbl(k: String) = if (isNull(k) || !has(k)) null else getDouble(k)
        private fun JSONObject.str(k: String) = if (isNull(k) || !has(k)) null else getString(k)

        fun fromJson(o: JSONObject) = Decision(
            o.getString("id"), o.getLong("at"), o.getString("p"), o.getInt("c"),
            o.dbl("pmin"), o.dbl("pkm"), o.dbl("tmin"), o.dbl("tkm"),
            o.str("dest"), o.str("zone"), o.str("parish"), o.str("arr"),
            o.getString("light"), o.optLong("gain"), o.str("day"), o.optBoolean("surge"),
            o.str("out"), o.optBoolean("hand"), o.optBoolean("conf"), if (o.isNull("rc") || !o.has("rc")) null else o.getInt("rc"), o.dbl("rmin"),
            o.dbl("p10"), o.optBoolean("stuck"), if (o.isNull("stay") || !o.has("stay")) null else o.getLong("stay"),
            locSource = o.str("loc"), flowHint = o.str("flow"), exclusive = o.optBoolean("ex"),
        )
    }
}

/**
 * What the PC found in the real trip histories for one offer (tools/collect/match-decisions.ts):
 * taken or not and, when taken, the wait at the destination, what the next hour paid and the real
 * net (trip + next hour − km × cost) against what staying was expected to make. [good] is null when
 * there was not enough to say.
 */
data class RealOutcome(
    val accepted: Boolean,
    val waitMin: Int? = null,
    val nextHourCents: Int? = null,
    val realNetCents: Long? = null,
    val good: Boolean? = null,
) {
    companion object {
        fun fromJson(o: JSONObject) = RealOutcome(
            o.optBoolean("aceite"),
            if (o.isNull("esperaMin") || !o.has("esperaMin")) null else o.getInt("esperaMin"),
            if (o.isNull("horaSeguinteCents") || !o.has("horaSeguinteCents")) null else o.getInt("horaSeguinteCents"),
            if (o.isNull("liquidoReal") || !o.has("liquidoReal")) null else o.getLong("liquidoReal"),
            if (o.isNull("boa") || !o.has("boa")) null else o.getBoolean("boa"),
        )

        /** Reads outcomes.json: {id: {aceite, esperaMin, horaSeguinteCents, liquidoReal, boa}}. */
        fun parseAll(text: String): Map<String, RealOutcome> {
            val o = JSONObject(text)
            return o.keys().asSequence().mapNotNull { k -> o.optJSONObject(k)?.let { k to fromJson(it) } }.toMap()
        }
    }
}

/** A decision with how it turned out. [rating]: "boa", "ma", "razoavel", "fraca", "bem-recusada", "perdida", "neutra" or null (not enough to say). */
data class Assessment(
    val decision: Decision,
    val rating: String?,
    val text: String,
    /** Minutes waited after the trip until the next offer (accepted trips, when known). */
    val waitedMin: Int? = null,
    /** Real €/h of the stretch: the offer over its own time plus the wait that followed. */
    val realPerHour: Double? = null,
    /** True when the choice matched the advice (green accepted, red declined, amber either). */
    val followed: Boolean? = null,
)

/** The log of offers, advice and outcomes, and the judgement of each choice. */
object DecisionLog {
    private const val FILE = "decisions.jsonl"
    private const val RESOLVED = "decisions-resolved.jsonl"
    private const val OUTCOMES = "outcomes.json"
    private val lock = Any()

    private fun file(context: Context) = File(context.filesDir, FILE)

    /** Remembers an offer with the advice shown; returns its id so the outcome can be set later. */
    fun record(context: Context, v: AdviceView, at: Long = System.currentTimeMillis()): String {
        val o = v.offer
        val d = Decision(
            id = "$at-${o.platform}", at = at, platform = o.platform, cents = o.earningsCents,
            pickupMin = o.pickupMin, pickupKm = o.pickupKm, tripMin = o.tripMin, tripKm = o.tripKm,
            destination = o.destinationAddress?.substringBefore(',')?.takeIf { it != "x" } ?: v.destination?.zone?.label,
            zone = v.destination?.zone?.label, parish = v.destination?.freguesia?.let { DayPlan.shortParish(it) },
            arrival = v.arrival.toString().take(5),
            light = v.verdict?.light ?: v.advice.light,
            gainCents = v.verdict?.gainCents ?: (v.advice.accept.net50 - v.advice.decline.net50),
            dayLabel = v.day?.label, surge = o.surge,
            pNext10 = v.advice.accept.pNextWithin10, stuck = v.advice.stuckRisk, stayCents = v.advice.decline.net50,
            locSource = v.destination?.source?.takeIf { it.isNotEmpty() }, flowHint = v.flow?.hint, exclusive = o.exclusive,
        )
        synchronized(lock) { runCatching { file(context).appendText(d.toJson().toString() + "\n") } }
        return d.id
    }

    /** Sets what happened to an offer; a hand-set outcome is never overwritten by a guess. */
    fun setOutcome(context: Context, id: String, outcome: String, byHand: Boolean) {
        synchronized(lock) {
            val all = load(context)
            if (all.none { it.id == id }) return
            write(context, all.map { if (it.id == id && (byHand || !it.byHand) && !it.confirmed) it.copy(outcome = outcome, byHand = byHand) else it })
        }
    }

    /** The offers, with what the PC found in the real trip histories (files/decisions-resolved.jsonl) applied. */
    fun load(context: Context): List<Decision> = synchronized(lock) {
        val f = file(context)
        val all = if (!f.exists()) emptyList() else f.readLines().mapNotNull { l -> runCatching { Decision.fromJson(JSONObject(l)) }.getOrNull() }
        val r = File(context.filesDir, RESOLVED)
        val resolved = if (!r.exists()) emptyMap() else r.readLines().mapNotNull { l -> runCatching { JSONObject(l) }.getOrNull() }.associateBy { it.optString("id") }
        val f2 = File(context.filesDir, OUTCOMES)
        val outcomes = if (!f2.exists()) emptyMap() else runCatching { RealOutcome.parseAll(f2.readText()) }.getOrDefault(emptyMap())
        all.map { d ->
            val withResolved = resolved[d.id]?.let { applyResolved(d, it) } ?: d
            outcomes[d.id]?.let { applyOutcome(withResolved, it) } ?: withResolved
        }
    }

    /** The PC's finding wins over the guess from the screens and over a hand-set outcome. */
    fun applyOutcome(d: Decision, r: RealOutcome) = d.copy(outcome = if (r.accepted) "aceite" else "recusada", confirmed = true, real = r)

    /** What the real histories say: accepted (a trip matches) or declined (none does), and what the trip really paid. */
    fun applyResolved(d: Decision, o: JSONObject) = d.copy(
        outcome = o.optString("outcome").ifBlank { d.outcome }, confirmed = true,
        realCents = if (o.isNull("realCents") || !o.has("realCents")) null else o.getInt("realCents"),
        realMin = if (o.isNull("realMin") || !o.has("realMin")) null else o.getDouble("realMin"),
    )

    private fun write(context: Context, all: List<Decision>) {
        runCatching { file(context).writeText(all.joinToString("") { it.toJson().toString() + "\n" }) }
    }

    /** A wait longer than this means the driver stopped (break, offline), not that the trip was bad. */
    const val MAX_WAIT_MIN = 60

    /** Fewest accepted trips of a day to compare each one with the day's average. */
    const val MIN_FOR_AVERAGE = 3

    /**
     * Judges every decision, oldest first. Declined: a green one is "perdida" (the advisor expected
     * [Decision.gainCents] more), a red one "bem-recusada". Accepted: the real €/h of the stretch (offer
     * over its trip time plus the wait until the next offer seen) against the day's average of those.
     */
    fun assess(all: List<Decision>): List<Assessment> {
        val sorted = all.sortedBy { it.at }
        // Real €/h of each accepted trip.
        data class Real(val perHour: Double, val waited: Int?)
        val real = HashMap<String, Real>()
        for ((i, d) in sorted.withIndex()) {
            if (d.outcome != "aceite") continue
            // What the trip really lasted and paid, when the histories confirmed it.
            val trip = d.realMin?.let { m -> (d.pickupMin ?: 0.0) + m } ?: d.totalMin ?: continue
            if (trip <= 0) continue
            val end = d.at + (trip * 60_000).toLong()
            val next = sorted.drop(i + 1).firstOrNull { it.at > end && it.date == d.date }
            val wait = next?.let { ((it.at - end) / 60_000).toInt() }?.takeIf { it in 0..MAX_WAIT_MIN }
            real[d.id] = Real((d.realCents ?: d.cents) / 100.0 / ((trip + (wait ?: 0)) / 60), wait)
        }
        val average = sorted.groupBy { it.date }.mapValues { (_, ds) ->
            ds.mapNotNull { real[it.id]?.perHour }.takeIf { it.size >= MIN_FOR_AVERAGE }?.average()
        }
        return sorted.map { d ->
            val followed = when (d.outcome) {
                null -> null
                "aceite" -> d.light != "vermelho"
                else -> d.light != "verde"
            }
            when (d.outcome) {
                "recusada" -> when (d.light) {
                    "verde" -> Assessment(d, "perdida", "Podias ter ganho ~${eur(d.gainCents)} a mais", followed = followed)
                    "vermelho" -> Assessment(d, "bem-recusada", "Bem recusada: o conselho era recusar", followed = followed)
                    else -> Assessment(d, "neutra", "Recusada (o conselho era indiferente)", followed = followed)
                }
                "aceite" -> {
                    val o = d.real
                    if (o?.good != null) {
                        val parts = listOfNotNull(
                            o.realNetCents?.let { "líquido real ${eur(it)}" + (d.stayCents?.let { s -> " vs ficar ${eur(s)}" } ?: "") },
                            o.waitMin?.let { "esperaste $it min" },
                        ).joinToString(" · ")
                        val head = if (o.good) "Boa escolha" else "Má escolha"
                        return@map Assessment(d, if (o.good) "boa" else "ma", if (parts.isEmpty()) head else "$head · $parts", o.waitMin, real[d.id]?.perHour, followed)
                    }
                    val r = real[d.id]
                    val avg = average[d.date]
                    if (r == null) Assessment(d, null, "Aceite · sem dados para avaliar", followed = followed)
                    else {
                        val tail = if (r.waited != null) "esperaste ${r.waited} min" else "sem proposta seguinte"
                        val real1 = "~${fmt(r.perHour)} €/h reais ($tail)"
                        when {
                            avg == null -> Assessment(d, null, real1, r.waited, r.perHour, followed)
                            r.perHour >= avg -> Assessment(d, "boa", "Boa escolha · $real1", r.waited, r.perHour, followed)
                            r.perHour >= avg * 0.75 -> Assessment(d, "razoavel", "Razoável · $real1", r.waited, r.perHour, followed)
                            else -> Assessment(d, "fraca", "Fraca · $real1" + if (d.light == "vermelho") " · o conselho avisava" else "", r.waited, r.perHour, followed)
                        }
                    }
                }
                else -> Assessment(d, null, "Resultado por confirmar", followed = null)
            }
        }
    }

    private fun fmt(x: Double) = String.format(java.util.Locale("pt", "PT"), "%.1f", x)
    private fun eur(c: Long) = Engine.eur(c)
}

/**
 * Guesses what happened after an offer left the screen, from the words on the next screens: a trip
 * under way (heading to the passenger) means accepted; back to the idle screen means declined or
 * expired. The words are a first guess and the driver can correct any outcome by hand.
 */
object OutcomeGuess {
    private val TRIP = listOf("a caminho", "ir buscar", "navegar", "iniciar viagem", "chegou ao", "passageiro a bordo", "picking up", "navigate", "start trip")

    /** True when these screen texts show a trip under way. */
    fun tripUnderWay(texts: List<String>): Boolean {
        val all = texts.joinToString(" | ").lowercase()
        return TRIP.any { all.contains(it) }
    }
}
