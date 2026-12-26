package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** BS-x2-4 item 22: the guide's tabs, deep links and the bands it quotes agree with the code. */
class RidgeScoringGuideTest {
    @Test fun scoresSitInTheirRidgeMetricsCategory() {
        listOf(GuideScore.CHARGE, GuideScore.EFFORT, GuideScore.REST).forEach { assertEquals(RidgeMetricGroup.CORE, it.group()) }
        assertEquals(RidgeMetricGroup.VITALS, GuideScore.STRESS.group())
        assertEquals(RidgeMetricGroup.BODY, GuideScore.VITALITY.group())
    }

    @Test fun todayDeepLinksLandOnTheirScore() {
        assertEquals(GuideScore.CHARGE, ScoreSection.CHARGE.guideScore())
        assertEquals(GuideScore.EFFORT, ScoreSection.EFFORT.guideScore())
        assertEquals(GuideScore.REST, ScoreSection.REST.guideScore())
    }

    @Test fun everyPageIsInExactlyOneCategoryRow() {
        val rows = RidgeMetricGroup.entries.flatMap { guideScoresIn(it, readiness = true, sleepScore = true, sleepNeed = true) }
        assertEquals(GuideScore.entries.toSet(), rows.toSet())
        assertEquals(rows.size, rows.toSet().size)
    }

    @Test fun vitalityGuideMatchesCodeDefinition() {
        assertEquals(RidgeMetricGroup.BODY, GuideScore.VITALITY.group())
        assertTrue(com.noop.metrics.MetricId.VITALITY in GUIDE_METRICS)
        val c = guideContent(GuideScore.VITALITY)
        assertEquals("Vitality", c.title)
        assertTrue(c.scale.contains("0–100"))
        assertTrue(c.captured.contains("Saturday"))
        assertTrue(c.captured.contains("7 days"))
        assertTrue(c.captured.contains("2.5"))
        assertTrue(c.note.contains("estimate from your own baseline, not a medical measure", ignoreCase = true))
        assertEquals(5, c.inputs.size)
        assertTrue(c.bands.isEmpty())
    }

    @Test fun effortBandsMatchTheCodesBoundaries() {
        val b = ScoringGuideBands.effort()
        assertEquals("0–47", b[0].range); assertEquals(EffortBand.REST, effortBand(47.0))
        assertEquals("48–66", b[1].range); assertEquals(EffortBand.MODERATE, effortBand(48.0)); assertEquals(EffortBand.MODERATE, effortBand(66.0))
        assertEquals("67–85", b[2].range); assertEquals(EffortBand.HIGH, effortBand(67.0)); assertEquals(EffortBand.HIGH, effortBand(85.0))
        assertEquals("86–100", b[3].range); assertEquals(EffortBand.ALL_OUT, effortBand(86.0))
    }

    @Test fun stressBandsMatchTheCodesBoundaries() {
        val b = ScoringGuideBands.stress()
        assertEquals(listOf("0–0.9", "1.0–1.9", "2.0–3.0"), b.map { it.range })
        assertEquals(StressBand.Low, StressBand.forScore(0.9)); assertEquals(StressBand.Medium, StressBand.forScore(1.0))
        assertEquals(StressBand.Medium, StressBand.forScore(1.9)); assertEquals(StressBand.High, StressBand.forScore(2.0))
    }

    @Test fun chargeAndRestHaveTheAppsBandCounts() {
        assertEquals(listOf("0–24", "25–49", "50–69", "70–87", "88–100"), ScoringGuideBands.charge().map { it.range })
        assertEquals(listOf("0–49", "50–69", "70–84", "85–100"), ScoringGuideBands.rest().map { it.range })
    }

    @Test fun foodMacroRangesGuideMatchesCodeDefinition() {
        val c = guideContent(GuideScore.FOOD_MACRO_RANGES)
        assertEquals("Food macro ranges", c.title)
        assertTrue(c.captured.contains("55.2%"))
        assertTrue(c.captured.contains("27.6%"))
        assertTrue(c.captured.contains("17.2%"))
        assertTrue(c.captured.contains("±10%"))
        assertTrue(c.inputs.isNotEmpty())
    }
}
