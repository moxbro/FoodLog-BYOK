package de.mox.foodlog.data.settings

/** Macro nutrients with an adjustable display order; kcal is always shown first and is not part of this. */
enum class Nutrient {
    PROTEIN, CARBS, FAT, FIBER;

    fun goal(goals: NutritionGoals): Int = when (this) {
        PROTEIN -> goals.protein
        CARBS -> goals.carbs
        FAT -> goals.fat
        FIBER -> goals.fiber
    }

    companion object {
        val DEFAULT_ORDER: List<Nutrient> = entries.toList()

        /** Parses a stored order, tolerating unknown/missing/duplicate names. */
        fun parseOrder(raw: String?): List<Nutrient> {
            val parsed = raw.orEmpty().split(',').mapNotNull { name -> entries.firstOrNull { it.name == name.trim() } }.distinct()
            return parsed + entries.filter { it !in parsed }
        }

        fun serialize(order: List<Nutrient>): String = order.joinToString(",") { it.name }
    }
}
