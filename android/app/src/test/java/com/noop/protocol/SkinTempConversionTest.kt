package com.noop.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Device-family-aware skin-temp raw→°C conversion (#938, RS-10): hundredths of a degree on the 5/MG (v18 @73),
 * tenths on the WHOOP 4.0 (v24 @76).
 */
class SkinTempConversionTest {

    @Test
    fun whoop5IsUnchangedCentidegrees() {
        assertEquals(30.57, skinTempCelsius(3057, DeviceFamily.WHOOP5), 1e-9)
        assertEquals(22.47, skinTempCelsius(2247, DeviceFamily.WHOOP5), 1e-9)
        assertEquals(34.0, skinTempCelsius(3400, DeviceFamily.WHOOP5), 1e-9)
    }

    @Test
    fun whoop4IsTenthsOfADegree() {
        assertEquals(34.8, skinTempCelsius(348, DeviceFamily.WHOOP4), 1e-9)
        assertEquals(29.7, skinTempCelsius(297, DeviceFamily.WHOOP4), 1e-9)
    }

    /** Readings stored from the old offset (72, about 500 to 2047) all sit above the new worn band. */
    @Test
    fun oldOffsetReadingsFallOutsideTheWornBand() {
        for (raw in listOf(509, 826, 1290, 2047)) assertTrue(raw > Whoop4SkinTemp.WORN_MAX_RAW)
    }

    @Test
    fun aNightSettlesWhenEightInTenAreWithinTwentyCountsBelowTheMedian() {
        assertTrue(Whoop4SkinTemp.settled(List(80) { 350 } + List(20) { 300 }))
        assertFalse(Whoop4SkinTemp.settled(List(70) { 350 } + List(30) { 300 }))
        // One-sided: warmer readings never count against it.
        assertTrue(Whoop4SkinTemp.settled(List(60) { 340 } + List(40) { 400 }))
        assertTrue(Whoop4SkinTemp.settled(List(70) { 350 } + List(30) { 330 }))
        assertFalse(Whoop4SkinTemp.settled(emptyList()))
    }
}
