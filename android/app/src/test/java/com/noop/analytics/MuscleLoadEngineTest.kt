package com.noop.analytics

import com.noop.data.LiftExerciseRow
import com.noop.data.LiftMuscle
import com.noop.data.LiftSessionRow
import com.noop.data.LiftSetEntity
import com.noop.data.WorkoutRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MuscleLoadEngineTest {

    private val nowSec = 1_750_000_000L
    private val daySec = 86_400L

    private fun workout(
        daysAgo: Double,
        sport: String,
        durationMin: Double = 45.0,
        strain: Double? = 50.0,
        notes: String? = null,
    ): WorkoutRow {
        val start = nowSec - (daysAgo * daySec).toLong()
        val durS = durationMin * 60.0
        return WorkoutRow(
            deviceId = "dev-1",
            startTs = start,
            endTs = start + durS.toLong(),
            sport = sport,
            source = "manual",
            durationS = durS,
            strain = strain,
            notes = notes,
        )
    }

    // MARK: - R2-S6-01: Catalog coverage & disambiguation

    @Test
    fun everyLiftMuscleTokenIsMappedInCatalog() {
        val coveredByExercises = SportMuscleCatalog.exerciseRules.flatMap { (_, m) ->
            listOf(m.primary) + m.secondary
        }.toSet()
        val coveredBySports = SportMuscleCatalog.sportRules.flatMap { (_, p) ->
            p.weights.keys
        }.toSet()
        val coveredAll = coveredByExercises + coveredBySports

        for (token in LiftMuscle.entries) {
            assertTrue("LiftMuscle.${token.name} must be mapped in SportMuscleCatalog", token in coveredAll)
            assertTrue("displayName must be non-blank for $token", SportMuscleCatalog.displayName(token).isNotBlank())
            assertNotNull("coarseGroup must exist for $token", SportMuscleCatalog.coarseGroup(token))
        }
        assertEquals("LiftMuscle contract must remain 20 tokens (D2-21)", 20, LiftMuscle.entries.size)
    }

    @Test
    fun exerciseCatalogDisambiguatesSpecificPhrasesBeforeGenericWords() {
        assertEquals(LiftMuscle.hamstrings, SportMuscleCatalog.exerciseMuscles("Seated Leg Curl (Machine)")?.primary)
        assertEquals(LiftMuscle.biceps, SportMuscleCatalog.exerciseMuscles("Dumbbell Bicep Curl")?.primary)
        assertEquals(LiftMuscle.rearDelts, SportMuscleCatalog.exerciseMuscles("Reverse Fly (Cable)")?.primary)
        assertEquals(LiftMuscle.chest, SportMuscleCatalog.exerciseMuscles("Incline Dumbbell Fly")?.primary)
        assertEquals(LiftMuscle.sideDelts, SportMuscleCatalog.exerciseMuscles("Barbell Upright Row")?.primary)
        assertEquals(LiftMuscle.upperBack, SportMuscleCatalog.exerciseMuscles("Seated Cable Row")?.primary)
        assertEquals(LiftMuscle.neck, SportMuscleCatalog.exerciseMuscles("Neck Curl")?.primary)
        assertEquals(LiftMuscle.abductors, SportMuscleCatalog.exerciseMuscles("Hip Abduction Machine")?.primary)
        assertEquals(LiftMuscle.adductors, SportMuscleCatalog.exerciseMuscles("Hip Adduction Machine")?.primary)
    }

    @Test
    fun sportCatalogMapsEnduranceSportsAndExcludesNonMuscularActivities() {
        val run = SportMuscleCatalog.sportMuscles("Running")
        assertNotNull(run)
        assertTrue(run!!.weights.containsKey(LiftMuscle.calves))
        assertTrue(run.weights.containsKey(LiftMuscle.quads))

        val row = SportMuscleCatalog.sportMuscles("Rowing")
        assertNotNull(row)
        assertTrue(row!!.weights.containsKey(LiftMuscle.lats))
        assertTrue(row.weights.containsKey(LiftMuscle.upperBack))

        assertNull(SportMuscleCatalog.sportMuscles("Meditation"))
        assertNull(SportMuscleCatalog.sportMuscles("Sauna"))
    }

    // MARK: - R2-S6-03: Band classification edges

    @Test
    fun classifyBandReproducesExactBandEdges() {
        // Not lately: >= 14 days or never worked
        assertEquals(
            MuscleLoadEngine.MuscleBand.NOT_LATELY,
            MuscleLoadEngine.classifyBand(0.0, 10.0, daysSinceLastWorked = 14, isLearningRange = false).first,
        )
        assertEquals(
            MuscleLoadEngine.MuscleBand.NOT_LATELY,
            MuscleLoadEngine.classifyBand(0.0, 0.0, daysSinceLastWorked = null, isLearningRange = false).first,
        )

        // Usual: ratio <= 1.25
        assertEquals(
            MuscleLoadEngine.MuscleBand.USUAL,
            MuscleLoadEngine.classifyBand(12.5, 10.0, daysSinceLastWorked = 1, isLearningRange = false).first,
        )

        // Above usual: 1.25 < ratio <= 1.60
        assertEquals(
            MuscleLoadEngine.MuscleBand.ABOVE_USUAL,
            MuscleLoadEngine.classifyBand(14.0, 10.0, daysSinceLastWorked = 1, isLearningRange = false).first,
        )
        assertEquals(
            MuscleLoadEngine.MuscleBand.ABOVE_USUAL,
            MuscleLoadEngine.classifyBand(16.0, 10.0, daysSinceLastWorked = 1, isLearningRange = false).first,
        )

        // Well above: ratio > 1.60
        assertEquals(
            MuscleLoadEngine.MuscleBand.WELL_ABOVE,
            MuscleLoadEngine.classifyBand(16.5, 10.0, daysSinceLastWorked = 1, isLearningRange = false).first,
        )

        // Learning range keeps worked muscles neutral (USUAL)
        assertEquals(
            MuscleLoadEngine.MuscleBand.USUAL,
            MuscleLoadEngine.classifyBand(50.0, 10.0, daysSinceLastWorked = 1, isLearningRange = true).first,
        )
    }

    // MARK: - R2-S6-07: Golden fixtures

    @Test
    fun fixtureNoWorkoutsProducesEmptyLearningState() {
        val snap = MuscleLoadEngine.compute(
            workouts = emptyList(),
            window = MuscleLoadEngine.Window.HOURS_72,
            nowSec = nowSec,
        )
        assertFalse(snap.hasAnyData)
        assertTrue(snap.isLearningRange)
        assertEquals(0, snap.historyDays)
        assertEquals(0, snap.sessionCountInWindow)
        assertTrue(snap.mostWorked.isEmpty())
        assertTrue(snap.notTrainedLately.isEmpty())
        assertNull(snap.callout)
        assertTrue(snap.balances.all { !it.hasData })
    }

    @Test
    fun fixtureNewUserUnder28DaysShowsLearningStateAndWorkedMuscles() {
        val workouts = listOf(
            workout(daysAgo = 10.0, sport = "Running", durationMin = 40.0),
            workout(daysAgo = 1.0, sport = "Running", durationMin = 60.0),
        )
        val snap = MuscleLoadEngine.compute(
            workouts = workouts,
            window = MuscleLoadEngine.Window.HOURS_72,
            nowSec = nowSec,
        )
        assertTrue(snap.hasAnyData)
        assertTrue(snap.isLearningRange)
        assertEquals(11, snap.historyDays)
        assertEquals(1, snap.sessionCountInWindow)
        assertTrue(snap.mostWorked.isNotEmpty())
        assertEquals(MuscleLoadEngine.MuscleBand.USUAL, snap.muscles[LiftMuscle.calves]?.band)
        assertNull(snap.callout)
    }

    @Test
    fun fixtureStrengthDayAppliesDirectAndIndirectCreditsAndExcludesWarmups() {
        val sessionId = "sess-1"
        val startTs = nowSec - daySec // 1 day ago
        // Add an older baseline session 30 days ago so user is past 28-day learning state.
        val baselineSession = LiftSessionRow(
            id = "sess-0",
            deviceId = "dev-1",
            startTs = nowSec - 30L * daySec,
            endTs = nowSec - 30L * daySec + 3600L,
            sport = "Strength",
            programName = "Push A",
        )
        val recentSession = LiftSessionRow(
            id = sessionId,
            deviceId = "dev-1",
            startTs = startTs,
            endTs = startTs + 3600L,
            sport = "Strength",
            programName = "Push A",
        )
        val sets = listOf(
            // Warmup set: MUST be excluded
            LiftSetEntity(
                id = "s-warm",
                deviceId = "dev-1",
                sessionId = sessionId,
                ord = 0,
                exercise = "Bench Press",
                primaryMuscle = LiftMuscle.chest.name,
                secondaryMuscles = LiftMuscle.triceps.name,
                setIndex = 1,
                weightKg = 40.0,
                reps = 10,
                isWarmup = true,
            ),
            // Working set: 100 kg x 10 = 1000 / 100 = 10.0 base load
            // primary chest = 10.0 * 1.0 = 10.0; secondary triceps = 10.0 * 0.5 = 5.0
            LiftSetEntity(
                id = "s-work",
                deviceId = "dev-1",
                sessionId = sessionId,
                ord = 1,
                exercise = "Bench Press",
                primaryMuscle = LiftMuscle.chest.name,
                secondaryMuscles = LiftMuscle.triceps.name,
                setIndex = 2,
                weightKg = 100.0,
                reps = 10,
                isWarmup = false,
            ),
            // Baseline set 30 days ago (just to anchor historyDays >= 28)
            LiftSetEntity(
                id = "s-base",
                deviceId = "dev-1",
                sessionId = "sess-0",
                ord = 0,
                exercise = "Bench Press",
                primaryMuscle = LiftMuscle.chest.name,
                secondaryMuscles = LiftMuscle.triceps.name,
                setIndex = 1,
                weightKg = 80.0,
                reps = 10,
                isWarmup = false,
            ),
        )
        // Paired Strength WorkoutRow at same timestamp: MUST be deduplicated (not double-counted)
        val pairedWorkout = WorkoutRow(
            deviceId = "dev-1",
            startTs = startTs,
            endTs = startTs + 3600L,
            sport = "Strength",
            source = "manual",
            durationS = 3600.0,
        )

        val snap = MuscleLoadEngine.compute(
            workouts = listOf(pairedWorkout),
            liftSessions = listOf(baselineSession, recentSession),
            liftSets = sets,
            liftExercises = listOf(
                LiftExerciseRow("e1", "dev-1", "Bench Press", LiftMuscle.chest.name, LiftMuscle.triceps.name, 0L),
            ),
            window = MuscleLoadEngine.Window.HOURS_72,
            nowSec = nowSec,
        )

        assertFalse(snap.isLearningRange)
        assertEquals(1, snap.sessionCountInWindow)
        assertEquals(10.0, snap.muscles[LiftMuscle.chest]!!.windowLoad, 1e-6)
        assertEquals(5.0, snap.muscles[LiftMuscle.triceps]!!.windowLoad, 1e-6)
        // Push/Pull balance must be 100% Push / 0% Pull
        val pushPull = snap.balances.first { it.leftLabel == "Push" }
        assertEquals(100, pushPull.leftPct)
        assertEquals(0, pushPull.rightPct)
        assertEquals("lopsided", pushPull.verdict)
    }

    @Test
    fun fixtureRunOnlyWith28DayHistoryTriggersWellAboveOnLongRunAndNeverUsesMedicalTerms() {
        // Steady 30-min runs every 4 days over 32 days, plus a 105-min long run 1 day ago.
        val workouts = mutableListOf<WorkoutRow>()
        for (d in listOf(32.0, 28.0, 24.0, 20.0, 16.0, 12.0, 8.0, 4.0)) {
            workouts.add(workout(daysAgo = d, sport = "Running", durationMin = 30.0, strain = 50.0))
        }
        workouts.add(workout(daysAgo = 1.0, sport = "Running", durationMin = 105.0, strain = 75.0))

        val snap = MuscleLoadEngine.compute(
            workouts = workouts,
            window = MuscleLoadEngine.Window.HOURS_72,
            nowSec = nowSec,
        )

        assertFalse(snap.isLearningRange)
        val calves = snap.muscles[LiftMuscle.calves]!!
        assertEquals(MuscleLoadEngine.MuscleBand.WELL_ABOVE, calves.band)
        assertTrue("Expected calves ratio > 1.6, got ${calves.ratioVsUsual}", calves.ratioVsUsual > 1.6)

        val upperBack = snap.muscles[LiftMuscle.upperBack]!!
        assertEquals(MuscleLoadEngine.MuscleBand.NOT_LATELY, upperBack.band)

        val upperLower = snap.balances.first { it.leftLabel == "Upper" }
        assertTrue("Lower body should dominate run-only balance", upperLower.rightPct > 90)

        assertNotNull(snap.callout)
        val allText = buildString {
            append(snap.callout.orEmpty())
            snap.muscles.values.forEach { append(' ').append(it.howEstimated) }
        }.lowercase()
        assertFalse("Copy must never contain medical term 'injured'", allText.contains("injured"))
        assertFalse("Copy must never contain medical term 'overtrained'", allText.contains("overtrained"))
    }
}
