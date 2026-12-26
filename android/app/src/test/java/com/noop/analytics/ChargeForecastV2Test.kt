package com.noop.analytics

import com.noop.data.DailyMetric
import com.noop.metrics.DayKey
import com.noop.metrics.MetricId
import com.noop.metrics.MetricsV2
import com.noop.metrics.V10MetricInputs
import com.noop.metrics.V10MetricRegistry
import com.noop.metrics.V2Change
import com.noop.ui.GuideScore
import com.noop.ui.guideContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * RS-14 #1 (`V2Change.CHARGE_FORECAST_V2`): unit tests for the V2 Tomorrow's Charge forecast.
 *
 * Covers the AR(1) anchor (no double-reversion overshoot), 14-calendar-day windowing,
 * `noop.recoveryBaselineEpoch` recalibration, personal Sleep need + `ScoreConfidence.SOLID`,
 * 14-day typical sleep vs 800-day history, today/recent Effort separation, and the before-18:00
 * cap on positive `strainAdj`.
 */
class ChargeForecastV2Test {

    private val today = LocalDate.of(2026, 12, 23)
    private val utc = ZoneOffset.UTC

    private fun dayMetric(
        daysBack: Int,
        charge: Double? = 65.0,
        effort: Double? = 50.0,
        sleepMin: Double? = 450.0,
    ): DailyMetric = DailyMetric(
        deviceId = "my-whoop",
        day = today.minusDays(daysBack.toLong()).toString(),
        recovery = charge,
        strain = effort,
        totalSleepMin = sleepMin,
    )

    // MARK: - V2 flag & guide

    @Test
    fun chargeForecastV2IsApprovedAndDocumentedInGuide() {
        assertTrue(V2Change.CHARGE_FORECAST_V2 in MetricsV2.APPROVED)
        val guide = guideContent(GuideScore.CHARGE)
        assertTrue(guide.captured.contains("Tomorrow’s Charge forecast"))
        assertTrue(guide.captured.contains("14-calendar-day"))
        assertTrue(guide.captured.contains("18:00"))
    }

    // MARK: - AR(1) anchor (worked examples from RS-14_01_CHARGE_FINDING.md)

    @Test
    fun workedExampleSevenDepletedThenSevenStrongDoesNotOvershootBelowBaseline() {
        val charge = List(7) { 30.0 } + List(7) { 80.0 }
        val effort = List(14) { 50.0 }

        // Legacy v1 overshot to 50 (5 pts below the 55 baseline) due to `-reversionWeight * slope`.
        val v1 = RecoveryForecaster.forecast(
            recentCharge = charge,
            recentEffort = effort,
            todayEffort = 50.0,
            plannedSleepHours = 8.0,
        )!!
        assertEquals(55.0, v1.baseline, 1e-9)
        assertEquals(50.0, v1.charge, 1e-9)

        // V2 AR(1) anchor: 55 + 0.5 * (80 - 55) = 67.5 -> 68 (sensibly above baseline, never below 55).
        val v2 = RecoveryForecaster.forecastV2(
            recentCharge = charge,
            recentEffort = effort,
            todayEffort = 50.0,
            plannedSleepHours = 8.0,
            localHour = 20,
        )!!
        assertEquals(55.0, v2.baseline, 1e-9)
        assertEquals(68.0, v2.charge, 1e-9)
        assertTrue("V2 must predict above baseline (55)", v2.charge > v2.baseline)
    }

    @Test
    fun workedExampleSevenStrongThenSevenDepletedDoesNotOvershootAboveBaseline() {
        val charge = List(7) { 80.0 } + List(7) { 30.0 }
        val v2 = RecoveryForecaster.forecastV2(
            recentCharge = charge,
            recentEffort = List(14) { 50.0 },
            todayEffort = 50.0,
            plannedSleepHours = 8.0,
            localHour = 20,
        )!!
        // 55 + 0.5 * (30 - 55) = 42.5 -> 43
        assertEquals(43.0, v2.charge, 1e-9)
        assertTrue(v2.charge < v2.baseline)
    }

    @Test
    fun workedExampleSteadyUpwardRampAnchorsAboveBaseline() {
        val ramp = (0 until 14).map { 50.0 + 2.0 * it } // 50..76, mean = 63, recent3 = [72, 74, 76] -> 74
        val v2 = RecoveryForecaster.forecastV2(
            recentCharge = ramp,
            recentEffort = List(14) { 50.0 },
            todayEffort = 50.0,
            plannedSleepHours = 8.0,
            localHour = 20,
        )!!
        // 63 + 0.5 * (74 - 63) = 68.5 -> 69
        assertEquals(63.0, v2.baseline, 1e-9)
        assertEquals(69.0, v2.charge, 1e-9)
    }

    // MARK: - 14-calendar-day window & recoveryBaselineEpoch

    @Test
    fun calendarGapExcludesStaleNightsOutsideFourteenCalendarDays() {
        // 10 stale nights 30..21 days ago at 30, plus 4 recent nights 3..0 days ago at 80.
        // Legacy v1 took .takeLast(14) across the gap; V2 sees only 4 nights (< minBaselineNights = 5) -> null.
        val stale = (30 downTo 21).map { dayMetric(it, charge = 30.0) }
        val recentFour = (3 downTo 0).map { dayMetric(it, charge = 80.0) }
        val days = stale + recentFour

        assertNotNull(
            RecoveryForecaster.forecastForDays(
                days = days, today = today, plannedSleepHours = 8.0, useV2 = false,
            ),
        )
        assertNull(
            RecoveryForecaster.forecastForDays(
                days = days, today = today, plannedSleepHours = 8.0, useV2 = true,
            ),
        )

        // Adding a 5th night inside the 14-calendar-day window yields a forecast using ONLY those 5 nights (80),
        // completely ignoring the stale 30s.
        val recentFive = (4 downTo 0).map { dayMetric(it, charge = 80.0) }
        val f = RecoveryForecaster.forecastForDays(
            days = stale + recentFive, today = today, plannedSleepHours = 8.0, useV2 = true,
        )!!
        assertEquals(5, f.nights)
        assertEquals(80.0, f.baseline, 1e-9)
        assertEquals(80.0, f.charge, 1e-9)
    }

    @Test
    fun recoveryBaselineEpochExcludesPreResetNights() {
        // 14 consecutive nights: days 13..5 at 35, days 4..0 at 75.
        val days = (13 downTo 5).map { dayMetric(it, charge = 35.0) } +
            (4 downTo 0).map { dayMetric(it, charge = 75.0) }

        // Recalibrated 4 days ago (includes days 4, 3, 2, 1, 0 = 5 nights at 75).
        val reset4DaysAgoSec = today.minusDays(4).atStartOfDay(utc).toEpochSecond()
        val f = RecoveryForecaster.forecastForDays(
            days = days,
            today = today,
            plannedSleepHours = 8.0,
            recoveryBaselineEpochSec = reset4DaysAgoSec,
            zoneId = utc,
            useV2 = true,
        )!!
        assertEquals(5, f.nights)
        assertEquals(75.0, f.baseline, 1e-9)
        assertEquals(75.0, f.charge, 1e-9)

        // Recalibrated 2 days ago (only 3 nights remain < 5) -> null.
        val reset2DaysAgoSec = today.minusDays(2).atStartOfDay(utc).toEpochSecond()
        assertNull(
            RecoveryForecaster.forecastForDays(
                days = days,
                today = today,
                plannedSleepHours = 8.0,
                recoveryBaselineEpochSec = reset2DaysAgoSec,
                zoneId = utc,
                useV2 = true,
            ),
        )
    }

    // MARK: - Real personal Sleep Need & ScoreConfidence.SOLID

    @Test
    fun personalSleepNeedEliminatesDefaultPenaltyAndReachesSolidConfidence() {
        // 14 nights of steady 65 Charge, 50 Effort, 7.0 h sleep (420 min).
        val days = (13 downTo 0).map { dayMetric(it, charge = 65.0, effort = 50.0, sleepMin = 420.0) }

        // User set a 7.0 h manual Sleep need (420 min) via MetricId.SLEEP_NEED.
        val reg = V10MetricRegistry(
            V10MetricInputs(
                days = days,
                today = today,
                age = 35,
                manualSleepNeedMin = 420,
                v2 = MetricsV2.APPROVED,
            ),
        )
        val needHours = reg.value(MetricId.SLEEP_NEED, DayKey(today)).value!!
        assertEquals(7.0, needHours, 1e-9)

        val needNights = RecoveryForecaster.sleepNeedNights(days, today, hasManualOverride = true)
        assertEquals(14, needNights)

        val f = RecoveryForecaster.forecastForDays(
            days = days,
            today = today,
            plannedSleepHours = 7.0,
            needHours = needHours,
            needNights = needNights,
            localHour = 20,
            useV2 = true,
        )!!
        assertEquals(7.0, f.needHours, 1e-9)
        assertEquals(65.0, f.charge, 1e-9)
        assertEquals(ScoreConfidence.SOLID, f.confidence)

        // Legacy v1 ignored personal need (used 8.0 h default), penalised 7.0 h sleep, and stayed BUILDING.
        val v1 = RecoveryForecaster.forecastForDays(
            days = days, today = today, plannedSleepHours = 7.0, useV2 = false,
        )!!
        assertEquals(8.0, v1.needHours, 1e-9)
        assertTrue(v1.charge < 65.0)
        assertEquals(ScoreConfidence.BUILDING, v1.confidence)
    }

    // MARK: - 14-day typicalSleepHours vs 800-day history

    @Test
    fun typicalSleepHoursUsesFourteenCalendarDaysNotEightHundredDayHistory() {
        val old786 = (799 downTo 14).map { dayMetric(it, sleepMin = 570.0) } // 9.5 h across 2+ years
        val recent14 = (13 downTo 0).map { dayMetric(it, sleepMin = 420.0) } // 7.0 h over last 14 days
        val all800 = old786 + recent14

        val v2Typical = RecoveryForecaster.typicalSleepHours(all800, today, useV2 = true)
        val v1Typical = RecoveryForecaster.typicalSleepHours(all800, today, useV2 = false)

        assertEquals(7.0, v2Typical, 1e-9)
        assertTrue("Legacy v1 was biased by 800-day history", v1Typical > 9.4)
    }

    // MARK: - Before-18:00 positive strainAdj cap, today excluded from recentEffort, day == today check

    @Test
    fun beforeEighteenHundredCapsPositiveStrainAdjButAllowsNegativePenalty() {
        // 14 completed prior days at 48 Effort, steady 65 Charge.
        val prior = (14 downTo 1).map { dayMetric(it, charge = 65.0, effort = 48.0, sleepMin = 480.0) }

        // Morning (09:00) with low partial-day Effort = 8: NO phantom +12 pt boost.
        val morningLow = RecoveryForecaster.forecastForDays(
            days = prior + dayMetric(0, charge = 65.0, effort = 8.0, sleepMin = 480.0),
            today = today,
            plannedSleepHours = 8.0,
            needHours = 8.0,
            needNights = 14,
            localHour = 9,
            useV2 = true,
        )!!
        assertEquals(65.0, morningLow.charge, 1e-9)

        // Morning (09:00) with heavy training Effort = 80: negative penalty STILL lowers forecast.
        val morningHard = RecoveryForecaster.forecastForDays(
            days = prior + dayMetric(0, charge = 65.0, effort = 80.0, sleepMin = 480.0),
            today = today,
            plannedSleepHours = 8.0,
            needHours = 8.0,
            needNights = 14,
            localHour = 9,
            useV2 = true,
        )!!
        assertEquals(53.0, morningHard.charge, 1e-9) // 65 - 12 cap

        // Evening (18:00) with low Effort = 8: normal positive boost IS allowed.
        val eveningLow = RecoveryForecaster.forecastForDays(
            days = prior + dayMetric(0, charge = 65.0, effort = 8.0, sleepMin = 480.0),
            today = today,
            plannedSleepHours = 8.0,
            needHours = 8.0,
            needNights = 14,
            localHour = 18,
            useV2 = true,
        )!!
        assertEquals(77.0, eveningLow.charge, 1e-9) // 65 + 12 cap
    }

    @Test
    fun todayIsExcludedFromRecentEffortAndMissingTodayDoesNotReuseYesterdayEffort() {
        // Prior 14 days (days 14..1): Effort = 50.
        val prior = (14 downTo 1).map { dayMetric(it, charge = 60.0, effort = 50.0, sleepMin = 480.0) }

        // Case A: Today has Effort = 62 (+12 over 50 -> excess = +1.0 -> strainAdj = -9.0 -> 51).
        // If today were included in recentEffort, meanEffort would be (13*50 + 62)/14 = 50.857 and strainAdj would be diluted.
        val withToday = RecoveryForecaster.forecastForDays(
            days = prior + dayMetric(0, charge = 60.0, effort = 62.0, sleepMin = 480.0),
            today = today,
            plannedSleepHours = 8.0,
            needHours = 8.0,
            needNights = 14,
            localHour = 20,
            useV2 = true,
        )!!
        assertEquals(51.0, withToday.charge, 1e-9)

        // Case B: Today has NO row yet, and yesterday had extreme Effort = 95.
        // V2 verifies day == today -> todayEffort = null -> strainAdj = 0 -> stays at baseline 60.
        val noTodayRow = (14 downTo 2).map { dayMetric(it, charge = 60.0, effort = 40.0, sleepMin = 480.0) } +
            dayMetric(1, charge = 60.0, effort = 95.0, sleepMin = 480.0)
        val withoutToday = RecoveryForecaster.forecastForDays(
            days = noTodayRow,
            today = today,
            plannedSleepHours = 8.0,
            needHours = 8.0,
            needNights = 14,
            localHour = 20,
            useV2 = true,
        )!!
        assertEquals(60.0, withoutToday.charge, 1e-9)
    }
}
