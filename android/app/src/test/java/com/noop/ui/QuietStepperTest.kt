package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class QuietStepperTest {
    @Test fun stepsByHalfHoursAndWrapsMidnight() {
        assertEquals(22 * 60 + 30, stepHalfHour(22 * 60, 1))
        assertEquals(23 * 60 + 30, stepHalfHour(0, -1))
        assertEquals(0, stepHalfHour(23 * 60 + 30, 1))
    }
}
