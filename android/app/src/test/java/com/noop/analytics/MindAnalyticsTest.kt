package com.noop.analytics

import com.noop.data.DailyMetric
import com.noop.data.MindSessionRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MindAnalyticsTest {

    private fun session(
        id: String,
        day: String,
        durationMin: Int,
        source: String = MindSessionRow.SOURCE_IN_APP,
        kind: String = MindSessionRow.KIND_RIDGE_BREATH,
    ): MindSessionRow {
        val start = 1_765_000_000L
        val durSec = durationMin * 60
        return MindSessionRow(
            id = id,
            day = day,
            startedAt = start,
            endedAt = start + durSec,
            durationSec = durSec,
            kind = kind,
            protocolId = null,
            source = source,
            hcRecordId = null,
            clientRecordId = null,
            createdAt = start,
        )
    }

    @Test
    fun weeklyRhythmComputesDaysMinutesAndBoardSummaryCopy() {
        // Wednesday 2026-12-09 (ISO week Mon 7 Dec .. Sun 13 Dec)
        val today = LocalDate.of(2026, 12, 9)
        val sessions = listOf(
            session("s1", "2026-12-01", 10),
            session("s2", "2026-12-02", 12),
            session("s3", "2026-12-04", 8),
            session("s4", "2026-12-06", 15),
            // This week: Mon 7 Dec (16 min across 2 sessions), Tue 8 Dec (10 min), Wed 9 Dec (12 min) -> 3 days, 38 min
            session("s5", "2026-12-07", 8),
            session("s6", "2026-12-07", 8),
            session("s7", "2026-12-08", 10),
            session("s8", "2026-12-09", 12),
        )

        val rhythm = MindAnalytics.computeRhythm(sessions, today = today, weeklyTargetDays = 5)
        assertEquals(3, rhythm.daysThisWeek)
        assertEquals(5, rhythm.weeklyTargetDays)
        assertEquals(38, rhythm.minutesThisWeek)
        assertEquals(7, rhythm.daysInMonth)
        assertEquals("3 of 5 days this week · 38 min", rhythm.summaryLine)
        assertEquals("a missed day is just a day", rhythm.mantra)
        assertEquals(0.6f, rhythm.weeklyProgressFraction, 0.001f)
    }

    @Test
    fun subMinuteSessionsAreFilteredOut() {
        val today = LocalDate.of(2026, 12, 9)
        val shortRow = MindSessionRow(
            id = "short",
            day = "2026-12-09",
            startedAt = 1000L,
            endedAt = 1045L,
            durationSec = 45,
            kind = MindSessionRow.KIND_UNGUIDED,
            protocolId = null,
            source = MindSessionRow.SOURCE_IN_APP,
            hcRecordId = null,
            clientRecordId = null,
            createdAt = 1045L,
        )
        val rhythm = MindAnalytics.computeRhythm(listOf(shortRow), today = today)
        assertEquals(0, rhythm.daysThisWeek)
        assertEquals(0, rhythm.minutesThisWeek)
    }

    @Test
    fun fourteenDayBarsSplitRidgeFromImportedMinutes() {
        val today = LocalDate.of(2026, 12, 9)
        val chart = MindAnalytics.compute14DayBars(
            listOf(
                session("a", "2026-12-09", 10),
                session("b", "2026-12-09", 15, source = MindSessionRow.SOURCE_HEALTH_CONNECT),
                session("c", "2026-12-08", 5, source = MindSessionRow.SOURCE_BREATHE),
            ),
            today = today,
        )
        val t = chart.bars.last()
        assertEquals(25, t.minutes)
        assertEquals(15, t.importedMinutes)
        assertEquals(10, t.ridgeMinutes)
        val y = chart.bars[chart.bars.size - 2]
        assertEquals(0, y.importedMinutes)
        assertEquals(5, y.ridgeMinutes)
    }

    @Test
    fun fourteenDayBarsSpanExactly14DaysEndingToday() {
        val today = LocalDate.of(2026, 12, 9)
        val sessions = listOf(
            session("a", "2026-11-25", 20), // outside 14-day window (15 days ago)
            session("b", "2026-11-26", 5),  // first day in window
            session("c", "2026-12-09", 12), // today
        )
        val chart = MindAnalytics.compute14DayBars(sessions, today = today)
        assertEquals(14, chart.bars.size)
        assertEquals("2026-11-26", chart.bars.first().dayIso)
        assertEquals("2026-12-09", chart.bars.last().dayIso)
        assertTrue(chart.bars.last().isToday)
        assertEquals(17, chart.totalMinutes)
        assertEquals(2, chart.totalSessions)
        assertEquals("17 min · 2 sessions", chart.summaryLine)
    }

    @Test
    fun doesItHelpYouNeverComputesCorrelationBelow21Days() {
        val start = LocalDate.of(2026, 11, 1)
        val sessions = (0 until 9).map { i ->
            session("s$i", start.plusDays(i.toLong()).toString(), 15)
        }
        val metrics = (0 until 30).map { i ->
            DailyMetric(
                deviceId = "my-whoop",
                day = start.plusDays(i.toLong()).toString(),
                recovery = 70.0,
                restingHr = 58,
                avgHrv = 55.0,
            )
        }

        val res = MindAnalytics.evaluateEffect(sessions, metrics)
        assertTrue("Must remain InsufficientData below 21 days", res is MindAnalytics.MindEffectResult.InsufficientData)
        val ins = res as MindAnalytics.MindEffectResult.InsufficientData
        assertEquals(9, ins.loggedDays)
        assertEquals(21, ins.requiredDays)
        assertEquals(12, ins.remainingDays)
        assertEquals("Too few days to call yet", ins.headline)
        assertEquals("9 of 21 days logged", ins.loggedLabel)
        assertEquals("about 12 more days", ins.remainingLabel)

        // Even at 20 days it MUST still gate
        val twentySessions = (0 until 20).map { i ->
            session("s$i", start.plusDays(i.toLong()).toString(), 15)
        }
        val res20 = MindAnalytics.evaluateEffect(twentySessions, metrics)
        assertTrue("Must remain InsufficientData at 20 days", res20 is MindAnalytics.MindEffectResult.InsufficientData)
        assertEquals("about 1 more day", (res20 as MindAnalytics.MindEffectResult.InsufficientData).remainingLabel)
    }

    @Test
    fun doesItHelpYouComputesAssociationsAt21PlusDaysWithCaveat() {
        val start = LocalDate.of(2026, 10, 1)
        // 22 mindful days (15 min) interleaved with 10 non-mindful days
        val sessions = (0 until 22).map { i ->
            session("m$i", start.plusDays((i * 2).toLong()).toString(), 15)
        }
        // Next-morning metrics: lower RHR & higher HRV after mindful days
        val mindfulPrevDays = sessions.map { it.day }.toSet()
        val metrics = (1 until 46).map { i ->
            val day = start.plusDays(i.toLong())
            val prevMindful = day.minusDays(1).toString() in mindfulPrevDays
            DailyMetric(
                deviceId = "my-whoop",
                day = day.toString(),
                recovery = if (prevMindful) 80.0 else 65.0,
                restingHr = if (prevMindful) 55 else 61,
                avgHrv = if (prevMindful) 68.0 else 52.0,
            )
        }

        val res = MindAnalytics.evaluateEffect(sessions, metrics)
        assertTrue("Expected Ready at 22 days with clear contrast, got $res", res is MindAnalytics.MindEffectResult.Ready)
        val ready = res as MindAnalytics.MindEffectResult.Ready
        assertEquals(22, ready.loggedDays)
        assertEquals("Association, not cause.", ready.caveat)
        val rhr = ready.associations.first { it.metricName == "Resting HR" }
        assertTrue("Expected negative RHR delta after mindful days", rhr.delta < 0)
        val hrv = ready.associations.first { it.metricName == "HRV" }
        assertTrue("Expected positive HRV delta after mindful days", hrv.delta > 0)
    }

    @Test
    fun doesItHelpYouObeysNoFitRuleWhenOutcomeHasZeroVariance() {
        val start = LocalDate.of(2026, 10, 1)
        val sessions = (0 until 21).map { i ->
            session("m$i", start.plusDays((i * 2).toLong()).toString(), 15)
        }
        // Constant RHR and HRV (zero variance -> Pearson undefined -> NoClearPattern)
        val metrics = (1 until 45).map { i ->
            DailyMetric(
                deviceId = "my-whoop",
                day = start.plusDays(i.toLong()).toString(),
                restingHr = 60,
                avgHrv = 50.0,
            )
        }
        val res = MindAnalytics.evaluateEffect(sessions, metrics)
        assertTrue(res is MindAnalytics.MindEffectResult.NoClearPattern)
    }
}
