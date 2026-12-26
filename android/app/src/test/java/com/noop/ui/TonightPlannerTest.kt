package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TonightPlannerTest {
    // The board's own night: 6h 12m base + 54m Effort + 60m debt = 8h 06m, up 06:30, in bed 8h 35m.
    private val split = SleepNeedSplit(baseMin = 372.0, effortMin = 54, debtMin = 60)
    private val wake = 6 * 60 + 30

    @Test fun bedtimeCountsEffortDebtAndTimeInBed() {
        val plan = TonightPlanner.plan(split, wake, null, nights = 14, efficiency = 486.0 / 515.0)!!
        assertEquals(515, plan.inBedMin)
        assertEquals(21 * 60 + 55, plan.bed.bedMin)
        assertEquals(60, plan.bed.paybackMin)
        // 75% is 364.5 min asleep; the board rounds it up to 365 and shows 00:03.
        assertEquals(listOf(21 * 60 + 55, 23 * 60 + 12, 4), plan.options.map { it.bedMin })
    }

    @Test fun unknownEfficiencyCountsBackTheNeedAlone() {
        val plan = TonightPlanner.plan(split, null, wake, nights = 14, efficiency = null)!!
        assertEquals(486, plan.inBedMin)
        assertEquals(22 * 60 + 24, plan.bed.bedMin)
    }

    @Test fun nothingIsMadeUpFromTooFewNights() {
        assertNull(TonightPlanner.plan(split, wake, null, nights = 3, efficiency = null))
        assertNull(TonightPlanner.plan(null, wake, null, nights = 14, efficiency = null))
    }

    @Test fun efficiencyReadsPercentOrFractionAndIsFloored() {
        assertEquals(0.9, TonightPlanner.recentEfficiency(listOf(90.0, 0.9, null))!!, 1e-9)
        assertEquals(0.7, TonightPlanner.recentEfficiency(listOf(0.4))!!, 1e-9)
        assertNull(TonightPlanner.recentEfficiency(listOf(null)))
    }
}
