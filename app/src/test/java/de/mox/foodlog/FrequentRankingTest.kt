package de.mox.foodlog

import de.mox.foodlog.data.db.FoodTemplate
import de.mox.foodlog.data.repo.FrequentFood
import de.mox.foodlog.data.repo.FrequentRanking
import org.junit.Assert.assertEquals
import org.junit.Test

class FrequentRankingTest {
    private fun food(name: String, uses: Int, hour: Int) = FrequentFood.Single(
        FoodTemplate(nameKey = name, name = name, kcal = 100.0, carbs = 0.0, protein = 0.0, fat = 0.0, fiber = 0.0,
            useCount = uses, lastUsed = 0, minuteSum = uses * hour * 60),
    )

    @Test fun morningFoodsComeFirstInTheMorning() {
        val all = listOf(food("Pasta", 10, 19), food("Müsli", 8, 8))
        assertEquals("Müsli", FrequentRanking.rank(all, 8 * 60, 2).first().name)
        assertEquals("Pasta", FrequentRanking.rank(all, 19 * 60, 2).first().name)
    }

    @Test fun veryFrequentFoodsStayVisibleAtOddTimes() {
        val all = listOf(food("Kaffee", 100, 8), food("Snack", 2, 15))
        assertEquals("Kaffee", FrequentRanking.rank(all, 15 * 60, 2).first().name)
    }

    @Test fun wrapsAroundMidnight() {
        val all = listOf(food("Nachtsnack", 5, 23), food("Frühstück", 5, 12))
        assertEquals("Nachtsnack", FrequentRanking.rank(all, 30, 2).first().name)
    }

    @Test fun respectsLimit() {
        assertEquals(1, FrequentRanking.rank(listOf(food("a", 1, 1), food("b", 1, 1)), 0, 1).size)
    }

    @Test fun misspelledQueryStillFindsTheFood() {
        val all = listOf(food("Donut mit Zucker", 3, 600), food("Pasta", 5, 700))
        assertEquals(listOf("Donut mit Zucker"), FrequentRanking.rank(all, 12 * 60, 5, "dounout").map { it.name })
        assertEquals(listOf("Donut mit Zucker"), FrequentRanking.rank(all, 12 * 60, 5, "donat").map { it.name })
        assertEquals(listOf("Pasta"), FrequentRanking.rank(all, 12 * 60, 5, "psata").map { it.name })
        assertEquals(emptyList<String>(), FrequentRanking.rank(all, 12 * 60, 5, "pizza"))
        assertEquals(emptyList<String>(), FrequentRanking.rank(all, 12 * 60, 5, "dan")) // short words need an exact hit
    }

    @Test fun exactHitsComeBeforeMisspellings() {
        val all = listOf(food("Donat", 9, 600), food("Donut", 1, 600))
        assertEquals("Donut", FrequentRanking.rank(all, 12 * 60, 5, "donut").first().name)
    }

    @Test fun umlautsAreFolded() {
        assertEquals(0, de.mox.foodlog.util.NameMatch.penalty("Müsli", "musli"))
        assertEquals(0, de.mox.foodlog.util.NameMatch.penalty("Käse", "KASE"))
    }
}
