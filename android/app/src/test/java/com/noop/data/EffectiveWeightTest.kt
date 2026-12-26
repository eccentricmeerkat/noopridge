package com.noop.data

import com.noop.analytics.Calories
import com.noop.analytics.UserProfile
import com.noop.ui.UnitSystem
import com.noop.ui.WeightInfoCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * RS-7-03: Unit tests for imported-weight precedence across calculations and Profile Weight info
 * dialog copy formatting.
 */
class EffectiveWeightTest {

    private fun appleRow(deviceId: String, day: String, weightKg: Double?): AppleDaily =
        AppleDaily(deviceId = deviceId, day = day, weightKg = weightKg)

    @Test
    fun trendFadesOlderReadingsByTheDaysSince() {
        val hc = WhoopRepository.HEALTH_CONNECT_SOURCE
        val trend = EffectiveWeight.trendImported(
            apple = listOf(appleRow(WhoopRepository.APPLE_HEALTH_SOURCE, "2026-12-14", 90.0)),
            // Health Connect wins the shared day, and a day with no weight does not move the trend.
            healthConnect = listOf(appleRow(hc, "2026-12-14", 84.0), appleRow(hc, "2026-12-15", null), appleRow(hc, "2026-12-19", 82.7)),
        )!!
        // Five days apart: the older reading keeps 0.8^5.
        val kept = Math.pow(0.8, 5.0)
        assertEquals((1 - kept) * 82.7 + kept * 84.0, trend.kg, 1e-9)
        // A day apart it is the plain formula, and a months-old reading is as good as gone.
        assertEquals(0.2 * 82.7 + 0.8 * 84.0, EffectiveWeight.updateTrendWeight(84.0, 82.7), 1e-9)
        assertEquals(84.25, EffectiveWeight.updateTrendWeight(81.4, 84.25, daysSince = 98), 1e-6)
        assertEquals("2026-12-19", trend.day)
        assertNull(EffectiveWeight.trendImported(emptyList(), emptyList()))
    }

    @Test
    fun resolve_usesImportedWeightWhenPresent() {
        val imported = ImportedWeight(
            kg = 82.4,
            day = "2026-12-15",
            sourceId = WhoopRepository.HEALTH_CONNECT_SOURCE,
        )
        val resolved = EffectiveWeight.resolve(typedWeightKg = 75.0, imported = imported)
        assertEquals(82.4, resolved.kg, 1e-9)
        assertTrue(resolved.isImported)
        assertEquals(WhoopRepository.HEALTH_CONNECT_SOURCE, resolved.sourceId)
        assertEquals("2026-12-15", resolved.day)
    }

    @Test
    fun resolve_fallsBackToTypedWeightWhenNoImportedWeight() {
        val resolved = EffectiveWeight.resolve(typedWeightKg = 75.0, imported = null)
        assertEquals(75.0, resolved.kg, 1e-9)
        assertFalse(resolved.isImported)
        assertNull(resolved.sourceId)
        assertNull(resolved.day)
    }

    @Test
    fun resolve_ignoresZeroNegativeAndNonFiniteImportedWeights() {
        for (bad in listOf(0.0, -5.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            val imported = ImportedWeight(
                kg = bad,
                day = "2026-12-15",
                sourceId = WhoopRepository.HEALTH_CONNECT_SOURCE,
            )
            val resolved = EffectiveWeight.resolve(typedWeightKg = 73.5, imported = imported)
            assertEquals(73.5, resolved.kg, 1e-9)
            assertFalse("bad imported weight $bad must not override typed weight", resolved.isImported)
        }
    }

    @Test
    fun latestImported_picksNewestDayAndPrefersHealthConnectOnSameDayTie() {
        val apple = listOf(
            appleRow(WhoopRepository.APPLE_HEALTH_SOURCE, "2026-12-10", 80.0),
            appleRow(WhoopRepository.APPLE_HEALTH_SOURCE, "2026-12-15", 81.2),
        )
        val hc = listOf(
            appleRow(WhoopRepository.HEALTH_CONNECT_SOURCE, "2026-12-12", 79.5),
            appleRow(WhoopRepository.HEALTH_CONNECT_SOURCE, "2026-12-15", 79.8),
        )
        val tie = EffectiveWeight.latestImported(apple = apple, healthConnect = hc)
        assertEquals(79.8, tie!!.kg, 1e-9)
        assertEquals(WhoopRepository.HEALTH_CONNECT_SOURCE, tie.sourceId)

        val newerApple = EffectiveWeight.latestImported(
            apple = apple + appleRow(WhoopRepository.APPLE_HEALTH_SOURCE, "2026-12-16", 81.5),
            healthConnect = hc,
        )
        assertEquals(81.5, newerApple!!.kg, 1e-9)
        assertEquals(WhoopRepository.APPLE_HEALTH_SOURCE, newerApple.sourceId)
    }

    @Test
    fun caloriesCalculation_changesWhenImportedWeightOverridesTypedWeight() {
        val t0 = 1_767_225_600L
        val samples = (0 until 30 * 60).map { HrSample(deviceId = "strap", ts = t0 + it, bpm = 148) }

        val typedResolved = EffectiveWeight.resolve(typedWeightKg = 62.0, imported = null)
        val importedResolved = EffectiveWeight.resolve(
            typedWeightKg = 62.0,
            imported = ImportedWeight(95.0, "2026-12-15", WhoopRepository.HEALTH_CONNECT_SOURCE),
        )

        val typedProfile = UserProfile(weightKg = typedResolved.kg, heightCm = 178.0, age = 32.0, sex = "male")
        val importedProfile = UserProfile(weightKg = importedResolved.kg, heightCm = 178.0, age = 32.0, sex = "male")

        val boutTyped = Calories.estimateBoutCalories(samples, typedProfile, hrmax = 188.0, restingHR = 56.0).first
        val boutImported = Calories.estimateBoutCalories(samples, importedProfile, hrmax = 188.0, restingHR = 56.0).first
        assertNotEquals(boutTyped, boutImported, 1e-3)
        assertTrue("heavier imported weight (95 kg) should yield higher bout kcal than 62 kg", boutImported > boutTyped)

        val dayTyped = Calories.estimateDayEnergy(samples, typedProfile, hrmax = 188.0, restingHR = 56.0).totalKcal
        val dayImported = Calories.estimateDayEnergy(samples, importedProfile, hrmax = 188.0, restingHR = 56.0).totalKcal
        assertTrue("heavier imported weight (95 kg) should yield higher day kcal than 62 kg", dayImported > dayTyped)
    }

    @Test
    fun weightInfoCopy_formatsMetricAndImperialImportedAndEnteredStates() {
        val importedTemplate = "Right now Noop is using your imported weight of %1\$s, from %2\$s."
        val enteredCopy = "Right now Noop is using the weight you entered."

        val hcResolved = EffectiveWeight.resolve(
            typedWeightKg = 75.0,
            imported = ImportedWeight(78.4, "2026-12-15", WhoopRepository.HEALTH_CONNECT_SOURCE),
        )
        val hcSource = WeightInfoCopy.sourceLabel(
            sourceId = hcResolved.sourceId,
            healthConnectLabel = "Health Connect",
            appleHealthLabel = "Apple Health",
            otherLabel = "a connected source",
        )
        assertEquals(
            "Right now Noop is using your imported weight of 78.4 kg, from Health Connect.",
            WeightInfoCopy.statusLine(hcResolved, UnitSystem.METRIC, importedTemplate, enteredCopy, hcSource),
        )

        val appleResolved = EffectiveWeight.resolve(
            typedWeightKg = 75.0,
            imported = ImportedWeight(80.0, "2026-12-15", WhoopRepository.APPLE_HEALTH_SOURCE),
        )
        val appleSource = WeightInfoCopy.sourceLabel(
            sourceId = appleResolved.sourceId,
            healthConnectLabel = "Health Connect",
            appleHealthLabel = "Apple Health",
            otherLabel = "a connected source",
        )
        assertEquals(
            "Right now Noop is using your imported weight of 176.4 lb, from Apple Health.",
            WeightInfoCopy.statusLine(appleResolved, UnitSystem.IMPERIAL, importedTemplate, enteredCopy, appleSource),
        )

        val otherSource = WeightInfoCopy.sourceLabel(
            sourceId = "withings-scale",
            healthConnectLabel = "Health Connect",
            appleHealthLabel = "Apple Health",
            otherLabel = "a connected source",
        )
        assertEquals("a connected source", otherSource)

        val enteredResolved = EffectiveWeight.resolve(typedWeightKg = 75.0, imported = null)
        assertEquals(
            enteredCopy,
            WeightInfoCopy.statusLine(enteredResolved, UnitSystem.METRIC, importedTemplate, enteredCopy, otherSource),
        )
    }
}
