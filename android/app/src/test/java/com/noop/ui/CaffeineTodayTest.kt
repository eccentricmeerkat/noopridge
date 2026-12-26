package com.noop.ui

import com.noop.analytics.CaffeineIntake
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime

class CaffeineTodayTest {

    private fun at(day: Int, hour: Int): Long = ZonedDateTime.of(2026, 12, day, hour, 0, 0, 0, ZoneOffset.UTC).toEpochSecond()

    @Test
    fun keepsOnlyIntakesFromTheSameLocalDay() {
        val intakes = listOf(
            CaffeineIntake("today", at(18, 0), 95.0),
            CaffeineIntake("lastNight", at(17, 23), 95.0),
        )
        assertEquals(listOf("today"), caffeineIntakesToday(intakes, at(18, 15), ZoneOffset.UTC).map { it.id })
    }
}
