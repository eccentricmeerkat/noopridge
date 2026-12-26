package com.noop.metrics

import com.noop.data.DailyMetric
import com.noop.ui.GuideScore
import com.noop.ui.RidgeMetricGroup
import com.noop.ui.group
import com.noop.ui.ProfileStore
import com.noop.ui.SleepScore
import com.noop.ui.buildSleepModel
import com.noop.ui.guideContent
import com.noop.ui.guideScoresIn
import com.noop.ui.planSleepNeedMin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * RS-8-04 tests: automatic 8h adult floor, manual Base Sleep Need override behind metricsV2,
 * parity across Today/Sleep/Debt/SleepScore, Profile stepping, and Scoring Guide entry.
 */
class SleepNeedOverrideTest {

    private val today = LocalDate.of(2026, 11, 26)
    private fun key(back: Int) = today.minusDays(back.toLong()).toString()

    private fun shortSleeperDays(asleepMin: Double = 390.0): List<DailyMetric> =
        (29 downTo 0).map { back ->
            DailyMetric(
                deviceId = "d",
                day = key(back),
                totalSleepMin = asleepMin,
                deepMin = 60.0,
                remMin = 90.0,
                lightMin = asleepMin - 150.0,
                efficiency = 0.92,
                strain = 40.0,
            )
        }

    @Test fun `automatic base sleep need keeps 8h adult floor for short sleepers`() {
        val asleepByDay = shortSleeperDays(390.0).associate { it.day to it.totalSleepMin }
        assertEquals(8.0, oneSleepNeedHours(asleepByDay, today, age = 35), 1e-9)
        assertEquals(9.0, oneSleepNeedHours(asleepByDay, today, age = 16), 1e-9)

        val longAsleepByDay = shortSleeperDays(540.0).associate { it.day to it.totalSleepMin }
        assertEquals(9.0, oneSleepNeedHours(longAsleepByDay, today, age = 35), 1e-9)
    }

    @Test fun `manual override applies when flag is on and falls back to 8h floor when off`() {
        val days = shortSleeperDays(420.0) // 7h slept every night
        val bedWake = days.associate { it.day to SleepScore.BedWake(660.0, 780.0) }

        val off = V10MetricRegistry(
            V10MetricInputs(
                days = days,
                today = today,
                age = 35,
                bedWakeByDay = bedWake,
                manualSleepNeedMin = 420,
                v2 = MetricsV2.APPROVED - V2Change.SLEEP_NEED_OVERRIDE,
            ),
        )
        // RS-11 (C13): Sleep need is now the Sleep page's: the median of the last 90 nights (here 7h), no debt on a steady sleeper.
        assertEquals(7.0, off.value(MetricId.SLEEP_NEED, DayKey(today)).value!!, 1e-9)
        assertEquals(420.0 / 480.0 * 100.0, off.value(MetricId.HOURS_VS_NEEDED, DayKey(today)).value!!, 1e-6)
        // RS-10b: debt measures against the median of these same nights, so a steady sleeper has none.
        assertEquals(0.0, off.value(MetricId.SLEEP_DEBT, DayKey(today)).value!!, 1e-9)

        val on = V10MetricRegistry(
            V10MetricInputs(
                days = days,
                today = today,
                age = 35,
                bedWakeByDay = bedWake,
                manualSleepNeedMin = 420, // 7h 00m manual override matches actual sleep
                v2 = MetricsV2.APPROVED,
            ),
        )
        assertEquals(7.0, on.value(MetricId.SLEEP_NEED, DayKey(today)).value!!, 1e-9)
        assertEquals(100.0, on.value(MetricId.HOURS_VS_NEEDED, DayKey(today)).value!!, 1e-6)
        assertEquals(0.0, on.value(MetricId.SLEEP_DEBT, DayKey(today)).value!!, 1e-9)
        // Today's plan and SleepModel read the same 7h (420 min) base need.
        assertEquals(420.0, planSleepNeedMin(days, today, age = 35, manualSleepNeedMin = 420)!!, 1e-6)
        val model = buildSleepModel(days, session = null, oneNeedAge = 35, manualSleepNeedMin = 420)!!
        assertEquals(7.0, model.trendNeedHours.last(), 1e-9)
        assertEquals(0.0, model.sleepDebt.latest!!, 1e-9)
    }

    @Test fun `profile store steps sleep need in 15 min increments across 5h to 12h`() {
        assertEquals(465, ProfileStore.stepSleepNeedMin(0, up = false))
        assertEquals(495, ProfileStore.stepSleepNeedMin(0, up = true))
        assertEquals(435, ProfileStore.stepSleepNeedMin(450, up = false))
        assertEquals(465, ProfileStore.stepSleepNeedMin(450, up = true))
        assertEquals(ProfileStore.SLEEP_NEED_OVERRIDE_MIN, ProfileStore.stepSleepNeedMin(300, up = false))
        assertEquals(ProfileStore.SLEEP_NEED_OVERRIDE_MAX, ProfileStore.stepSleepNeedMin(720, up = true))
    }

    @Test fun `scoring guide includes Sleep need entry`() {
        assertEquals(RidgeMetricGroup.SLEEP, GuideScore.SLEEP_NEED.group())
        assertTrue(GuideScore.SLEEP_NEED in guideScoresIn(RidgeMetricGroup.SLEEP))
        val content = guideContent(GuideScore.SLEEP_NEED)
        assertEquals("Sleep need", content.title)
        assertTrue(content.captured.contains("8 hours"))
        assertTrue(content.bands.isEmpty())
    }
}
