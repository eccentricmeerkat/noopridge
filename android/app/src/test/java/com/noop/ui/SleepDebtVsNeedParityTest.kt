package com.noop.ui

import com.noop.data.DailyMetric
import com.noop.metrics.MetricsV2
import com.noop.metrics.V10MetricInputs
import com.noop.metrics.V10MetricRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** RS-8-03 and RS-10b: debt-to-need ratio (25%), ring breakdown copy, guide text, and Today/Sleep/Trends parity. */
class SleepDebtVsNeedParityTest {

    private val today = LocalDate.of(2026, 12, 10)
    private fun key(back: Int) = today.minusDays(back.toLong()).toString()

    @Test
    fun debtPaybackIsTwentyFivePercent() {
        assertEquals(0, RecommendedBedtime.paybackMin(0.0))
        assertEquals(2, RecommendedBedtime.paybackMin(9.9))
        assertEquals(3, RecommendedBedtime.paybackMin(10.0))
        assertEquals(30, RecommendedBedtime.paybackMin(120.0)) // 2h debt -> +30m
        assertEquals(33, RecommendedBedtime.paybackMin(132.0)) // 2h 12m debt -> +33m
        assertEquals(60, RecommendedBedtime.paybackMin(240.0))
        assertEquals(90, RecommendedBedtime.paybackMin(360.0)) // the 6h debt cap
    }

    @Test
    fun sleepNeedHigherSummaryFormatsBasePlusDebtAndEffort() {
        assertNull(sleepNeedHigherSummary(SleepNeedSplit(baseMin = 480.0, effortMin = 0, debtMin = 0)))
        assertNull(sleepNeedHigherSummary(SleepNeedSplit(baseMin = 480.0, effortMin = null, debtMin = 0)))
        assertEquals(
            "Base 8h 00m + 33m to recover debt",
            sleepNeedHigherSummary(SleepNeedSplit(baseMin = 480.0, effortMin = 0, debtMin = 33)),
        )
        assertEquals(
            "Base 8h 00m + 30m to recover debt + 3m recent Effort",
            sleepNeedHigherSummary(SleepNeedSplit(baseMin = 480.0, effortMin = 3, debtMin = 30)),
        )
        assertEquals(
            "Base 8h 00m + 18m recent Effort",
            sleepNeedHigherSummary(SleepNeedSplit(baseMin = 480.0, effortMin = 18, debtMin = 0)),
        )
    }

    @Test
    fun todaySleepAndTrendsShowSameTotalSleepNeedUnderMetricsV2() {
        // 25 nights of short sleep (6h 30m) so debt is substantial, plus an elevated Effort day today.
        val days = (24 downTo 0).map { back ->
            DailyMetric(
                deviceId = "d",
                day = key(back),
                totalSleepMin = 390.0,
                deepMin = 60.0,
                remMin = 90.0,
                lightMin = 240.0,
                efficiency = 0.90,
                strain = if (back == 0) 80.0 else 45.0 + (back % 3) * 2.0,
            )
        }

        // Sleep tab split
        val sleepModel = buildSleepModel(days, session = null, todayKey = today.toString(), oneNeed = true, oneNeedAge = 35)!!
        val sleepSplit = ridgeSleepNeedSplit(days, sleepModel, today)!!
        assertNull("Recent Effort is no longer a part (RS-10b)", sleepSplit.effortMin)
        assertEquals(RecommendedBedtime.paybackMin(sleepModel.debtByDay[today.toString()]), sleepSplit.debtMin)

        // Today's plan
        val todayPlanMin = planSleepNeedMin(days, today, age = 35)!!

        // Trends dashed need line
        val registry = V10MetricRegistry(V10MetricInputs(days = days, today = today, age = 35, v2 = MetricsV2.APPROVED))
        val trendsModel = buildTrendsRidge(registry, days.associateBy { it.day }, today, RidgeTrendsRange.D14)
        val trendsNeedMin = trendsModel.sleep.needHours.last()!! * 60.0

        assertEquals("Today's plan is the Sleep tab's need", sleepSplit.totalMin, todayPlanMin, 1.0)
        assertEquals("Trends need line must match Sleep tab total need", sleepSplit.totalMin, trendsNeedMin, 1.0)

        // With metricsV2 off (v10 mode), totalSleepNeedMin returns Base only (480 min).
        val v10Reg = V10MetricRegistry(V10MetricInputs(days = days, today = today, age = 35, v2 = emptySet()))
        assertEquals(480.0, v10Reg.totalSleepNeedMin(today), 1e-9)
    }

    @Test
    fun scoringGuideExplainsDebtToNeedRatioAndWindow() {
        val debt = guideContent(GuideScore.DEBT)
        assertTrue(debt.captured.contains("90 days"))
        assertTrue(debt.captured.contains("25%"))
        assertTrue(debt.captured.contains("6 hours"))

        val need = guideContent(GuideScore.SLEEP_NEED)
        assertTrue(need.captured.contains("25%"))
        assertTrue(need.captured.contains("nap"))
    }
}
