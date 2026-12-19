package de.mox.foodlog

import de.mox.foodlog.ui.add.ItemForm
import org.junit.Assert.assertEquals
import org.junit.Test

class ItemScalingTest {
    private val base = ItemForm(key = 1, name = "Rice", grams = "200", kcal = "260", carbs = "56", protein = "5", fat = "0.5", fiber = "1")

    @Test fun halvingGramsHalvesNutrition() {
        val r = base.withGrams("100")
        assertEquals("130", r.kcal); assertEquals("28", r.carbs); assertEquals("2.5", r.protein)
    }

    @Test fun clearingAndRetypingKeepsReference() {
        val r = base.withGrams("").withGrams("3").withGrams("30").withGrams("300")
        assertEquals("390", r.kcal); assertEquals("84", r.carbs)
    }

    @Test fun manualNutrientEditResetsReference() {
        val edited = base.withGrams("100").copy(kcal = "200", ref = null)
        val r = edited.withGrams("200")
        assertEquals("400", r.kcal)
    }

    @Test fun noGramsMeansNoScaling() {
        val r = base.copy(grams = "").withGrams("150")
        assertEquals("260", r.kcal)
    }

    @Test fun typingAmountDigitByDigitKeepsNutrition() {
        val r = base.copy(grams = "").withGrams("1").withGrams("15").withGrams("150")
        assertEquals("260", r.kcal); assertEquals("56", r.carbs)
    }

    @Test fun editingNutritionAfterTypedAmountEnablesScaling() {
        val r = base.copy(grams = "").withGrams("100").copy(kcal = "200", ref = null).withGrams("200")
        assertEquals("400", r.kcal)
    }
}
