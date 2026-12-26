package com.noop.ui.ridge

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.noop.ui.ExploreChartModel
import com.noop.ui.Ridge
import com.noop.ui.RidgeExploreChartCard
import com.noop.ui.ridge.chart.buildCalendarSeries
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * RS-7-01: Roborazzi snapshot & accessibility verification for the dotted 100% sleep-need reference
 * line on Insights' "Hours vs needed" chart, covering all-below-100%, all-above-100%, and mixed-30d.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h2000dp-xxhdpi")
class Rs7HoursVsNeededSnapshotTest {

    @get:Rule val compose = createComposeRule()

    private val fmt = DateTimeFormatter.ofPattern("d MMM", Locale.US)

    private fun hvnCard(
        title: String,
        readings: List<Pair<LocalDate, Double>>,
        a11y: String,
    ): ExploreChartModel {
        val cal = buildCalendarSeries(readings)
        val dates = cal.days.map { it.format(fmt) }
        val real = readings.map { it.second }
        val latest = "${real.last().roundToInt()} %"
        return ExploreChartModel(
            name = title,
            description = null,
            accent = Ridge.brand,
            latest = latest,
            values = real,
            dates = dates,
            format = { "${it.roundToInt()} %" },
            normal = null,
            stats = listOf(
                "Latest" to latest,
                "Average" to "${real.average().roundToInt()} %",
            ),
            a11y = a11y,
            seriesValues = cal.values,
            tipDates = dates,
            dailyTicks = true,
            referenceLine = 100.0,
            referenceLabel = "Need",
            caption = "100% = your sleep need",
        )
    }

    @Test
    fun hoursVsNeededBelowAndAbove100WithDottedNeedLine() {
        val start7 = LocalDate.of(2026, 12, 9)
        val below = (0 until 7).map { start7.plusDays(it.toLong()) to (70.0 + (it * 3) % 18) }
        val above = (0 until 7).map { start7.plusDays(it.toLong()) to (104.0 + (it * 4) % 14) }
        val start30 = LocalDate.of(2026, 11, 16)
        val mixed30 = (0 until 30).map { start30.plusDays(it.toLong()) to (78.0 + ((it * 11) % 34)) }

        compose.setContent {
            Column(
                Modifier.background(Ridge.bg100).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                RidgeExploreChartCard(
                    hvnCard(
                        "Hours vs needed (all below 100%)",
                        below,
                        "Hours vs needed over the week, latest 82 %, dotted 100% sleep need reference line",
                    ),
                )
                RidgeExploreChartCard(
                    hvnCard(
                        "Hours vs needed (all above 100%)",
                        above,
                        "Hours vs needed over the week, latest 116 %, dotted 100% sleep need reference line",
                    ),
                )
                RidgeExploreChartCard(
                    hvnCard(
                        "Hours vs needed (30 days)",
                        mixed30,
                        "Hours vs needed over the month, latest 95 %, dotted 100% sleep need reference line",
                    ),
                )
            }
        }
        compose.onNodeWithContentDescription(
            "Hours vs needed over the week, latest 82 %, dotted 100% sleep need reference line",
        ).assertExists()
        compose.onNodeWithContentDescription(
            "Hours vs needed over the week, latest 116 %, dotted 100% sleep need reference line",
        ).assertExists()
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/rs7_01_hours_vs_needed.png")
    }
}
