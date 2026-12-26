package com.noop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.noop.analytics.WorkoutsRangeOption
import com.noop.analytics.WorkoutsSummaryEngine
import com.noop.data.LiftMuscle
import com.noop.data.LiftSessionRow
import com.noop.data.LiftSetEntity
import com.noop.data.WorkoutRow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneOffset

/** RS-12c + RS-14 #6 visual verification snapshot for the Workouts page (`Workouts.dc.html`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h3400dp-xhdpi")
class Rs12cWorkoutsSnapshotTest {

    @get:Rule val compose = createComposeRule()

    private val zone = ZoneOffset.UTC
    private val anchor = LocalDate.of(2026, 12, 20)

    private fun ts(daysAgo: Int, hour: Int = 8): Long =
        anchor.minusDays(daysAgo.toLong()).atTime(hour, 0).atZone(zone).toEpochSecond()

    private fun row(
        daysAgo: Int,
        sport: String,
        mins: Int,
        kcal: Double,
        strain: Double,
        avgHr: Int,
        maxHr: Int,
        distM: Double? = null,
        zonesJson: String? = null,
        hour: Int = 8,
    ): WorkoutRow {
        val start = ts(daysAgo, hour)
        return WorkoutRow(
            deviceId = "my-whoop",
            startTs = start,
            endTs = start + mins * 60L,
            sport = sport,
            source = "my-whoop",
            durationS = mins * 60.0,
            avgHr = avgHr,
            maxHr = maxHr,
            strain = strain,
            energyKcal = kcal,
            distanceM = distM,
            zonesJSON = zonesJson,
        )
    }

    @Test
    fun rs12cWorkoutsBoard() {
        val rows = listOf(
            // Two sports on the same day (daysAgo = 1 -> 19 Dec)
            row(1, "Running", 52, 612.0, 60.0, 148, 176, 8_400.0, "[8, 22, 28, 32, 10]", hour = 7),
            row(1, "Strength", 48, 340.0, 42.0, 114, 150, hour = 18),
            row(4, "Padel", 90, 1362.0, 68.0, 131, 168, zonesJson = "[14, 34, 30, 18, 4]", hour = 17),
            row(8, "Cycling", 85, 690.0, 48.0, 128, 152, 28_000.0, "[16, 40, 35, 9, 0]", hour = 8),
            row(12, "Running", 44, 515.0, 54.0, 146, 172, 6_800.0, "[10, 24, 36, 24, 6]", hour = 7),
            row(16, "Padel", 75, 1104.0, 66.0, 128, 163, zonesJson = "[18, 38, 30, 11, 3]", hour = 19),
            row(22, "Walking", 40, 150.0, 14.0, 104, 121, 3_200.0, "[80, 20, 0, 0, 0]", hour = 12),
            row(45, "Cycling", 110, 980.0, 62.0, 134, 162, 34_000.0, "[16, 36, 33, 13, 2]", hour = 7),
        )
        val ls1 = LiftSessionRow("ls1", "my-whoop", ts(1, 18), ts(1, 18) + 2880L, "Strength", programName = "Upper")
        val ls2 = LiftSessionRow("ls2", "my-whoop", ts(6, 18), ts(6, 18) + 3120L, "Strength", programName = "Legs")
        val ls3 = LiftSessionRow("ls3", "my-whoop", ts(13, 18), ts(13, 18) + 3000L, "Strength", programName = "Push")
        val sets = listOf(
            LiftSetEntity("s1", "my-whoop", "ls1", 0, "Bench Press", LiftMuscle.chest.name, LiftMuscle.triceps.name, 1, 85.0, 10),
            LiftSetEntity("s2", "my-whoop", "ls1", 1, "Bench Press", LiftMuscle.chest.name, LiftMuscle.triceps.name, 2, 85.0, 10),
            LiftSetEntity("s3", "my-whoop", "ls1", 2, "Barbell Row", LiftMuscle.lats.name, LiftMuscle.biceps.name, 1, 80.0, 10),
            LiftSetEntity("s4", "my-whoop", "ls2", 0, "Squat", LiftMuscle.quads.name, LiftMuscle.glutes.name, 1, 110.0, 8),
            LiftSetEntity("s5", "my-whoop", "ls2", 1, "Squat", LiftMuscle.quads.name, LiftMuscle.glutes.name, 2, 110.0, 8),
            LiftSetEntity("s6", "my-whoop", "ls2", 2, "Romanian Deadlift", LiftMuscle.hamstrings.name, LiftMuscle.glutes.name, 1, 100.0, 10),
            LiftSetEntity("s7", "my-whoop", "ls3", 0, "Overhead Press", LiftMuscle.frontDelts.name, LiftMuscle.triceps.name, 1, 60.0, 8),
            LiftSetEntity("s8", "my-whoop", "ls3", 1, "Incline Bench", LiftMuscle.chest.name, LiftMuscle.frontDelts.name, 1, 75.0, 10),
        )

        val summary = WorkoutsSummaryEngine.compute(
            rawRows = rows,
            rangeDays = WorkoutsRangeOption.DAYS_30.days,
            liftSessions = listOf(ls1, ls2, ls3),
            liftSets = sets,
            anchorDate = anchor,
            zone = zone,
        )
        val latestVolIdx = summary.breakdown.strength.volumeBuckets.indexOfLast { it.volumeKg > 0.0 }
            .takeIf { it >= 0 }

        compose.setContent {
            CompositionLocalProvider(LocalPageScrollPx provides { 0f }) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(Ridge.bg000)
                        .padding(horizontal = 16.dp, vertical = 20.dp),
                ) {
                    Rs12cWorkoutsPageBody(
                        summary = summary,
                        selectedRange = WorkoutsRangeOption.DAYS_30,
                        onSelectRange = {},
                        effortScale = EffortScale.HUNDRED,
                        onOpenSession = {},
                        onOpenMuscleMap = {},
                        initialCardioExpanded = true,
                        initialStrengthExpanded = true,
                        initialSelectedCalendarDate = anchor.minusDays(1),
                        initialSelectedVolumeIndex = latestVolIdx,
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/rs12c_workouts.png")
    }
}
