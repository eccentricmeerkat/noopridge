package com.noop.ui

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.noop.data.DailyMetric
import com.noop.metrics.V10MetricInputs
import com.noop.metrics.V10MetricRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** RS-14 #2 (Caffeine "i" pop-up) and RS-14 #4 (Trends Daily Readiness square grid geometry). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h900dp-xxhdpi")
class Rs14CaffeineAndReadinessTest {

    @get:Rule val compose = createComposeRule()

    private val expectedCopy =
        "For most people, anything under ~50 mg is below the threshold for noticeable alertness. " +
            "However, if you are sensitive to caffeine, even 25-35 mg can slightly trim deep sleep quality " +
            "or bump resting heart rate overnight."

    @Test
    fun caffeineInfoButtonOpensExactCopyAndClosesOnGotIt() {
        compose.setContent { RidgeCaffeineCard() }

        val infoBtn = compose.onNodeWithContentDescription("About caffeine sensitivity")
        infoBtn.assertIsDisplayed()
        infoBtn.assertWidthIsAtLeast(44.dp)
        infoBtn.assertHeightIsAtLeast(44.dp)

        // Dialog is closed initially.
        assertEquals(0, compose.onAllNodesWithText(expectedCopy).fetchSemanticsNodes().size)

        // Tap "i" → opens dialog with exact copy and "Got it" button.
        infoBtn.performClick()
        compose.onNodeWithText(expectedCopy).assertIsDisplayed()
        compose.onNodeWithText("Got it", ignoreCase = true).assertIsDisplayed()

        // Tap "Got it" → dismisses dialog.
        compose.onNodeWithText("Got it", ignoreCase = true).performClick()
        assertEquals(0, compose.onAllNodesWithText(expectedCopy).fetchSemanticsNodes().size)
    }

    @Test
    fun synthesisGridStretchesToTheWidthAtConsistencyScale() {
        for (widthDp in listOf(270f, 333f, 360f)) {
            for (weeks in listOf(CONSISTENCY_WEEKS)) {
                val geo = synthesisGridGeometry(widthDp, weeks)
                assertEquals(22f, geo.cellHeightDp, 0.01f)
                assertEquals(4f, geo.vGapDp, 0.01f)
                assertEquals(6f, geo.hGapDp, 0.01f)
                // Columns, each with one gap before it, fill the width exactly, as Consistency's weighted columns do.
                assertEquals(widthDp, weeks * (geo.cellWidthDp + geo.hGapDp), 0.05f)
            }
        }
        assertEquals(8f, synthesisGridGeometry(40f, 10).cellWidthDp, 0.01f)
    }

    @Test
    fun dailyReadinessCardRendersCellsAtConsistencyHeight() {
        val today = LocalDate.of(2026, 11, 26)
        val keys = (0 until 70).map { today.minusDays(it.toLong()).toString() }
        val days = keys.mapIndexed { i, k -> DailyMetric("d", k, recovery = (50 + (i * 17) % 45).toDouble()) }.sortedBy { it.day }
        val rest = keys.associateWith { 85.0 }
        val s = buildSynthesis(V10MetricRegistry(V10MetricInputs(days = days, restByDay = rest, today = today)), today, readiness = true)

        compose.setContent { RidgeSynthesisCard(s, readiness = true) }

        val firstTracked = s.cells.first { !it.future && it.band != null }
        val cellNode = compose.onNodeWithContentDescription(dayLabel(firstTracked.date), substring = true)
        val bounds = cellNode.getUnclippedBoundsInRoot()
        assertEquals(22f, bounds.height.value, 1.0f)
    }
}
