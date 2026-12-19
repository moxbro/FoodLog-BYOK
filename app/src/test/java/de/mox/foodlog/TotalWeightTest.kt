package de.mox.foodlog

import de.mox.foodlog.ui.add.distributeExtra
import de.mox.foodlog.ui.add.extraForTotal
import de.mox.foodlog.ui.add.totalWithExtra
import org.junit.Assert.assertEquals
import org.junit.Test

class TotalWeightTest {
    private val grams = listOf<Double?>(250.0, 60.0, 100.0, null)

    @Test fun totalCountsTickedItemsWithWeightOnly() {
        assertEquals(410.0, totalWithExtra(grams, setOf(0, 1, 2, 3), 0.0), 0.001)
        assertEquals(310.0, totalWithExtra(grams, setOf(0, 1), 0.0), 0.001)
    }

    @Test fun typedTotalGivesTheExtraAndKeepsTheRatio() {
        val extra = extraForTotal(grams, setOf(0, 1, 2), 820.0)
        assertEquals(410.0, extra, 0.001)
        assertEquals(820.0, totalWithExtra(grams, setOf(0, 1, 2), extra), 0.001)
        val adds = distributeExtra(grams, setOf(0, 1, 2), extra)
        assertEquals(250.0 * 2, 250.0 + adds[0], 0.001)
        assertEquals(60.0 * 2, 60.0 + adds[1], 0.001)
    }

    @Test fun lowerTotalGivesNegativeExtra() {
        assertEquals(-205.0, extraForTotal(grams, setOf(0, 1, 2), 205.0), 0.001)
        assertEquals(205.0, totalWithExtra(grams, setOf(0, 1, 2), -205.0), 0.001)
    }

    @Test fun unickedItemsStayOutOfTheTotal() {
        val extra = extraForTotal(grams, setOf(0), 500.0)
        assertEquals(250.0, extra, 0.001)
        assertEquals(500.0, totalWithExtra(grams, setOf(0), extra), 0.001)
    }
}
