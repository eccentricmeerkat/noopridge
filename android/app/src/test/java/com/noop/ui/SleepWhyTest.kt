package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepWhyTest {
    @Test fun eachReasonComparesTheNightWithTheUsual() {
        val r = SleepWhy.reasons(96.0, 110.0, 82.0, 80.0, bedMin = 22 * 60 + 10, usualBedMin = 21 * 60 + 55)
        assertEquals(listOf(SleepWhyKind.REM, SleepWhyKind.BEDTIME, SleepWhyKind.DEEP), r.map { it.kind })
        assertEquals(listOf(SleepWhyTone.UNDER, SleepWhyTone.OVER, SleepWhyTone.SAME), r.map { it.tone })
        assertEquals(listOf(-14, 15, 2), r.map { it.deltaMin })
    }

    @Test fun clockDeltaTakesTheShortWayRoundMidnight() {
        assertEquals(20, SleepWhy.clockDelta(10, 23 * 60 + 50))
        assertEquals(-20, SleepWhy.clockDelta(23 * 60 + 50, 10))
    }

    @Test fun nothingIsSaidWithoutAUsualToCompareWith() {
        assertTrue(SleepWhy.reasons(96.0, null, 82.0, null, 1330, null).isEmpty())
    }
}
