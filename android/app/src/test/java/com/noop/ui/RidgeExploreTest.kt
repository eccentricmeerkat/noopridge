package com.noop.ui

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RidgeExploreTest {
    @Test
    fun everyBuiltInMetricHasAWhatItMeansParagraph() {
        listOf("recovery", "strain", "hrv", "rhr", "sleep", "efficiency", "spo2", "resp").forEach { assertNotNull(it, exploreAboutRes(it)) }
    }

    @Test
    fun importedSeriesHaveNoMadeUpParagraph() {
        // Food energy now has a short note saying whether higher or lower is better (RS-11e C16); it states no method.
        assertNull(exploreAboutRes("mood"))
    }
}
