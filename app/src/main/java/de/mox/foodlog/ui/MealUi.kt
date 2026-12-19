package de.mox.foodlog.ui

import de.mox.foodlog.R
import de.mox.foodlog.data.db.Meal

fun Meal.labelRes(): Int = when (this) {
    Meal.BREAKFAST -> R.string.meal_breakfast
    Meal.LUNCH -> R.string.meal_lunch
    Meal.DINNER -> R.string.meal_dinner
    Meal.SNACK -> R.string.meal_snack
}

fun Meal.emoji(): String = when (this) {
    Meal.BREAKFAST -> "🌅"
    Meal.LUNCH -> "☀️"
    Meal.DINNER -> "🌙"
    Meal.SNACK -> "🍎"
}
