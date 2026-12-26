package com.noop.analytics

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** RS-10b: the debt recurrence (spec QA table), the 90-day base need, and nap rollover. */
class SleepDebtTest {

    private fun key(i: Int) = LocalDate.of(2026, 9, 1).plusDays(i.toLong()).toString()
    private fun nights(vararg mins: Double?) = mins.mapIndexed { i, m -> key(i) to m }

    @Test fun specDebtCases() {
        assertEquals(0.0, SleepDebt.nextDebt(0.0, 480.0, 446.0), 1e-9)          // clean night
        assertEquals(30.0, SleepDebt.nextDebt(200.0, 600.0, 446.0), 1e-9)       // repayment capped at 90
        assertEquals(360.0, SleepDebt.nextDebt(300.0, 200.0, 446.0), 1e-9)      // 6 h cap
        assertEquals(57.6, SleepDebt.nextDebt(166.0, 308.0, 446.0, 180.0), 1e-9) // the day after a 3 h nap
    }

    @Test fun baseNeedIsTheMedianOfNightsFiveToTenHours() {
        val byDay: Map<String, Double?> = (0 until 9).associate { key(it) to (400.0 + it * 10) } +
            mapOf(key(9) to 162.0, key(10) to 700.0)
        assertEquals(440.0, SleepDebt.baseNeedMin(byDay, key(10)), 1e-9)
        assertEquals(480.0, SleepDebt.baseNeedMin(byDay, key(5)), 1e-9) // fewer than 7 nights
        assertEquals(500.0, SleepDebt.baseNeedMin(byDay, key(10), manualNeedMin = 500), 1e-9)
    }

    @Test fun baseNeedLooksBackNinetyDays() {
        val byDay: Map<String, Double?> = (0 until 7).associate { key(it) to 360.0 }
        assertEquals(360.0, SleepDebt.baseNeedMin(byDay, key(89)), 1e-9)
        assertEquals(480.0, SleepDebt.baseNeedMin(byDay, key(96)), 1e-9)
    }

    @Test fun tonightsNeedAddsAQuarterOfTheDebtAndTakesOffTodaysNaps() {
        assertEquals(487.5, SleepDebt.needMin(446.0, 166.0), 1e-9)
        assertEquals(307.5, SleepDebt.needMin(446.0, 166.0, 180.0), 1e-9)
        assertEquals(0.0, SleepDebt.needMin(446.0, 0.0, 600.0), 1e-9)
    }

    @Test fun aNapChangesTheNextDaysDebtNotItsOwn() {
        val series = nights(360.0, 360.0)
        val plain = SleepDebt.debtSeries(series, manualNeedMin = 480)
        assertEquals(listOf(120.0, 192.0), plain.map { it.second })
        val sameDay = SleepDebt.debtSeries(series, mapOf(key(1) to 60.0), manualNeedMin = 480)
        assertEquals(plain, sameDay)
        val dayBefore = SleepDebt.debtSeries(series, mapOf(key(0) to 60.0), manualNeedMin = 480)
        assertEquals(132.0, dayBefore[1].second, 1e-9)
    }

    @Test fun anImportedDebtWinsItsDayAndUntrackedNightsAreSkipped() {
        val series = nights(360.0, null, 360.0)
        val out = SleepDebt.debtSeries(series, importedDebtMin = mapOf(key(1) to 45.0), manualNeedMin = 480)
        assertEquals(listOf(key(0) to 120.0, key(1) to 45.0, key(2) to 192.0), out)
    }

    @Test fun theLedgerListsTheLastNightsAndCarriesTheWholeHistory() {
        val series = (0 until 20).map { key(it) to 420.0 as Double? }
        val ledger = SleepDebt.ledger(series, manualNeedMin = 480)
        assertEquals(14, ledger.nightCount)
        assertEquals(-150.0, ledger.balanceMin, 0.1)
        assertEquals(-60.0, ledger.nights.last().deltaMin, 1e-9)
        assertEquals(480.0, ledger.needMin, 1e-9)
    }
}
