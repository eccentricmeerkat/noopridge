package com.noop.analytics

import com.noop.analytics.FoodAnalytics.FoodRange
import com.noop.analytics.FoodAnalytics.MacroRangeStatus
import com.noop.analytics.FoodAnalytics.TargetZone
import com.noop.data.DailyMetric
import com.noop.data.FoodDay
import com.noop.data.FoodEntry
import com.noop.data.JournalEntry
import com.noop.ui.UnitSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R2-S4-04 & R2-S4-07 unit tests for [FoodAnalytics].
 */
class FoodAnalyticsTest {

    private fun foodDay(
        day: String,
        kcal: Double,
        protein: Double = 140.0,
        carbs: Double = 250.0,
        fat: Double = 70.0,
        meals: Int = 3,
        sources: String = "com.cronometer.android",
    ) = FoodDay(
        day = day,
        energyKcal = kcal,
        proteinG = protein,
        carbsG = carbs,
        fatG = fat,
        fibreG = 28.0,
        sugarG = 35.0,
        sodiumMg = 1800.0,
        caffeineMg = 120.0,
        mealCount = meals,
        sourcePackages = sources,
        updatedAt = 1_765_290_000L,
    )

    @Test
    fun `daily summary detects partial day and computes energy balance against existing expenditure`() {
        val today = "2026-12-09"
        val days = listOf(foodDay(today, kcal = 1280.0, protein = 92.0, carbs = 130.0, fat = 35.0, meals = 2))
        val expenditure = mapOf(today to 2380.0)
        val active = mapOf(today to 640.0)

        val summary = FoodAnalytics.summarizeRange(
            range = FoodRange.D,
            todayDay = today,
            foodDays = days,
            expenditureByDay = expenditure,
            activeEnergyByDay = active,
            currentLocalHour = 14,
        )

        assertTrue("2 meals at 14:00 must be labelled partial day", summary.isPartialDay)
        assertEquals(1280.0, summary.avgEnergyKcal, 0.01)
        assertEquals(2380.0, summary.avgBurnedKcal ?: 0.0, 0.01)
        assertEquals(640.0, summary.avgActiveEnergyKcal ?: 0.0, 0.01)
        assertEquals(1100.0, summary.energyGapKcal ?: 0.0, 0.01)
        assertEquals(TargetZone.UNDER, summary.targetZone)
    }

    @Test
    fun `completed day in evening is not flagged as partial day`() {
        val today = "2026-12-09"
        val days = listOf(foodDay(today, kcal = 2400.0, meals = 4))
        val summary = FoodAnalytics.summarizeRange(
            range = FoodRange.D,
            todayDay = today,
            foodDays = days,
            expenditureByDay = mapOf(today to 2420.0),
            activeEnergyByDay = emptyMap(),
            currentLocalHour = 21,
        )

        assertFalse(summary.isPartialDay)
        assertEquals(TargetZone.ON_TARGET, summary.targetZone)
    }

    @Test
    fun `weekly summary averages only logged days and ignores days outside window`() {
        val today = "2026-12-09"
        val days = listOf(
            foodDay("2026-12-01", kcal = 9999.0), // outside 7-day window (Dec 3..Dec 9)
            foodDay("2026-12-05", kcal = 2200.0, protein = 130.0),
            foodDay("2026-12-07", kcal = 2600.0, protein = 150.0),
            foodDay("2026-12-09", kcal = 2400.0, protein = 140.0),
        )
        val exp = mapOf(
            "2026-12-05" to 2400.0,
            "2026-12-07" to 2400.0,
            "2026-12-09" to 2400.0,
        )

        val summary = FoodAnalytics.summarizeRange(
            range = FoodRange.W,
            todayDay = today,
            foodDays = days,
            expenditureByDay = exp,
            activeEnergyByDay = emptyMap(),
        )

        assertEquals(3, summary.loggedDays)
        assertEquals(2400.0, summary.avgEnergyKcal, 0.01)
        assertEquals(140.0, summary.avgProteinG, 0.01)
        assertEquals(TargetZone.ON_TARGET, summary.targetZone)
        assertFalse(summary.isPartialDay)
    }

    @Test
    fun `missing expenditure keeps target and energy gap null without fabricating`() {
        val today = "2026-12-09"
        val summary = FoodAnalytics.summarizeRange(
            range = FoodRange.D,
            todayDay = today,
            foodDays = listOf(foodDay(today, kcal = 1800.0)),
            expenditureByDay = emptyMap(),
            activeEnergyByDay = emptyMap(),
            currentLocalHour = 20,
        )

        assertNull(summary.avgBurnedKcal)
        assertNull(summary.targetLowKcal)
        assertNull(summary.targetHighKcal)
        assertNull(summary.energyGapKcal)
        assertNull(summary.targetZone)
        assertTrue(summary.macros.all { it.targetGrams == null && it.status == null })
    }

    @Test
    fun `fullNutrients aggregates reported nutrients and leaves unreported ones null`() {
        val e1 = FoodEntry(
            hcRecordId = "1",
            day = "2026-12-09",
            startTs = 1000L,
            endTs = 2000L,
            carbsG = 50.0,
            proteinG = 30.0,
            fatG = 10.0,
            sodiumMg = 400.0,
            micronutrientsJson = """{"calcium_mg": 300.0, "vitamin_c_mg": 45.0, "sodium_mg": 400.0}""",
            sourcePackage = "com.cronometer.android",
            updatedAt = 2000L,
        )
        val e2 = FoodEntry(
            hcRecordId = "2",
            day = "2026-12-09",
            startTs = 5000L,
            endTs = 6000L,
            carbsG = 70.0,
            proteinG = 40.0,
            fatG = 15.0,
            sodiumMg = 600.0,
            micronutrientsJson = """{"calcium_mg": 350.0}""",
            sourcePackage = "com.cronometer.android",
            updatedAt = 6000L,
        )

        val rows = FoodAnalytics.fullNutrients(listOf(e1, e2))
        val sodium = rows.first { it.key == "sodium_mg" }
        val calcium = rows.first { it.key == "calcium_mg" }
        val biotin = rows.first { it.key == "biotin_mcg" }

        // Sodium must NOT be double-counted from both column and micronutrientsJson.
        assertEquals(1000.0, sodium.amount ?: 0.0, 0.01)
        assertTrue(sodium.isUpperLimit)
        assertEquals(650.0, calcium.amount ?: 0.0, 0.01)
        assertEquals(50, calcium.pctOfDaily)
        assertNull("Unreported micronutrient must stay null", biotin.amount)
        assertEquals("—", FoodAnalytics.formatNutrientQuantity(biotin))
    }

    @Test
    fun `foodMeetsRecovery requires sufficient nights and computes Charge delta`() {
        val journal = mutableListOf<JournalEntry>()
        val metrics = mutableListOf<DailyMetric>()
        for (i in 1..20) {
            val day = "2026-11-%02d".format(i)
            val nextDay = "2026-11-%02d".format(i + 1)
            val isLate = i <= 6
            journal.add(JournalEntry("my-whoop", day, "Late meal", answeredYes = isLate))
            metrics.add(DailyMetric("my-whoop", nextDay, recovery = if (isLate) 52.0 else 60.0))
        }

        val result = FoodAnalytics.foodMeetsRecovery(journal, metrics)
        assertNotNull(result)
        assertEquals(20, result!!.totalNights)
        assertEquals(52, result.withTagMeanCharge)
        assertEquals(60, result.withoutTagMeanCharge)
        assertEquals(-8, result.deltaCharge)
    }

    @Test
    fun `water formatting respects metric mL and imperial fl oz`() {
        assertEquals("1600 mL", FoodAnalytics.formatWaterMl(1600.0, UnitSystem.METRIC))
        assertEquals("1.6 L", FoodAnalytics.formatWaterCompact(1600.0, UnitSystem.METRIC))
        assertEquals("750 mL", FoodAnalytics.formatWaterCompact(750.0, UnitSystem.METRIC))
        assertEquals("54 fl oz", FoodAnalytics.formatWaterMl(1600.0, UnitSystem.IMPERIAL))
    }

    @Test
    fun `macro status bands classify below, in range, and above`() {
        val today = "2026-12-09"
        // Expenditure 2000 -> targets: Carbs 250g, Fat 55.6g, Protein 125g.
        val summary = FoodAnalytics.summarizeRange(
            range = FoodRange.D,
            todayDay = today,
            foodDays = listOf(foodDay(today, kcal = 2000.0, carbs = 180.0, fat = 56.0, protein = 160.0)),
            expenditureByDay = mapOf(today to 2000.0),
            activeEnergyByDay = emptyMap(),
            currentLocalHour = 21,
        )
        val byName = summary.macros.associateBy { it.name }
        assertEquals(MacroRangeStatus.BELOW, byName.getValue("Carbs").status)
        assertEquals(MacroRangeStatus.IN_RANGE, byName.getValue("Fat").status)
        assertEquals(MacroRangeStatus.ABOVE, byName.getValue("Protein").status)
    }
}
