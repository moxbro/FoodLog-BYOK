package de.mox.foodlog

import de.mox.foodlog.data.db.Meal
import de.mox.foodlog.util.DayAgg
import de.mox.foodlog.util.DayStatus
import de.mox.foodlog.util.HistoryCards
import de.mox.foodlog.util.LoggedMealStat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class HistoryCardsTest {
    private val today = LocalDate.of(2026, 10, 14) // Wednesday

    private fun meal(daysAgo: Int, kcal: Double, type: Meal = Meal.LUNCH, minute: Int = 12 * 60, title: String = "m") =
        LoggedMealStat(today.minusDays(daysAgo.toLong()), minute, type, title, kcal, kcal / 8, kcal / 2 / 4, kcal / 4 / 9, listOf("x"))

    @Test fun topMealsAreBiggestFirstAndRespectTheRange() {
        val meals = listOf(meal(1, 500.0), meal(2, 900.0, title = "big"), meal(40, 2000.0, title = "old"), meal(0, 700.0, title = "today"))
        assertEquals(listOf("big", "today", "m"), HistoryCards.topMeals(meals, today, 30).map { it.title })
        assertEquals("old", HistoryCards.topMeals(meals, today, null).first().title)
    }

    @Test fun macroShareOfAMealSumsToOne() {
        val m = HistoryCards.topMeals(listOf(meal(1, 800.0)), today, 30).single().mix
        assertEquals(1f, m.carbs + m.protein + m.fat, 0.001f)
    }

    @Test fun mealTypeAverageSumsSnacksPerDayAndIgnoresToday() {
        val meals = listOf(meal(1, 100.0, Meal.SNACK), meal(1, 200.0, Meal.SNACK), meal(2, 400.0, Meal.SNACK), meal(0, 999.0, Meal.SNACK), meal(1, 600.0, Meal.DINNER))
        val stats = HistoryCards.mealTypeStats(meals, today, 30)
        assertEquals(listOf(Meal.DINNER, Meal.SNACK), stats.map { it.meal })
        val snack = stats.last()
        assertEquals(listOf(300, 400), snack.perDay)
        assertEquals(350, snack.average)
        assertEquals(350.0, snack.median, 0.001)
    }

    @Test fun rangeAllIncludesOldDays() {
        val meals = listOf(meal(5, 500.0, Meal.BREAKFAST), meal(100, 900.0, Meal.BREAKFAST))
        assertEquals(500, HistoryCards.mealTypeStats(meals, today, 30).single().average)
        assertEquals(700, HistoryCards.mealTypeStats(meals, today, null).single().average)
    }

    @Test fun weekdayStatsAverageByWeekday() {
        val byDay = mapOf(
            today.minusDays(7) to DayAgg(2000.0, 100.0, 250.0, 70.0, 3), // Wednesday
            today.minusDays(14) to DayAgg(1000.0, 50.0, 125.0, 35.0, 2), // Wednesday
            today.minusDays(1) to DayAgg(1800.0, 90.0, 225.0, 63.0, 3), // Tuesday
        )
        val w = HistoryCards.weekdayStats(byDay, today, 30)
        assertEquals(1500, w[DayOfWeek.WEDNESDAY]!!.kcal)
        assertEquals(1800, w[DayOfWeek.TUESDAY]!!.kcal)
        assertTrue(w[DayOfWeek.MONDAY] == null)
    }

    @Test fun dayStatusUsesTheStreakLimits() {
        assertEquals(DayStatus.NONE, HistoryCards.dayStatus(null, 2000))
        assertEquals(DayStatus.UNDER, HistoryCards.dayStatus(1500.0, 2000))
        assertEquals(DayStatus.ON, HistoryCards.dayStatus(2200.0, 2000))
        assertEquals(DayStatus.OVER, HistoryCards.dayStatus(2300.0, 2000))
    }

    @Test fun workdayAndWeekendAverages() {
        val byDay = mapOf(
            LocalDate.of(2026, 10, 12) to DayAgg(2000.0, 0.0, 0.0, 0.0, 1), // Monday
            LocalDate.of(2026, 10, 9) to DayAgg(1800.0, 0.0, 0.0, 0.0, 1), // Friday
            LocalDate.of(2026, 10, 10) to DayAgg(2600.0, 0.0, 0.0, 0.0, 1), // Saturday
        )
        val (work, weekend) = HistoryCards.workdayWeekend(byDay, today, 30)
        assertEquals(1900, work)
        assertEquals(2600, weekend)
        assertNull(HistoryCards.workdayWeekend(emptyMap(), today, 30).first)
    }

    @Test fun balanceIsARunningTotalOfLoggedDays() {
        val byDay = mapOf(
            today.minusDays(3) to DayAgg(2200.0, 0.0, 0.0, 0.0, 1),
            today.minusDays(2) to DayAgg(1500.0, 0.0, 0.0, 0.0, 1),
            today.minusDays(1) to DayAgg(2000.0, 0.0, 0.0, 0.0, 1),
            today.minusDays(0) to DayAgg(5000.0, 0.0, 0.0, 0.0, 1), // today never counts
        )
        assertEquals(listOf(200, -300, -300), HistoryCards.balance(byDay, today, 2000))
        // burned line: one value per day of the goal line, null until the first day with burned energy, then carried on
        val days = byDay.keys.filter { HistoryCards.inRange(it, today, 30) }.sorted()
        val burn = HistoryCards.burnBalance(byDay, today, { 2000 }, mapOf(days[1] to byDay.getValue(days[1]).kcal + 100))
        assertEquals(listOf(null, -100, -100), burn)
    }

    @Test fun eatingWindowAveragesFirstAndLastMeal() {
        val meals = listOf(
            meal(1, 300.0, Meal.BREAKFAST, 7 * 60), meal(1, 600.0, Meal.DINNER, 20 * 60),
            meal(2, 300.0, Meal.BREAKFAST, 9 * 60), meal(2, 600.0, Meal.DINNER, 18 * 60),
        )
        val w = HistoryCards.eatingWindow(meals, today, 30)!!
        assertEquals(8 * 60, w.firstMinute)
        assertEquals(19 * 60, w.lastMinute)
        assertEquals(2, w.days)
        assertNull(HistoryCards.eatingWindow(emptyList(), today, 30))
    }

    @Test fun consistencyIsTheStandardDeviation() {
        val byDay = mapOf(today.minusDays(1) to DayAgg(1800.0, 0.0, 0.0, 0.0, 1), today.minusDays(2) to DayAgg(2200.0, 0.0, 0.0, 0.0, 1))
        assertEquals(200, HistoryCards.consistency(byDay, today, 30)!!.deviation)
        assertNull(HistoryCards.consistency(mapOf(today.minusDays(1) to DayAgg(1800.0, 0.0, 0.0, 0.0, 1)), today, 30))
    }
}
