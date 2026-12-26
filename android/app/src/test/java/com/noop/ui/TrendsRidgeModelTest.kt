package com.noop.ui

import com.noop.data.AppleDaily
import com.noop.data.DailyMetric
import com.noop.metrics.V10MetricInputs
import com.noop.metrics.V10MetricRegistry
import com.noop.ui.ridge.chart.SleepNight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt
import java.time.LocalDate

/** R4a: the Ridge Trends model windows and averages registry values, and invents none. */
class TrendsRidgeModelTest {

    private val today = LocalDate.of(2026, 11, 11)

    private fun day(back: Int) = today.minusDays(back.toLong()).toString()

    private fun model(
        rows: List<DailyMetric>,
        range: RidgeTrendsRange = RidgeTrendsRange.D14,
        caloriesByDay: Map<String, Double>? = null,
        consistencyByDay: Map<String, Double> = emptyMap(),
        workoutKcalByDay: Map<String, Double> = emptyMap(),
    ): TrendsRidgeModel {
        val sorted = rows.sortedBy { it.day }
        val registry = V10MetricRegistry(V10MetricInputs(days = sorted, today = today))
        return buildTrendsRidge(registry, sorted.associateBy { it.day }, today, range, caloriesByDay ?: sorted.mapNotNull { d -> d.activeKcalEst?.let { d.day to it } }.toMap(), workoutKcalByDay,
            consistencyByDay)
    }

    @Test
    fun oneSlotPerDayWithGapsAsNull() {
        val rows = (0 until 14).filter { it != 3 }.map { DailyMetric("d", day(it), recovery = 50.0 + it) }
        for (r in RidgeTrendsRange.entries) assertEquals(r.days, model(rows, r).charge.values.size)
        val m = model(rows)
        assertEquals(today, m.days.last())
        // Index 13 is today, so 3 days back is index 10.
        assertNull(m.charge.values[10])
        assertEquals(13, m.charge.tracked)
        assertEquals(50.0, m.charge.today!!, 0.0)
    }

    @Test
    fun chargeWeekMeansUseTheLeadDays() {
        // 7 days back to 13 days back at 40, the last 7 days at 60.
        val rows = (0 until 14).map { DailyMetric("d", day(it), recovery = if (it < 7) 60.0 else 40.0) }
        val c = model(rows, RidgeTrendsRange.D7).charge
        assertEquals(60.0, c.thisWeek!!, 1e-9)
        assertEquals(40.0, c.lastWeek!!, 1e-9)
        assertEquals(60.0, c.average!!, 1e-9)
    }

    @Test
    fun heartBandWaitsForATrustedBaseline() {
        val few = (0 until 10).map { DailyMetric("d", day(it), avgHrv = 50.0 + (it % 3), restingHr = 55) }
        val m = model(few)
        assertNull(m.heart.hrv.band)
        assertEquals(NormalPosition.NO_BAND, m.heart.hrv.position)

        val many = (0 until 60).map { DailyMetric("d", day(it), avgHrv = 50.0 + (it % 5), restingHr = 54 + it % 3) }
        val h = model(many).heart.hrv
        assertNotNull(h.band)
        assertEquals(NormalPosition.WITHIN, h.position)
        // R9a V2-4 (D-05, approved): mean ± 1 SD of the tracked nights, so the band sits around 52 and is
        // narrower than v10's ± 2 SD.
        assertTrue(h.band!!.start < 52.0 && h.band!!.endInclusive > 52.0)
        assertTrue(h.band!!.endInclusive - h.band!!.start < 4.0)
    }

    @Test
    fun anOutlierIsDrawnButLeftOutOfTheMean() {
        val rows = (0 until 60).map { DailyMetric("d", day(it), avgHrv = if (it == 0) 400.0 else 50.0 + (it % 5)) }
        val h = model(rows).heart.hrv
        assertTrue(h.outlier.last())
        // The 7-day mean ignores tonight's 400 ms.
        assertTrue(h.mean7.last()!! < 60.0)
    }

    @Test
    fun sleepNightsComeFromTheSameRows() {
        val rows = listOf(
            DailyMetric("d", day(0), totalSleepMin = 420.0, lightMin = 210.0, deepMin = 90.0, remMin = 120.0),
            DailyMetric("d", day(1), totalSleepMin = 400.0),
        )
        val s = model(rows, RidgeTrendsRange.D7).sleep
        assertTrue(s.nights.last() is SleepNight.Staged)
        assertEquals(SleepNight.Unstaged(400.0), s.nights[5])
        assertEquals(SleepNight.Untracked, s.nights[0])
        assertEquals(2, s.tracked)
        assertEquals(410.0, s.avgAsleepMin!!, 1e-9)
    }

    /** R9b (§7.6): the sleep card's dashed need line is the registry's one need for each night, gaps included. */
    @Test
    fun theNeedLineIsTheOneNeedPerNight() {
        val rows = (0 until 30).filter { it != 4 }.map { DailyMetric("d", day(it), totalSleepMin = 400.0 + it * 11 % 180) }
        val sorted = rows.sortedBy { it.day }
        val registry = V10MetricRegistry(V10MetricInputs(days = sorted, today = today))
        val s = buildTrendsRidge(registry, sorted.associateBy { it.day }, today, RidgeTrendsRange.D14).sleep
        assertEquals(14, s.needHours.size)
        for (i in 0 until 14) {
            val d = today.minusDays((13 - i).toLong())
            assertEquals(registry.totalSleepNeedMin(d) / 60.0, s.needHours[i]!!, 1e-9)
        }
        assertTrue(s.axis.hi >= s.needHours.filterNotNull().max())
    }

    // MARK: - B2-2b-3 · the Sleep card's regularity stat

    /** The board's "regularity" is the mean imported sleep_consistency (0–100) over the tracked nights. */
    @Test
    fun regularityIsTheMeanImportedConsistency() {
        val rows = (0 until 14).map { DailyMetric("d", day(it), totalSleepMin = 400.0) }
        val consistency = (0 until 14).associate { day(it) to if (it < 7) 90.0 else 80.0 }
        val s = model(rows, RidgeTrendsRange.D14, consistencyByDay = consistency).sleep
        assertEquals(85.0, s.regularity!!, 1e-9)
    }

    /** An untracked night and a tracked night with no imported value both drop out of the mean. */
    @Test
    fun regularitySkipsUntrackedAndValueLessNights() {
        val rows = (1 until 14).map { DailyMetric("d", day(it), totalSleepMin = 400.0) } // day(0) = today, untracked
        val consistency = (0 until 13).associate { day(it) to 90.0 } // day(0)..day(12): oldest day(13) has none
        val s = model(rows, RidgeTrendsRange.D14, consistencyByDay = consistency).sleep
        assertEquals(90.0, s.regularity!!, 1e-9)
    }

    // MARK: - B2-2a-2 · the Effort card and the drawn band

    /** The Effort card's numbers: the newest 7 days at 70 are the week, the 7 before at 40 the week before. */
    @Test
    fun effortWeekMeansAverageAndHardDays() {
        val rows = (0 until 14).map { DailyMetric("d", day(it), strain = if (it < 7) 70.0 else 40.0) }
        val e = model(rows, RidgeTrendsRange.D7).effort
        assertEquals(70.0, e.today!!, 1e-9)
        assertEquals(70.0, e.thisWeek!!, 1e-9)
        assertEquals(40.0, e.lastWeek!!, 1e-9)
        assertEquals(70.0, e.average!!, 1e-9)
        // Effort ≥ 67 is EffortBand.HIGH, the Intensity card's existing bound — not a new number.
        assertEquals(7, e.hardDays)
        assertEquals(7, e.tracked)
    }

    /** A day at 66.9 is Moderate and is not a hard day; the 7-day mean still carries it. */
    @Test
    fun hardDaysStopAtTheIntensityHighBound() {
        val rows = (0 until 14).map { DailyMetric("d", day(it), strain = if (it < 7) 67.0 else 66.9) }
        val e = model(rows, RidgeTrendsRange.D7).effort
        assertEquals(7, e.hardDays)
        val softer = (0 until 14).map { DailyMetric("d", day(it), strain = 66.9) }
        assertEquals(0, model(softer, RidgeTrendsRange.D7).effort.hardDays)
    }

    // MARK: - B2-2a-3 · Calories

    /** RS-5c: an imported day's total is base + active; with no saved workout the whole bar is base and there is no split. */
    @Test
    fun caloriesImportedDayWithoutWorkoutIsAllBase() {
        val totals = (0 until 14).associate { day(it) to 2000.0 + (if (it % 2 == 0) 500.0 else 100.0) }
        val rows = (0 until 14).map { DailyMetric("d", day(it)) }
        val c = model(rows, RidgeTrendsRange.D14, totals).calories
        assertEquals(13, c.tracked) // today excluded from the average
        assertEquals(2000.0 + 3700.0 / 13, c.totalAvg!!, 1e-9)
        assertEquals(2500.0, c.todayTotal!!, 1e-9) // 2000 + 500 (back 0 is even)
        assertTrue(c.days.filter { it.base != null }.all { it.active == null })
        assertNull(c.activeAvg)
        assertNull(c.activeShare)
        assertTrue(!c.hasSplit)
    }

    /** RS-5c: the orange part is saved workouts, not RS-4c's activity above resting. */
    @Test
    fun caloriesStrapDayOrangeIsWorkoutsOnly() {
        val rows = listOf(DailyMetric("d", day(2), activeKcalEst = 2_700.0), DailyMetric("d", day(3), activeKcalEst = 2_400.0))
        val c = model(rows, RidgeTrendsRange.D14, workoutKcalByDay = mapOf(day(2) to 300.0)).calories
        val d = c.days.single { it.date.toString() == day(2) }
        assertEquals(2_400.0, d.base!!, 1e-9)
        assertEquals(300.0, d.active!!, 1e-9)
        assertEquals(2_700.0, d.total!!, 1e-9)
        val noWorkout = c.days.single { it.date.toString() == day(3) }
        assertEquals(2_400.0, noWorkout.base!!, 1e-9)
        assertNull(noWorkout.active)
    }

    @Test
    fun caloriesStrapDayIsWholeDayBase() {
        val rows = (0 until 14).map { DailyMetric("d", day(it), activeKcalEst = 1800.0) }
        val c = model(rows, RidgeTrendsRange.D14).calories
        assertEquals(13, c.tracked)
        assertEquals(1800.0, c.totalAvg!!, 1e-9)
        assertNull(c.activeAvg)
        assertNull(c.activeShare)
        assertTrue(!c.hasSplit)
        // Every day is base-only (no active cap).
        assertTrue(c.days.filter { it.base != null }.all { it.active == null })
    }

    /** A saved workout is the orange part of the day's total, capped at the total (the owner's 20 Nov correction). */
    @Test
    fun caloriesStrapDayTakesLoggedWorkoutsAsActive() {
        val rows = (0 until 14).map { DailyMetric("d", day(it), activeKcalEst = 2000.0) }
        // Back 3: one workout of 600 kcal. Back 5: two workouts summing 900. Back 7: recorded above the day's total.
        val workouts = mapOf(day(3) to 600.0, day(5) to 900.0, day(7) to 2500.0)
        val c = model(rows, RidgeTrendsRange.D14, workoutKcalByDay = workouts).calories
        fun cell(back: Int) = c.days.first { it.date == today.minusDays(back.toLong()) }
        assertEquals(1400.0, cell(3).base!!, 1e-9)
        assertEquals(600.0, cell(3).active!!, 1e-9)
        assertEquals(2000.0, cell(3).total!!, 1e-9)          // the total never changes
        assertEquals(1100.0, cell(5).base!!, 1e-9)
        assertEquals(900.0, cell(5).active!!, 1e-9)
        assertEquals(0.0, cell(7).base!!, 1e-9)              // capped at the whole-day total, never negative
        assertEquals(2000.0, cell(7).active!!, 1e-9)
        assertNull(cell(4).active)                           // days without a workout stay whole-day base
        assertTrue(c.hasSplit)
        assertEquals((600.0 + 900.0 + 2000.0) / 13, c.activeAvg!!, 1e-9)
        assertEquals(2000.0, c.totalAvg!!, 1e-9)
        assertEquals(((600.0 + 900.0 + 2000.0) / 13 / 2000.0 * 100).roundToInt(), c.activeShare)
    }

    /** RS-5c: a day with no strap estimate takes the import's total, and its saved workouts are the orange part of it. */
    @Test
    fun caloriesImportedDayTakesWorkoutsWithinItsTotal() {
        val rows = (0 until 14).map { DailyMetric("d", day(it), activeKcalEst = if (it == 2) null else 2000.0) }
        val totals = rows.associate { it.day to (it.activeKcalEst ?: 1900.0) }
        val c = model(rows, RidgeTrendsRange.D14, totals, workoutKcalByDay = mapOf(day(2) to 700.0)).calories
        val d = c.days.first { it.date == today.minusDays(2) }
        assertEquals(1900.0, d.total!!, 1e-9)                // the import's total is unchanged
        assertEquals(1200.0, d.base!!, 1e-9)
        assertEquals(700.0, d.active!!, 1e-9)
    }

    /** RS-5c: the axis starts at 1,500, drops to the lowest full day rounded down to 500, and ticks every 500. */
    @Test
    fun caloriesAxisStartsAt1500UnlessADayIsLower() {
        val usual = caloriesAxis(listOf(2_100.0, 2_600.0, null))
        assertEquals(1_500.0, usual.lo, 1e-9)
        assertEquals(3_000.0, usual.hi, 1e-9)
        assertEquals(listOf(1_500.0, 2_000.0, 2_500.0, 3_000.0), usual.ticks)
        val low = caloriesAxis(listOf(1_320.0, 2_600.0))
        assertEquals(1_000.0, low.lo, 1e-9)
        assertEquals(listOf(1_000.0, 1_500.0, 2_000.0, 2_500.0, 3_000.0), low.ticks)
        assertEquals(1_500.0, caloriesAxis(listOf(1_500.0)).lo, 1e-9) // exactly 1,500 is not lower
        assertEquals(0.0, caloriesAxis(listOf(120.0)).lo, 1e-9)
        assertEquals(1_500.0, caloriesAxis(emptyList()).lo, 1e-9)
        assertEquals(3_500.0, caloriesAxis(listOf(3_210.0)).hi, 1e-9)
    }

    /** Owner, 16 Dec 2026: today's partial total lowers the axis too, so today's bar always shows. */
    @Test
    fun caloriesTodayLowersTheAxisSoItsBarShows() {
        val rows = (0 until 14).map { DailyMetric("d", day(it), activeKcalEst = if (it == 0) 600.0 else 2_200.0) }
        val c = model(rows, RidgeTrendsRange.D14).calories
        assertEquals(500.0, c.axis.lo, 1e-9)
        assertEquals(2_200.0, c.totalAvg!!, 1e-9) // the averages still leave today out
    }

    @Test
    fun kcalTickLabels() {
        assertEquals("1.5k", kcalTick(1_500.0))
        assertEquals("2k", kcalTick(2_000.0))
        assertEquals("0k", kcalTick(0.0))
    }

    /** The strap always wins (owner, 21 Nov): a flat Health Connect total never replaces the strap's own estimate. */
    @Test
    fun caloriesStrapWinsOverAnImportOnTheSameDay() {
        val strap = (0 until 14).associate { day(it) to 2300.0 + it }
        val imports = (0 until 14).map { AppleDaily("health-connect", day(it), activeKcal = 246.0, basalKcal = 1826.0) }
        val rows = (0 until 14).map { DailyMetric("d", day(it)) }
        val c = model(rows, RidgeTrendsRange.D14, CalorieMetrics.totalByDay(strap, imports)).calories
        assertEquals(2303.0, c.days.first { it.date == today.minusDays(3) }.total!!, 1e-9)
    }
}
