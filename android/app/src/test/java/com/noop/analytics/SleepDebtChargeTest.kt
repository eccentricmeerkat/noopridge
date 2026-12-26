package com.noop.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** RS-10b: the spec's Charge cases, the HRV guard, and how the parts are read from a history. */
class SleepDebtChargeTest {

    private fun key(i: Int) = LocalDate.of(2026, 9, 1).plusDays(i.toLong()).toString()

    /** The spec's table: base 446, need = base + a quarter of the debt, less yesterday's nap. */
    private fun delta(asleep: Double, debt: Double, napBefore: Double = 0.0): Int {
        val need = SleepDebt.needMin(446.0, debt, napBefore)
        return SleepDebtCharge.Parts(minOf(100.0, asleep / need * 100.0), debt).delta
    }

    @Test fun specCases() {
        assertEquals(4, delta(480.0, 0.0))
        assertEquals(2, delta(600.0, 30.0))
        assertEquals(-55, delta(200.0, 360.0))
        assertEquals(-55, delta(162.0, 282.0))
        assertEquals(-42, delta(372.0, 166.0))
        assertEquals(-1, delta(308.0, 57.6, 180.0))
    }

    @Test fun theHrvGuardOnlyPullsDownAReboundAboveTheWeek() {
        assertEquals(-6, SleepDebtCharge.hrvGuard(58.6, 50.1))
        assertEquals(0, SleepDebtCharge.hrvGuard(40.0, 50.1))
        assertEquals(0, SleepDebtCharge.hrvGuard(58.6, null))
        val hrv = mapOf(key(0) to 50.0, key(1) to 52.0, key(2) to 48.0, key(3) to 90.0)
        assertEquals(50.0, SleepDebtCharge.hrvWeekMean(hrv, key(3))!!, 1e-9)
        assertNull(SleepDebtCharge.hrvWeekMean(hrv, key(2)))
    }

    @Test fun partsAreReadFromMainSleepAndTheDayBeforesNap() {
        val days: Map<String, Double?> = mapOf(key(0) to 360.0, key(1) to 360.0)
        val parts = SleepDebtCharge.parts(key(1), days, manualNeedMin = 480)!!
        assertEquals(192.0, parts.debtMin, 1e-9)
        assertEquals(360.0 / 528.0 * 100.0, parts.sleepPct, 1e-9)
        // A nap logged on the day itself changes neither figure.
        assertEquals(parts, SleepDebtCharge.parts(key(1), days, mapOf(key(1) to 180.0), manualNeedMin = 480))
        assertNull(SleepDebtCharge.parts(key(2), days, manualNeedMin = 480))
    }

    @Test fun aDeltaReplacesTheSleepTermAndTheGuardIsItsOwnPoints() {
        fun score(sleepPerf: Double?, delta: Int?, guard: Int = 0) = RecoveryScorer.recovery(
            hrv = 60.0, rhr = 55.0, resp = null,
            hrvBaseline = RecoveryScorer.DriverBaseline(60.0, 8.0), rhrBaseline = RecoveryScorer.DriverBaseline(55.0, 4.0),
            respBaseline = null, sleepPerf = sleepPerf, sleepDelta = delta, hrvGuard = guard,
        )!!
        val without = score(null, null)
        assertEquals(without - 20, score(0.2, -20), 1e-9)
        assertEquals(without - 26, score(0.2, -20, -6), 1e-9)
        assertEquals(0.0, score(null, -100), 1e-9)
    }
}
