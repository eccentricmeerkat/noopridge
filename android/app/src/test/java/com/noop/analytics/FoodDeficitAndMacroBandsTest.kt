package com.noop.analytics

import com.noop.data.FoodDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FoodDeficitAndMacroBandsTest {
    private fun day(kcal: Double, meals: Int, fat: Double = 70.0, carbs: Double = 250.0, protein: Double = 120.0) = FoodDay(
        day = "2026-12-20", energyKcal = kcal, proteinG = protein, carbsG = carbs, fatG = fat, fibreG = 0.0, sugarG = 0.0,
        sodiumMg = 0.0, caffeineMg = 0.0, mealCount = meals, sourcePackages = "", updatedAt = 0L,
    )

    private fun summary(kcal: Double, meals: Int, burned: Double = 2400.0, fat: Double = 70.0) = FoodAnalytics.summarizeRange(
        range = FoodAnalytics.FoodRange.D, todayDay = "2026-12-20", foodDays = listOf(day(kcal, meals, fat = fat)),
        expenditureByDay = mapOf("2026-12-20" to burned), activeEnergyByDay = emptyMap(), currentLocalHour = 22,
    )

    @Test
    fun deficitIsBurnMinusIntake() {
        assertEquals(600.0, FoodAnalytics.deficitKcal(summary(1800.0, 3))!!, 0.5)
    }

    @Test
    fun aDeficitOverAQuarterOfTheBurnIsFlaggedOnlyOnceThreeMealsAreLogged() {
        assertTrue(FoodAnalytics.isUnhealthyDeficit(summary(1500.0, 3)))
        assertFalse("two meals is not enough to judge", FoodAnalytics.isUnhealthyDeficit(summary(1500.0, 2)))
        assertFalse("a 20% deficit is fine", FoodAnalytics.isUnhealthyDeficit(summary(1920.0, 3)))
    }

    @Test
    fun targetsFollowTheGoogleSplitOfTheBurn() {
        // Google's screenshot: 347.24 g carbs, 77.16 g fat, 108.35 g protein, about 2517 kcal.
        val m = summary(2000.0, 3, burned = 2517.0).macros.associateBy { it.name }
        assertEquals(347.2, m.getValue("Carbs").targetGrams!!, 1.0)
        assertEquals(77.2, m.getValue("Fat").targetGrams!!, 0.5)
        assertEquals(108.3, m.getValue("Protein").targetGrams!!, 0.5)
        assertEquals(m.getValue("Fat").targetGrams!! * 0.9, m.getValue("Fat").lowGrams!!, 0.01)
    }
}
