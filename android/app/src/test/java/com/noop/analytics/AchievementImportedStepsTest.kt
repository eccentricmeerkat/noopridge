package com.noop.analytics

import com.noop.data.AppleDaily
import com.noop.data.DailyMetric
import org.junit.Assert.assertEquals
import org.junit.Test

/** Imported step counts reach the achievement rules, which read them off the daily rows. */
class AchievementImportedStepsTest {
    @Test
    fun `imported steps fill days the strap has none for`() {
        val daily = listOf(
            DailyMetric(deviceId = "my-whoop", day = "2026-12-01"),
            DailyMetric(deviceId = "my-whoop", day = "2026-12-02", steps = 4000),
        )
        val imported = listOf(
            AppleDaily(deviceId = "health-connect", day = "2026-12-01", steps = 12000),
            AppleDaily(deviceId = "apple-health", day = "2026-12-01", steps = 9000),
            AppleDaily(deviceId = "health-connect", day = "2026-12-02", steps = 15000),
            AppleDaily(deviceId = "health-connect", day = "2026-12-03", steps = 31000),
        )

        val out = AchievementSyncWorker.withImportedSteps(daily, imported, "my-whoop").associate { it.day to it.steps }

        assertEquals(mapOf("2026-12-01" to 12000, "2026-12-02" to 4000, "2026-12-03" to 31000), out)
    }
}
