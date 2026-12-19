package de.mox.foodlog.ui

import de.mox.foodlog.data.db.Meal

/** Placeholder content so the design can be reviewed before logging is implemented. */
data class DemoItem(val name: String, val kcal: Int)

object DemoData {
    val meals: Map<Meal, List<DemoItem>> = mapOf(
        Meal.BREAKFAST to listOf(DemoItem("Haferflocken mit Banane & Walnüssen", 420)),
        Meal.LUNCH to listOf(DemoItem("Hähnchen-Reis-Bowl", 640)),
        Meal.DINNER to emptyList(),
        Meal.SNACK to listOf(DemoItem("Skyr mit Beeren", 180), DemoItem("Proteinriegel", 210)),
    )

    const val carbs = 162
    const val protein = 84
    const val fat = 46
    const val fiber = 21
    const val burnedKcal = 340

    val frequent = listOf(
        "Haferflocken mit Banane",
        "Skyr mit Beeren",
        "Kaffee mit Hafermilch",
        "Hähnchen-Reis-Bowl",
        "Vollkornbrot mit Ei",
    )

    val weekKcal = listOf(2150, 2380, 1980, 2290, 2210, 1600, 1450)
    const val streakDays = 5
}
