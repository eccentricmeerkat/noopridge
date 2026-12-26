package com.noop.ui

import com.noop.analytics.CaffeineIntake
import com.noop.analytics.EffectRanker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** RS-8-05 regression tests: caffeine -> journal bridge, progress empty state, and 5+5 threshold. */
class WhatMovesYouProgressAndCaffeineBridgeTest {

    @Test
    fun caffeineLogBridgesToJournalEntryOnCorrectLocalDateAndSumsMg() {
        val zone = ZoneId.of("Asia/Dubai") // UTC+4
        val morning = ZonedDateTime.of(2026, 12, 10, 8, 30, 0, 0, zone).toEpochSecond()
        val afternoon = ZonedDateTime.of(2026, 12, 10, 15, 15, 0, 0, zone).toEpochSecond()
        val priorDay = ZonedDateTime.of(2026, 12, 9, 14, 0, 0, 0, zone).toEpochSecond()

        val intakes = listOf(
            CaffeineIntake("1", morning, 95.0),
            CaffeineIntake("2", afternoon, 80.0),
            CaffeineIntake("3", priorDay, 40.0),
        )

        val entry = caffeineJournalEntryForDay(intakes, afternoon, zone)
        assertEquals(JOURNAL_DEVICE_ID, entry.deviceId)
        assertEquals("2026-12-10", entry.day)
        assertEquals(CAFFEINE_JOURNAL_QUESTION, entry.question)
        assertTrue(entry.answeredYes)
        assertEquals(175.0, entry.numericValue!!, 1e-6)
    }

    @Test
    fun caffeineLogBridgeHandlesNullMgWithoutInventingAmount() {
        val zone = ZoneId.of("UTC")
        val at = ZonedDateTime.of(2026, 12, 11, 13, 0, 0, 0, zone).toEpochSecond()
        val intakes = listOf(CaffeineIntake("1", at, null))

        val entry = caffeineJournalEntryForDay(intakes, at, zone)
        assertEquals("2026-12-11", entry.day)
        assertTrue(entry.answeredYes)
        assertNull(entry.numericValue)
    }

    @Test
    fun progressCalculationForSevenYesZeroNoNeedsFiveNoDays() {
        val start = LocalDate.of(2026, 11, 1)
        val yesDays = (0 until 7).map { start.plusDays(it.toLong()).toString() }.toSet()
        val outcomes = yesDays.associateWith { 70.0 }

        val list = computeBehaviourProgress(
            behaviours = mapOf(CAFFEINE_JOURNAL_QUESTION to yesDays),
            controls = emptyMap(),
            outcomeDays = outcomes,
        )
        assertEquals(1, list.size)
        val p = list.single()
        assertEquals("Caffeine", p.label)
        assertEquals(7, p.nWith)
        assertEquals(0, p.nWithout)
        assertEquals(0, p.needWith)
        assertEquals(5, p.needWithout)
        assertEquals(5, p.remainingTotal)
        assertFalse(p.isReady)
        assertEquals(0.5f, p.fraction, 1e-5f)
        val summary = behaviourProgressSummary(p)
        assertTrue(summary, summary.contains("Caffeine: 7 days logged (7 Yes, 0 No)."))
        assertTrue(summary, summary.contains("5 days with and 5 days without"))
        assertTrue(summary, summary.contains("5 more ‘No’ days to go."))
    }

    @Test
    fun progressCalculationForThreeYesFourNoNeedsTwoYesAndOneNo() {
        val start = LocalDate.of(2026, 11, 1)
        val yesDays = (0 until 3).map { start.plusDays(it.toLong()).toString() }.toSet()
        val noDays = (3 until 7).map { start.plusDays(it.toLong()).toString() }.toSet()
        val outcomes = (yesDays + noDays).associateWith { 72.0 }

        val list = computeBehaviourProgress(
            behaviours = mapOf("Did you drink any alcohol?" to yesDays),
            controls = mapOf("Did you drink any alcohol?" to noDays),
            outcomeDays = outcomes,
        )
        assertEquals(1, list.size)
        val p = list.single()
        assertEquals("Alcohol", p.label)
        assertEquals(3, p.nWith)
        assertEquals(4, p.nWithout)
        assertEquals(2, p.needWith)
        assertEquals(1, p.needWithout)
        assertEquals(3, p.remainingTotal)
        assertFalse(p.isReady)
        assertEquals(0.7f, p.fraction, 1e-5f)
        val summary = behaviourProgressSummary(p)
        assertTrue(summary, summary.contains("2 more ‘Yes’ days and 1 more ‘No’ day to go."))
    }

    @Test
    fun progressCalculationForFiveYesFiveNoIsReadyAndEffectRankerUnlocks() {
        val start = LocalDate.of(2026, 11, 1)
        val yesDays = (0 until 5).map { start.plusDays(it.toLong()).toString() }.toSet()
        val noDays = (5 until 10).map { start.plusDays(it.toLong()).toString() }.toSet()
        val outcomes = buildMap {
            yesDays.forEach { put(it, 55.0) }
            noDays.forEach { put(it, 82.0) }
        }

        val progress = computeBehaviourProgress(
            behaviours = mapOf(CAFFEINE_JOURNAL_QUESTION to yesDays),
            controls = mapOf(CAFFEINE_JOURNAL_QUESTION to noDays),
            outcomeDays = outcomes,
        )
        assertTrue("Ready behaviour should not appear in incomplete progress list", progress.isEmpty())

        val ranked = EffectRanker.rank(
            behaviors = mapOf(CAFFEINE_JOURNAL_QUESTION to yesDays),
            controls = mapOf(CAFFEINE_JOURNAL_QUESTION to noDays),
            outcomeByDay = outcomes,
            outcome = "Charge",
        )
        assertEquals(1, ranked.size)
        assertEquals(5, ranked.single().effect.nWith)
        assertEquals(5, ranked.single().effect.nWithout)
    }

    @Test
    fun noCorrelationShownBelowFivePlusFiveThreshold() {
        val start = LocalDate.of(2026, 11, 1)
        val yesDays = (0 until 5).map { start.plusDays(it.toLong()).toString() }.toSet()
        val noDays = (5 until 9).map { start.plusDays(it.toLong()).toString() }.toSet() // only 4 No days
        val outcomes = buildMap {
            yesDays.forEach { put(it, 45.0) }
            noDays.forEach { put(it, 90.0) }
        }

        val ranked = EffectRanker.rank(
            behaviors = mapOf(CAFFEINE_JOURNAL_QUESTION to yesDays),
            controls = mapOf(CAFFEINE_JOURNAL_QUESTION to noDays),
            outcomeByDay = outcomes,
            outcome = "Charge",
        )
        assertTrue("Must show no correlation below 5+5", ranked.isEmpty())
    }
}
