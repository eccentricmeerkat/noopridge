package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** RS-9: the window a new nap opens on. */
class NapDefaultWindowTest {
    private val wake = startOfDayMillis(1_790_000_000_000L) + 7 * 3_600_000L
    private val one = startOfDayMillis(wake) + 13 * 3_600_000L
    private val evening = one + 8 * 3_600_000L
    private val half = 30 * 60_000L

    @Test
    fun opensAtOnePm() {
        assertEquals(one to one + half, defaultNapWindow(wake / 1000L, evening))
    }

    /** A nap already starting at 13:00 would swallow a second one saved on the same minute. */
    @Test
    fun movesPastAnExistingNap() {
        val end = one + 44 * 60_000L
        assertEquals(end to end + half, defaultNapWindow(wake / 1000L, evening, listOf(one..end)))
    }

    @Test
    fun takesTheLastHalfHourBeforeOnePm() {
        assertEquals(one - half to one, defaultNapWindow(wake / 1000L, one))
    }
}
