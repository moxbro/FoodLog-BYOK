package de.mox.foodlog

import de.mox.foodlog.data.db.Meal
import de.mox.foodlog.util.HistoryStats
import de.mox.foodlog.util.LoggedMealStat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class HistoryStatsTest {
    private val today = LocalDate.of(2026, 10, 14) // Wednesday

    private fun meal(daysAgo: Int, kcal: Double, meal: Meal = Meal.LUNCH, minute: Int = 12 * 60, names: List<String> = listOf("Reis"), protein: Double = 20.0) =
        LoggedMealStat(today.minusDays(daysAgo.toLong()), minute, meal, "m", kcal, protein, kcal / 8, kcal / 36, names)

    @Test fun averageIgnoresTodayAndEmptyDays() {
        val r = HistoryStats.compute(listOf(meal(0, 3000.0), meal(1, 2000.0), meal(3, 1400.0)), today, 2000, 100)
        assertEquals(1700, r.average)
        assertEquals(2, r.loggedDays)
    }

    @Test fun daysBelow60PercentOfGoalAreNotCounted() {
        // goal 2000: 1100 (55 %) is left out, 1200 (60 %) counts
        val r = HistoryStats.compute(listOf(meal(1, 2000.0), meal(2, 1200.0), meal(3, 1100.0)), today, 2000, 100)
        assertEquals(1600, r.average)
        assertEquals(2, r.loggedDays)
        val start = LocalDate.of(2026, 10, 12)
        assertEquals(1600, HistoryStats.weekAverage(r.byDay, start.minusDays(0), today, 2000))
    }

    @Test fun weekAverageSkipsTodayAndTheFuture() {
        val r = HistoryStats.compute(listOf(meal(0, 3000.0), meal(1, 2000.0), meal(2, 1000.0)), today, 2000, 100)
        val start = LocalDate.of(2026, 10, 12) // Monday of today's week
        assertEquals(1500, HistoryStats.weekAverage(r.byDay, start, today))
        assertEquals(6000, HistoryStats.weekTotal(r.byDay, start))
    }

    @Test fun weekStartFollowsTheFirstDayOfTheWeek() {
        assertEquals(LocalDate.of(2026, 10, 12), HistoryStats.weekStart(today, DayOfWeek.MONDAY))
        assertEquals(LocalDate.of(2026, 10, 11), HistoryStats.weekStart(today, DayOfWeek.SUNDAY))
    }

    @Test fun topFoodsCountRepeatsCaseInsensitively() {
        val r = HistoryStats.compute(
            listOf(meal(1, 500.0, names = listOf("Skyr", "Banane")), meal(2, 500.0, names = listOf("skyr")), meal(3, 500.0, names = listOf("Reis"))),
            today, 2000, 100,
        )
        assertEquals(1, r.topFoods.size)
        assertEquals(2, r.topFoods[0].count)
    }

    @Test fun typicalMealTimesAreSplitIntoWorkdaysAndWeekend() {
        // today is Wednesday 14 Oct: 2 days ago = Monday, 4 days ago = Saturday, 3 days ago = Sunday
        val r = HistoryStats.compute(
            listOf(
                meal(2, 400.0, Meal.BREAKFAST, minute = 7 * 60), meal(7, 400.0, Meal.BREAKFAST, minute = 9 * 60),
                meal(4, 400.0, Meal.BREAKFAST, minute = 10 * 60), meal(3, 400.0, Meal.BREAKFAST, minute = 11 * 60),
                meal(2, 600.0, Meal.DINNER, minute = 21 * 60), meal(4, 600.0, Meal.DINNER, minute = 23 * 60),
            ),
            today, 2000, 100,
        )
        assertEquals(8 * 60, r.avgMinuteWorkdays[Meal.BREAKFAST])
        assertEquals(10 * 60 + 30, r.avgMinuteWeekend[Meal.BREAKFAST])
    }

    @Test fun mealKcalAveragesTheDaysAMealWasEaten() {
        // breakfast on two days (300 + 100 kcal on one, 200 on the other), lunch once, no dinner; today is ignored
        val r = HistoryStats.compute(
            listOf(
                meal(1, 300.0, Meal.BREAKFAST), meal(1, 100.0, Meal.BREAKFAST), meal(2, 200.0, Meal.BREAKFAST),
                meal(1, 700.0, Meal.LUNCH), meal(0, 5000.0, Meal.DINNER),
            ),
            today, 300, 100,
        )
        assertEquals(300, r.mealKcal[Meal.BREAKFAST])
        assertEquals(700, r.mealKcal[Meal.LUNCH])
        assertNull(r.mealKcal[Meal.DINNER])
    }

    @Test fun pizzaWindowIsThirtyDaysWithoutToday() {
        val r = HistoryStats.compute(
            listOf(meal(0, 900.0), meal(1, 800.0), meal(30, 400.0), meal(31, 5000.0)),
            today, 2000, 100,
        )
        assertEquals(1200, r.pizzaKcal)
    }

    @Test fun topFoodsListsUpToTen() {
        val names = ('a'..'l').map { "Frucht${it}x" }
        val meals = names.flatMapIndexed { i, n -> listOf(meal(1 + i, 100.0, names = listOf(n)), meal(14 + i, 100.0, names = listOf(n))) }
        assertEquals(10, HistoryStats.compute(meals, today, 2000, 100).topFoods.size)
    }

    @Test fun noDataGivesEmptyStats() {
        val r = HistoryStats.compute(emptyList(), today, 2000, 100)
        assertNull(r.macroShare)
        assertEquals(0, r.average)
    }

    @Test
    fun burnDeviationAveragesAbsolutePercentOverFinishedDays() {
        val today = LocalDate.of(2026, 10, 18)
        val d1 = today.minusDays(1); val d2 = today.minusDays(2)
        val byDay = mapOf(
            d1 to de.mox.foodlog.util.DayAgg(1800.0, 0.0, 0.0, 0.0, 3),
            d2 to de.mox.foodlog.util.DayAgg(2400.0, 0.0, 0.0, 0.0, 3),
            today to de.mox.foodlog.util.DayAgg(500.0, 0.0, 0.0, 0.0, 1),
        )
        val burned = mapOf(d1 to 2000.0, d2 to 2000.0, today to 2000.0)
        assertEquals(15, HistoryStats.burnDeviation(byDay, burned, today, absolute = true)) // (10% + 20%) / 2
        assertEquals(5, HistoryStats.burnDeviation(byDay, burned, today)) // (-10% + 20%) / 2
        assertNull(HistoryStats.burnDeviation(byDay, emptyMap(), today))
    }

    @Test
    fun favouritesCountSameFoodUnderDifferentWordings() {
        assertEquals(HistoryStats.foodKey("Apfel"), HistoryStats.foodKey("Äpfel, roh"))
        assertEquals(HistoryStats.foodKey("Apfel"), HistoryStats.foodKey("1 Apfel (150 g)"))
        assertEquals(HistoryStats.foodKey("Apfel"), HistoryStats.foodKey("Roter Apfel"))
        assertEquals(HistoryStats.foodKey("Banane"), HistoryStats.foodKey("Bananen"))
        val today = LocalDate.of(2026, 10, 18)
        fun meal(d: Int, vararg names: String) = LoggedMealStat(
            date = today.minusDays(d.toLong()), minuteOfDay = 600, meal = Meal.SNACK, title = "", kcal = 300.0,
            protein = 0.0, carbs = 0.0, fat = 0.0, itemNames = names.toList(),
        )
        val r = HistoryStats.compute(listOf(meal(1, "Apfel", "Joghurt"), meal(2, "Äpfel, roh", "Müsli"), meal(3, "Apfel")), today, 2000, 100)
        assertEquals("Apfel", r.topFoods.first().name)
        assertEquals(3, r.topFoods.first().count)
    }

    @Test fun everyDayIsJudgedAgainstItsOwnGoal() {
        // 2000 kcal on a 3000 kcal day is 67 %: counts, but is not on target; on a 2000 kcal day it is on target
        val meals = listOf(meal(1, 2000.0), meal(2, 2000.0), meal(3, 1500.0))
        val goalFor = { d: java.time.LocalDate -> if (d == today.minusDays(2)) de.mox.foodlog.data.settings.NutritionGoals(kcal = 3000) else de.mox.foodlog.data.settings.NutritionGoals(kcal = 2000) }
        val r = HistoryStats.compute(meals, today, goalFor)
        assertEquals(3, r.loggedDays)
        assertEquals(1, r.onTargetDays) // day 1 only; day 2 is 67 % of 3000, day 3 is 75 % of 2000
        assertEquals(1, r.streak) // yesterday on target, the day before not
        // the 60 % rule is per day as well: 1500 of 3000 is 50 % and would not count
        val strict = HistoryStats.compute(listOf(meal(1, 1500.0)), today) { de.mox.foodlog.data.settings.NutritionGoals(kcal = 3000) }
        assertEquals(0, strict.loggedDays)
    }
}
