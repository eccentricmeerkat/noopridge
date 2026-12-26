package com.noop.data

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.noop.ingest.LiftingImporter
import com.noop.ui.StrengthWorkoutDetailBuilder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneOffset

/**
 * RS-12d tests: Migration 46→47 idempotency, synthetic Hevy CSV/API & Liftosaur CSV field parsing,
 * non-duplicating re-import preserving user `sessionRpe`/edits, warm-up exclusion from kg lifted,
 * and "Compared with last time" progression calculation.
 *
 * Uses clean synthetic fixtures matching the exact column structures of real exports.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class Rs12dStrengthMigrationAndImportTest {

    private val utc = ZoneOffset.UTC

    @Test
    fun migration46To47IsIdempotentAndAddsAllFiveNullableColumns() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val config = SupportSQLiteOpenHelper.Configuration.builder(ctx)
            .name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(46) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """CREATE TABLE IF NOT EXISTS `liftSet` (
                            `id` TEXT NOT NULL,
                            `deviceId` TEXT NOT NULL,
                            `sessionId` TEXT NOT NULL,
                            `ord` INTEGER NOT NULL,
                            `exercise` TEXT NOT NULL,
                            `primaryMuscle` TEXT,
                            `secondaryMuscles` TEXT,
                            `setIndex` INTEGER NOT NULL,
                            `weightKg` REAL,
                            `reps` INTEGER,
                            `rpe` REAL,
                            `isWarmup` INTEGER NOT NULL DEFAULT 0,
                            `startTs` INTEGER,
                            `endTs` INTEGER,
                            `restSec` INTEGER,
                            `note` TEXT,
                            PRIMARY KEY(`id`)
                        )""",
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        try {
            val db = helper.writableDatabase
            // Run migration twice to prove idempotency (critical for backup merges / re-runs).
            WhoopDatabase.MIGRATION_46_47.migrate(db)
            WhoopDatabase.MIGRATION_46_47.migrate(db)

            val cols = HashSet<String>()
            db.query("PRAGMA table_info(`liftSet`)").use { c ->
                val nameIdx = c.getColumnIndex("name")
                while (c.moveToNext()) cols.add(c.getString(nameIdx))
            }
            assertTrue("setType missing", "setType" in cols)
            assertTrue("supersetId missing", "supersetId" in cols)
            assertTrue("targetReps missing", "targetReps" in cols)
            assertTrue("targetWeightKg missing", "targetWeightKg" in cols)
            assertTrue("equipment missing", "equipment" in cols)
        } finally {
            helper.close()
        }
    }

    @Test
    fun hevyCsvParsesNewFieldsAndExcludesWarmupsFromVolume() {
        val csv = """
            title,start_time,end_time,description,exercise_title,superset_id,exercise_notes,set_index,set_type,weight_kg,reps,distance_km,duration_seconds,rpe
            "Upper A","16 Dec 2026, 07:00","16 Dec 2026, 07:45","Solid morning push","Hack Squat (Machine)",,"Keep heels down",0,warmup,40,10,,,
            "Upper A","16 Dec 2026, 07:00","16 Dec 2026, 07:45","Solid morning push","Hack Squat (Machine)",,"Keep heels down",1,normal,80,8,,,8.5
            "Upper A","16 Dec 2026, 07:00","16 Dec 2026, 07:45","Solid morning push","Shoulder Press (Dumbbell)",0,,0,normal,14,10,,,8.0
            "Upper A","16 Dec 2026, 07:00","16 Dec 2026, 07:45","Solid morning push","Bicep Curl (Cable)",0,"Strict form",0,failure,12.5,9,,,10.0
            "Upper A","16 Dec 2026, 07:00","16 Dec 2026, 07:45","Solid morning push","Bicep Curl (Cable)",0,"Strict form",1,dropset,10,12,,,9.5
        """.trimIndent().toByteArray()

        val result = LiftingImporter.parse(csv, utc)
        assertEquals(1, result.sessions.size)
        val s = result.sessions.first()
        assertEquals("Upper A", s.title)
        assertEquals("Solid morning push", s.note)
        assertEquals(4, s.setCount) // warm-up excluded
        // Volume = 80*8 + 14*10 + 12.5*9 + 10*12 = 640 + 140 + 112.5 + 120 = 1012.5 (40*10 warm-up excluded!)
        assertEquals(1012.5, s.volumeLoadKg, 0.01)

        val (liftSessions, liftSets) = LiftingImporter.liftLog(result.sessions, LiftingImporter.SOURCE_ID)
        assertEquals(1, liftSessions.size)
        assertEquals("Solid morning push", liftSessions.first().note)
        assertEquals(5, liftSets.size)

        val warmup = liftSets[0]
        assertTrue(warmup.isWarmup)
        assertEquals("warmup", warmup.setType)
        assertEquals("Machine", warmup.equipment)
        assertEquals("Keep heels down", warmup.note)

        val normal = liftSets[1]
        assertEquals("normal", normal.setType)
        assertEquals(8.5, normal.rpe!!, 0.01)

        val ss1 = liftSets[2]
        assertEquals("0", ss1.supersetId)
        assertEquals("Dumbbell", ss1.equipment)

        val failure = liftSets[3]
        assertEquals("failure", failure.setType)
        assertEquals("0", failure.supersetId)
        assertEquals("Cable", failure.equipment)
        assertEquals("Strict form", failure.note)
        assertEquals(10.0, failure.rpe!!, 0.01)

        val drop = liftSets[4]
        assertEquals("drop", drop.setType)
        assertEquals(9.5, drop.rpe!!, 0.01)
    }

    @Test
    fun hevyApiParsesNewFields() {
        val json = """
            {
              "page": 1,
              "page_count": 1,
              "workouts": [
                {
                  "id": "w-1",
                  "title": "Pull Day",
                  "description": "Back focus",
                  "start_time": "2026-12-16T07:00:00Z",
                  "end_time": "2026-12-16T07:40:00Z",
                  "exercises": [
                    {
                      "title": "Seated Row (Machine)",
                      "notes": "Pause at chest",
                      "superset_id": 1,
                      "sets": [
                        { "type": "warmup", "weight_kg": 25.0, "reps": 12 },
                        { "type": "normal", "weight_kg": 55.0, "reps": 10, "rpe": 8.5 },
                        { "type": "dropset", "weight_kg": 40.0, "reps": 12, "rpe": 9.5 }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent().toByteArray()

        val result = LiftingImporter.parseHevyAPI(json, utc)
        assertEquals(1, result.sessions.size)
        val s = result.sessions.first()
        assertEquals("Back focus", s.note)
        assertEquals(2, s.setCount)
        assertEquals(55.0 * 10 + 40.0 * 12, s.volumeLoadKg, 0.01)

        val (_, sets) = LiftingImporter.liftLog(result.sessions, LiftingImporter.SOURCE_ID)
        assertEquals(3, sets.size)
        assertEquals("Machine", sets[1].equipment)
        assertEquals("Pause at chest", sets[1].note)
        assertEquals("1", sets[1].supersetId)
        assertEquals(8.5, sets[1].rpe!!, 0.01)
        assertEquals("drop", sets[2].setType)
    }

    @Test
    fun liftosaurCsvParsesTargetsAmrapLbConversionAndEquipment() {
        val csv = """
            Workout DateTime,Program,Day Name,Exercise,Is Warmup Set?,Required Reps,Completed Reps,Is AMRAP?,Required RPE,Completed RPE,Log RPE?,Required Weight Value,Required Weight Unit,Completed Weight Value,Completed Weight Unit,Ask Weight?,Completed Reps Time,Target Muscles,Synergist Muscles
            2026-12-18T06:45:00.000Z,4-Day Split,Day 4,"Squat, Barbell",1,10,10,0,, ,0,35,kg,35,kg,0,,Quadriceps,"Glutes, Hamstrings"
            2026-12-18T06:45:00.000Z,4-Day Split,Day 4,"Squat, Barbell",0,7,7,0,8.5,8.5,1,70,kg,70,kg,0,,Quadriceps,"Glutes, Hamstrings"
            2026-12-18T06:45:00.000Z,4-Day Split,Day 4,"Squat, Barbell",0,7,9,1,9,10,1,154.32,lb,154.32,lb,0,,Quadriceps,"Glutes, Hamstrings"
        """.trimIndent().toByteArray()

        val result = LiftingImporter.parse(csv, utc)
        assertEquals(1, result.sessions.size)
        val s = result.sessions.first()
        assertEquals("Day 4", s.title)
        assertEquals("4-Day Split · Day 4", s.note)
        assertEquals(2, s.setCount) // warm-up excluded

        val (_, sets) = LiftingImporter.liftLog(result.sessions, LiftingImporter.SOURCE_ID)
        assertEquals(3, sets.size)

        assertTrue(sets[0].isWarmup)
        assertEquals("warmup", sets[0].setType)
        assertEquals("Barbell", sets[0].equipment)

        assertEquals("normal", sets[1].setType)
        assertEquals(7, sets[1].targetReps)
        assertEquals(70.0, sets[1].targetWeightKg!!, 0.01)
        assertEquals(8.5, sets[1].rpe!!, 0.01)

        assertEquals("amrap", sets[2].setType)
        assertEquals(7, sets[2].targetReps)
        assertEquals(9, sets[2].reps)
        assertEquals(70.0, sets[2].targetWeightKg!!, 0.05) // 154.32 lb ≈ 70 kg
        assertEquals(70.0, sets[2].weightKg!!, 0.05)
        assertEquals(10.0, sets[2].rpe!!, 0.01)
        assertEquals("quads", sets[2].primaryMuscle)
    }

    @Test
    fun reImportBackfillsNewFieldsWithoutDuplicatingOrOverwritingUserSessionRpe() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, WhoopDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.whoopDao()
            val startTs = 1765868400L // 2025-12-16 07:00 UTC
            val sid = "lifting-$startTs"

            // Step 1: Legacy import before RS-12d (no rpe, setType, supersetId, equipment, note).
            val legacySession = LiftSessionRow(
                id = sid,
                deviceId = LiftingImporter.SOURCE_ID,
                startTs = startTs,
                endTs = startTs + 2700L,
                sport = LiftingImporter.SPORT,
                programName = "Upper A",
                sessionRpe = null,
                note = null,
            )
            val legacySet = LiftSetEntity(
                id = "$sid-0",
                deviceId = LiftingImporter.SOURCE_ID,
                sessionId = sid,
                ord = 0,
                exercise = "Chest Press (Machine)",
                primaryMuscle = LiftMuscle.chest.name,
                secondaryMuscles = LiftMuscle.triceps.name,
                setIndex = 0,
                weightKg = 40.0,
                reps = 10,
                rpe = null,
                isWarmup = false,
                note = null,
                setType = null,
                supersetId = null,
                targetReps = null,
                targetWeightKg = null,
                equipment = null,
            )
            dao.replaceLiftLog(listOf(legacySession), listOf(legacySet))

            // Step 2: User rates sessionRpe = 9.0 and writes a custom session note.
            dao.updateLiftSessionFeedback(sid, 9.0, "My custom note")

            // Step 3: Re-import the same file with RS-12d fields populated.
            val reimportSession = legacySession.copy(
                sessionRpe = null,
                note = "Imported description that must not overwrite user note",
            )
            val reimportSet = legacySet.copy(
                rpe = 8.5,
                note = "Pause at bottom",
                setType = "failure",
                supersetId = "0",
                targetReps = 10,
                targetWeightKg = 40.0,
                equipment = "Machine",
            )
            dao.replaceLiftLog(listOf(reimportSession), listOf(reimportSet))

            val allSessions = dao.liftSessionsSince(0L)
            assertEquals("Must not duplicate session on re-import", 1, allSessions.size)
            assertEquals("Must preserve user-entered sessionRpe", 9.0, allSessions.first().sessionRpe!!, 0.01)
            assertEquals("Must preserve user-edited session note", "My custom note", allSessions.first().note)

            val allSets = dao.liftSetsForSession(sid)
            assertEquals("Must not duplicate sets on re-import", 1, allSets.size)
            val updated = allSets.first()
            assertEquals(8.5, updated.rpe!!, 0.01)
            assertEquals("Pause at bottom", updated.note)
            assertEquals("failure", updated.setType)
            assertEquals("0", updated.supersetId)
            assertEquals(10, updated.targetReps)
            assertEquals(40.0, updated.targetWeightKg!!, 0.01)
            assertEquals("Machine", updated.equipment)
        } finally {
            db.close()
        }
    }

    @Test
    fun comparedWithLastTimeComputesDeltasAndHidesWhenNoPriorSession() {
        val prevStart = 1765263600L // 1 week earlier
        val currStart = prevStart + 7 * 86_400L

        val prevSession = LiftSessionRow("prev", "lifting", prevStart, prevStart + 2400L, LiftingImporter.SPORT, programName = "Full Body")
        val currSession = LiftSessionRow("curr", "lifting", currStart, currStart + 2700L, LiftingImporter.SPORT, programName = "Full Body")

        val prevSets = listOf(
            LiftSetEntity("p1", "lifting", "prev", 0, "Chest Press (Machine)", LiftMuscle.chest.name, null, 0, 35.0, 10, 8.0, false, setType = "normal", equipment = "Machine"),
            LiftSetEntity("p2", "lifting", "prev", 1, "Seated Row (Machine)", LiftMuscle.upperBack.name, null, 0, 42.5, 9, 8.5, false, setType = "normal", equipment = "Machine"),
        )
        val currSets = listOf(
            LiftSetEntity("c0", "lifting", "curr", 0, "Chest Press (Machine)", LiftMuscle.chest.name, null, 0, 20.0, 10, null, true, setType = "warmup", equipment = "Machine"),
            LiftSetEntity("c1", "lifting", "curr", 1, "Chest Press (Machine)", LiftMuscle.chest.name, null, 1, 37.5, 9, 8.5, false, setType = "normal", equipment = "Machine"),
            LiftSetEntity("c2", "lifting", "curr", 2, "Seated Row (Machine)", LiftMuscle.upperBack.name, null, 0, 42.5, 10, 9.0, false, setType = "normal", equipment = "Machine"),
        )

        // With previous session: compares both exercises and excludes warm-up from volume.
        val stateWithPrev = StrengthWorkoutDetailBuilder.build(
            session = currSession,
            sets = currSets,
            workoutRow = null,
            previousSessions = listOf(prevSession),
            previousSets = prevSets,
            hrSummary = null,
            nowEpochSec = currStart + 18 * 3600L,
            zone = utc,
        )
        assertEquals(2, stateWithPrev.workingSetCount)
        assertEquals(1, stateWithPrev.warmupSetCount)
        assertEquals(37.5 * 9 + 42.5 * 10, stateWithPrev.volumeLoadKg, 0.01) // warm-up 20*10 excluded!
        assertEquals(2, stateWithPrev.comparisonRows.size)
        assertEquals(1, stateWithPrev.comparisonWeightUpCount)
        assertEquals(1, stateWithPrev.comparisonRepsUpCount)
        assertEquals(2.5, stateWithPrev.comparisonRows[0].deltaKg!!, 0.01)
        assertEquals(1, stateWithPrev.comparisonRows[1].deltaReps)
        assertNull("Missing HR must hide HR summary", stateWithPrev.hrSummary)
        assertNotNull(stateWithPrev.comparisonDateLabel)
        assertEquals("T-18h", stateWithPrev.sessionRelativeDate)

        // Without previous session: comparison block is empty (hidden in UI).
        val stateNoPrev = StrengthWorkoutDetailBuilder.build(
            session = currSession,
            sets = currSets,
            workoutRow = null,
            previousSessions = emptyList(),
            previousSets = emptyList(),
            hrSummary = null,
            nowEpochSec = currStart + 3600L,
            zone = utc,
        )
        assertTrue(stateNoPrev.comparisonRows.isEmpty())
        assertNull(stateNoPrev.comparisonDateLabel)
        assertEquals("Today", stateNoPrev.sessionRelativeDate)
    }
}
