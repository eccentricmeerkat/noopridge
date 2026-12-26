package com.noop.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalorieGoalTest {
    @Test fun goalIsMaintenanceMinus500() {
        val p = CalorieGoal.plan("male", 35, 180.0, 90.0)
        assertEquals(p.maintenance - 500.0, p.goal, 0.001)
        assertTrue(p.goal in p.range)
    }

    @Test fun deficitNeverExceedsAQuarterOfMaintenance() {
        for (sex in listOf("female", "male", "nonbinary")) for (w in listOf(45.0, 60.0, 80.0, 110.0)) {
            val p = CalorieGoal.plan(sex, 40, 170.0, w)
            assertTrue("$sex $w", p.goal >= p.maintenance * 0.75 - 0.001)
        }
    }

    @Test fun aSmallPersonWhoseMaintenanceIsUnderTheFloorGetsMaintenance() {
        val p = CalorieGoal.plan("female", 70, 150.0, 50.0)
        assertEquals(p.maintenance, p.goal, 0.001)
    }

    @Test fun neverBelowTheSafeFloorNorAboveMaintenance() {
        val tiny = CalorieGoal.plan("female", 80, 145.0, 42.0)
        assertTrue(tiny.goal >= minOf(tiny.floor, tiny.maintenance))
        assertTrue(tiny.goal <= tiny.maintenance)
        assertTrue(tiny.range.start >= minOf(tiny.floor, tiny.goal))
    }

    @Test fun floorsBySex() {
        assertEquals(1500.0, CalorieGoal.floorFor("female"), 0.0)
        assertEquals(1800.0, CalorieGoal.floorFor("male"), 0.0)
        assertEquals(1650.0, CalorieGoal.floorFor("nonbinary"), 0.0)
    }
}
