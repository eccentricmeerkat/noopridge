package com.noop.analytics

import com.noop.data.HrSample
import com.noop.data.SkinTempSample
import com.noop.protocol.DeviceFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** RS-11 (C4): nights stored from the pre-RS-10 register come back as an estimate; real offset-76 nights never use it. */
class SkinTempLegacyFallbackTest {
    private val dev = "my-whoop"
    private val start = 5_000_000L
    private val sess = listOf(DetectedSleep(start = start, end = start + 600, efficiency = 0.9, stages = emptyList(), restingHR = 50, avgHRV = 60.0))
    private val hrs = (0 until 600).map { HrSample(deviceId = dev, ts = start + it, bpm = 55) }

    private fun funnel(raw: Int) = AnalyticsEngine.skinTempFunnel(
        sess, hrs, (0 until 600).map { SkinTempSample(deviceId = dev, ts = start + it, raw = raw) }, DeviceFamily.WHOOP4,
    )

    @Test
    fun anOldRegisterNightComesBackAsAnEstimateAroundTheAnchor() {
        val f = funnel(826)   // the old worn anchor maps to 33.0 C
        assertTrue(f.legacyEstimate)
        assertEquals(33.0, f.mean!!, 1e-6)
        assertEquals(f.totalSamples, f.kept + f.droppedOutOfRange + f.droppedNotWorn + f.droppedOutOfWindow)
    }

    @Test
    fun aRealOffset76NightIsNotAnEstimate() {
        val f = funnel(340)   // 34.0 C in tenths
        assertFalse(f.legacyEstimate)
        assertEquals(34.0, f.mean!!, 1e-6)
    }
}
