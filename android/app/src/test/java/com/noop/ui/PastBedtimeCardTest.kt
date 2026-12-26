package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class PastBedtimeCardTest {
    @Test fun notYetBedtimeIsQuiet() = assertNull(minutesPastBedtime(nowMin = 21 * 60, bedMin = 23 * 60))

    @Test fun justPastBedtimeShows() = assertEquals(10, minutesPastBedtime(nowMin = 23 * 60 + 10, bedMin = 23 * 60))

    @Test fun pastMidnightStillCounts() = assertEquals(50, minutesPastBedtime(nowMin = 20, bedMin = 23 * 60 + 30))

    @Test fun smallHoursAreQuiet() = assertNull(minutesPastBedtime(nowMin = 6 * 60, bedMin = 22 * 60))

    @Test fun nightKeyBelongsToTheEveningBefore() {
        assertEquals("2026-12-20", bedtimeNightKey(LocalDateTime.of(2026, 12, 21, 0, 30)))
        assertEquals("2026-12-21", bedtimeNightKey(LocalDateTime.of(2026, 12, 21, 23, 30)))
    }
}
