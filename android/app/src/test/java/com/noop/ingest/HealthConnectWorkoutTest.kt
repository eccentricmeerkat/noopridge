package com.noop.ingest

import androidx.health.connect.client.records.ExerciseSessionRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** RS-5g / FBF-12: a Health Connect workout keeps its sport and its heart rate. */
class HealthConnectWorkoutTest {

    private val run = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
    private val unknown = ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT

    @Test fun theExerciseTypeNamesTheSportBeforeTheTitle() {
        assertEquals("Running", HealthConnectImporter.exerciseName(run, "Morning Run"))
        assertEquals("Running", HealthConnectImporter.exerciseName(run, null))
    }

    @Test fun anUnknownTypeFallsBackToTheTitleThenWorkout() {
        assertEquals("Morning session", HealthConnectImporter.exerciseName(unknown, "  Morning session "))
        assertEquals("Workout", HealthConnectImporter.exerciseName(unknown, "  "))
        assertEquals("Workout", HealthConnectImporter.exerciseName(unknown, null))
    }

    @Test fun theOldTitleRowIsReplacedOnlyWhenTheSportChanged() {
        assertEquals("Morning Run", HealthConnectImporter.legacyTitleSport(run, "Morning Run"))
        assertNull(HealthConnectImporter.legacyTitleSport(run, "Running"))
        assertNull(HealthConnectImporter.legacyTitleSport(run, null))
        assertNull(HealthConnectImporter.legacyTitleSport(unknown, "Morning session"))
    }

    @Test fun oneSampleAMinuteOverAFortyMinuteRunIsEnough() {
        val start = 1_000L
        val end = start + 40 * 60
        assertTrue(HealthConnectImporter.enoughWorkoutHr(40, start, end - 60, start, end))
    }

    @Test fun aFewStraysOrAClusterAtOneEndAreNot() {
        val start = 1_000L
        val end = start + 40 * 60
        assertFalse(HealthConnectImporter.enoughWorkoutHr(9, start, end, start, end))
        assertFalse(HealthConnectImporter.enoughWorkoutHr(30, start, start + 5 * 60, start, end))
        assertFalse(HealthConnectImporter.enoughWorkoutHr(0, Long.MAX_VALUE, Long.MIN_VALUE, start, end))
        assertTrue(HealthConnectImporter.enoughWorkoutHr(60, start, start + 60, start, end))
    }
}
