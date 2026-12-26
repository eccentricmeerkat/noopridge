package com.noop.ui

import com.noop.analytics.PopulationNorms.NormMetric
import com.noop.analytics.PopulationNorms.RatingLabel
import com.noop.data.DailyMetric
import com.noop.metrics.V10MetricInputs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Unit tests for Where you stand (`PeersScreen.kt`, `R2-S7-04`, `R2-S7-05`, `R2-S7-06`).
 */
class PeersScreenTest {

    private val today = LocalDate.of(2026, 12, 17)

    private fun sampleInputs(
        rhr: Int? = 52,
        hrv: Double? = 62.0,
        sleepMin: Double? = 450.0,
        steps: Int? = 9200,
        resp: Double? = 14.8,
        vo2: Double? = 47.0,
    ): V10MetricInputs {
        val days = (0 until 30).map { back ->
            DailyMetric(
                deviceId = "d",
                day = today.minusDays(back.toLong()).toString(),
                restingHr = rhr,
                avgHrv = hrv,
                totalSleepMin = sleepMin,
                steps = steps,
                respRateBpm = resp,
            )
        }
        val computed = if (vo2 != null) {
            mapOf("vo2_max" to mapOf(today.toString() to vo2))
        } else {
            emptyMap()
        }
        return V10MetricInputs(
            days = days,
            today = today,
            age = 35,
            computedSeries = computed,
        )
    }

    @Test
    fun missingAgeOrSexHidesAllComparisonBands() {
        val inputs = sampleInputs()
        val noAge = buildPeersUiState(inputs, knownAge = null, knownSex = "male", weightKg = 74.0, unitSystem = UnitSystem.METRIC)
        assertTrue(noAge.missingProfile)
        assertTrue(noAge.cards.isEmpty())
        assertNull(noAge.groupBannerText)
        assertNotNull(noAge.missingProfileReason)

        val noSex = buildPeersUiState(inputs, knownAge = 35, knownSex = null, weightKg = 74.0, unitSystem = UnitSystem.METRIC)
        assertTrue(noSex.missingProfile)
        assertTrue(noSex.cards.isEmpty())
        assertNull(noSex.groupBannerText)

        val minor = buildPeersUiState(inputs, knownAge = 16, knownSex = "female", weightKg = 58.0, unitSystem = UnitSystem.METRIC)
        assertTrue(minor.missingProfile)
        assertTrue(minor.cards.isEmpty())
    }

    @Test
    fun profileSummaryUsesRealProfileAndRespectsUnitSystem() {
        val inputs = sampleInputs()
        val metric = buildPeersUiState(inputs, knownAge = 42, knownSex = "female", weightKg = 65.0, unitSystem = UnitSystem.METRIC)
        assertFalse(metric.missingProfile)
        assertEquals("Women, 40–49 · 65.0 kg", metric.profileSummary)
        assertFalse("Must never show hardcoded sample profile", metric.profileSummary.contains("Sample", ignoreCase = true))

        val imperial = buildPeersUiState(inputs, knownAge = 42, knownSex = "female", weightKg = 65.0, unitSystem = UnitSystem.IMPERIAL)
        assertTrue("Imperial profile line must use lb", imperial.profileSummary.endsWith("lb"))
        assertTrue(imperial.profileSummary.startsWith("Women, 40–49 · "))
    }

    @Test
    fun hidesMetricsWithoutUserDataAndShowsOnlyPopulatedOnes() {
        val sparse = sampleInputs(rhr = 50, hrv = null, sleepMin = null, steps = null, resp = null, vo2 = null)
        val state = buildPeersUiState(sparse, knownAge = 35, knownSex = "male", weightKg = 78.0, unitSystem = UnitSystem.METRIC)
        assertEquals(listOf(NormMetric.RESTING_HR), state.cards.map { it.lookup.metric })
        assertNull(state.hrvSummary)
    }

    @Test
    fun lowRestingHrIsExcellentAndNeverWarning() {
        val athletic = sampleInputs(rhr = 42)
        val state = buildPeersUiState(athletic, knownAge = 35, knownSex = "male", weightKg = 75.0, unitSystem = UnitSystem.METRIC)
        val rhrCard = state.cards.first { it.lookup.metric == NormMetric.RESTING_HR }
        assertEquals(RatingLabel.EXCELLENT, rhrCard.lookup.populationLabel)
        assertFalse(rhrCard.lookup.populationLabel.isWarning)
        assertEquals("42", rhrCard.formattedValue)
        assertTrue(rhrCard.lookup.comparisonGroup.contains("Men"))
        assertTrue(rhrCard.lookup.source.shortName.isNotBlank())
    }

    @Test
    fun formatMetricValueHandlesSleepAndStepsCleanly() {
        assertEquals("7:30", formatMetricValue(NormMetric.SLEEP_DURATION, 450.0))
        assertEquals("8,900", formatMetricValue(NormMetric.DAILY_STEPS, 8900.0))
        assertEquals("47.4", formatMetricValue(NormMetric.VO2_MAX, 47.4))
        assertEquals("14.8", formatMetricValue(NormMetric.RESP_RATE, 14.8))
    }
}
