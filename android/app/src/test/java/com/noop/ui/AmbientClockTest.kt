package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** RS-5k / PS-1: the capped ambient clock and the orb slosh read off it. */
class AmbientClockTest {

    private val ms = 1_000_000L

    @Test fun twoLoopsDrawingAtDifferentTimesWakeForTheSameGridLine() {
        // 30 fps grid: lines every 33.33 ms. One loop last drew at 10 ms, the other at 26.7 ms; both must aim at 33.3 ms.
        val a = 10 * ms + ambientPauseMs(10 * ms, 30) * ms
        val b = 26_700_000L + ambientPauseMs(26_700_000L, 30) * ms
        assertTrue("both wake before the 33.3 ms line", a < 33_333_333L && b <= 33_333_333L)
        assertTrue("and within one 60 Hz frame of it", a > 33_333_333L - 16_700_000L && b > 33_333_333L - 16_700_000L)
    }

    @Test fun thePauseNeverGoesNegativeOrPastAFrame() {
        for (frame in listOf(0L, 1L, 33_333_332L, 33_333_334L, 123_456_789_000L)) {
            val p = ambientPauseMs(frame, AMBIENT_FPS)
            assertTrue("pause $p ms at $frame", p in 0L..(1000L / AMBIENT_FPS))
        }
    }

    @Test fun theOrbSloshKeepsItsTwoLinearLoops() {
        assertEquals(0f, orbSloshPhase(0.0, 3.6), 0.001f)
        assertEquals(50f, orbSloshPhase(1.8, 3.6), 0.001f)
        assertEquals(0f, orbSloshPhase(3.6, 3.6), 0.01f)
        assertEquals(25f, orbSloshPhase(5.2 + 1.3, 5.2), 0.01f)
    }
}
