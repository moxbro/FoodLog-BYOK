package de.mox.foodlog.util

import de.mox.foodlog.data.db.Meal
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Time range of the statistics cards (one switch for all of them): the last 7 or 30 days, or everything ever logged. */
enum class StatsRange(val days: Int?) { WEEK(7), MONTH(30), ALL(null) }

/** Energy shares of carbs, protein and fat; they sum to 1, or are all 0 without any energy. */
data class MacroMix(val carbs: Float, val protein: Float, val fat: Float) {
    val isEmpty get() = carbs + protein + fat <= 0f
}

data class TopMeal(val title: String, val kcal: Double, val date: LocalDate, val meal: Meal, val mix: MacroMix)

/** Energy of one kind of meal per day it was eaten: [perDay] is sorted ascending. */
data class MealTypeStat(val meal: Meal, val average: Int, val perDay: List<Int>, val mix: MacroMix) {
    val median get() = HistoryCards.quantile(perDay, 0.5)
    val q1 get() = HistoryCards.quantile(perDay, 0.25)
    val q3 get() = HistoryCards.quantile(perDay, 0.75)
}

data class WeekdayStat(val kcal: Int, val mix: MacroMix)

enum class DayStatus { NONE, UNDER, ON, OVER }

/** Average time of the first and the last meal of a day, in minutes since midnight. */
data class EatingWindow(val firstMinute: Int, val lastMinute: Int, val days: Int)

/** [deviation] is the standard deviation of the daily energy; [days] the daily values, oldest first. */
data class Consistency(val deviation: Int, val days: List<Double>)

/** The statistics cards of the History screen that can be switched between the last 30 days and everything. */
object HistoryCards {
    /** Meal types in the order they are shown. */
    val MEAL_TYPES = listOf(Meal.BREAKFAST, Meal.LUNCH, Meal.DINNER, Meal.SNACK)

    /** A finished day inside the range; today is still unfinished and only counts when [includeToday] is set. */
    fun inRange(date: LocalDate, today: LocalDate, days: Int?, includeToday: Boolean = false): Boolean {
        if (date > today || (!includeToday && date == today)) return false
        return days == null || date >= today.minusDays(days.toLong())
    }

    fun quantile(sorted: List<Int>, p: Double): Double {
        if (sorted.isEmpty()) return 0.0
        val i = (sorted.size - 1) * p
        val lo = kotlin.math.floor(i).toInt()
        val hi = kotlin.math.ceil(i).toInt()
        return sorted[lo] + (sorted[hi] - sorted[lo]) * (i - lo)
    }

    private fun mix(carbsKcal: Double, proteinKcal: Double, fatKcal: Double): MacroMix {
        val total = carbsKcal + proteinKcal + fatKcal
        return if (total <= 0) MacroMix(0f, 0f, 0f) else MacroMix((carbsKcal / total).toFloat(), (proteinKcal / total).toFloat(), (fatKcal / total).toFloat())
    }

    private fun mixOf(meals: List<LoggedMealStat>) = mix(meals.sumOf { it.carbs * 4 }, meals.sumOf { it.protein * 4 }, meals.sumOf { it.fat * 9 })

    /** The [count] biggest single meals; today counts, because nothing is averaged here. */
    fun topMeals(meals: List<LoggedMealStat>, today: LocalDate, days: Int?, count: Int = 3): List<TopMeal> =
        meals.filter { inRange(it.date, today, days, includeToday = true) && it.kcal > 0 }
            .sortedByDescending { it.kcal }.take(count)
            .map { TopMeal(it.title.ifBlank { it.itemNames.joinToString(", ") }, it.kcal, it.date, it.meal, mixOf(listOf(it))) }

    /** Breakfast, lunch, dinner and snacks: the energy of each kind on the days it was eaten (several snacks of a day are summed). */
    fun mealTypeStats(meals: List<LoggedMealStat>, today: LocalDate, days: Int?): List<MealTypeStat> {
        val inside = meals.filter { inRange(it.date, today, days) }
        return MEAL_TYPES.mapNotNull { type ->
            val ofType = inside.filter { it.meal == type }
            val perDay = ofType.groupBy { it.date }.values.map { l -> l.sumOf { it.kcal }.roundToInt() }.sorted()
            if (perDay.isEmpty()) null else MealTypeStat(type, perDay.average().roundToInt(), perDay, mixOf(ofType))
        }
    }

    /** Average energy per weekday with the split into carbs, protein and fat. */
    fun weekdayStats(byDay: Map<LocalDate, DayAgg>, today: LocalDate, days: Int?): Map<DayOfWeek, WeekdayStat> =
        byDay.filter { (d, a) -> inRange(d, today, days) && a.kcal > 0 }.entries.groupBy { it.key.dayOfWeek }.mapValues { (_, e) ->
            val v = e.map { it.value }
            WeekdayStat(v.map { it.kcal }.average().roundToInt(), mix(v.sumOf { it.carbs * 4 }, v.sumOf { it.protein * 4 }, v.sumOf { it.fat * 9 }))
        }

    /** Under 80 % of the goal, on target up to 110 %, over above that; the same limits as the streak. */
    fun dayStatus(kcal: Double?, goal: Int): DayStatus = when {
        kcal == null || kcal <= 0 || goal <= 0 -> DayStatus.NONE
        kcal > goal * 1.1 -> DayStatus.OVER
        kcal < goal * 0.8 -> DayStatus.UNDER
        else -> DayStatus.ON
    }

    /** Average energy on Monday to Friday and on Saturday/Sunday; null when there is no such day. */
    fun workdayWeekend(byDay: Map<LocalDate, DayAgg>, today: LocalDate, days: Int?): Pair<Int?, Int?> {
        val done = byDay.filter { (d, a) -> inRange(d, today, days) && a.kcal > 0 }
        fun weekend(d: LocalDate) = d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY
        fun avg(l: List<Double>) = if (l.isEmpty()) null else l.average().roundToInt()
        return avg(done.filterKeys { !weekend(it) }.values.map { it.kcal }) to avg(done.filterKeys { weekend(it) }.values.map { it.kcal })
    }

    /** Running total of (eaten - goal) over the finished, logged days of the last [days] days, oldest first. */
    fun balance(byDay: Map<LocalDate, DayAgg>, today: LocalDate, goal: Int, days: Int? = 30): List<Int> = balance(byDay, today, { goal }, days)

    /** Same with the goal of each day, which can differ from day to day. */
    fun balance(byDay: Map<LocalDate, DayAgg>, today: LocalDate, goalFor: (LocalDate) -> Int, days: Int? = 30): List<Int> {
        var sum = 0.0
        return balanceDays(byDay, today, goalFor, days).map { (d, a) -> sum += a.kcal - goalFor(d); sum.roundToInt() }
    }

    /**
     * Running total of (eaten - burned), one value per day of [balance] so both fit into one chart. A day without burned
     * energy keeps the total; before the first such day the value is null.
     */
    fun burnBalance(byDay: Map<LocalDate, DayAgg>, today: LocalDate, goalFor: (LocalDate) -> Int, burned: Map<LocalDate, Double>, days: Int? = 30): List<Int?> {
        var sum: Double? = null
        return balanceDays(byDay, today, goalFor, days).map { (d, a) ->
            burned[d]?.takeIf { it > 0 }?.let { sum = (sum ?: 0.0) + a.kcal - it }
            sum?.roundToInt()
        }
    }

    /** How many of the days of [balance] have burned energy. */
    fun burnDays(byDay: Map<LocalDate, DayAgg>, today: LocalDate, goalFor: (LocalDate) -> Int, burned: Map<LocalDate, Double>, days: Int? = 30): Int =
        balanceDays(byDay, today, goalFor, days).count { (d, _) -> (burned[d] ?: 0.0) > 0 }

    private fun balanceDays(byDay: Map<LocalDate, DayAgg>, today: LocalDate, goalFor: (LocalDate) -> Int, days: Int?) =
        byDay.filter { (d, a) -> inRange(d, today, days) && Stats.counts(a.kcal, goalFor(d)) }.toSortedMap().entries.map { it.key to it.value }

    /** Average first and last meal of the finished days; null when nothing is logged. */
    fun eatingWindow(meals: List<LoggedMealStat>, today: LocalDate, days: Int?): EatingWindow? {
        val perDay = meals.filter { inRange(it.date, today, days) }.groupBy { it.date }.values
        if (perDay.isEmpty()) return null
        return EatingWindow(
            perDay.map { l -> l.minOf { it.minuteOfDay } }.average().roundToInt(),
            perDay.map { l -> l.maxOf { it.minuteOfDay } }.average().roundToInt(),
            perDay.size,
        )
    }

    /** How much the daily energy swings; null with fewer than two logged days. */
    fun consistency(byDay: Map<LocalDate, DayAgg>, today: LocalDate, days: Int?): Consistency? {
        val values = byDay.filter { (d, a) -> inRange(d, today, days) && a.kcal > 0 }.toSortedMap().values.map { it.kcal }
        if (values.size < 2) return null
        val mean = values.average()
        return Consistency(sqrt(values.sumOf { (it - mean) * (it - mean) } / values.size).roundToInt(), values)
    }
}
