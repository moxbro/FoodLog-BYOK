package de.mox.foodlog

import de.mox.foodlog.data.db.Meal
import de.mox.foodlog.data.repo.LoggedMeal
import de.mox.foodlog.data.repo.MealClassifier
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

class MealClassifierTest {
    private val hour = 60 * 60 * 1000L
    private val noon = 12 * hour

    @Test
    fun smallMealWithinAnHourJoinsMainMeal() {
        val logged = listOf(LoggedMeal(noon, Meal.LUNCH))
        assertEquals(Meal.LUNCH, MealClassifier.classify(noon + 50 * 60 * 1000, 150.0, LocalTime.of(12, 50), logged))
        assertEquals(Meal.LUNCH, MealClassifier.classify(noon - hour, 150.0, LocalTime.of(11, 0), logged))
    }

    @Test
    fun smallMealFurtherAwayIsSnack() {
        val logged = listOf(LoggedMeal(noon, Meal.LUNCH))
        assertEquals(Meal.SNACK, MealClassifier.classify(noon + hour + 60_000, 150.0, LocalTime.of(13, 1), logged))
        assertEquals(Meal.SNACK, MealClassifier.classify(noon, 150.0, LocalTime.of(12, 0), emptyList()))
    }

    @Test
    fun otherSnacksDoNotAttractSmallMeals() {
        val logged = listOf(LoggedMeal(noon, Meal.SNACK))
        assertEquals(Meal.SNACK, MealClassifier.classify(noon + 10 * 60_000, 100.0, LocalTime.of(12, 10), logged))
    }

    @Test
    fun nearestMainMealWins() {
        val logged = listOf(LoggedMeal(noon, Meal.LUNCH), LoggedMeal(noon + 100 * 60_000, Meal.DINNER))
        assertEquals(Meal.DINNER, MealClassifier.classify(noon + 70 * 60_000, 200.0, LocalTime.of(13, 10), logged))
    }

    @Test
    fun largerMealFollowsTheClock() {
        assertEquals(Meal.BREAKFAST, MealClassifier.classify(0, 500.0, LocalTime.of(7, 30), emptyList()))
        assertEquals(Meal.LUNCH, MealClassifier.classify(0, 650.0, LocalTime.of(13, 0), emptyList()))
        assertEquals(Meal.DINNER, MealClassifier.classify(0, 700.0, LocalTime.of(19, 0), emptyList()))
        assertEquals(Meal.DINNER, MealClassifier.classify(0, 700.0, LocalTime.of(23, 30), emptyList()))
    }

    @Test
    fun mainMealStartsAt450Kcal() {
        assertEquals(Meal.LUNCH, MealClassifier.classify(0, 450.0, LocalTime.of(13, 0), emptyList()))
        assertEquals(Meal.SNACK, MealClassifier.classify(0, 449.9, LocalTime.of(13, 0), emptyList()))
    }
}
