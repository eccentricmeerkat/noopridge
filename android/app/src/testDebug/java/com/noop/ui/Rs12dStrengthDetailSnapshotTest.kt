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
import com.noop.analytics.HrZones
import com.noop.data.LiftMuscle
import com.noop.data.LiftSessionRow
import com.noop.data.LiftSetEntity
import com.noop.data.WorkoutRow
import com.noop.ingest.LiftingImporter
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneOffset

/** RS-12d visual verification snapshot for the Strength workout detail page (`StrengthDetail.dc.html`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h3600dp-xhdpi")
class Rs12dStrengthDetailSnapshotTest {

    @get:Rule val compose = createComposeRule()

    private val utc = ZoneOffset.UTC

    @Test
    fun rs12dStrengthDetailBoard() {
        val currStart = LocalDate.of(2026, 12, 16).atTime(7, 2).atZone(utc).toEpochSecond()
        val currEnd = currStart + 46 * 60L
        val prevStart = LocalDate.of(2026, 12, 9).atTime(7, 5).atZone(utc).toEpochSecond()

        val prevSession = LiftSessionRow(
            id = "lifting-$prevStart",
            deviceId = LiftingImporter.SOURCE_ID,
            startTs = prevStart,
            endTs = prevStart + 44 * 60L,
            sport = LiftingImporter.SPORT,
            programName = "Full Body",
        )
        val currSession = LiftSessionRow(
            id = "lifting-$currStart",
            deviceId = LiftingImporter.SOURCE_ID,
            startTs = currStart,
            endTs = currEnd,
            sport = LiftingImporter.SPORT,
            programName = "Full Body",
            note = "Synthetic week 4 session, supersetted arms and shoulders.",
        )

        val prevSets = listOf(
            LiftSetEntity("p1", "lifting", prevSession.id, 0, "Romanian Deadlift (Dumbbell)", LiftMuscle.hamstrings.name, LiftMuscle.glutes.name, 0, 14.0, 10, 8.0, false, setType = "normal", equipment = "Dumbbell"),
            LiftSetEntity("p2", "lifting", prevSession.id, 1, "Chest Press (Machine)", LiftMuscle.chest.name, LiftMuscle.triceps.name, 0, 35.0, 12, 8.5, false, setType = "normal", equipment = "Machine"),
            LiftSetEntity("p3", "lifting", prevSession.id, 2, "Seated Row (Machine)", LiftMuscle.upperBack.name, LiftMuscle.lats.name, 0, 40.0, 12, 8.5, false, setType = "normal", equipment = "Machine"),
            LiftSetEntity("p4", "lifting", prevSession.id, 3, "Shoulder Press (Dumbbell)", LiftMuscle.frontDelts.name, LiftMuscle.triceps.name, 0, 10.0, 12, 8.5, false, setType = "normal", equipment = "Dumbbell"),
            LiftSetEntity("p5", "lifting", prevSession.id, 4, "Bicep Curl (Dumbbell)", LiftMuscle.biceps.name, LiftMuscle.forearms.name, 0, 8.0, 12, 9.0, false, setType = "normal", equipment = "Dumbbell"),
        )

        val currSets = listOf(
            LiftSetEntity("c0", "lifting", currSession.id, 0, "Romanian Deadlift (Dumbbell)", LiftMuscle.hamstrings.name, "${LiftMuscle.glutes.name},${LiftMuscle.lowerBack.name}", 0, 10.0, 10, null, true, setType = "warmup", equipment = "Dumbbell"),
            LiftSetEntity("c1", "lifting", currSession.id, 1, "Romanian Deadlift (Dumbbell)", LiftMuscle.hamstrings.name, "${LiftMuscle.glutes.name},${LiftMuscle.lowerBack.name}", 1, 16.0, 8, 8.5, false, setType = "normal", equipment = "Dumbbell"),
            LiftSetEntity("c2", "lifting", currSession.id, 2, "Romanian Deadlift (Dumbbell)", LiftMuscle.hamstrings.name, "${LiftMuscle.glutes.name},${LiftMuscle.lowerBack.name}", 2, 16.0, 8, 9.0, false, setType = "normal", equipment = "Dumbbell"),
            LiftSetEntity("c3", "lifting", currSession.id, 3, "Chest Press (Machine)", LiftMuscle.chest.name, "${LiftMuscle.triceps.name},${LiftMuscle.frontDelts.name}", 0, 20.0, 10, null, true, setType = "warmup", equipment = "Machine"),
            LiftSetEntity("c4", "lifting", currSession.id, 4, "Chest Press (Machine)", LiftMuscle.chest.name, "${LiftMuscle.triceps.name},${LiftMuscle.frontDelts.name}", 1, 37.5, 9, 8.5, false, setType = "normal", equipment = "Machine"),
            LiftSetEntity("c5", "lifting", currSession.id, 5, "Chest Press (Machine)", LiftMuscle.chest.name, "${LiftMuscle.triceps.name},${LiftMuscle.frontDelts.name}", 2, 37.5, 8, 9.0, false, setType = "normal", equipment = "Machine"),
            LiftSetEntity("c6", "lifting", currSession.id, 6, "Seated Row (Machine)", LiftMuscle.upperBack.name, "${LiftMuscle.lats.name},${LiftMuscle.biceps.name}", 0, 42.5, 10, 8.5, false, setType = "normal", equipment = "Machine"),
            LiftSetEntity("c7", "lifting", currSession.id, 7, "Seated Row (Machine)", LiftMuscle.upperBack.name, "${LiftMuscle.lats.name},${LiftMuscle.biceps.name}", 1, 42.5, 9, 9.0, false, setType = "normal", equipment = "Machine"),
            LiftSetEntity("c8", "lifting", currSession.id, 8, "Shoulder Press (Dumbbell)", LiftMuscle.frontDelts.name, LiftMuscle.triceps.name, 0, 12.0, 8, 8.5, false, setType = "normal", supersetId = "0", equipment = "Dumbbell"),
            LiftSetEntity("c9", "lifting", currSession.id, 9, "Shoulder Press (Dumbbell)", LiftMuscle.frontDelts.name, LiftMuscle.triceps.name, 1, 12.0, 8, 9.0, false, setType = "normal", supersetId = "0", equipment = "Dumbbell"),
            LiftSetEntity("c10", "lifting", currSession.id, 10, "Bicep Curl (Dumbbell)", LiftMuscle.biceps.name, LiftMuscle.forearms.name, 0, 10.0, 10, 8.5, false, note = "Final rep logged as failure.", setType = "normal", supersetId = "0", equipment = "Dumbbell"),
            LiftSetEntity("c11", "lifting", currSession.id, 11, "Bicep Curl (Dumbbell)", LiftMuscle.biceps.name, LiftMuscle.forearms.name, 1, 10.0, 9, 10.0, false, note = "Final rep logged as failure.", setType = "failure", supersetId = "0", equipment = "Dumbbell"),
        )

        val workoutRow = WorkoutRow(
            deviceId = "my-whoop",
            startTs = currStart,
            endTs = currEnd,
            sport = LiftingImporter.SPORT,
            source = LiftingImporter.SOURCE_ID,
            durationS = 46 * 60.0,
            energyKcal = 296.0,
            avgHr = 108,
            maxHr = 142,
            strain = 36.0,
        )

        val hrSamples = listOf(96.0, 104.0, 118.0, 112.0, 128.0, 136.0, 122.0, 142.0, 130.0, 115.0, 102.0)
        val hrTs = hrSamples.indices.map { currStart + it * 240L }
        val hrSummary = StrengthHrSummary(
            hrValues = hrSamples,
            hrTimestamps = hrTs,
            zoneSet = HrZones.zones(maxHR = 188.0),
            zoneMinutes = listOf(14.0, 22.0, 9.0, 2.0, 0.0),
            avgHr = 108,
            maxHr = 142,
            caloriesKcal = 296,
        )

        val state = StrengthWorkoutDetailBuilder.build(
            session = currSession,
            sets = currSets,
            workoutRow = workoutRow,
            previousSessions = listOf(prevSession),
            previousSets = prevSets,
            hrSummary = hrSummary,
            effortScale = EffortScale.HUNDRED,
            nowEpochSec = currStart + 18 * 3600L,
            zone = utc,
        )

        compose.setContent {
            NoopTheme {
                CompositionLocalProvider(LocalGlassCards provides true) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(Ridge.bg000)
                            .padding(horizontal = 16.dp, vertical = 20.dp),
                    ) {
                        StrengthWorkoutDetailContent(state = state)
                    }
                }
            }
        }

        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/rs12d_strength_detail.png")
    }
}
