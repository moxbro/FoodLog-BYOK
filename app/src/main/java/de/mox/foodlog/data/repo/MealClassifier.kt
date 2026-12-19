package de.mox.foodlog.data.repo

import de.mox.foodlog.data.db.Meal
import java.time.LocalTime

/** A meal already logged that day: when it happened and which slot it was filed under. */
data class LoggedMeal(val timestamp: Long, val meal: Meal)

/**
 * Picks the meal slot automatically:
 *  - a small meal within an hour of a main meal (breakfast, lunch, dinner) is filed under that main meal,
 *  - any other small meal is a snack,
 *  - a meal of 450 kcal or more gets the main meal that fits the time of day.
 */
object MealClassifier {
    /** From this many kcal on a meal counts as a main meal. */
    const val MAIN_KCAL = 450.0
    const val WINDOW_MS = 60 * 60 * 1000L

    fun classify(timestamp: Long, kcal: Double, time: LocalTime, loggedThatDay: List<LoggedMeal>): Meal {
        if (kcal >= MAIN_KCAL) return byClock(time)
        val nearestMain = loggedThatDay
            .filter { it.meal != Meal.SNACK && kotlin.math.abs(it.timestamp - timestamp) <= WINDOW_MS }
            .minByOrNull { kotlin.math.abs(it.timestamp - timestamp) }
        return nearestMain?.meal ?: Meal.SNACK
    }

    /** Main meal for a clock time: 04:00-10:59 breakfast, 11:00-15:59 lunch, otherwise dinner. */
    fun byClock(time: LocalTime): Meal = when (time.hour) {
        in 4..10 -> Meal.BREAKFAST
        in 11..15 -> Meal.LUNCH
        else -> Meal.DINNER
    }

    /** A plausible time for logging a meal on a day other than today. */
    fun typicalTime(meal: Meal): LocalTime = when (meal) {
        Meal.BREAKFAST -> LocalTime.of(8, 0)
        Meal.LUNCH -> LocalTime.of(12, 30)
        Meal.DINNER -> LocalTime.of(19, 0)
        Meal.SNACK -> LocalTime.of(15, 30)
    }
}
