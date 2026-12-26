package com.noop.ui

import com.noop.analytics.AchievementCatalog
import com.noop.analytics.WeekReviewEngine
import com.noop.data.AchievementRow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/** RS-13 (#2, #5): weekly review report date calculation and "View achievement" navigation wiring. */
class Rs13TodayGoalsTest {

    @After
    fun clearRequest() {
        AchievementsOpenRequest.take()
    }

    @Test
    fun latestReportDateOnWednesday23DecIs20Dec() {
        val now = LocalDateTime.of(2026, 12, 23, 12, 0)
        assertEquals(LocalDate.of(2026, 12, 20), WeekReviewEngine.latestReportDate(now))
    }

    @Test
    fun latestReportDateRespectsSunday9amPublishCutoff() {
        val beforePublish = LocalDateTime.of(2026, 12, 20, 8, 59)
        val atPublish = LocalDateTime.of(2026, 12, 20, 9, 0)
        val endOfWeek = LocalDateTime.of(2026, 12, 26, 23, 59)

        assertEquals(LocalDate.of(2026, 12, 13), WeekReviewEngine.latestReportDate(beforePublish))
        assertEquals(LocalDate.of(2026, 12, 20), WeekReviewEngine.latestReportDate(atPublish))
        assertEquals(LocalDate.of(2026, 12, 20), WeekReviewEngine.latestReportDate(endOfWeek))
    }

    @Test
    fun goalsUiStateDefaultsWeeklyReviewDateToLatestReportDate() {
        val state = GoalsUiState(today = LocalDate.of(2026, 12, 23))
        assertEquals(LocalDate.of(2026, 12, 20), state.weeklyReviewDate)
    }

    @Test
    fun celebrationFromAchievementCarriesBadgeId() {
        val def = AchievementCatalog.ALL.first()
        val celebration = GoalCelebration.fromAchievement(def)
        assertEquals(def.id, celebration.badgeId)
        assertEquals("View achievement", celebration.ctaLabel)
    }

    @Test
    fun achievedNotificationItemCarriesBadgeIdForUnlockedAchievement() {
        val def = AchievementCatalog.ALL.first()
        val items = buildAchievedNotificationItems(
            achievements = listOf(
                AchievementRow(
                    id = def.id,
                    tier = def.tier.name.lowercase(),
                    unlockedAt = 1_766_200_000L,
                    progress = 1.0,
                    notified = false,
                    updatedAt = 1_766_200_000L,
                ),
            ),
            goals = emptyList(),
            goalEvents = emptyList(),
        )
        assertEquals(1, items.size)
        assertEquals(def.id, items.first().celebration.badgeId)
    }

    @Test
    fun openAchievementsFromCelebrationSetsRequestDismissesAndNavigates() {
        val def = AchievementCatalog.ALL.first()
        val celebration = GoalCelebration.fromAchievement(def)
        var dismissedCelebration = false
        var dismissedInbox = false
        var navigated = false

        openAchievementsFromCelebration(
            celebration = celebration,
            onDismissCelebration = { dismissedCelebration = true },
            onDismissInbox = { dismissedInbox = true },
            onNavigate = { navigated = true },
        )

        assertTrue(dismissedCelebration)
        assertTrue(dismissedInbox)
        assertTrue(navigated)
        assertEquals(def.id, AchievementsOpenRequest.take())
        assertNull(AchievementsOpenRequest.take())
    }

    @Test
    fun openAchievementsFromGoalCelebrationNavigatesWithoutBadgeId() {
        val celebration = GoalCelebration.sampleWeeklyStreak()
        var navigated = false

        openAchievementsFromCelebration(
            celebration = celebration,
            onDismissCelebration = {},
            onDismissInbox = {},
            onNavigate = { navigated = true },
        )

        assertTrue(navigated)
        assertNull(AchievementsOpenRequest.take())
    }
}
