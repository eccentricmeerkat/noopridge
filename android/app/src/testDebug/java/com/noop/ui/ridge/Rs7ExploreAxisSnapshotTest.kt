package com.noop.ui.ridge

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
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
 * RS-7-02: Roborazzi snapshot covering full data, sparse weight (1 Dec & 15 Dec),
 * single reading (lone dot, no line), and gap at the start of a 30-day range.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h2000dp-xxhdpi")
class Rs7ExploreAxisSnapshotTest {

    @get:Rule val compose = createComposeRule()

    private val fmt = DateTimeFormatter.ofPattern("d MMM", Locale.US)

    private fun card(
        title: String,
        readings: List<Pair<LocalDate, Double>>,
        startDay: LocalDate? = null,
        endDay: LocalDate? = null,
        unit: String = "kg",
    ): ExploreChartModel {
        val cal = buildCalendarSeries(readings, startDay = startDay, endDay = endDay)
        val dates = cal.days.map { it.format(fmt) }
        val real = readings.map { it.second }
        val latest = "${real.last().roundToInt()} $unit"
        return ExploreChartModel(
            name = title,
            description = null,
            accent = Ridge.brand,
            latest = latest,
            values = real,
            dates = dates,
            format = { v -> "${String.format(Locale.US, "%.1f", v)} $unit" },
            normal = null,
            stats = listOf(
                "Readings" to "${real.size}",
                "Latest" to latest,
            ),
            a11y = title,
            seriesValues = cal.values,
            tipDates = dates,
            dailyTicks = true,
        )
    }

    @Test
    fun exploreCalendarAxisStates() {
        val dec1 = LocalDate.of(2026, 12, 1)
        val dec15 = LocalDate.of(2026, 12, 15)
        val full = (0 until 15).map { dec1.plusDays(it.toLong()) to (70.0 + (it % 5) * 0.4) }
        val sparseWeight = listOf(dec1 to 74.2, dec15 to 73.1)
        val singleReading = listOf(LocalDate.of(2026, 12, 10) to 73.8)
        val gapAtStart = listOf(
            LocalDate.of(2026, 12, 5) to 55.0,
            LocalDate.of(2026, 12, 6) to 58.0,
            LocalDate.of(2026, 12, 10) to 62.0,
            LocalDate.of(2026, 12, 15) to 60.0,
        )

        compose.setContent {
            Column(
                Modifier.background(Ridge.bg100).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                RidgeExploreChartCard(card("Full data (15 days)", full, startDay = dec1, endDay = dec15, unit = "%"))
                RidgeExploreChartCard(card("Sparse weight (1 Dec & 15 Dec)", sparseWeight, startDay = dec1, endDay = dec15))
                RidgeExploreChartCard(card("Single reading", singleReading, startDay = dec1, endDay = dec15))
                RidgeExploreChartCard(card("Gap at start (30d)", gapAtStart, startDay = dec15.minusDays(29), endDay = dec15, unit = "ms"))
            }
        }
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/rs7_02_explore_calendar_axis.png")
    }
}
