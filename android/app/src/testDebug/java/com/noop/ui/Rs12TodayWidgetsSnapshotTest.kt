package com.noop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.noop.analytics.BurnPoint
import com.noop.analytics.CaffeineIntake
import com.noop.analytics.CalorieGoal
import com.noop.analytics.GoalEngine
import com.noop.analytics.MuscleLoadEngine
import com.noop.analytics.WidgetLimit
import com.noop.data.FoodDay
import com.noop.data.GoalRow
import com.noop.data.WorkoutRow
import com.noop.ui.ridge.RidgeEyebrow
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** RS-12b: every Today widget with the board's own figures (`TodayWidgets.dc.html`), and the four library sections. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h1500dp-xhdpi")
class Rs12TodayWidgetsSnapshotTest {

    @get:Rule val compose = createComposeRule()

    private val today = LocalDate.of(2026, 12, 9)
    private val zone = ZoneId.systemDefault()
    private fun at(h: Int, m: Int = 0) = today.atTime(h, m).atZone(zone).toEpochSecond()

    private fun week(vararg v: Double) = v.mapIndexed { i, x -> SeriesPoint(today.minusDays((v.size - 1 - i).toLong()).toString(), x) }

    private fun goal(id: String, title: String, metric: String, target: Double, value: Double, status: GoalEngine.PaceStatus, kind: String = GoalRow.KIND_WEEKLY) =
        GoalEngine.GoalProgress(
            goal = GoalRow(
                id = id, title = title, kind = kind, metricKey = metric, target = target, unit = "days", status = GoalRow.STATUS_ACTIVE,
                cadence = GoalRow.CADENCE_WEEKLY, startDate = "2026-12-07", createdAt = 0L, updatedAt = 0L,
            ),
            period = GoalEngine.PeriodBounds(today.minusDays(2), today.plusDays(4)), value = value, hasData = true, met = value >= target && kind != GoalRow.KIND_LONG,
            progressFraction = if (kind == GoalRow.KIND_LONG) 0.33f else (value / target).toFloat().coerceAtMost(1f), paceFraction = 0.42f, status = status,
            currentStreak = 0, bestStreak = 0, daysLeft = if (kind == GoalRow.KIND_LONG) 77 else 4, history = emptyList(),
        )

    private val board = TodayWidgetsData(
        hydrationMl = 1600.0, hydrationGoalMl = 2500, stepsToday = 8412, caloriesBurned = 2380.0, mindfulMinToday = 12, effort = 16.0, charge = 64.0,
        zone2Min = 6.0, caffeineMgToday = 190, caffeineActiveMg = 82, sleepAsleepMin = 472.0, sleepNeedMin = 465.0, sleepAwakeMin = 20.0,
        sleepRemMin = 105.0, sleepLightMin = 262.0, sleepDeepMin = 105.0, sleepWindowLabel = "23:10 – 07:02", weightKg = 82.4, bodyAge = 33.0,
        strapBatteryPct = 57, today = today, nowTs = at(16, 40), wakeTs = at(7), bedTs = at(22, 45), bedMin = 22 * 60 + 45,
        goalProgress = listOf(
            goal("1", "Nights of 7 h or more", GoalEngine.METRIC_SLEEP_NIGHTS_7H, 5.0, 3.0, GoalEngine.PaceStatus.ON_TRACK),
            goal("2", "Workouts", GoalEngine.METRIC_WORKOUTS_COUNT, 3.0, 3.0, GoalEngine.PaceStatus.REACHED),
            goal("3", "Hydration days", GoalEngine.METRIC_HYDRATION_ML, 5.0, 1.0, GoalEngine.PaceStatus.BEHIND),
            goal("4", "Rest days", GoalEngine.METRIC_REST_DAYS, 4.0, 2.0, GoalEngine.PaceStatus.CLOSE, GoalRow.KIND_MONTHLY),
            goal("5", "Get younger", GoalEngine.METRIC_BODY_AGE, 31.0, 33.0, GoalEngine.PaceStatus.ON_TRACK, GoalRow.KIND_LONG),
        ),
        caloriePlan = CalorieGoal.Plan(2600.0, 2540.0, 1800.0, 2414.0..2668.0),
        caffeineIntakes = listOf(CaffeineIntake("a", at(8), 95.0), CaffeineIntake("b", at(12, 30), 95.0)),
        extraWaterMl = 500,
        bodyAgeDrivers = listOf(Driver("vo2max", 0.5, -1, -2.6), Driver("rhr", 0.3, -1, -1.8), Driver("hrv", 0.1, 1, 0.6)),
        extras = TodayWidgetsExtras(
            series = mapOf(
                "rhr" to week(59.0, 58.0, 60.0, 58.0, 57.0, 58.0, 56.0), "hrv" to week(43.0, 46.0, 41.0, 45.0, 44.0, 45.0, 48.0),
                "steps" to week(6900.0, 9100.0, 5200.0, 8800.0, 7400.0, 9240.0, 8412.0),
                "sleep" to week(6.8, 7.2, 6.4, 7.6, 7.1, 7.3, 7.87), "weight" to week(83.0, 83.0, 82.9, 83.1, 82.8, 82.6, 82.7, 82.4),
                "hc_active_kcal" to week(820.0, 1010.0, 640.0, 990.0, 880.0, 960.0, 559.0),
            ),
            kgWeeks = listOf(13180.0, 15301.0, 17387.0, 15312.0),
            muscle = MuscleLoadEngine.compute(
                workouts = listOf(1, 3, 6, 10, 14, 18, 22, 26, 30, 34).map { d ->
                    val t = at(9) - d * 86_400L
                    WorkoutRow(deviceId = "d", startTs = t, endTs = t + if (d == 1) 6000 else 2700, sport = "Running", source = "x", avgHr = 145)
                },
                nowSec = at(16, 40),
            ),
            food = FoodDay("2026-12-09", 1280.0, 92.0, 130.0, 42.0, 14.0, 27.0, 2450.0, 0.0, 3, "x", 0L),
            saturatedFatG = 12.0, supplements = 3 to 4, activeMinWeek = 96.0,
            burn = mapOf(
                BurnMetric.STEPS to listOf(8 to 260, 10 to 620, 12 to 900, 13 to 2500, 14 to 5200, 15 to 6100, 16 to 8412).map { (h, v) -> BurnPoint(at(h), v.toDouble()) },
                BurnMetric.EFFORT to listOf(8 to 1, 11 to 2, 13 to 5, 14 to 12, 16 to 16).map { (h, v) -> BurnPoint(at(h), v.toDouble()) },
            ),
        ),
    )

    private fun capture(name: String, fontScale: Float = 1f, content: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalPageScrollPx provides { 0f }, LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                Box(Modifier.fillMaxWidth().background(Ridge.bg000).padding(horizontal = 16.dp, vertical = 20.dp)) { content() }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/$name.png")
    }

    private fun placed(id: String, type: TodayWidgetType, size: TodayWidgetSize = type.defaultSize, vararg config: Pair<String, String>) =
        TodayWidgetPlacement(id, type, size, config = config.toMap())

    @Composable
    private fun Grid(data: TodayWidgetsData, widgets: List<TodayWidgetPlacement>) = TodayWidgetGridSection(
        layout = TodayWidgetLayoutV2(widgets = widgets), data = data, listState = rememberLazyListState(), actions = TodayWidgetActions(), onLayoutChange = {},
    )

    private fun section(s: TodayWidgetSection, name: String) = capture(name) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            RidgeEyebrow("RS-12B · LIBRARY")
            WidgetLibrarySections(listOf(placed("water", TodayWidgetType.WATER)), board, { _, _ -> }, {}, only = s)
        }
    }

    @Test fun librarySmall() = section(TodayWidgetSection.SMALL, "rs12b_library_small")
    @Test fun libraryTall() = section(TodayWidgetSection.TALL, "rs12b_library_tall")
    @Test fun libraryWide() = section(TodayWidgetSection.WIDE, "rs12b_library_wide")
    @Test fun libraryLarge() = section(TodayWidgetSection.LARGE, "rs12b_library_large")

    private val mixed = listOf(
        placed("targets", TodayWidgetType.TARGETS),
        placed("u1", TodayWidgetType.BURN_UP), placed("u2", TodayWidgetType.BURN_UP, config = arrayOf("metric" to "water")),
        placed("l1", TodayWidgetType.LIMIT, config = arrayOf("limit" to "sod")), placed("l2", TodayWidgetType.LIMIT, config = arrayOf("limit" to "sug")),
        placed("w1", TodayWidgetType.WEEK, config = arrayOf("metric" to "weight")), placed("w2", TodayWidgetType.WEEK, config = arrayOf("metric" to "kg")),
        placed("x1", TodayWidgetType.DETOX, TodayWidgetSize.TALL_1X2, "kind" to "alc", "length" to "14", "startDay" to "2026-12-06"),
        placed("t_muscle", TodayWidgetType.MUSCLE_LOAD),
        placed("k1", TodayWidgetType.ANY_METRIC, config = arrayOf("metric" to "hrv")), placed("k2", TodayWidgetType.ANY_METRIC, config = arrayOf("metric" to "sleep")),
    )

    @Test fun placedGrid() = capture("rs12b_placed") { Grid(board.copy(limits = mapOf(WidgetLimit.SODIUM to 2300.0)), mixed) }

    @Test
    @Config(qualifiers = "w340dp-h1900dp-xhdpi")
    fun placedGridNarrowLargeFont() = capture("rs12b_placed_narrow_1_3x", fontScale = 1.3f) { Grid(board, mixed) }

    /** Nothing recorded yet: dashes, never zeros that look like readings. */
    @Test
    fun placedGridNoData() = capture("rs12b_placed_empty") {
        Grid(TodayWidgetsData(today = today, nowTs = at(16, 40), wakeTs = at(7), bedTs = at(23)), mixed)
    }
}
