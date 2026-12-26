package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** RS-6-03: Effort on Insights (Explore, Catalog, Compare) uses Effort blue (`#6ba1fd` / [Ridge.effort]). */
class Rs6EffortColorTest {

    @Test
    fun effortCatalogEntriesUseRidgeEffortBlue() {
        val prev = Palette.active
        try {
            Palette.active = RidgeTokens
            val expected = Ridge.effort
            for (key in listOf("strain", "effort", "exercise_count", "ctl", "atl", "form", "acwr")) {
                val entry = MetricCatalog.forKey(key)!!
                assertEquals("Catalog entry '$key' must use Ridge.effort", expected, entry.accent())
            }
            // Other metrics retain their own colours.
            assertEquals(Ridge.brand, MetricCatalog.forKey("recovery")!!.accent())
            assertEquals(Ridge.dataHrv, MetricCatalog.forKey("hrv")!!.accent())
            assertEquals(Ridge.dataHeart, MetricCatalog.forKey("rhr")!!.accent())
        } finally {
            Palette.active = prev
        }
    }

    @Test
    fun compareSeriesColorPinsEffortToBlueRegardlessOfSlotIndex() {
        val prev = Palette.active
        try {
            Palette.active = RidgeTokens
            val effort = CompareMetric("strain", "Effort", "Effort", "/100", "my-whoop", 1)
            val charge = CompareMetric("recovery", "Charge", "Charge", "%", "my-whoop", 0)
            val hrv = CompareMetric("hrv", "Heart Rate Variability", "Charge", "ms", "my-whoop", 0)

            for (slot in 0..3) {
                assertEquals(Ridge.effort, compareSeriesColor(effort, slot, ridge = true))
            }
            assertEquals(Ridge.dataHrv, compareSeriesColor(charge, 0, ridge = true))
            assertEquals(Ridge.charge, compareSeriesColor(hrv, 1, ridge = true))
            assertNotEquals(Ridge.effort, compareSeriesColor(charge, 0, ridge = true))
        } finally {
            Palette.active = prev
        }
    }
}
