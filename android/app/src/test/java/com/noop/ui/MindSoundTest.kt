package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MindSoundTest {
    @Test fun theBellIsAudibleAndEndsAtSilence() {
        val bell = bellSamples(sampleRate = 8_000)
        assertEquals(32_000, bell.size)
        assertTrue(bell.take(4_000).maxOf { abs(it.toInt()) } > 8_000)
        assertTrue(abs(bell.last().toInt()) < 10)
    }
}
