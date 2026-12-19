package de.mox.foodlog

import de.mox.foodlog.data.repo.DraftItem
import de.mox.foodlog.data.repo.FrequentFood
import de.mox.foodlog.data.repo.listOrder
import de.mox.foodlog.data.db.FoodFavorite
import de.mox.foodlog.data.db.FoodTemplate
import de.mox.foodlog.ui.add.distributeExtra
import de.mox.foodlog.ui.add.atGrams
import de.mox.foodlog.ui.add.plusGrams
import org.junit.Assert.assertEquals
import org.junit.Test

class PortionTest {
    private val grams = listOf<Double?>(250.0, 150.0, 100.0, 15.0)

    @Test fun extraIsSplitInProportionOverTickedItems() {
        val adds = distributeExtra(grams, setOf(0, 1, 2), 100.0)
        assertEquals(50.0, adds[0], 1e-9)
        assertEquals(30.0, adds[1], 1e-9)
        assertEquals(20.0, adds[2], 1e-9)
        assertEquals(0.0, adds[3], 1e-9)
        assertEquals(100.0, adds.sum(), 1e-9)
    }

    @Test fun untickedItemsStayUntouched() {
        val adds = distributeExtra(grams, setOf(0), 40.0)
        assertEquals(listOf(40.0, 0.0, 0.0, 0.0), adds)
    }

    @Test fun itemsWithoutWeightGetNothingAndDoNotCount() {
        val adds = distributeExtra(listOf(200.0, null, 0.0), setOf(0, 1, 2), 50.0)
        assertEquals(listOf(50.0, 0.0, 0.0), adds)
    }

    @Test fun nothingTickedOrNoExtraChangesNothing() {
        assertEquals(List(4) { 0.0 }, distributeExtra(grams, emptySet(), 80.0))
        assertEquals(List(4) { 0.0 }, distributeExtra(grams, setOf(0, 1), 0.0))
    }

    @Test fun nutritionGrowsWithTheWeight() {
        val item = DraftItem("Gnocchi", 250.0, 375.0, 80.0, 9.0, 1.0, 2.0)
        val more = item.plusGrams(50.0)
        assertEquals(300.0, more.grams!!, 1e-9)
        assertEquals(450.0, more.kcal, 1e-9)
        assertEquals(96.0, more.carbs, 1e-9)
        assertEquals(10.8, more.protein, 1e-9)
        assertEquals(item, item.plusGrams(0.0))
        val noWeight = item.copy(grams = null)
        assertEquals(noWeight, noWeight.plusGrams(30.0))
    }

    @Test fun negativeExtraTakesAwayInProportion() {
        val adds = distributeExtra(grams, setOf(0, 1, 2), -50.0)
        assertEquals(-25.0, adds[0], 1e-9)
        assertEquals(-15.0, adds[1], 1e-9)
        assertEquals(-10.0, adds[2], 1e-9)
        assertEquals(0.0, adds[3], 1e-9)
    }

    @Test fun takingAwayMoreThanThereIsEmptiesButNeverGoesBelowZero() {
        val adds = distributeExtra(listOf(100.0, 50.0), setOf(0, 1), -1000.0)
        assertEquals(-100.0, adds[0], 1e-9)
        assertEquals(-50.0, adds[1], 1e-9)
        val item = DraftItem("x", 100.0, 200.0, 10.0, 10.0, 10.0, 1.0)
        val gone = item.plusGrams(-500.0)
        assertEquals(0.0, gone.grams!!, 1e-9)
        assertEquals(0.0, gone.kcal, 1e-9)
    }

    @Test fun singleWeightsCanBeSetPerItem() {
        val item = DraftItem("Skyr", 250.0, 150.0, 10.0, 27.0, 1.0, 0.0)
        val more = item.atGrams(300.0)
        assertEquals(300.0, more.grams!!, 1e-9)
        assertEquals(180.0, more.kcal, 1e-9)
        assertEquals(item, item.atGrams(null))
        assertEquals(item, item.atGrams(0.0))
        assertEquals(125.0, item.atGrams(125.0).grams!!, 1e-9)
    }

    private fun fav(name: String, uses: Int) =
        FrequentFood.Favorite(FoodFavorite(nameKey = name.lowercase(), name = name, itemsJson = "[]", kcal = 1.0, updatedAt = 0), emptyList(), uses)
    private fun single(name: String, uses: Int) =
        FrequentFood.Single(FoodTemplate(nameKey = name.lowercase(), name = name, kcal = 1.0, carbs = 0.0, protein = 0.0, fat = 0.0, fiber = 0.0, useCount = uses, lastUsed = 0))

    @Test fun favoritesComeFirstThenEachGroupByUse() {
        val order = listOrder(
            favorites = listOf(fav("Skyr", 3), fav("Apfel", 9)),
            frequent = listOf(single("Brot", 4), single("Apfel", 9), single("Reis", 12)),
            keyOf = { it.lowercase() },
        ).map { it.name }
        assertEquals(listOf("Apfel", "Skyr", "Reis", "Brot"), order)
    }
}
