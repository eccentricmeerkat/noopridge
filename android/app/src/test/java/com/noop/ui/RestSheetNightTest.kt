package com.noop.ui

import com.noop.data.DailyMetric
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The Rest sheet must report the same night as the Charge sheet before today's sleep is scored. */
class RestSheetNightTest {
    private val today = DailyMetric(deviceId = "my-whoop", day = "2026-12-20")
    private val lastNight = DailyMetric(deviceId = "my-whoop", day = "2026-12-19", totalSleepMin = 370.0)

    @Test
    fun aDayWithoutSleepYetUsesTheCarriedNight() {
        assertEquals(lastNight, restSheetNight(today, lastNight))
    }

    @Test
    fun aDayWithSleepUsesItsOwn() {
        val slept = today.copy(totalSleepMin = 420.0)
        assertEquals(slept, restSheetNight(slept, lastNight))
    }

    @Test
    fun withNothingCarriedTheDayItselfStands() {
        assertEquals(today, restSheetNight(today, null))
        assertNull(restSheetNight(null, null))
    }
}
