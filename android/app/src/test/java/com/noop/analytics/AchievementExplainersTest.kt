package com.noop.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AchievementExplainersTest {
    private fun line(rule: AchievementCatalog.RuleKind) = AchievementExplainers.lineFor(rule)

    @Test
    fun earlyBirdNamesTheHourTheEngineUses() {
        assertTrue(line(AchievementCatalog.RuleKind.EARLY_BIRD_WORKOUTS)!!.contains("before 7:00 am"))
    }

    @Test
    fun calmDayStatesTheCharge70AndEffort55Rule() {
        assertEquals("A calm day has Charge of 70 or more and Effort under 55.", line(AchievementCatalog.RuleKind.CALM_DAYS_TOTAL))
    }

    @Test
    fun activeMinutesSaysItIsWorkoutLength() {
        assertTrue(line(AchievementCatalog.RuleKind.ACTIVE_MINUTES_SINGLE_DAY)!!.contains("length of the workouts"))
    }

    @Test
    fun everyThresholdBadgeWithAVagueWordHasALine() {
        val vague = listOf(
            "active", "calm", "early", "mindful", "charge", "rest", "effort", "baseline", "streak", "steady", "perfect",
        )
        val missing = AchievementCatalog.ALL.filter { d ->
            vague.any { d.title.contains(it, ignoreCase = true) || d.groupTitle.contains(it, ignoreCase = true) } &&
                AchievementExplainers.lineFor(d) == null
        }.map { it.id }
        assertTrue("badges with a vague word and no explainer: $missing", missing.isEmpty())
        assertNotNull(line(AchievementCatalog.RuleKind.STEPS_STREAK_DAYS))
    }
}
