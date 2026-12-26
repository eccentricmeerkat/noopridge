package com.noop.analytics

import com.noop.data.LiftMuscle
import com.noop.data.LiftSessionRow
import com.noop.data.LiftSetEntity
import com.noop.data.WorkoutRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class WorkoutsBreakdownLogicTest {

    private val anchorTs = 1_750_000_000L
    private val daySec = 86_400L

    @Test
    fun cardioBreakdownComputesZonesPolarizationAndRunningPace() {
        val run = WorkoutRow(
            deviceId = "d1",
            startTs = anchorTs - daySec,
            endTs = anchorTs - daySec + 3000L, // 50 min
            sport = "Running",
            source = "manual",
            durationS = 3000.0,
            avgHr = 142,
            maxHr = 174,
            distanceM = 10_000.0, // 10 km -> 5:00/km = 300 sec/km
            zonesJSON = "[20, 60, 10, 8, 2]", // 80% easy (Z1+Z2) -> Well polarised
        )
        val ride = WorkoutRow(
            deviceId = "d1",
            startTs = anchorTs - 3L * daySec,
            endTs = anchorTs - 3L * daySec + 3600L, // 60 min
            sport = "Cycling",
            source = "manual",
            durationS = 3600.0,
            avgHr = 122,
            maxHr = 151,
            distanceM = 25_000.0,
            zonesJSON = "[30, 50, 15, 5, 0]",
        )
        val rows = listOf(run, ride)

        val result = WorkoutsBreakdownLogic.compute(
            windowRows = rows,
            allRows = rows,
            rangeDays = 7,
            zone = ZoneOffset.UTC,
        )

        val c = result.cardio
        assertEquals(2, c.sessionCount)
        assertEquals(110.0, c.totalMinutes, 1e-6)
        assertEquals(35_000.0, c.totalDistanceMeters, 1e-6)
        assertNotNull(c.runningPaceSecPerKm)
        assertEquals(300.0, c.runningPaceSecPerKm!!, 1e-6)
        assertEquals(174, c.maxHr)
        assertEquals(80, c.easyPct)
        assertEquals(WorkoutsBreakdownLogic.AerobicVerdict.WELL_POLARISED, c.verdict)
        assertEquals(7, c.buckets.size)
        assertTrue(c.isDailyBuckets)
    }

    @Test
    fun strengthBreakdownComputesVolumeConsistencyAndMuscleGroupsFromLiftSets() {
        val s1Ts = anchorTs - daySec
        val s2Ts = anchorTs - 3L * daySec
        val s1 = LiftSessionRow("ls1", "d1", s1Ts, s1Ts + 3000L, "Strength", programName = "Upper")
        val s2 = LiftSessionRow("ls2", "d1", s2Ts, s2Ts + 3000L, "Strength", programName = "Lower")
        val sets = listOf(
            // Warmup excluded
            LiftSetEntity("w1", "d1", "ls1", 0, "Bench Press", LiftMuscle.chest.name, null, 1, 40.0, 10, isWarmup = true),
            // 3 working sets bench: 80kg x 10 = 800kg each -> 2400kg
            LiftSetEntity("b1", "d1", "ls1", 1, "Bench Press", LiftMuscle.chest.name, LiftMuscle.triceps.name, 2, 80.0, 10),
            LiftSetEntity("b2", "d1", "ls1", 2, "Bench Press", LiftMuscle.chest.name, LiftMuscle.triceps.name, 3, 80.0, 10),
            LiftSetEntity("b3", "d1", "ls1", 3, "Bench Press", LiftMuscle.chest.name, LiftMuscle.triceps.name, 4, 80.0, 10),
            // 2 working sets squat: 100kg x 8 = 800kg each -> 1600kg
            LiftSetEntity("q1", "d1", "ls2", 0, "Squat", LiftMuscle.quads.name, LiftMuscle.glutes.name, 1, 100.0, 8),
            LiftSetEntity("q2", "d1", "ls2", 1, "Squat", LiftMuscle.quads.name, LiftMuscle.glutes.name, 2, 100.0, 8),
        )
        // Imported Hevy workout fallback (unpaired)
        val hevyRow = WorkoutRow(
            deviceId = "d1",
            startTs = anchorTs - 5L * daySec,
            endTs = anchorTs - 5L * daySec + 2700L,
            sport = "Strength Training",
            source = "lifting",
            durationS = 2700.0,
            notes = "Pull day: Strength · volume load 3,000 kg · 10 sets · 3 exercises",
        )

        val result = WorkoutsBreakdownLogic.compute(
            windowRows = listOf(hevyRow),
            allRows = listOf(hevyRow),
            rangeDays = 7,
            liftSessions = listOf(s1, s2),
            liftSets = sets,
            zone = ZoneOffset.UTC,
        )

        val st = result.strength
        assertEquals(3, st.sessionCount)
        assertEquals(15, st.totalSets) // 3 + 2 + 10 from notes
        assertEquals(7000.0, st.totalVolumeKg, 1e-6) // 2400 + 1600 + 3000
        assertEquals(4, st.consistencyWeeks.size) // 4 weeks shown for 7d range
        assertEquals(1, st.weeksHitTarget) // latest week has 3 sessions (>= 2)

        val chestRow = st.muscleGroups.first { it.group == SportMuscleCatalog.CoarseGroup.CHEST }
        assertEquals(3.0, chestRow.totalSets, 1e-6)
        val armsRow = st.muscleGroups.first { it.group == SportMuscleCatalog.CoarseGroup.ARMS }
        assertEquals(1.5, armsRow.totalSets, 1e-6) // 3 * 0.5 indirect triceps
    }
}
