package de.mox.foodlog.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BurnTargetTest {
    @Test fun targetFollowsForecastToday() = assertEquals(2000, burnTarget(1900, 2500, isToday = true, offset = -500))

    @Test fun pastDaysUseWhatWasBurned() = assertEquals(2700, burnTarget(2400, null, isToday = false, offset = 300))

    @Test fun hiddenWithoutForecastOrSwitch() {
        assertNull(burnTarget(900, null, isToday = true, offset = -500))
        assertNull(burnTarget(1900, 2500, isToday = true, offset = null))
    }

    @Test fun neverNegative() = assertEquals(0, burnTarget(100, null, isToday = false, offset = -500))
}
