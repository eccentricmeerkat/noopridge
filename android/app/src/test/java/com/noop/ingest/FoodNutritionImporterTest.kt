package com.noop.ingest

import com.noop.ingest.NutritionImporter.RawNutritionRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * R2-S4-03 & R2-S4-07 fixtures for [NutritionImporter]:
 *  - One app logging multiple meals
 *  - Two apps writing the same meal (de-duplicated so it counts once)
 *  - Same app duplicate record id & duplicate (sourcePackage, startTs, endTs)
 *  - Day with no data
 *  - Meals crossing midnight and across time zones
 *  - Micronutrients JSON round-trip
 */
class FoodNutritionImporterTest {

    private val london = ZoneId.of("Europe/London")

    @Test
    fun `one app multiple meals aggregate into a single FoodDay`() {
        val breakfast = RawNutritionRecord(
            hcRecordId = "hc-1",
            sourcePackage = "com.cronometer.android",
            startTs = LocalDateTime.of(2026, 12, 9, 7, 30).toEpochSecond(ZoneOffset.UTC),
            endTs = LocalDateTime.of(2026, 12, 9, 8, 0).toEpochSecond(ZoneOffset.UTC),
            startZoneOffsetSec = 0,
            mealType = 1,
            name = "Greek yoghurt, oats, berries",
            energyKcal = 420.0,
            proteinG = 28.0,
            carbsG = 52.0,
            fatG = 9.0,
            fibreG = 7.0,
            sugarG = 14.0,
            sodiumMg = 180.0,
            caffeineMg = 95.0,
            micronutrients = mapOf("calcium_mg" to 240.0, "iron_mg" to 2.4),
            updatedAt = 1_765_267_200L,
        )
        val lunch = RawNutritionRecord(
            hcRecordId = "hc-2",
            sourcePackage = "com.cronometer.android",
            startTs = LocalDateTime.of(2026, 12, 9, 13, 10).toEpochSecond(ZoneOffset.UTC),
            endTs = LocalDateTime.of(2026, 12, 9, 13, 40).toEpochSecond(ZoneOffset.UTC),
            startZoneOffsetSec = 0,
            mealType = 2,
            name = "Chicken shawarma bowl",
            energyKcal = 640.0,
            proteinG = 41.0,
            carbsG = 68.0,
            fatG = 22.0,
            fibreG = 6.0,
            sugarG = 8.0,
            sodiumMg = 820.0,
            updatedAt = 1_765_287_600L,
        )

        val entries = NutritionImporter.toFoodEntries(listOf(breakfast, lunch), deviceZone = london)
        assertEquals(2, entries.size)
        assertEquals(listOf("2026-12-09", "2026-12-09"), entries.map { it.day })

        val days = NutritionImporter.aggregateDays(entries, updatedAt = 1_765_290_000L)
        assertEquals(1, days.size)
        val day = days.single()
        assertEquals("2026-12-09", day.day)
        assertEquals(1060.0, day.energyKcal, 0.01)
        assertEquals(69.0, day.proteinG, 0.01)
        assertEquals(120.0, day.carbsG, 0.01)
        assertEquals(31.0, day.fatG, 0.01)
        assertEquals(13.0, day.fibreG, 0.01)
        assertEquals(22.0, day.sugarG, 0.01)
        assertEquals(1000.0, day.sodiumMg, 0.01)
        assertEquals(95.0, day.caffeineMg, 0.01)
        assertEquals(2, day.mealCount)
        assertEquals("com.cronometer.android", day.sourcePackages)
    }

    @Test
    fun `two apps writing the same meal show it once and prefer richer nutrients`() {
        val start = LocalDateTime.of(2026, 12, 9, 13, 0).toEpochSecond(ZoneOffset.UTC)
        val end = LocalDateTime.of(2026, 12, 9, 13, 30).toEpochSecond(ZoneOffset.UTC)

        val fromMfp = RawNutritionRecord(
            hcRecordId = "mfp-101",
            sourcePackage = "com.myfitnesspal.android",
            startTs = start,
            endTs = end,
            startZoneOffsetSec = 0,
            mealType = 2,
            name = "Lunch",
            energyKcal = 640.0,
            proteinG = 40.0,
            carbsG = 68.0,
            fatG = 22.0,
            updatedAt = 1_765_287_000L,
        )
        val fromCronometer = RawNutritionRecord(
            hcRecordId = "crono-202",
            sourcePackage = "com.cronometer.android",
            startTs = start + 20L, // 20s drift between apps syncing the same meal
            endTs = end + 20L,
            startZoneOffsetSec = 0,
            mealType = 2,
            name = "Chicken shawarma bowl",
            energyKcal = 642.0, // within ±5 kcal tolerance
            proteinG = 41.0,
            carbsG = 68.0,
            fatG = 22.0,
            fibreG = 6.0,
            micronutrients = mapOf("calcium_mg" to 180.0, "iron_mg" to 3.1, "vitamin_c_mg" to 22.0),
            updatedAt = 1_765_287_100L,
        )

        val entries = NutritionImporter.toFoodEntries(listOf(fromMfp, fromCronometer), deviceZone = london)
        assertEquals("Two apps writing the same meal must collapse to one entry", 1, entries.size)
        assertEquals("com.cronometer.android", entries.single().sourcePackage)
        assertEquals(642.0, entries.single().energyKcal ?: 0.0, 0.01)

        val days = NutritionImporter.aggregateDays(entries)
        assertEquals(1, days.single().mealCount)
        assertEquals(642.0, days.single().energyKcal, 0.01)
    }

    @Test
    fun `two apps writing distinct meals on the same day both survive`() {
        val breakfast = RawNutritionRecord(
            hcRecordId = "crono-b",
            sourcePackage = "com.cronometer.android",
            startTs = LocalDateTime.of(2026, 12, 9, 8, 0).toEpochSecond(ZoneOffset.UTC),
            endTs = LocalDateTime.of(2026, 12, 9, 8, 20).toEpochSecond(ZoneOffset.UTC),
            startZoneOffsetSec = 0,
            mealType = 1,
            energyKcal = 400.0,
        )
        val dinner = RawNutritionRecord(
            hcRecordId = "mf-d",
            sourcePackage = "com.sbs.train",
            startTs = LocalDateTime.of(2026, 12, 9, 19, 30).toEpochSecond(ZoneOffset.UTC),
            endTs = LocalDateTime.of(2026, 12, 9, 20, 0).toEpochSecond(ZoneOffset.UTC),
            startZoneOffsetSec = 0,
            mealType = 3,
            energyKcal = 720.0,
        )

        val entries = NutritionImporter.toFoodEntries(listOf(breakfast, dinner), deviceZone = london)
        assertEquals(2, entries.size)
        val day = NutritionImporter.aggregateDays(entries).single()
        assertEquals(1120.0, day.energyKcal, 0.01)
        assertEquals(2, day.mealCount)
        assertEquals("com.cronometer.android,com.sbs.train", day.sourcePackages)
    }

    @Test
    fun `deduplicates by metadata id and by sourcePackage startTs endTs`() {
        val t1 = LocalDateTime.of(2026, 12, 9, 12, 0).toEpochSecond(ZoneOffset.UTC)
        val t2 = t1 + 1800L
        val r1 = RawNutritionRecord("dup-id", "com.sbs.train", t1, t2, energyKcal = 500.0, updatedAt = 100L)
        val r1Newer = RawNutritionRecord("dup-id", "com.sbs.train", t1, t2, energyKcal = 550.0, proteinG = 30.0, updatedAt = 200L)
        val rSameWindow = RawNutritionRecord("other-id", "com.sbs.train", t1, t2, energyKcal = 550.0, updatedAt = 150L)

        val deduped = NutritionImporter.deduplicate(listOf(r1, r1Newer, rSameWindow))
        assertEquals(1, deduped.size)
        assertEquals(550.0, deduped.single().energyKcal ?: 0.0, 0.01)
    }

    @Test
    fun `items of one meal sharing a window and app are all kept`() {
        val t1 = LocalDateTime.of(2026, 12, 9, 8, 0).toEpochSecond(ZoneOffset.UTC)
        val toast = RawNutritionRecord("a", "com.log.app", t1, t1, name = "Toast", energyKcal = 180.0)
        val coffee = RawNutritionRecord("b", "com.log.app", t1, t1, name = "Coffee", energyKcal = 2.0)
        val snack = RawNutritionRecord("c", "com.log.app", t1, t1, name = "Apple", energyKcal = 80.0)
        assertEquals(3, NutritionImporter.deduplicate(listOf(toast, coffee, snack)).size)
    }

    @Test
    fun `day with no data produces empty entries and empty FoodDay list`() {
        val entries = NutritionImporter.toFoodEntries(emptyList(), deviceZone = london)
        assertTrue(entries.isEmpty())
        assertTrue(NutritionImporter.aggregateDays(entries).isEmpty())
    }

    @Test
    fun `meals crossing midnight and time zones use record startZoneOffset`() {
        // 2026-12-10 02:30 UTC is 2026-12-09 21:30 EST (-05:00) and 2026-12-10 11:30 JST (+09:00).
        val utcInstant = LocalDateTime.of(2026, 12, 10, 2, 30).toEpochSecond(ZoneOffset.UTC)

        val nyDinner = RawNutritionRecord(
            hcRecordId = "ny-dinner",
            sourcePackage = "com.cronometer.android",
            startTs = utcInstant,
            endTs = utcInstant + 1800L,
            startZoneOffsetSec = -5 * 3600,
            mealType = 3,
            name = "Late dinner in New York",
            energyKcal = 680.0,
        )
        val tokyoLunch = RawNutritionRecord(
            hcRecordId = "tokyo-lunch",
            sourcePackage = "com.cronometer.android",
            startTs = utcInstant + 3600L,
            endTs = utcInstant + 5400L,
            startZoneOffsetSec = 9 * 3600,
            mealType = 2,
            name = "Lunch in Tokyo",
            energyKcal = 620.0,
        )

        val entries = NutritionImporter.toFoodEntries(listOf(nyDinner, tokyoLunch), deviceZone = london)
        assertEquals(2, entries.size)
        assertEquals("2026-12-09", entries.first { it.hcRecordId == "ny-dinner" }.day)
        assertEquals("2026-12-10", entries.first { it.hcRecordId == "tokyo-lunch" }.day)

        val days = NutritionImporter.aggregateDays(entries)
        assertEquals(listOf("2026-12-09", "2026-12-10"), days.map { it.day })
    }

    @Test
    fun `micronutrients JSON encodes and decodes cleanly`() {
        assertNull(NutritionImporter.encodeMicronutrients(emptyMap()))
        val json = NutritionImporter.encodeMicronutrients(mapOf("vitamin_d_mcg" to 4.5, "calcium_mg" to 640.0))
        val decoded = NutritionImporter.decodeMicronutrients(json)
        assertEquals(4.5, decoded["vitamin_d_mcg"] ?: 0.0, 0.001)
        assertEquals(640.0, decoded["calcium_mg"] ?: 0.0, 0.001)
        assertTrue(NutritionImporter.decodeMicronutrients("not-json").isEmpty())
    }

    @Test
    fun readWindowRunsToTheEndOfTodayNotTheCurrentMoment() {
        // A meal an app stamped for 18:00 must be inside the window when the read happens at 09:00.
        val zone = ZoneId.of("Europe/Dublin")
        val today = java.time.LocalDate.of(2026, 12, 21)
        val end = NutritionImporter.readWindowEnd(today, zone)
        val stampedLaterToday = today.atTime(18, 0).atZone(zone).toInstant()
        assertTrue(stampedLaterToday.isBefore(end))
        assertEquals(today.plusDays(1).atStartOfDay(zone).toInstant(), end)
    }
}
