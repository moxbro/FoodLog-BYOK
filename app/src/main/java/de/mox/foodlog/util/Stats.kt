package de.mox.foodlog.util

import java.time.LocalDate

object Stats {
    /** A day counts when its total lies between 80 % and 110 % of the goal. */
    fun isOnTarget(total: Double?, goal: Int): Boolean =
        total != null && goal > 0 && total >= goal * 0.8 && total <= goal * 1.1

    /** Share of the goal a day must reach to enter the statistics at all (averages, counts, shares). */
    const val MIN_COUNT_FRACTION = 0.6

    /** A finished day is part of the statistics when it has data and reaches 60 % of the goal. */
    fun counts(total: Double?, goal: Int): Boolean =
        total != null && total > 0 && (goal <= 0 || total >= goal * MIN_COUNT_FRACTION)

    /**
     * Consecutive on-target days ending today; an unfinished today does not break the streak
     * (counting then starts yesterday). Every day is judged against its own goal.
     */
    fun streak(totals: Map<LocalDate, Double>, goalFor: (LocalDate) -> Int, today: LocalDate): Int {
        var day = if (isOnTarget(totals[today], goalFor(today))) today else today.minusDays(1)
        var count = 0
        while (isOnTarget(totals[day], goalFor(day))) {
            count++
            day = day.minusDays(1)
        }
        return count
    }

    fun streak(totals: Map<LocalDate, Double>, goal: Int, today: LocalDate): Int = streak(totals, { goal }, today)

    fun average(values: Collection<Double>): Int {
        val logged = values.filter { it > 0 }
        return if (logged.isEmpty()) 0 else logged.average().toInt()
    }
}
