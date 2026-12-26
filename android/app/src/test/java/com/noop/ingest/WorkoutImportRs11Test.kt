package com.noop.ingest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** RS-11: a lifting import keeps its sets with muscles (so the muscle map counts them), and a zip of workout files unpacks. */
class WorkoutImportRs11Test {

    @Test
    fun hevyImportKeepsSetsWithTheirMuscles() {
        val csv = """
            title,start_time,end_time,exercise_title,set_index,set_type,weight_kg,reps
            Push,"12 Dec 2026, 18:00","12 Dec 2026, 18:45",Bench Press (Barbell),0,warmup,40,10
            Push,"12 Dec 2026, 18:00","12 Dec 2026, 18:45",Bench Press (Barbell),1,normal,80,8
            Push,"12 Dec 2026, 18:00","12 Dec 2026, 18:45",Squat (Barbell),0,normal,100,5
        """.trimIndent()
        val result = LiftingImporter.parseHevy(CsvTable.fromData(csv.toByteArray()))
        val (sessions, sets) = LiftingImporter.liftLog(result.sessions, "lifting")
        assertEquals(1, sessions.size)
        assertEquals(3, sets.size)
        assertTrue(sets.first { it.exercise.startsWith("Bench") && it.isWarmup }.isWarmup)
        assertEquals("chest", sets.first { it.exercise.startsWith("Bench") }.primaryMuscle)
        assertEquals("quads", sets.first { it.exercise.startsWith("Squat") }.primaryMuscle)
        assertTrue(sets.all { it.sessionId == sessions[0].id })
    }

    @Test
    fun zipEntriesKeepOnlyWorkoutFiles() {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            for (n in listOf("gpx/a.gpx", "gpx/b.tcx", "readme.txt", "gpx/.hidden.gpx", "gpx/")) {
                z.putNextEntry(ZipEntry(n)); z.write("x".toByteArray()); z.closeEntry()
            }
        }
        val names = ActivityFileImporter.zipWorkoutEntries(bos.toByteArray()).map { it.first }
        assertEquals(listOf("a.gpx", "b.tcx"), names)
    }

    @Test
    fun liftosaurCsvCarriesItsOwnMuscles() {
        val csv = """
            Workout DateTime,Program,Day Name,Exercise,Is Warmup Set?,Required Reps,Completed Reps,Completed Weight Value,Completed Weight Unit,Target Muscles,Synergist Muscles
            2026-10-12T03:02:00.000Z,Split,Day 1,"Bench Press, Barbell",1,10,10,27.5,kg,Chest,"Triceps, Shoulders"
            2026-10-12T03:02:00.000Z,Split,Day 1,"Bench Press, Barbell",0,6,6,55,kg,Chest,"Triceps, Shoulders"
        """.trimIndent()
        val result = LiftingImporter.parse(csv.toByteArray())
        assertEquals(1, result.sessions.size)
        assertEquals(1, result.sessions[0].setCount)
        val (_, sets) = LiftingImporter.liftLog(result.sessions, "lifting")
        assertEquals(2, sets.size)
        assertEquals("chest", sets[1].primaryMuscle)
        assertTrue(sets[1].secondaryMuscles!!.contains("triceps"))
    }

    @Test
    fun liftosaurJsonProgressListImports() {
        val json = """
            {"version":1,"progress":[{"startTime":1797561900000,"endTime":1797564780000,"dayName":"Day 4 - Legs",
             "entries":[{"exercise":{"id":"legPress","equipment":"leverageMachine"},
               "warmupSets":[{"completedReps":10,"completedWeight":{"value":35,"unit":"kg"}}],
               "sets":[{"reps":7,"completedReps":7,"weight":{"value":70,"unit":"kg"},"completedWeight":{"value":80,"unit":"kg"}}]}]}]}
        """.trimIndent()
        val result = LiftingImporter.parse(json.toByteArray())
        assertEquals(1, result.sessions.size)
        assertEquals(560.0, result.sessions[0].volumeLoadKg, 0.001)
        val (_, sets) = LiftingImporter.liftLog(result.sessions, "lifting")
        assertEquals("Leg Press, Leverage Machine", sets[0].exercise)
        assertEquals("quads", sets[0].primaryMuscle)
    }

    @Test
    fun commonGymExercisesResolveToAMuscle() {
        val names = listOf(
            "Bench Press (Barbell)", "Incline Bench Press (Dumbbell)", "Chest Fly (Cable)", "Chest Press (Machine)", "Crunch (Cable)",
            "Hanging Leg Raise", "Overhead Press (Dumbbell)", "Shoulder Press (Dumbbell)", "Lateral Raise (Dumbbell)", "Face Pull",
            "Bicep Curl (Dumbbell)", "Hammer Curl (Dumbbell)", "Preacher Curl (EZ Bar)", "Lat Pulldown (Cable)", "Seated Cable Row - V Grip (Cable)",
            "Chest Supported Row", "Triceps Pushdown (Cable)", "Overhead Triceps Extension", "Skullcrusher (EZ Bar)", "Squat (Barbell)",
            "Romanian Deadlift (Dumbbell)", "Leg Press (Machine)", "Seated Leg Curl (Machine)", "Leg Extension (Machine)", "Standing Calf Raise (Machine)",
            "Deadlift (Barbell)", "Pull Up", "Hip Thrust (Barbell)", "Bulgarian Split Squat", "Lunge (Dumbbell)", "Plank",
            "Triceps Dip", "Push Up", "Bent Over Row (Barbell)", "Incline Curl", "Reverse Fly (Dumbbell)", "Shrug (Dumbbell)", "Back Extension",
        )
        val missing = names.filter { com.noop.analytics.SportMuscleCatalog.exerciseMuscles(it) == null }
        println("UNMAPPED: $missing")
        assertTrue("unmapped: $missing", missing.isEmpty())
    }
}
