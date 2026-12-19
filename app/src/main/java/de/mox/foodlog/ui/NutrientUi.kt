package de.mox.foodlog.ui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import de.mox.foodlog.R
import de.mox.foodlog.data.settings.Nutrient
import de.mox.foodlog.ui.theme.NutrientColors

val Nutrient.labelRes: Int
    get() = when (this) {
        Nutrient.PROTEIN -> R.string.nutrient_protein
        Nutrient.CARBS -> R.string.nutrient_carbs
        Nutrient.FAT -> R.string.nutrient_fat
        Nutrient.FIBER -> R.string.nutrient_fiber
    }

fun Nutrient.color(colors: NutrientColors): Color = when (this) {
    Nutrient.PROTEIN -> colors.protein
    Nutrient.CARBS -> colors.carbs
    Nutrient.FAT -> colors.fat
    Nutrient.FIBER -> colors.fiber
}

/** The nutrients the user tracks; provided at the root, read wherever single nutrients are drawn. */
val LocalTrackedNutrients = compositionLocalOf { Nutrient.entries.toSet() }

/** Whether everything that needs a language model is switched on. */
val LocalAiEnabled = compositionLocalOf { true }

/** The stacked carbs/protein/fat shares only make sense while all three are tracked. */
val Set<Nutrient>.hasAllMacros: Boolean get() = containsAll(listOf(Nutrient.CARBS, Nutrient.PROTEIN, Nutrient.FAT))
