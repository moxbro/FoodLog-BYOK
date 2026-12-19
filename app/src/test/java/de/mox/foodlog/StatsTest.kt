package de.mox.foodlog

import de.mox.foodlog.data.db.Meal
import de.mox.foodlog.data.repo.FoodRepository
import de.mox.foodlog.ui.add.AddViewModel
import de.mox.foodlog.util.Stats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class StatsTest {
    private val today = LocalDate.of(2026, 10, 15)

    @Test
    fun targetWindowIs80To110Percent() {
        assertFalse(Stats.isOnTarget(null, 2000))
        assertFalse(Stats.isOnTarget(0.0, 2000))
        assertFalse(Stats.isOnTarget(1500.0, 2000))
        assertTrue(Stats.isOnTarget(1600.0, 2000))
        assertTrue(Stats.isOnTarget(2200.0, 2000))
        assertFalse(Stats.isOnTarget(2201.0, 2000))
    }

    @Test
    fun streakCountsBackFromToday() {
        val totals = mapOf(
            today to 1900.0,
            today.minusDays(1) to 2100.0,
            today.minusDays(2) to 2000.0,
            today.minusDays(3) to 900.0,
            today.minusDays(4) to 2000.0,
        )
        assertEquals(3, Stats.streak(totals, 2000, today))
    }

    @Test
    fun unfinishedTodayDoesNotBreakStreak() {
        val totals = mapOf(
            today to 300.0,
            today.minusDays(1) to 2000.0,
            today.minusDays(2) to 1900.0,
        )
        assertEquals(2, Stats.streak(totals, 2000, today))
    }

    @Test
    fun streakIsZeroWithoutData() {
        assertEquals(0, Stats.streak(emptyMap(), 2000, today))
    }

    @Test
    fun averageIgnoresEmptyDays() {
        assertEquals(2000, Stats.average(listOf(0.0, 1800.0, 2200.0, 0.0)))
        assertEquals(0, Stats.average(listOf(0.0, 0.0)))
    }

    @Test
    fun templateKeyNormalisesCaseAndWhitespace() {
        assertEquals("pizza margherita", FoodRepository.templateKey("  Pizza   Margherita "))
    }

    @Test
    fun mealDefaultsFollowTimeOfDay() {
        assertEquals(Meal.BREAKFAST, AddViewModel.mealForNow(LocalTime.of(8, 0)))
        assertEquals(Meal.LUNCH, AddViewModel.mealForNow(LocalTime.of(12, 30)))
        assertEquals(Meal.SNACK, AddViewModel.mealForNow(LocalTime.of(15, 30)))
        assertEquals(Meal.DINNER, AddViewModel.mealForNow(LocalTime.of(19, 0)))
        assertEquals(Meal.SNACK, AddViewModel.mealForNow(LocalTime.of(23, 30)))
    }

    @Test
    fun pastDaysGetTypicalMealTime() {
        val now = LocalDateTime.of(2026, 10, 15, 21, 0)
        val past = AddViewModel.timestampFor(today.minusDays(1), Meal.BREAKFAST, now)
        val current = AddViewModel.timestampFor(today, Meal.BREAKFAST, now)
        val zone = java.time.ZoneId.systemDefault()
        assertEquals(
            LocalDateTime.of(2026, 10, 14, 8, 0).atZone(zone).toInstant().toEpochMilli(),
            past,
        )
        assertEquals(now.atZone(zone).toInstant().toEpochMilli(), current)
    }
}
