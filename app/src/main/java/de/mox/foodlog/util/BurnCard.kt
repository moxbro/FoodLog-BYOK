package de.mox.foodlog.util

import java.time.LocalDate
import kotlin.math.roundToInt

/** Energy burned on one day; [active] is null when Health Connect has no active energy for it. */
data class BurnDay(val burned: Int, val active: Int?)

/** The seven days before [date] in the burn card: eaten minus burned over the days that count, and the average activity. */
data class BurnWeek(val balance: Int, val days: Int, val activeAverage: Int?)

/** Same rule as the web app's burnWeek(): a day enters the balance when it reaches 60 % of its goal and has burn data. */
fun burnWeek(date: LocalDate, eaten: Map<LocalDate, Double>, burn: Map<LocalDate, BurnDay>, goalFor: (LocalDate) -> Int): BurnWeek {
    val before = (1L..7L).map { date.minusDays(it) }
    val counted = before.filter { burn[it] != null && Stats.counts(eaten[it], goalFor(it)) }
    val active = before.mapNotNull { burn[it]?.active }
    return BurnWeek(
        balance = counted.sumOf { (eaten.getValue(it) - burn.getValue(it).burned).roundToInt() },
        days = counted.size,
        activeAverage = if (active.isEmpty()) null else active.average().roundToInt(),
    )
}
