package de.mox.foodlog

import de.mox.foodlog.data.health.BurnBreakdown
import de.mox.foodlog.data.health.projectBurn
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BurnProjectionTest {
    private fun b(total: Double?, active: Double?, untilNow: Boolean) =
        BurnBreakdown(total, active, emptyList(), untilNow)

    @Test fun todayExtendsRestingRateToMidnight() {
        // 12:00 -> 720 min; resting so far 1000 kcal => 1000/720 per minute => 1440 min = 2000/day
        val p = projectBurn(b(1300.0, 300.0, true), LocalTime.of(12, 0))!!
        assertEquals(1000.0, p.basalSoFar, 0.001)
        assertEquals(2000.0, p.basalPerDay, 0.001)
        assertEquals(1300.0 + 1000.0, p.dayTotal, 0.001)
    }

    @Test fun pastDayIsComplete() {
        val p = projectBurn(b(2400.0, 500.0, false), LocalTime.of(9, 0))!!
        assertEquals(1900.0, p.basalPerDay, 0.001)
        assertEquals(2400.0, p.dayTotal, 0.001)
    }

    @Test fun tooEarlyOrMissingDataGivesNothing() {
        assertNull(projectBurn(b(100.0, 10.0, true), LocalTime.of(0, 30)))
        assertNull(projectBurn(b(null, 10.0, true), LocalTime.of(12, 0)))
        assertNull(projectBurn(b(1000.0, null, true), LocalTime.of(12, 0)))
    }
}
