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
import com.noop.data.DailyMetric
import com.noop.metrics.V10MetricInputs
import com.noop.metrics.V10MetricRegistry
import com.noop.ui.CatStyle
import com.noop.ui.ExploreChartModel
import com.noop.ui.MetricCatalog
import com.noop.ui.Ridge
import com.noop.ui.RidgeCaloriesCard
import com.noop.ui.RidgeExploreChartCard
import com.noop.ui.RidgeTrendsRange
import com.noop.ui.buildTrendsRidge
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * RS-5c: Trends' Calories card with saved workouts in orange on the 1,500 kcal axis (one 14-day window holds a 1,320 kcal
 * day, which lowers it to 1,000), and Insights' Calories and Sleep score drawn as bars. Made-up numbers, fixed dates.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h2000dp-xxhdpi")
class Rs5cSnapshotTest {

    @get:Rule val compose = createComposeRule()

    private val today = LocalDate.of(2026, 11, 26)

    private fun caloriesModel(lowDay: Boolean) = run {
        val rows = (0 until 40).map {
            val kcal = if (lowDay && it == 6) 1_320.0 else 1_900.0 + (it * 131 % 900)
            DailyMetric("d", today.minusDays(it.toLong()).toString(), activeKcalEst = kcal)
        }.sortedBy { it.day }
        val workouts = listOf(1 to 420.0, 3 to 650.0, 4 to 310.0, 8 to 520.0, 10 to 780.0, 12 to 300.0)
            .associate { (back, k) -> today.minusDays(back.toLong()).toString() to k }
        buildTrendsRidge(
            V10MetricRegistry(V10MetricInputs(days = rows, today = today, caloriesByDay = rows.associate { it.day to it.activeKcalEst!! })),
            rows.associateBy { it.day }, today, RidgeTrendsRange.entries[1], workoutKcalByDay = workouts,
            caloriesByDay = rows.associate { it.day to it.activeKcalEst!! },
        )
    }

    private fun barsCard(key: String, values: List<Double>, unit: String) = MetricCatalog.forKey(key)!!.let { e ->
        ExploreChartModel(
            name = key, description = null, accent = e.accent(), latest = "${values.last().roundToInt()} $unit",
            values = values, dates = values.indices.map { today.minusDays((values.size - 1 - it).toLong()).toString() },
            format = { "${it.roundToInt()}" }, normal = null, stats = listOf("Latest" to "${values.last().roundToInt()}"),
            a11y = key, bars = e.style == CatStyle.BAR,
        )
    }

    @Test
    fun caloriesCardsAndExploreBars() {
        val kcal = (0 until 30).map { 320.0 + (it * 97 % 540) }
        val sleep = (0 until 30).map { 55.0 + (it * 29 % 40) }
        compose.setContent {
            Column(Modifier.background(Ridge.bg100).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                RidgeCaloriesCard(caloriesModel(lowDay = false))
                RidgeCaloriesCard(caloriesModel(lowDay = true))
                RidgeExploreChartCard(barsCard("active_kcal", kcal, "kcal"))
                RidgeExploreChartCard(barsCard("sleep_score", sleep, ""))
            }
        }
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/rs5c_calories_and_bars.png")
    }
}
