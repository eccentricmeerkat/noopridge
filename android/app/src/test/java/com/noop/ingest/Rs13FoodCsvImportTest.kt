package com.noop.ingest

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.noop.analytics.FoodAnalytics
import com.noop.data.FoodDay
import com.noop.data.FoodEntry
import com.noop.data.JournalEntry
import com.noop.data.WhoopDatabase
import com.noop.data.WhoopRepository
import com.noop.data.WorkoutRow
import com.noop.ui.AppViewModel
import com.noop.ui.BurnMetric
import com.noop.ui.SeriesPoint
import com.noop.ui.TodayWidgetSource
import com.noop.ui.TodayWidgetsLoader
import com.noop.ui.WidgetNeeds
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * RS-13 #1: Food nutrition CSV import updates the Food page & Today food widgets,
 * with Health Connect winning on any shared calendar day.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Rs13FoodCsvImportTest {

    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext,
        WhoopDatabase::class.java,
    ).allowMainThreadQueries().build()
    private val repo = WhoopRepository(db.whoopDao())
    private val utc: ZoneId = ZoneOffset.UTC

    @After
    fun close() = db.close()

    private suspend fun importCsvText(csv: String, nowSec: Long = 1_765_500_000L) =
        NutritionCsvImporter.importTable(
            table = CsvTable.fromData(csv.trimIndent().toByteArray()),
            repo = repo,
            zone = utc,
            nowSec = nowSec,
        )

    private fun hcRecord(
        id: String,
        day: LocalDate,
        hour: Int,
        kcal: Double,
        protein: Double,
        carbs: Double = 50.0,
        fat: Double = 15.0,
        sugar: Double = 10.0,
        sodium: Double = 400.0,
        name: String = "HC Meal",
        pkg: String = "com.cronometer.android",
    ): NutritionImporter.RawNutritionRecord {
        val ts = LocalDateTime.of(day.year, day.monthValue, day.dayOfMonth, hour, 0).toEpochSecond(ZoneOffset.UTC)
        return NutritionImporter.RawNutritionRecord(
            hcRecordId = id,
            sourcePackage = pkg,
            startTs = ts,
            endTs = ts + 1800L,
            startZoneOffsetSec = 0,
            mealType = 2,
            name = name,
            energyKcal = kcal,
            proteinG = protein,
            carbsG = carbs,
            fatG = fat,
            sugarG = sugar,
            sodiumMg = sodium,
            updatedAt = ts,
        )
    }

    private fun widgetSource() = object : TodayWidgetSource {
        override suspend fun series(key: String): List<SeriesPoint> = emptyList()
        override suspend fun lifts(sinceTs: Long): AppViewModel.LiftDataSnapshot =
            AppViewModel.LiftDataSnapshot(emptyList(), emptyList(), emptyList())
        override suspend fun workouts(fromTs: Long, toTs: Long): List<WorkoutRow> = emptyList()
        override suspend fun foodDays(from: String, to: String): List<FoodDay> = repo.foodDaysInRange(from, to)
        override suspend fun foodEntries(day: String): List<FoodEntry> = repo.foodEntriesForDay(day)
        override suspend fun journal(from: String, to: String): List<JournalEntry> = emptyList()
        override suspend fun waterLog(day: String): List<Pair<Long, Double>> = emptyList()
        override suspend fun heartRate(fromTs: Long, toTs: Long) = emptyList<com.noop.data.HrSample>()
        override suspend fun steps(fromTs: Long, toTs: Long) = emptyList<com.noop.data.StepSample>()
    }

    @Test
    fun importingNutritionCsvPopulatesFoodDayFoodPageAndTodayWidgets() = runBlocking {
        val summary = importCsvText(
            """
            Date,Calories,Protein (g),Carbs (g),Fat (g),Fiber (g),Sugar (g),Sodium (mg),Saturated Fat (g)
            2026-12-20,2150,165,210,72,28,34,1850,18
            """,
        )

        assertEquals(1, summary.counts["foodDay"])
        assertEquals(1, summary.counts["foodEntry"])
        assertTrue(summary.message.contains("Imported 1 nutrition day"))

        val day = repo.foodDay("2026-12-20")
        assertNotNull(day)
        assertEquals(2150.0, day!!.energyKcal, 0.01)
        assertEquals(165.0, day.proteinG, 0.01)
        assertEquals(210.0, day.carbsG, 0.01)
        assertEquals(72.0, day.fatG, 0.01)
        assertEquals(28.0, day.fibreG, 0.01)
        assertEquals(34.0, day.sugarG, 0.01)
        assertEquals(1850.0, day.sodiumMg, 0.01)
        assertEquals(1, day.mealCount)
        assertEquals(NutritionCsvImporter.SOURCE_ID, day.sourcePackages)
        assertTrue(NutritionCsvImporter.isCsvOwned(day))

        // Surfaces on the Food page analytics loader.
        val loadedDays = repo.foodDaysInRange("2026-12-01", "2026-12-20")
        val rangeSummary = FoodAnalytics.summarizeRange(
            range = FoodAnalytics.FoodRange.D,
            todayDay = "2026-12-20",
            foodDays = loadedDays,
            expenditureByDay = mapOf("2026-12-20" to 2400.0),
            activeEnergyByDay = emptyMap(),
        )
        assertEquals(1, rangeSummary.loggedDays)
        assertEquals(1, rangeSummary.mealCountToday)
        assertEquals(2150.0, rangeSummary.avgEnergyKcal, 0.01)
        assertEquals(165.0, rangeSummary.avgProteinG, 0.01)
        assertEquals(34.0, rangeSummary.avgSugarG, 0.01)
        assertEquals(1850.0, rangeSummary.avgSodiumMg, 0.01)

        // Surfaces on Today widgets (Food, Protein, Sugar, Sodium, Saturated Fat).
        val today = LocalDate.of(2026, 12, 20)
        val dayStart = today.atStartOfDay(utc).toEpochSecond()
        val extras = TodayWidgetsLoader.load(
            source = widgetSource(),
            needs = WidgetNeeds(
                food = true,
                foodEntries = true,
                burn = setOf(BurnMetric.PROTEIN),
            ),
            today = today,
            dayStartTs = dayStart,
            nowTs = dayStart + 18 * 3600L,
            weekStart = DayOfWeek.MONDAY,
            zone = utc,
        )
        assertNotNull(extras.food)
        assertEquals(2150.0, extras.food!!.energyKcal, 0.01)
        assertEquals(165.0, extras.food!!.proteinG, 0.01)
        assertEquals(34.0, extras.food!!.sugarG, 0.01)
        assertEquals(1850.0, extras.food!!.sodiumMg, 0.01)
        assertEquals(18.0, extras.saturatedFatG ?: 0.0, 0.01)
        assertEquals("Nutrition CSV", FoodAnalytics.sourceAppLabel(NutritionCsvImporter.SOURCE_ID))
    }

    @Test
    fun sharedDayWithHealthConnectPreservesHealthConnectAndSkipsCsvDay() = runBlocking {
        val hcEntries = NutritionImporter.toFoodEntries(
            listOf(hcRecord("hc-1", LocalDate.of(2026, 12, 18), 13, kcal = 1820.0, protein = 140.0)),
            deviceZone = utc,
        )
        val hcDays = NutritionImporter.aggregateDays(hcEntries, updatedAt = 1_765_000_000L)
        repo.replaceFoodWindow("2026-12-01", "2026-12-20", hcEntries, hcDays)

        val summary = importCsvText(
            """
            date,calories_in,protein_g,carbs_g,fat_g
            2026-12-18,2999,220,300,90
            """,
        )

        assertNull(summary.counts["foodDay"])
        assertNull(summary.counts["foodEntry"])
        assertEquals(0, summary.totalRows)
        assertTrue(summary.message.contains("Skipped 1 nutrition day already in Health Connect"))

        val storedDay = repo.foodDay("2026-12-18")!!
        assertEquals(1820.0, storedDay.energyKcal, 0.01)
        assertEquals(140.0, storedDay.proteinG, 0.01)
        assertEquals("com.cronometer.android", storedDay.sourcePackages)

        val storedEntries = repo.foodEntriesForDay("2026-12-18")
        assertEquals(1, storedEntries.size)
        assertEquals("hc-1", storedEntries.single().hcRecordId)
    }

    @Test
    fun nonOverlappingCsvDaysImportAlongsideHealthConnectDays() = runBlocking {
        val hcEntries = NutritionImporter.toFoodEntries(
            listOf(hcRecord("hc-18", LocalDate.of(2026, 12, 18), 12, kcal = 1900.0, protein = 150.0)),
            deviceZone = utc,
        )
        val hcDays = NutritionImporter.aggregateDays(hcEntries, updatedAt = 1_765_000_000L)
        repo.replaceFoodWindow("2026-12-01", "2026-12-20", hcEntries, hcDays)

        val summary = importCsvText(
            """
            date,calories_in,protein_g,carbs_g,fat_g
            2026-12-17,2100,155,200,70
            2026-12-18,3500,250,400,110
            2026-12-19,2250,170,215,75
            """,
        )

        assertEquals(2, summary.counts["foodDay"])
        assertTrue(summary.message.contains("Imported 2 nutrition days"))
        assertTrue(summary.message.contains("skipped 1 day already in Health Connect"))

        val allDays = repo.foodDaysInRange("2026-12-17", "2026-12-19")
        assertEquals(listOf("2026-12-17", "2026-12-18", "2026-12-19"), allDays.map { it.day })
        assertEquals(2100.0, allDays[0].energyKcal, 0.01)
        assertEquals(NutritionCsvImporter.SOURCE_ID, allDays[0].sourcePackages)
        assertEquals(1900.0, allDays[1].energyKcal, 0.01)
        assertEquals("com.cronometer.android", allDays[1].sourcePackages)
        assertEquals(2250.0, allDays[2].energyKcal, 0.01)
        assertEquals(NutritionCsvImporter.SOURCE_ID, allDays[2].sourcePackages)
    }

    @Test
    fun reimportingCsvUpdatesCsvOnlyDaysWithoutDuplicatesOrOverwritingHealthConnect() = runBlocking {
        val hcEntries = NutritionImporter.toFoodEntries(
            listOf(hcRecord("hc-18", LocalDate.of(2026, 12, 18), 12, kcal = 1800.0, protein = 135.0)),
            deviceZone = utc,
        )
        repo.replaceFoodWindow("2026-12-01", "2026-12-20", hcEntries, NutritionImporter.aggregateDays(hcEntries))

        // First import: 2 meals on 2026-12-17 + 1 overlapping HC day on 2026-12-18.
        importCsvText(
            """
            Date,Meal,Calories,Protein (g),Carbohydrates (g),Fat (g)
            2026-12-17,Breakfast,500,30,60,15
            2026-12-17,Lunch,700,50,70,20
            2026-12-18,Dinner,999,88,99,33
            """,
        )
        assertEquals(2, repo.foodEntriesForDay("2026-12-17").size)
        assertEquals(1200.0, repo.foodDay("2026-12-17")!!.energyKcal, 0.01)

        // Second import: updated values with 1 meal on 2026-12-17 + same HC day on 2026-12-18.
        importCsvText(
            """
            Date,Meal,Calories,Protein (g),Carbohydrates (g),Fat (g)
            2026-12-17,Dinner,1450,110,140,45
            2026-12-18,Dinner,1111,99,111,44
            """,
        )

        // Old 2 meal entries on 2026-12-17 were replaced cleanly (no leftover duplicate entries).
        val updatedEntries = repo.foodEntriesForDay("2026-12-17")
        assertEquals(1, updatedEntries.size)
        assertEquals("Dinner", updatedEntries.single().name)
        assertEquals(3, updatedEntries.single().mealType)
        assertEquals(1450.0, repo.foodDay("2026-12-17")!!.energyKcal, 0.01)
        assertEquals(1, repo.foodDay("2026-12-17")!!.mealCount)

        // Health Connect day on 2026-12-18 remains completely untouched.
        assertEquals(1800.0, repo.foodDay("2026-12-18")!!.energyKcal, 0.01)
        assertEquals(1, repo.foodEntriesForDay("2026-12-18").size)
        assertEquals("hc-18", repo.foodEntriesForDay("2026-12-18").single().hcRecordId)
    }

    @Test
    fun healthConnectSyncReplacesPriorCsvDataOnSharedDayAndPreservesCsvOnlyDays() = runBlocking {
        // User imports CSV for Dec 16 and Dec 17.
        importCsvText(
            """
            date,calories_in,protein_g,carbs_g,fat_g
            2026-12-16,2000,150,200,65
            2026-12-17,2100,160,210,70
            """,
        )
        assertEquals(2, repo.foodDaysInRange("2026-12-16", "2026-12-17").size)

        // Later, Health Connect syncs the whole December window with data only for Dec 17 and Dec 18.
        val hcEntries = NutritionImporter.toFoodEntries(
            listOf(
                hcRecord("hc-17", LocalDate.of(2026, 12, 17), 13, kcal = 1950.0, protein = 148.0),
                hcRecord("hc-18", LocalDate.of(2026, 12, 18), 19, kcal = 2300.0, protein = 175.0),
            ),
            deviceZone = utc,
        )
        val hcDays = NutritionImporter.aggregateDays(hcEntries, updatedAt = 1_766_000_000L)
        repo.replaceFoodWindow("2026-12-01", "2026-12-20", hcEntries, hcDays)

        // Dec 16 (CSV-only, no HC record) is preserved.
        val dec16 = repo.foodDay("2026-12-16")
        assertNotNull(dec16)
        assertEquals(2000.0, dec16!!.energyKcal, 0.01)
        assertEquals(NutritionCsvImporter.SOURCE_ID, dec16.sourcePackages)
        assertEquals(1, repo.foodEntriesForDay("2026-12-16").size)

        // Dec 17 (had CSV, now has HC) is replaced by Health Connect with zero leftover CSV entries.
        val dec17 = repo.foodDay("2026-12-17")
        assertNotNull(dec17)
        assertEquals(1950.0, dec17!!.energyKcal, 0.01)
        assertEquals(148.0, dec17.proteinG, 0.01)
        assertEquals("com.cronometer.android", dec17.sourcePackages)
        val dec17Entries = repo.foodEntriesForDay("2026-12-17")
        assertEquals(1, dec17Entries.size)
        assertEquals("hc-17", dec17Entries.single().hcRecordId)

        // Dec 18 (new HC day) is stored.
        val dec18 = repo.foodDay("2026-12-18")
        assertNotNull(dec18)
        assertEquals(2300.0, dec18!!.energyKcal, 0.01)
    }

    @Test
    fun weightOnlyCsvDoesNotCreateEmptyFoodDays() = runBlocking {
        val summary = importCsvText(
            """
            date,weight_kg
            2026-12-15,81.4
            2026-12-16,81.1
            """,
        )

        assertEquals(2, summary.counts["metricSeries"])
        assertNull(summary.counts["foodDay"])
        assertTrue(repo.foodDaysInRange("2026-12-01", "2026-12-31").isEmpty())
    }
}
