package com.noop.ui

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The nap and workout sheets' handles clamp against the times as they are now, not as the sheet opened. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimeDragTimelineTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `the start can be dragged past the end the sheet opened with`() {
        val day = LocalDate.of(2026, 12, 1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val openedEnd = day + 13 * HOUR + HOUR / 2
        var start by mutableLongStateOf(day + 13 * HOUR)
        var end by mutableLongStateOf(openedEnd)
        compose.setContent {
            // Fresh callbacks each recomposition, closing over that composition's times, as the sheet's do.
            val s = start
            val e = end
            Box(Modifier.width(360.dp).testTag("timeline")) {
                WorkoutTimeDragTimeline(s, e, emptyList(), { start = it.coerceAtMost(e - 60_000L) }, { end = it.coerceAtLeast(s + 60_000L) })
            }
        }
        // Drag the end handle to the far right, then the start handle most of the way after it.
        compose.onNodeWithTag("timeline").performTouchInput {
            down(centerRight.copy(x = width * 0.6f)); moveTo(centerRight.copy(x = width - 2f)); up()
        }
        compose.waitForIdle()
        compose.onNodeWithTag("timeline").performTouchInput {
            down(centerLeft.copy(x = 2f)); moveTo(centerLeft.copy(x = width * 0.9f)); up()
        }
        compose.waitForIdle()
        assertTrue("start stayed at ${(start - day) / 60_000L} min", start >= openedEnd)
    }

    private companion object { const val HOUR = 3_600_000L }
}
