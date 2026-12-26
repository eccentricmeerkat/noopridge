package com.noop.analytics

import com.noop.data.DailyMetric
import com.noop.data.FoodDay
import com.noop.data.FoodEntry
import com.noop.data.JournalEntry
import com.noop.ingest.NutritionImporter
import com.noop.ui.UnitSystem
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure, JVM-testable aggregation, energy-balance, macro, and full-nutrient calculations for
 * Ridge-S4 (`FoodScreen`).
 *
 * Energy balance ALWAYS uses the existing expenditure map (`CalorieMetrics.totalByDay` +
 * `CalorieMetrics.hcActiveByDay`) — never a second expenditure formula. Missing data stays null
 * rather than being fabricated as 0.
 */
object FoodAnalytics {

    enum class FoodRange(val shortLabel: String, val title: String, val days: Int) {
        D("D", "Today", 1),
        W("W", "This week", 7),
        M("M", "This month", 30),
        THREE_M("3M", "Last 3 months", 90),
        Y("Y", "This year", 365),
    }

    enum class TargetZone { UNDER, ON_TARGET, OVER }

    enum class MacroRangeStatus { BELOW, IN_RANGE, ABOVE }

    data class MacroBreakdown(
        val name: String,
        val grams: Double,
        val targetGrams: Double?,
        val sharePct: Int,
        val status: MacroRangeStatus?,
        /** RS-11g (C8.5): the reference band in grams, when the range model is on. Null means the single [targetGrams] value. */
        val lowGrams: Double? = null,
        val highGrams: Double? = null,
    )

    data class FoodRangeSummary(
        val range: FoodRange,
        val fromDay: String,
        val toDay: String,
        val loggedDays: Int,
        val mealCountToday: Int,
        val avgEnergyKcal: Double,
        val avgProteinG: Double,
        val avgCarbsG: Double,
        val avgFatG: Double,
        val avgFibreG: Double,
        val avgSugarG: Double,
        val avgSodiumMg: Double,
        val avgCaffeineMg: Double,
        /** Existing total expenditure (resting + active) from [com.noop.ui.CalorieMetrics.totalByDay]. */
        val avgBurnedKcal: Double?,
        /** Existing active energy from [com.noop.ui.CalorieMetrics.hcActiveByDay]. */
        val avgActiveEnergyKcal: Double?,
        /** Target band (±5% around expenditure when available; null when expenditure is unknown). */
        val targetLowKcal: Double?,
        val targetHighKcal: Double?,
        val targetZone: TargetZone?,
        /** `burned - eaten` when both are available; positive means under burned, negative means over. */
        val energyGapKcal: Double?,
        /** True on `D` when the day is still in progress and meals look incomplete. */
        val isPartialDay: Boolean,
        val macros: List<MacroBreakdown>,
        val sourcePackages: List<String>,
    )

    data class FullNutrientRow(
        val key: String,
        val name: String,
        val unit: String,
        val amount: Double?,
        val dailyReference: Double,
        val decimals: Int,
        val pctOfDaily: Int?,
        val isUpperLimit: Boolean,
    )

    /**
     * Correlation between a food tag (e.g. "Late meal") and next-morning Charge/Recovery.
     * Always framed as observational correlation, never causation.
     */
    data class FoodMeetsRecoverySummary(
        val tagName: String,
        val totalNights: Int,
        val withTagMeanCharge: Int,
        val withTagNights: Int,
        val withoutTagMeanCharge: Int,
        val withoutTagNights: Int,
        val deltaCharge: Int,
    )

    /** Canonical tag labels matching `Food.dc.html` ("Tonight's tags"). */
    val FOOD_TAGS: List<String> = listOf(
        "Late meal",
        "Alcohol",
        "Caffeine after 2 pm",
        "Big dinner",
    )

    /**
     * Compute the [FoodRangeSummary] for [range] ending on [todayDay].
     *
     * [expenditureByDay] MUST come from `CalorieMetrics.totalByDay(...)` and [activeEnergyByDay]
     * from `CalorieMetrics.hcActiveByDay(...)` so Ridge never introduces a second expenditure formula.
     */
    fun summarizeRange(
        range: FoodRange,
        todayDay: String,
        foodDays: List<FoodDay>,
        expenditureByDay: Map<String, Double>,
        activeEnergyByDay: Map<String, Double>,
        currentLocalHour: Int = 18,
    ): FoodRangeSummary {
        val endDate = LocalDate.parse(todayDay)
        val startDate = endDate.minusDays((range.days - 1).toLong())
        val fromDay = startDate.toString()
        val toDay = endDate.toString()

        val inWindow = foodDays.filter { it.day >= fromDay && it.day <= toDay && it.mealCount > 0 }
        val loggedDays = inWindow.size
        val todayRow = inWindow.firstOrNull { it.day == todayDay }
        val mealCountToday = todayRow?.mealCount ?: 0

        val denom = loggedDays.coerceAtLeast(1).toDouble()
        val avgEnergy = if (loggedDays > 0) inWindow.sumOf { it.energyKcal } / denom else 0.0
        val avgProtein = if (loggedDays > 0) inWindow.sumOf { it.proteinG } / denom else 0.0
        val avgCarbs = if (loggedDays > 0) inWindow.sumOf { it.carbsG } / denom else 0.0
        val avgFat = if (loggedDays > 0) inWindow.sumOf { it.fatG } / denom else 0.0
        val avgFibre = if (loggedDays > 0) inWindow.sumOf { it.fibreG } / denom else 0.0
        val avgSugar = if (loggedDays > 0) inWindow.sumOf { it.sugarG } / denom else 0.0
        val avgSodium = if (loggedDays > 0) inWindow.sumOf { it.sodiumMg } / denom else 0.0
        val avgCaffeine = if (loggedDays > 0) inWindow.sumOf { it.caffeineMg } / denom else 0.0

        // Expenditure over the same window (preferring logged days for multi-day averages, falling back to all window days).
        val windowDays = (0 until range.days).map { startDate.plusDays(it.toLong()).toString() }
        val burnedValues = if (range == FoodRange.D) {
            listOfNotNull(expenditureByDay[todayDay]?.takeIf { it > 0.0 })
        } else {
            val onLogged = inWindow.mapNotNull { expenditureByDay[it.day]?.takeIf { v -> v > 0.0 } }
            onLogged.ifEmpty { windowDays.mapNotNull { expenditureByDay[it]?.takeIf { v -> v > 0.0 } } }
        }
        val avgBurned = burnedValues.takeIf { it.isNotEmpty() }?.average()

        val activeValues = if (range == FoodRange.D) {
            listOfNotNull(activeEnergyByDay[todayDay]?.takeIf { it > 0.0 })
        } else {
            val onLogged = inWindow.mapNotNull { activeEnergyByDay[it.day]?.takeIf { v -> v > 0.0 } }
            onLogged.ifEmpty { windowDays.mapNotNull { activeEnergyByDay[it]?.takeIf { v -> v > 0.0 } } }
        }
        val avgActive = activeValues.takeIf { it.isNotEmpty() }?.average()

        val targetLow = avgBurned?.let { it * 0.95 }
        val targetHigh = avgBurned?.let { it * 1.05 }
        val targetZone = if (loggedDays > 0 && targetLow != null && targetHigh != null) {
            when {
                avgEnergy < targetLow -> TargetZone.UNDER
                avgEnergy > targetHigh -> TargetZone.OVER
                else -> TargetZone.ON_TARGET
            }
        } else {
            null
        }

        val energyGap = if (loggedDays > 0 && avgBurned != null) avgBurned - avgEnergy else null

        val isPartialDay = range == FoodRange.D && loggedDays > 0 && currentLocalHour < 20 && (
            mealCountToday < 3 || (avgBurned != null && avgEnergy < avgBurned * 0.75)
            )

        val macros = buildMacros(
            carbsG = avgCarbs,
            fatG = avgFat,
            proteinG = avgProtein,
            targetEnergyKcal = avgBurned,
            asRanges = com.noop.metrics.MetricsV2.on(com.noop.metrics.V2Change.FOOD_MACRO_RANGES),
        )

        val sources = inWindow
            .flatMap { it.sourcePackages.split(',') }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()

        return FoodRangeSummary(
            range = range,
            fromDay = fromDay,
            toDay = toDay,
            loggedDays = loggedDays,
            mealCountToday = mealCountToday,
            avgEnergyKcal = avgEnergy,
            avgProteinG = avgProtein,
            avgCarbsG = avgCarbs,
            avgFatG = avgFat,
            avgFibreG = avgFibre,
            avgSugarG = avgSugar,
            avgSodiumMg = avgSodium,
            avgCaffeineMg = avgCaffeine,
            avgBurnedKcal = avgBurned,
            avgActiveEnergyKcal = avgActive,
            targetLowKcal = targetLow,
            targetHighKcal = targetHigh,
            targetZone = targetZone,
            energyGapKcal = energyGap,
            isPartialDay = isPartialDay,
            macros = macros,
            sourcePackages = sources,
        )
    }

    private fun buildMacros(
        carbsG: Double,
        fatG: Double,
        proteinG: Double,
        targetEnergyKcal: Double?,
        asRanges: Boolean = false,
    ): List<MacroBreakdown> {
        if (asRanges) return buildMacroRanges(carbsG, fatG, proteinG, targetEnergyKcal)
        val carbsKcal = carbsG * 4.0
        val fatKcal = fatG * 9.0
        val proteinKcal = proteinG * 4.0
        val totalMacroKcal = carbsKcal + fatKcal + proteinKcal

        fun pct(kcal: Double): Int =
            if (totalMacroKcal > 0.0) ((kcal / totalMacroKcal) * 100.0).roundToInt() else 0

        // General adult reference split (50% carbs / 25% fat / 25% protein) when energy target is known.
        val carbsTarget = targetEnergyKcal?.let { (it * 0.50) / 4.0 }
        val fatTarget = targetEnergyKcal?.let { (it * 0.25) / 9.0 }
        val proteinTarget = targetEnergyKcal?.let { (it * 0.25) / 4.0 }

        fun status(actual: Double, target: Double?): MacroRangeStatus? {
            if (target == null || target <= 0.0) return null
            val ratio = actual / target
            return when {
                ratio < 0.90 -> MacroRangeStatus.BELOW
                ratio > 1.10 -> MacroRangeStatus.ABOVE
                else -> MacroRangeStatus.IN_RANGE
            }
        }

        return listOf(
            MacroBreakdown("Carbs", carbsG, carbsTarget, pct(carbsKcal), status(carbsG, carbsTarget)),
            MacroBreakdown("Fat", fatG, fatTarget, pct(fatKcal), status(fatG, fatTarget)),
            MacroBreakdown("Protein", proteinG, proteinTarget, pct(proteinKcal), status(proteinG, proteinTarget)),
        )
    }

    private const val PROTEIN_SHARE = 0.172

    /** RS-12a: the day's protein goal in grams for [energyKcal] burned, by the split the Food page is using. */
    fun proteinTargetG(energyKcal: Double): Double =
        energyKcal * (if (com.noop.metrics.MetricsV2.on(com.noop.metrics.V2Change.FOOD_MACRO_RANGES)) PROTEIN_SHARE else 0.25) / 4.0

    /**
     * RS-11g (C8.5): macro targets as the owner's Google reference shows them (21 Dec 2026): carbs 347 g, fat 77 g and protein
     * 108 g on one day, which is a 55.2 / 27.6 / 17.2% split of the energy. The old split was 50 / 25 / 25, which put protein
     * targets too high and fat too low. The band is the target plus or minus 10%, the same window Google's dashed marker shows.
     */
    private fun buildMacroRanges(
        carbsG: Double,
        fatG: Double,
        proteinG: Double,
        targetEnergyKcal: Double?,
    ): List<MacroBreakdown> {
        val totalMacroKcal = carbsG * 4.0 + fatG * 9.0 + proteinG * 4.0
        fun pct(kcal: Double): Int = if (totalMacroKcal > 0.0) ((kcal / totalMacroKcal) * 100.0).roundToInt() else 0
        fun row(name: String, grams: Double, kcalPerG: Double, share: Double): MacroBreakdown {
            val target = targetEnergyKcal?.let { it * share / kcalPerG }
            val lowG = target?.let { it * 0.90 }
            val highG = target?.let { it * 1.10 }
            val status = if (lowG == null || highG == null) null else when {
                grams < lowG -> MacroRangeStatus.BELOW
                grams > highG -> MacroRangeStatus.ABOVE
                else -> MacroRangeStatus.IN_RANGE
            }
            return MacroBreakdown(name, grams, target, pct(grams * kcalPerG), status, lowG, highG)
        }
        return listOf(
            row("Carbs", carbsG, 4.0, 0.552),
            row("Fat", fatG, 9.0, 0.276),
            row("Protein", proteinG, 4.0, PROTEIN_SHARE),
        )
    }

    /** Calories burned minus calories eaten, or null with nothing logged or no burn to compare with. Positive is a deficit. */
    fun deficitKcal(summary: FoodRangeSummary): Double? =
        if (summary.loggedDays > 0) summary.energyGapKcal else null

    /**
     * RS-11g (C8.6): a deficit is flagged once it is more than a quarter of what you burned, the same cap the calorie goal uses,
     * and only once there is enough logged to mean it: three meals for a day, three logged days for a range.
     */
    fun isUnhealthyDeficit(summary: FoodRangeSummary): Boolean {
        val burned = summary.avgBurnedKcal ?: return false
        val deficit = deficitKcal(summary) ?: return false
        val enough = if (summary.range == FoodRange.D) summary.mealCountToday >= 3 else summary.loggedDays >= 3
        return enough && deficit > burned * 0.25
    }

    private data class NutrientSpec(
        val key: String,
        val name: String,
        val unit: String,
        val dailyRef: Double,
        val decimals: Int,
        val isUpperLimit: Boolean = false,
    )

    /**
     * Full nutrients specification matching `Food.dc.html` (general adult reference amounts,
     * non-medical). Optional nutrients absent from Health Connect records remain `null` ("—").
     */
    private val NUTRIENT_SPECS: List<NutrientSpec> = listOf(
        NutrientSpec("biotin_mcg", "Biotin", "mcg", 30.0, 0),
        NutrientSpec("caffeine_mg", "Caffeine", "mg", 400.0, 0, isUpperLimit = true),
        NutrientSpec("calcium_mg", "Calcium", "mg", 1300.0, 0),
        NutrientSpec("chloride_g", "Chloride", "g", 2.3, 1),
        NutrientSpec("total_carbs_g", "Total carbs", "g", 275.0, 1),
        NutrientSpec("cholesterol_mg", "Cholesterol", "mg", 300.0, 0, isUpperLimit = true),
        NutrientSpec("chromium_mcg", "Chromium", "mcg", 35.0, 0),
        NutrientSpec("copper_mg", "Copper", "mg", 0.9, 1),
        NutrientSpec("dietary_fiber_g", "Dietary fiber", "g", 30.0, 1),
        NutrientSpec("folic_acid_mcg", "Folic acid", "mcg", 400.0, 0),
        NutrientSpec("iodine_mcg", "Iodine", "mcg", 150.0, 0),
        NutrientSpec("iron_mg", "Iron", "mg", 8.0, 1),
        NutrientSpec("magnesium_mg", "Magnesium", "mg", 420.0, 0),
        NutrientSpec("manganese_mg", "Manganese", "mg", 2.3, 1),
        NutrientSpec("molybdenum_mcg", "Molybdenum", "mcg", 45.0, 0),
        NutrientSpec("niacin_mg", "Niacin", "mg", 16.0, 0),
        NutrientSpec("pantothenic_acid_mg", "Pantothenic acid", "mg", 5.0, 1),
        NutrientSpec("phosphorus_mg", "Phosphorus", "mg", 700.0, 0),
        NutrientSpec("potassium_mg", "Potassium", "mg", 3400.0, 0),
        NutrientSpec("protein_g", "Protein", "g", 150.0, 1),
        NutrientSpec("riboflavin_mg", "Riboflavin", "mg", 1.3, 1),
        NutrientSpec("saturated_fat_g", "Saturated fat", "g", 20.0, 1, isUpperLimit = true),
        NutrientSpec("selenium_mcg", "Selenium", "mcg", 55.0, 0),
        NutrientSpec("sodium_mg", "Sodium", "mg", 2300.0, 0, isUpperLimit = true),
        NutrientSpec("sugar_g", "Sugar", "g", 50.0, 0, isUpperLimit = true),
        NutrientSpec("thiamin_mg", "Thiamine", "mg", 1.2, 1),
        NutrientSpec("total_fat_g", "Total fat", "g", 78.0, 1),
        NutrientSpec("vitamin_a_mcg", "Vitamin A", "mcg", 900.0, 0),
        NutrientSpec("vitamin_b6_mg", "Vitamin B6", "mg", 1.3, 1),
        NutrientSpec("vitamin_b12_mcg", "Vitamin B12", "mcg", 2.4, 1),
        NutrientSpec("vitamin_c_mg", "Vitamin C", "mg", 90.0, 0),
        NutrientSpec("vitamin_d_mcg", "Vitamin D", "mcg", 15.0, 0),
        NutrientSpec("vitamin_e_mg", "Vitamin E", "mg", 15.0, 0),
        NutrientSpec("vitamin_k_mcg", "Vitamin K", "mcg", 120.0, 0),
        NutrientSpec("zinc_mg", "Zinc", "mg", 11.0, 1),
    )

    /**
     * Build the Full nutrients table for a list of [FoodEntry] rows (typically today's meals).
     * Nutrients not present in any entry stay `amount = null` so the UI renders `—` rather than `0`.
     */
    fun fullNutrients(entries: List<FoodEntry>): List<FullNutrientRow> {
        val totals = HashMap<String, Double>()
        fun add(key: String, value: Double?) {
            if (value != null && value.isFinite() && value >= 0.0) {
                totals[key] = (totals[key] ?: 0.0) + value
            }
        }
        for (e in entries) {
            add("total_carbs_g", e.carbsG)
            add("protein_g", e.proteinG)
            add("total_fat_g", e.fatG)
            add("dietary_fiber_g", e.fibreG)
            add("sugar_g", e.sugarG)
            add("sodium_mg", e.sodiumMg)
            add("caffeine_mg", e.caffeineMg)
            for ((k, v) in NutritionImporter.decodeMicronutrients(e.micronutrientsJson)) {
                // Avoid double-adding keys already summed from direct columns above.
                if (k == "dietary_fiber_g" && e.fibreG != null) continue
                if (k == "sugar_g" && e.sugarG != null) continue
                if (k == "sodium_mg" && e.sodiumMg != null) continue
                if (k == "caffeine_mg" && e.caffeineMg != null) continue
                add(k, v)
            }
        }
        return NUTRIENT_SPECS.map { spec ->
            val value = totals[spec.key]
            val pct = value?.let { if (spec.dailyRef > 0.0) ((it / spec.dailyRef) * 100.0).roundToInt() else null }
            FullNutrientRow(
                key = spec.key,
                name = spec.name,
                unit = spec.unit,
                amount = value,
                dailyReference = spec.dailyRef,
                decimals = spec.decimals,
                pctOfDaily = pct,
                isUpperLimit = spec.isUpperLimit,
            )
        }
    }

    /**
     * Compare next-morning Charge/Recovery on nights with vs without [tagName] (default `"Late meal"`).
     * Requires at least 3 tagged nights, 3 untagged nights, and 14 total paired nights.
     */
    fun foodMeetsRecovery(
        journal: List<JournalEntry>,
        dailyMetrics: List<DailyMetric>,
        tagName: String = "Late meal",
    ): FoodMeetsRecoverySummary? {
        val chargeByDay = dailyMetrics.mapNotNull { d ->
            d.recovery?.takeIf { it.isFinite() && it > 0.0 }?.let { d.day to it }
        }.toMap()
        if (chargeByDay.isEmpty()) return null

        val withTag = ArrayList<Double>()
        val withoutTag = ArrayList<Double>()
        val tagRows = journal.filter { it.question.equals(tagName, ignoreCase = true) }
        for (entry in tagRows) {
            val nextDay = runCatching { LocalDate.parse(entry.day).plusDays(1).toString() }.getOrNull() ?: continue
            val nextCharge = chargeByDay[nextDay] ?: continue
            if (entry.answeredYes) withTag.add(nextCharge) else withoutTag.add(nextCharge)
        }
        val total = withTag.size + withoutTag.size
        if (total < 14 || withTag.size < 3 || withoutTag.size < 3) return null

        val withMean = withTag.average().roundToInt()
        val withoutMean = withoutTag.average().roundToInt()
        return FoodMeetsRecoverySummary(
            tagName = tagName,
            totalNights = total,
            withTagMeanCharge = withMean,
            withTagNights = withTag.size,
            withoutTagMeanCharge = withoutMean,
            withoutTagNights = withoutTag.size,
            deltaCharge = withMean - withoutMean,
        )
    }

    // MARK: - Formatting helpers (D2-02: metric default, consistent with Units.kt & HydrationScreen)

    fun formatKcal(kcal: Double): String {
        val nf = NumberFormat.getIntegerInstance(Locale.UK)
        return nf.format(kcal.roundToInt())
    }

    fun formatGrams(grams: Double, decimals: Int = 0): String =
        if (decimals == 0) "${grams.roundToInt()} g"
        else String.format(Locale.US, "%.${decimals}f g", grams)

    fun formatNutrientQuantity(row: FullNutrientRow): String {
        val v = row.amount ?: return "—"
        val num = if (row.decimals == 0) {
            NumberFormat.getIntegerInstance(Locale.UK).format(v.roundToInt())
        } else {
            String.format(Locale.US, "%.${row.decimals}f", v)
        }
        return "$num ${row.unit}"
    }

    /**
     * Format water volume consistently with `HydrationScreen` (mL / L for metric; fl oz when imperial).
     * Ridge-S4 DoD specifies water in mL matching Hydration; metric shows `mL` (or `L` for compact card).
     */
    fun formatWaterMl(ml: Double, system: UnitSystem = UnitSystem.METRIC): String = when (system) {
        UnitSystem.METRIC -> "${ml.roundToInt()} mL"
        UnitSystem.IMPERIAL -> "${(ml / 29.5735).roundToInt()} fl oz"
    }

    fun formatWaterCompact(ml: Double, system: UnitSystem = UnitSystem.METRIC): String = when (system) {
        UnitSystem.METRIC -> if (ml >= 1000.0) String.format(Locale.US, "%.1f L", ml / 1000.0) else "${ml.roundToInt()} mL"
        UnitSystem.IMPERIAL -> "${(ml / 29.5735).roundToInt()} fl oz"
    }

    /** Human-readable meal type label for a Health Connect `MealType` int. */
    fun mealTypeLabel(mealType: Int): String = when (mealType) {
        1 -> "Breakfast"
        2 -> "Lunch"
        3 -> "Dinner"
        4 -> "Snack"
        else -> "Meal"
    }

    /** Friendly app display name for common Health Connect food logging packages and CSV imports. */
    fun sourceAppLabel(packageName: String): String = when (packageName) {
        com.noop.ingest.NutritionCsvImporter.SOURCE_ID -> "Nutrition CSV"
        "com.cronometer.android.gold", "com.cronometer.android" -> "Cronometer"
        "com.sbs.train" -> "MacroFactor"
        "com.myfitnesspal.android" -> "MyFitnessPal"
        "com.loseit.android" -> "Lose It!"
        "com.fatsecret.android" -> "FatSecret"
        "com.yazio.android" -> "YAZIO"
        "com.sec.android.app.shealth" -> "Samsung Health"
        "com.fitbit.FitbitMobile" -> "Fitbit"
        else -> if (packageName.isBlank()) "Health Connect" else "Health Connect"
    }

    /** Round an energy gap to the nearest 10 kcal for calm copy (matching `Food.dc.html`). */
    fun roundedGapKcal(gapKcal: Double): Int = ((abs(gapKcal) / 10.0).roundToInt() * 10)
}
