package de.mox.foodlog

import de.mox.foodlog.util.BurnDay
import de.mox.foodlog.util.BurnWeek
import de.mox.foodlog.util.burnWeek
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class BurnCardTest {
    @Test
    fun weekUsesOnlyCountingDaysWithBurnData() {
        val today = LocalDate.of(2026, 12, 18)
        val d = { n: Long -> today.minusDays(n) }
        val eaten = mapOf(today to 500.0, d(1) to 2000.0, d(2) to 800.0, d(3) to 1800.0, d(8) to 2000.0)
        val burn = mapOf(d(1) to BurnDay(2300, 400), d(2) to BurnDay(2200, 300), d(8) to BurnDay(2000, 100), today to BurnDay(900, 50))
        // d2 is below 60 % of the goal, d3 has no burn data, today and d8 are outside the window.
        assertEquals(BurnWeek(balance = -300, days = 1, activeAverage = 350), burnWeek(today, eaten, burn) { 2000 })
    }
}
