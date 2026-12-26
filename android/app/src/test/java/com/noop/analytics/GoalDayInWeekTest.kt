package com.noop.analytics

import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class GoalDayInWeekTest {
    @Test fun sundayIsDayOneOfTheReviewWeek() {
        assertEquals(1, GoalEngine.dayInWeek(LocalDate.of(2026, 12, 20)))  // Sunday
        assertEquals(2, GoalEngine.dayInWeek(LocalDate.of(2026, 12, 21)))  // Monday
        assertEquals(7, GoalEngine.dayInWeek(LocalDate.of(2026, 12, 26)))  // Saturday
    }

    @Test fun honoursAnotherWeekStart() {
        assertEquals(1, GoalEngine.dayInWeek(LocalDate.of(2026, 12, 21), DayOfWeek.MONDAY))
        assertEquals(7, GoalEngine.dayInWeek(LocalDate.of(2026, 12, 20), DayOfWeek.MONDAY))
    }
}
