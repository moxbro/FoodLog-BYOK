package de.mox.foodlog.util

import de.mox.foodlog.data.settings.NutritionGoals
import de.mox.foodlog.data.db.Meal
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.roundToInt

/** One logged meal reduced to what the statistics need. */
data class LoggedMealStat(
    val date: LocalDate,
    val minuteOfDay: Int,
    val meal: Meal,
    val title: String,
    val kcal: Double,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val itemNames: List<String>,
)

data class DayAgg(val kcal: Double, val protein: Double, val carbs: Double, val fat: Double, val meals: Int)

data class FoodCount(val name: String, val count: Int)

data class MealInfo(val title: String, val kcal: Double, val date: LocalDate)

/** Everything the History screen shows below the week chart. Averages never include today, which is still unfinished. */
data class HistoryStatsResult(
    val byDay: Map<LocalDate, DayAgg>,
    val streak: Int,
    /** Days with data in the last 28 days (without today). */
    val loggedDays: Int,
    val average: Int,
    val onTargetDays: Int,
    val proteinDays: Int,
    /** Energy shares of carbs, protein and fat (0..1, summing to 1) over the last 28 days; null without data. */
    val macroShare: Triple<Float, Float, Float>?,
    val weekdayAverage: Map<DayOfWeek, Int>,
    val topFoods: List<FoodCount>,
    /** Average time of day per meal on Monday to Friday and on Saturday/Sunday (last [HistoryStats.TIMES_DAYS] days). */
    val avgMinuteWorkdays: Map<Meal, Int>,
    val avgMinuteWeekend: Map<Meal, Int>,
    /** Average energy of breakfast, lunch and dinner on the days they were eaten (last [HistoryStats.WINDOW_DAYS] days). */
    val mealKcal: Map<Meal, Int>,
    val biggestMeal: MealInfo?,
    /** Energy eaten in the last [HistoryStats.PIZZA_DAYS] days (without today), for the pizza comparison. */
    val pizzaKcal: Int,
    /** Every logged meal, for the cards that can be switched between 30 days and all time. */
    val meals: List<LoggedMealStat>,
)

object HistoryStats {
    const val WINDOW_DAYS = 28
    private const val WEEKDAY_DAYS = 84
    private const val FOOD_DAYS = 90
    const val TIMES_DAYS = 56
    const val PIZZA_DAYS = 30
    /** Energy of one Margherita pizza used for the comparison. */
    const val PIZZA_KCAL = 800
    private const val TOP_FOODS = 10

    fun compute(meals: List<LoggedMealStat>, today: LocalDate, kcalGoal: Int, proteinGoal: Int): HistoryStatsResult =
        compute(meals, today) { NutritionGoals(kcal = kcalGoal, protein = proteinGoal) }

    /** [goalFor] gives the goals of each day (they can differ from day to day); every day is judged against its own. */
    fun compute(meals: List<LoggedMealStat>, today: LocalDate, goalFor: (LocalDate) -> NutritionGoals): HistoryStatsResult {
        val byDay = meals.groupBy { it.date }.mapValues { (_, l) ->
            DayAgg(l.sumOf { it.kcal }, l.sumOf { it.protein }, l.sumOf { it.carbs }, l.sumOf { it.fat }, l.size)
        }
        fun inWindow(date: LocalDate, days: Int) = date < today && date >= today.minusDays(days.toLong())
        val win = byDay.filter { (d, a) -> inWindow(d, WINDOW_DAYS) && Stats.counts(a.kcal, goalFor(d).kcal) }
        val winMeals = meals.filter { inWindow(it.date, WINDOW_DAYS) && it.date in win }

        val carbsKcal = win.values.sumOf { it.carbs * 4 }
        val proteinKcal = win.values.sumOf { it.protein * 4 }
        val fatKcal = win.values.sumOf { it.fat * 9 }
        val macroTotal = carbsKcal + proteinKcal + fatKcal
        val share = if (macroTotal > 0) Triple((carbsKcal / macroTotal).toFloat(), (proteinKcal / macroTotal).toFloat(), (fatKcal / macroTotal).toFloat()) else null

        val weekday = byDay.filter { (d, a) -> inWindow(d, WEEKDAY_DAYS) && Stats.counts(a.kcal, goalFor(d).kcal) }
            .entries.groupBy { it.key.dayOfWeek }
            .mapValues { (_, e) -> e.map { it.value.kcal }.average().toInt() }

        // The model words the same food differently ("Apfel", "Äpfel, roh", "1 Apfel (150 g)"), so items are grouped by a normalised key.
        val foodItems = meals.filter { inWindow(it.date, FOOD_DAYS) }.flatMap { m -> m.itemNames.map { it.trim() }.filter { it.isNotEmpty() }.map { m.date to it } }
        val grouped = foodItems.groupBy { foodKey(it.second) }.filterKeys { it.isNotEmpty() }
        val top = grouped.entries
            .map { (_, list) -> Triple(list.groupingBy { it.second.lowercase() }.eachCount().maxByOrNull { it.value }!!.key, list.size, list) }
            .filter { it.second >= 2 }
            .sortedByDescending { it.second }.take(TOP_FOODS)
            .map { (name, count, list) -> FoodCount(list.first { it.second.lowercase() == name }.second, count) }

        val timeMeals = meals.filter { inWindow(it.date, TIMES_DAYS) }
        fun isWeekend(d: LocalDate) = d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY
        fun avgByMeal(list: List<LoggedMealStat>) = list.groupBy { it.meal }.mapValues { (_, l) -> l.map { it.minuteOfDay }.average().toInt() }
        val workdays = timeMeals.filter { !isWeekend(it.date) }
        val weekend = timeMeals.filter { isWeekend(it.date) }
        val mealKcal = listOf(Meal.BREAKFAST, Meal.LUNCH, Meal.DINNER).mapNotNull { meal ->
            val perDay = winMeals.filter { it.meal == meal }.groupBy { it.date }.values.map { l -> l.sumOf { it.kcal } }
            if (perDay.isEmpty()) null else meal to perDay.average().roundToInt()
        }.toMap()
        val pizzaKcal = byDay.filterKeys { inWindow(it, PIZZA_DAYS) }.values.sumOf { it.kcal }.toInt()
        val biggest = meals.filter { inWindow(it.date, FOOD_DAYS) }.maxByOrNull { it.kcal }
            ?.let { MealInfo(it.title.ifBlank { it.itemNames.joinToString(", ") }, it.kcal, it.date) }

        return HistoryStatsResult(
            byDay = byDay,
            streak = Stats.streak(byDay.mapValues { it.value.kcal }, { goalFor(it).kcal }, today),
            loggedDays = win.size,
            average = Stats.average(win.values.map { it.kcal }),
            onTargetDays = win.count { (d, a) -> Stats.isOnTarget(a.kcal, goalFor(d).kcal) },
            proteinDays = win.count { (d, a) -> goalFor(d).protein.let { it > 0 && a.protein >= it } },
            macroShare = share,
            weekdayAverage = weekday,
            topFoods = top,
            avgMinuteWorkdays = avgByMeal(workdays),
            avgMinuteWeekend = avgByMeal(weekend),
            mealKcal = mealKcal,
            biggestMeal = biggest,
            pizzaKcal = pizzaKcal,
            meals = meals,
        )
    }

    private val UNIT_WORDS = setOf("g", "kg", "ml", "l", "stk", "stück", "stueck", "x", "scheibe", "scheiben", "portion", "portionen", "tasse", "el", "tl", "piece", "pieces", "slice", "slices", "cup", "tbsp", "tsp")

    /** Normalised name used to count the same food under different wordings: lower case, no amounts, brackets or extras, umlauts folded, plural endings dropped. */
    fun foodKey(name: String): String {
        var t = name.lowercase().replace(Regex("\\(.*?\\)"), " ").substringBefore(',')
        t = t.replace("ä", "a").replace("ö", "o").replace("ü", "u").replace("ß", "ss")
        for (sep in listOf(" mit ", " with ", " und ", " and ", " in ", " auf ")) t = t.substringBefore(sep)
        val words = t.split(Regex("[^a-z]+")).filter { it.isNotEmpty() && it !in UNIT_WORDS }
        val head = words.lastOrNull() ?: return ""
        return when {
            head.length > 5 && head.endsWith("en") -> head.dropLast(2)
            head.length > 4 && (head.endsWith("n") || head.endsWith("e") || head.endsWith("s")) -> head.dropLast(1)
            else -> head
        }
    }

    /**
     * Mean deviation (in %) of eaten kcal from burned kcal over finished, logged days of the window; null without data.
     * Signed: positive = ate more than burned. With [absolute] every day counts by its size only.
     */
    fun burnDeviation(byDay: Map<LocalDate, DayAgg>, burned: Map<LocalDate, Double>, today: LocalDate, absolute: Boolean = false, kcalGoal: Int = 0): Int? =
        burnDeviation(byDay, burned, today, absolute) { kcalGoal }

    fun burnDeviation(byDay: Map<LocalDate, DayAgg>, burned: Map<LocalDate, Double>, today: LocalDate, absolute: Boolean, kcalGoalFor: (LocalDate) -> Int): Int? {
        val diffs = byDay.filter { (d, a) -> d < today && d >= today.minusDays(WINDOW_DAYS.toLong()) && Stats.counts(a.kcal, kcalGoalFor(d)) }
            .mapNotNull { (d, a) -> burned[d]?.takeIf { it > 0 }?.let { (a.kcal - it) / it * 100 } }
            .map { if (absolute) Math.abs(it) else it }
        return if (diffs.isEmpty()) null else Math.round(diffs.average()).toInt()
    }

    /** Average of the days of one week that are over and reach 60 % of their goal; today and the future never count. */
    fun weekAverage(byDay: Map<LocalDate, DayAgg>, weekStart: LocalDate, today: LocalDate, kcalGoal: Int = 0): Int =
        weekAverage(byDay, weekStart, today) { kcalGoal }

    fun weekAverage(byDay: Map<LocalDate, DayAgg>, weekStart: LocalDate, today: LocalDate, kcalGoalFor: (LocalDate) -> Int): Int =
        Stats.average((0..6).map { weekStart.plusDays(it.toLong()) }.filter { it < today }
            .filter { Stats.counts(byDay[it]?.kcal, kcalGoalFor(it)) }.map { byDay[it]!!.kcal })

    fun weekTotal(byDay: Map<LocalDate, DayAgg>, weekStart: LocalDate): Int =
        (0..6).sumOf { byDay[weekStart.plusDays(it.toLong())]?.kcal ?: 0.0 }.toInt()

    fun weekStart(date: LocalDate, firstDay: DayOfWeek): LocalDate {
        var d = date
        while (d.dayOfWeek != firstDay) d = d.minusDays(1)
        return d
    }
}
