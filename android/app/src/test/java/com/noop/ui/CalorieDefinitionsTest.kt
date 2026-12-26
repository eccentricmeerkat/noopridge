package com.noop.ui

import com.noop.analytics.FusionSource
import com.noop.analytics.MetricArbitrationPolicy
import com.noop.data.WhoopRepository
import com.noop.data.WorkoutRow
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The owner's three calorie figures: total from the strap, Ridge workouts only, and Health Connect's own. */
class CalorieDefinitionsTest {
    private fun workout(source: String, start: Long, kcal: Double) =
        WorkoutRow(deviceId = "d", startTs = start, endTs = start + 600, sport = "Running", source = source, energyKcal = kcal)

    @Test
    fun `active calories count only workouts recorded or saved in Ridge`() {
        val noon = 1_796_126_400L
        val rows = listOf(
            workout("manual", noon, 200.0),
            workout("health-connect", noon, 260.0), // an imported copy of the same run
            workout("health-connect", noon + 7_200, 90.0),
            workout("my-whoop", noon + 14_400, 400.0),
        )
        assertEquals(listOf(200.0), CalorieMetrics.workoutKcalByDay(rows, ZoneOffset.UTC).values.toList())
    }

    @Test
    fun `no Apple active-only value fills the total, and the strap total never fills Active Energy`() {
        assertNull(WhoopRepository.appleCompatibleKey("active_kcal"))
    }

    @Test
    fun `the strap outranks a phone for calories`() {
        val strap = MetricArbitrationPolicy.tier(MetricArbitrationPolicy.MetricKind.CALORIES, FusionSource.NOOP_COMPUTED)
        assertTrue(strap < MetricArbitrationPolicy.tier(MetricArbitrationPolicy.MetricKind.CALORIES, FusionSource.HEALTH_CONNECT))
        assertFalse(strap < MetricArbitrationPolicy.tier(MetricArbitrationPolicy.MetricKind.CALORIES, FusionSource.WHOOP_IMPORT))
    }
}
