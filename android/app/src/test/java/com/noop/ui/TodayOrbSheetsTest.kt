package com.noop.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** R2-S2-04, R2-S2-05, R2-S2-09 & D2-19: unit tests for orb sheet helpers and Ridge 2.0 colour tokens. */
class TodayOrbSheetsTest {

    @Test
    fun effortTargetBand_derivesFromV10ReadinessTargetWithClampedRange() {
        assertNull(effortTargetBandForCharge(null))
        val lowBand = effortTargetBandForCharge(10.0)
        assertNotNull(lowBand)
        assertEquals(lowBand!!.target - 3, lowBand.low)
        assertEquals(lowBand.target + 3, lowBand.high)
        assertTrue(lowBand.low >= 0 && lowBand.high <= 100)

        val highBand = effortTargetBandForCharge(95.0)
        assertNotNull(highBand)
        assertTrue(highBand!!.target > lowBand.target)
        assertTrue(highBand.high <= 100)
    }

    @Test
    fun hrZoneRangeLabels_producesFiveContiguousBands() {
        val labels = hrZoneRangeLabels(190.0)
        assertEquals(5, labels.size)
        assertEquals("95–113 bpm", labels[0])
        assertEquals("171+ bpm", labels[4])
    }

    @Test
    fun formatMinutesShort_formatsMinutesAndHoursCleanly() {
        assertEquals("0m", formatMinutesShort(0.0))
        assertEquals("40m", formatMinutesShort(40.2))
        assertEquals("1h 22m", formatMinutesShort(82.0))
    }

    @Test
    fun ridge2Tokens_matchBoardHexValues() {
        // R2-S2-09 tokens
        assertEquals(Color(0xFF79C7F5), Ridge.dataHydration)
        assertEquals(Color(0xFF5FE6C3), Ridge.dataMindfulness)
        // D2-19 board sleep stage colours for Today 2.0 Sleep widget
        assertEquals(Color(0xFFF39A5B), Ridge.widgetSleepAwake)
        assertEquals(Color(0xFFB8A3FF), Ridge.widgetSleepRem)
        assertEquals(Color(0xFF58D7C9), Ridge.widgetSleepLight)
        assertEquals(Color(0xFF3F6FE0), Ridge.widgetSleepDeep)
    }
}
