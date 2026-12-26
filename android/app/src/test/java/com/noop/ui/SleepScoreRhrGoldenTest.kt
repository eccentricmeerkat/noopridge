package com.noop.ui

import com.noop.analytics.BaselineState
import com.noop.analytics.BaselineStatus
import com.noop.analytics.Baselines
import com.noop.data.DailyMetric
import com.noop.metrics.DayKey
import com.noop.metrics.MetricId
import com.noop.metrics.MetricsV2
import com.noop.metrics.V10MetricInputs
import com.noop.metrics.V10MetricRegistry
import com.noop.metrics.V2Change
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * RS-8-02 golden & registry tests for Option A Sleeping heart rate in SleepScore:
 * - normal, high-HR (linear + capped at 15 pts), low-HR (never penalised), missing/poor HR (re-weighted, never zero),
 *   and <14 nights ('Learning your range', HR off).
 * - Historical recompute under V2Change.SLEEP_SCORE_RHR while leaving MetricId.REST untouched.
 * - Guide explanation updates in 'How your numbers work'.
 */
class SleepScoreRhrGoldenTest {

    private val today = LocalDate.of(2026, 11, 26)
    private fun key(back: Int) = today.minusDays(back.toLong()).toString()

    @Test
    fun matchesSleepingHrGoldenFixtures() {
        val rows = javaClass.getResourceAsStream("/sleep_score_golden/sleep_score_rhr.csv")!!
            .bufferedReader().readLines().filterNot { it.startsWith("#") || it.isBlank() }
        assertEquals(7, rows.size)
        for (line in rows) {
            val f = line.split(",")
            val scenario = f[0]
            val hoursPct = f[1].toDouble()
            val consistencyPct = f[2].toDouble()
            val efficiencyPct = f[3].toDouble()
            val tonightRhr = f[4].takeIf { it.isNotBlank() }?.toInt()
            val baselineBpm = f[5].toDouble()
            val spread = f[6].toDouble()
            val nValid = f[7].toInt()
            val poor = f[8].toBoolean()
            val expectedHrScore = f[9].takeIf { it.isNotBlank() }?.toDouble()
            val expectedStatus = SleepScore.RhrStatus.valueOf(f[10])
            val expectedScore = f[11].toDouble()

            val state = BaselineState(
                baseline = baselineBpm,
                spread = spread,
                nValid = nValid,
                nightsSinceUpdate = 0,
                status = if (nValid >= Baselines.minNightsTrust) BaselineStatus.TRUSTED else BaselineStatus.CALIBRATING,
            )
            // Keep need = 100.0 so asleepMin == hoursPct directly.
            val parts = SleepScore.partsWithRhr(
                asleepMin = hoursPct,
                needMin = 100.0,
                efficiencyPct = efficiencyPct,
                consistency = consistencyPct,
                tonightRhrBpm = tonightRhr,
                rhrBaseline = state,
                poorCoverage = poor,
            )!!
            assertEquals("$scenario status", expectedStatus, parts.sleepingHr?.status)
            if (expectedHrScore == null) {
                assertNull("$scenario hrScore", parts.restingHrScore)
            } else {
                assertEquals("$scenario hrScore", expectedHrScore, parts.restingHrScore!!, 1e-4)
            }
            assertEquals("$scenario score", expectedScore, parts.score, 1e-4)
        }
    }

    @Test
    fun historicalScoresRecomputeWhenEnabledAndLeaveRestUntouched() {
        // 24 nights total: nights 0..19 steady RHR 54, nights 20..23 test normal, low, high, missing HR.
        val days = (23 downTo 0).map { back ->
            val rhr = when (back) {
                0 -> 64      // today: extreme high HR (+4 sigma -> capped -15 pts)
                1 -> null    // yesterday: missing HR (removed & re-weighted, never zero)
                2 -> 47      // 2 days ago: low HR (never penalised)
                else -> 54
            }
            DailyMetric(
                deviceId = "d",
                day = key(back),
                totalSleepMin = 450.0,
                efficiency = 0.92,
                restingHr = rhr,
                strain = 40.0,
            )
        }
        val bedWake = days.associate { it.day to SleepScore.BedWake(660.0, 780.0) }
        val restByDay = days.associate { it.day to 82.0 }

        val onInputs = V10MetricInputs(
            days = days,
            restByDay = restByDay,
            today = today,
            age = 40,
            bedWakeByDay = bedWake,
            v2 = MetricsV2.APPROVED,
        )
        val offInputs = onInputs.copy(v2 = MetricsV2.APPROVED - V2Change.SLEEP_SCORE_RHR)

        val onReg = V10MetricRegistry(onInputs)
        val offReg = V10MetricRegistry(offInputs)

        // Day -20 only had 3 prior nights (<14) -> Learning your range, identical to RHR-off score.
        val earlyDay = today.minusDays(20)
        val earlyParts = onReg.sleepScoreParts(earlyDay)!!
        assertEquals(SleepScore.RhrStatus.LEARNING_RANGE, earlyParts.sleepingHr?.status)
        assertEquals(offReg.value(MetricId.SLEEP_SCORE, DayKey(earlyDay)).value!!, earlyParts.score, 1e-9)

        // Day -3 (20 prior nights @ 54 bpm): normal night -> Normal pill, hrScore = 100.
        val normalDay = today.minusDays(3)
        val normalParts = onReg.sleepScoreParts(normalDay)!!
        assertEquals(SleepScore.RhrStatus.NORMAL, normalParts.sleepingHr?.status)
        assertEquals(100.0, normalParts.restingHrScore!!, 1e-9)

        // Day -2 (RHR = 47 bpm): low HR -> Below pill, hrScore = 100 (zero penalty vs normal night).
        val lowDay = today.minusDays(2)
        val lowParts = onReg.sleepScoreParts(lowDay)!!
        assertEquals(SleepScore.RhrStatus.BELOW, lowParts.sleepingHr?.status)
        assertEquals(100.0, lowParts.restingHrScore!!, 1e-9)
        assertEquals(normalParts.score, lowParts.score, 1e-9)

        // Day -1 (RHR = null): missing HR -> removed & re-weighted, still higher than capped-penalty day.
        val missingDay = today.minusDays(1)
        val missingParts = onReg.sleepScoreParts(missingDay)!!
        assertEquals(SleepScore.RhrStatus.MISSING_OR_POOR, missingParts.sleepingHr?.status)
        assertNull(missingParts.restingHrScore)
        val expectedReweighted = (0.45 * missingParts.hours + 0.20 * missingParts.consistency + 0.20 * missingParts.efficiency) / 0.85
        assertEquals(expectedReweighted, missingParts.score, 1e-9)

        // Today (RHR = 64 bpm): Above pill, hrScore = 0, max 15-pt drop vs normal night of identical duration/consistency/efficiency.
        val highParts = onReg.sleepScoreParts(today)!!
        assertEquals(SleepScore.RhrStatus.ABOVE, highParts.sleepingHr?.status)
        assertEquals(0.0, highParts.restingHrScore!!, 1e-9)
        assertEquals(15.0, normalParts.score - highParts.score, 1e-6)

        // Historical scores recompute vs toggling flag off, while Rest never changes.
        assertTrue(offReg.value(MetricId.SLEEP_SCORE, DayKey(today)).value!! > highParts.score + 10.0)
        for (d in days) {
            val dk = DayKey.of(d.day)
            assertEquals(offReg.value(MetricId.REST, dk), onReg.value(MetricId.REST, dk))
        }
    }

    @Test
    fun poorSampleCoverageOmitsHrComponentAndReweights() {
        val days = (20 downTo 0).map { back ->
            DailyMetric("d", key(back), totalSleepMin = 450.0, efficiency = 0.92, restingHr = if (back == 0) 64 else 54, strain = 40.0)
        }
        val inputs = V10MetricInputs(
            days = days,
            today = today,
            age = 40,
            bedWakeByDay = days.associate { it.day to SleepScore.BedWake(660.0, 780.0) },
            rhrValidSamplesByDay = mapOf(key(0) to 12.0),
            rhrDurationSecByDay = mapOf(key(0) to 2400.0),
            v2 = MetricsV2.APPROVED,
        )
        val parts = V10MetricRegistry(inputs).sleepScoreParts(today)!!
        assertNotNull(parts.sleepingHr)
        assertTrue(parts.sleepingHr!!.poorCoverage)
        assertEquals(SleepScore.RhrStatus.MISSING_OR_POOR, parts.sleepingHr!!.status)
        assertNull(parts.restingHrScore)
        val expected = (0.45 * parts.hours + 0.20 * parts.consistency + 0.20 * parts.efficiency) / 0.85
        assertEquals(expected, parts.score, 1e-9)
    }

    @Test
    fun guideExplainsNewWeightsAndHistoryNote() {
        val content = guideContent(GuideScore.SLEEP_SCORE)
        assertTrue(content.captured.contains("45%"))
        assertTrue(content.captured.contains("14"))
        assertTrue(content.captured.contains("15 points"))
        assertTrue(content.means.contains("ignored heart rate"))
        assertTrue(content.means.contains("Rest"))
        assertTrue("Sleeping heart rate" in content.inputs)
    }
}
