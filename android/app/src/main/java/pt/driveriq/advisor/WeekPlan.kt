package pt.driveriq.advisor

/** What an hour of the day paid, averaged over the days the driver was working in it (cents per hour worked). */
data class HourStat(val hour: Int, val centsPerHour: Int, val days: Int)

/** One weekday of the driver's typical week, from the history (0 = Sunday). Times in minutes after midnight. */
data class WeekDay(
    val weekday: Int,
    val days: Int,
    val grossPerDayCents: Int,
    val hoursPerDay: Double,
    /** Earned per hour of the day, from the first trip to the last drop-off (cents). */
    val grossPerHourCents: Int,
    /** The median start of the first trip and the median end of the last one. */
    val firstMin: Int,
    val lastMin: Int,
    val hours: List<HourStat>,
)

/** A stretch of the day with the hours it covers (to exclusive) and what it paid per hour worked, in cents. */
data class DayWindow(val from: Int, val to: Int, val centsPerHour: Int)

object WeekPlan {
    /** The weekdays in the order the week is shown: Monday first. */
    val ORDER = listOf(1, 2, 3, 4, 5, 6, 0)

    val NAMES = mapOf(1 to "Segunda", 2 to "Terça", 3 to "Quarta", 4 to "Quinta", 5 to "Sexta", 6 to "Sábado", 0 to "Domingo")
    val SHORT = mapOf(1 to "Seg", 2 to "Ter", 3 to "Qua", 4 to "Qui", 5 to "Sex", 6 to "Sáb", 0 to "Dom")

    /** The best run of [length] consecutive hours that start between [fromHour] and [toHour] (the run ends by [toHour]); null without data for every hour. */
    fun best(day: WeekDay, length: Int, fromHour: Int, toHour: Int): DayWindow? {
        val byHour = day.hours.associateBy { it.hour }
        var best: DayWindow? = null
        for (start in fromHour..(toHour - length)) {
            val run = (start until start + length).map { byHour[it] ?: return@map null }
            if (run.any { it == null }) continue
            val avg = run.sumOf { it!!.centsPerHour } / length
            if (best == null || avg > best.centsPerHour) best = DayWindow(start, start + length, avg)
        }
        return best
    }

    /** The best four hours of the morning (starting from 05:00, ending by 13:00). */
    fun morning(day: WeekDay): DayWindow? = best(day, 4, 5, 13)

    /** The best three hours of the afternoon (starting from 14:00, ending by 22:00). */
    fun afternoon(day: WeekDay): DayWindow? = best(day, 3, 14, 22)

    /** The weekdays from best to worst by what they pay per hour of the day. */
    fun ranking(week: List<WeekDay>): List<WeekDay> = week.sortedByDescending { it.grossPerHourCents }
}
