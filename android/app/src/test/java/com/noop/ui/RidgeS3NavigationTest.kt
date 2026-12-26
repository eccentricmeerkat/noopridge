package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R2-S3-01 / R2-S3-04 / R2-S3-05: verifies every Ridge 2.0 route, deep link, tab highlight,
 * and back-stack/tab-tap decision.
 */
class RidgeS3NavigationTest {

    @Test
    fun existingJournalRouteStringRemainsStable() {
        assertEquals("insights", Destination.Insights.route)
        assertEquals(Destination.Insights, Destination.forRoute("insights"))
    }

    @Test
    fun bottomBarHasFiveTabsAndNoSixthRidgeTab() {
        assertEquals(5, ridgeTabDestinations.size)
        assertEquals(
            listOf(Destination.Today, Destination.Trends, Destination.Baseline, Destination.Sleep, Destination.More),
            ridgeTabDestinations,
        )
        assertTrue(Destination.AboutRidge !in ridgeTabDestinations)
    }

    @Test
    fun everyRidge2DestinationResolvesAndLightsHubTab() {
        val cases = listOf(
            "food" to Destination.Food,
            "mind" to Destination.Mind,
            "mind_session/box_4_4_4_4" to Destination.MindSession,
            "muscle_map" to Destination.MuscleMap,
            "peers" to Destination.Peers,
            "goals" to Destination.Goals,
            "week_review/2026-12-14" to Destination.WeekReview,
            "goal_setup/younger" to Destination.GoalSetup,
            "goal_new" to Destination.GoalNew,
            "goal_add/weekly" to Destination.GoalAdd,
            "goal_edit/goal-42" to Destination.GoalEdit,
            "achievements" to Destination.Achievements,
            "about_ridge" to Destination.AboutRidge,
            "cycle" to Destination.Cycle,
            "next_pass/food" to Destination.NextPass,
        )
        for ((route, expected) in cases) {
            assertEquals("Route '$route' must resolve to $expected", expected, Destination.forRoute(route))
            assertEquals("$expected must highlight Hub tab", Destination.More, ridgeTabFor(expected))
        }
    }

    @Test
    fun deepLinksResolveAllRidge2Routes() {
        assertEquals(DeepLinkTarget.Push("food"), parseNoopLink("noop://food"))
        assertEquals(DeepLinkTarget.Push("mind"), parseNoopLink("noop://mind"))
        assertEquals(DeepLinkTarget.Push("mind_session/default"), parseNoopLink("noop://mind_session"))
        assertEquals(DeepLinkTarget.Push("mind_session/box"), parseNoopLink("noop://mind_session/box"))
        assertEquals(DeepLinkTarget.Push("muscle_map"), parseNoopLink("noop://muscle_map"))
        assertEquals(DeepLinkTarget.Push("peers"), parseNoopLink("noop://peers"))
        assertEquals(DeepLinkTarget.Push("goals"), parseNoopLink("noop://goals"))
        assertEquals(DeepLinkTarget.Push("week_review/current"), parseNoopLink("noop://week_review"))
        assertEquals(DeepLinkTarget.Push("week_review/2026-12-14"), parseNoopLink("noop://week_review/2026-12-14"))
        assertEquals(DeepLinkTarget.Push("goal_setup/younger"), parseNoopLink("noop://goal_setup"))
        assertEquals(DeepLinkTarget.Push("goal_new"), parseNoopLink("noop://goal_new"))
        assertEquals(DeepLinkTarget.Push("goal_add/daily"), parseNoopLink("noop://goal_add"))
        assertEquals(DeepLinkTarget.Push("goal_add/weekly"), parseNoopLink("noop://goal_add/weekly"))
        assertEquals(DeepLinkTarget.Push("goal_edit/42"), parseNoopLink("noop://goal_edit/42"))
        assertEquals(DeepLinkTarget.Push("goals"), parseNoopLink("noop://goal_edit"))
        assertEquals(DeepLinkTarget.Push("achievements"), parseNoopLink("noop://achievements"))
        assertEquals(DeepLinkTarget.Push("about_ridge"), parseNoopLink("noop://about_ridge"))
        assertEquals(DeepLinkTarget.Push("cycle"), parseNoopLink("noop://cycle"))
        assertEquals(DeepLinkTarget.Push("next_pass/food"), parseNoopLink("noop://next_pass/food"))
        assertEquals(DeepLinkTarget.Push("insights"), parseNoopLink("noop://journal?focus=caffeine"))
    }

    @Test
    fun tabTapPreservesAndPopsBackStackCorrectly() {
        // Drilling into AboutRidge or Cycle from Hub: Hub owns stack, tapping Hub pops to root, tapping Today switches.
        val owner = ridgeStackTab { it == Destination.Today || it == Destination.More }
        assertEquals(Destination.More, owner)
        assertEquals(RidgeTabTap.POP_TO_ROOT, ridgeTabTap(Destination.More, Destination.AboutRidge, owner))
        assertEquals(RidgeTabTap.POP_TO_ROOT, ridgeTabTap(Destination.More, Destination.Cycle, owner))
        assertEquals(RidgeTabTap.STAY, ridgeTabTap(Destination.More, Destination.More, owner))
        assertEquals(RidgeTabTap.SWITCH, ridgeTabTap(Destination.Today, Destination.AboutRidge, owner))
    }
}
