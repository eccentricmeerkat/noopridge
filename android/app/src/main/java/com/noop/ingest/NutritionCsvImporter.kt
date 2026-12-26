package com.noop.ingest

import android.content.Context
import android.net.Uri
import com.noop.data.FoodDay
import com.noop.data.FoodEntry
import com.noop.data.ImportSummary
import com.noop.data.MetricSeriesRow
import com.noop.data.WhoopRepository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Imports a nutrition CSV (daily calories / macros / body weight) into the local Room store.
 *
 * Writes both:
 *   1. Long-format `metricSeries` rows (identical to the macOS Swift lane):
 *        source (deviceId) : "nutrition-csv"
 *        keys              : calories_in (kcal), protein_g, carbs_g, fat_g, weight (kg)
 *   2. Daily `foodDay` and `foodEntry` rows (sourcePackage = "nutrition-csv") so the Food page
 *      and Today food / protein / sugar / sodium widgets immediately update.
 *
 * Per-day precedence rule (RS-13 #1): when a calendar day already has Health Connect food data,
 * Health Connect wins — the CSV day is skipped and existing Health Connect rows are untouched.
 *
 * Three header shapes are recognised explicitly (after [HeaderNorm] normalization):
 *
 *   1. NOOP native      — `date, calories_in, protein_g, carbs_g, fat_g, weight`
 *   2. MyFitnessPal     — `Date, Meal, Calories, Protein (g), Carbohydrates (g), Fat (g)`
 *                          (per-meal rows; intake values are SUMMED per day)
 *   3. Cronometer daily — `Date, Completed, Energy (kcal), Protein (g), Carbs (g), Fat (g)`
 *
 * plus a tolerant fallback: any CSV with a recognisable date column and at least one column
 * whose normalized header *contains* calorie/energy, protein, carb, fat, fibre, sugar, sodium,
 * caffeine or weight imports too. "Saturated/trans/poly/mono/body fat" are never mistaken for
 * total fat, and "burned"/"goal" energy columns are never mistaken for intake. A weight column
 * whose header says lb/lbs is converted to kilograms so the stored `weight` key is always kg.
 *
 * The whole pipeline is tolerant: rows without a parsable date are skipped, blank cells
 * contribute nothing, duplicate-day intake rows (meal logs) sum, and the last weight of a
 * day wins. Parsing is pure ([parse], [parseFood]) so it is JVM unit-testable.
 */
object NutritionCsvImporter {

    /** Room deviceId / FoodEntry sourcePackage for everything this importer writes. */
    const val SOURCE_ID = "nutrition-csv"

    private const val SOURCE_LABEL = "Nutrition"

    /** metricSeries keys — identical to the Swift lane. */
    internal const val KEY_CALORIES_IN = "calories_in"
    internal const val KEY_PROTEIN_G = "protein_g"
    internal const val KEY_CARBS_G = "carbs_g"
    internal const val KEY_FAT_G = "fat_g"
    internal const val KEY_WEIGHT = "weight"

    /** Pounds → kilograms (exact avoirdupois definition). */
    internal const val LB_TO_KG = 0.45359237

    /** Input ceiling — a nutrition CSV is tiny; 64 MB is already absurdly generous. */
    private const val MAX_BYTES = 64L shl 20

    /** True when [foodDay] was populated solely by a Nutrition CSV import (not Health Connect). */
    fun isCsvOwned(foodDay: FoodDay): Boolean = foodDay.sourcePackages == SOURCE_ID

    /** Parsed food entries and per-day summaries produced from a nutrition CSV table. */
    internal data class ParsedFood(
        val entries: List<FoodEntry>,
        val days: List<FoodDay>,
    )

    /**
     * Public entry point the UI calls. Reads the SAF [uri] via the content resolver,
     * parses it with the shared tolerant [CsvTable], upserts long-format and food rows through
     * [repo] under [deviceId] (defaults to "nutrition-csv") and returns an [ImportSummary].
     */
    suspend fun importCsv(
        context: Context,
        uri: Uri,
        repo: WhoopRepository,
        deviceId: String = SOURCE_ID,
    ): ImportSummary {
        val bytes: ByteArray = try {
            context.contentResolver.openInputStream(uri)?.use { it.readCapped(MAX_BYTES) }
                ?: throw IllegalStateException("Could not open input stream for $uri")
        } catch (e: Exception) {
            return ImportSummary.failure(SOURCE_LABEL, "Could not read CSV: ${e.message ?: "unknown error"}")
        }

        val table = CsvTable.fromData(bytes)
        return importTable(table, repo, deviceId)
    }

    /**
     * Core import logic operating on an already-parsed [CsvTable] so it can be exercised directly
     * against an in-memory Room [WhoopRepository] in unit tests.
     *
     * Enforces per-day Health Connect precedence: any calendar day that already has a non-CSV
     * [FoodDay] in [repo] is preserved untouched and reported as skipped.
     */
    internal suspend fun importTable(
        table: CsvTable,
        repo: WhoopRepository,
        deviceId: String = SOURCE_ID,
        zone: ZoneId = ZoneId.systemDefault(),
        nowSec: Long = System.currentTimeMillis() / 1000L,
    ): ImportSummary {
        if (table.rows.isEmpty()) {
            return ImportSummary.failure(SOURCE_LABEL, "CSV contained no data rows.")
        }
        if (resolveColumns(table.normalizedHeaders) == null) {
            return ImportSummary.failure(
                SOURCE_LABEL,
                "Couldn't recognise the columns - expected a date column plus any of " +
                    "calories / protein / carbs / fat / weight.",
            )
        }

        val metricRows = parse(table, deviceId)
        val parsedFood = parseFood(table, zone = zone, nowSec = nowSec)
        if (metricRows.isEmpty() && parsedFood.days.isEmpty()) {
            return ImportSummary.failure(
                SOURCE_LABEL,
                "No usable nutrition rows (check the date column format).",
            )
        }

        val hcOwnedDays: Set<String> = if (parsedFood.days.isNotEmpty()) {
            val minDay = parsedFood.days.minOf { it.day }
            val maxDay = parsedFood.days.maxOf { it.day }
            repo.foodDaysInRange(minDay, maxDay)
                .filter { !isCsvOwned(it) }
                .mapTo(HashSet()) { it.day }
        } else {
            emptySet()
        }

        val foodDaysToImport = parsedFood.days.filter { it.day !in hcOwnedDays }
        val foodEntriesToImport = parsedFood.entries.filter { it.day !in hcOwnedDays }
        val skippedHcDays = parsedFood.days.size - foodDaysToImport.size
        val metricRowsToImport = metricRows.filter { it.key == KEY_WEIGHT || it.day !in hcOwnedDays }

        if (metricRowsToImport.isNotEmpty()) {
            repo.upsertDevice(deviceId, name = "Nutrition CSV")
            repo.upsertMetricSeries(metricRowsToImport)
        }
        if (foodDaysToImport.isNotEmpty()) {
            repo.upsertCsvFoodDays(
                daysToReplace = foodDaysToImport.map { it.day },
                sourcePackage = SOURCE_ID,
                entries = foodEntriesToImport,
                days = foodDaysToImport,
            )
        }

        val counts = LinkedHashMap<String, Int>()
        if (metricRowsToImport.isNotEmpty()) counts["metricSeries"] = metricRowsToImport.size
        if (foodDaysToImport.isNotEmpty()) counts["foodDay"] = foodDaysToImport.size
        if (foodEntriesToImport.isNotEmpty()) counts["foodEntry"] = foodEntriesToImport.size

        val importedDays = (metricRowsToImport.map { it.day } + foodDaysToImport.map { it.day }).toHashSet()
        val firstDay = importedDays.minOrNull()
        val lastDay = importedDays.maxOrNull()
        val rangeSuffix = if (firstDay != null && lastDay != null) " ($firstDay → $lastDay)" else ""
        fun dayWord(n: Int) = if (n == 1) "day" else "days"

        val message = when {
            parsedFood.days.isNotEmpty() && foodDaysToImport.isNotEmpty() && skippedHcDays > 0 ->
                "Imported ${foodDaysToImport.size} nutrition ${dayWord(foodDaysToImport.size)}$rangeSuffix; " +
                    "skipped $skippedHcDays ${dayWord(skippedHcDays)} already in Health Connect."
            parsedFood.days.isNotEmpty() && foodDaysToImport.isNotEmpty() ->
                "Imported ${foodDaysToImport.size} nutrition ${dayWord(foodDaysToImport.size)}$rangeSuffix."
            parsedFood.days.isNotEmpty() && skippedHcDays > 0 ->
                "Skipped $skippedHcDays nutrition ${dayWord(skippedHcDays)} already in Health Connect."
            else ->
                "Imported ${metricRowsToImport.size} nutrition values across ${importedDays.size} " +
                    "${dayWord(importedDays.size)}$rangeSuffix."
        }

        return ImportSummary(
            source = SOURCE_LABEL,
            counts = counts,
            firstDay = firstDay,
            lastDay = lastDay,
            message = message,
        )
    }

    // MARK: - Column resolution (3 explicit shapes + tolerant fallback)

    /** Which normalized header feeds which metric key. Null = column absent. */
    internal data class NutritionColumns(
        val date: String,
        val calories: String?,
        val protein: String?,
        val carbs: String?,
        val fat: String?,
        val weight: String?,
        /** True when the weight header declares pounds — values convert to kg on import. */
        val weightIsPounds: Boolean,
        val meal: String? = null,
        val fibre: String? = null,
        val sugar: String? = null,
        val sodium: String? = null,
        /** True when the sodium header declares grams rather than milligrams. */
        val sodiumIsGrams: Boolean = false,
        val caffeine: String? = null,
        val saturatedFat: String? = null,
    )

    /**
     * Resolve which columns carry which metric. Exact (alias) matches are tried first so the
     * three known shapes bind deterministically; substring fallbacks then catch everything else.
     * Returns null when there is no date column or no value column at all.
     */
    internal fun resolveColumns(normalizedHeaders: List<String>): NutritionColumns? {
        val headers = normalizedHeaders.filter { it.isNotEmpty() }
        val set = headers.toHashSet()
        fun exact(vararg names: String): String? = names.firstOrNull { it in set }
        fun fallback(predicate: (String) -> Boolean): String? = headers.firstOrNull(predicate)

        val date = exact("date", "day", "log_date", "entry_date", "logged_date")
            ?: fallback { "date" in it }
            ?: fallback { it == "time" || "timestamp" in it }
            ?: return null

        val meal = exact("meal", "meal_name", "meal_type")

        // Intake energy. Never bind "burned"/"goal" columns (e.g. "Energy burned (cal)").
        val calories = exact(
            "calories_in", "calories", "energy_kcal", "calories_kcal", "energy",
            "calories_consumed", "kcal",
        ) ?: fallback {
            ("calorie" in it || "energy" in it || "kcal" in it) && "burn" !in it && "goal" !in it
        }

        val protein = exact("protein_g", "protein")
            ?: fallback { "protein" in it && "goal" !in it }

        val carbs = exact(
            "carbs_g", "carbohydrates_g", "carbs", "carbohydrates", "net_carbs_g",
            "net_carbs", "total_carbohydrate_g",
        ) ?: fallback { "carb" in it && "goal" !in it }

        // Total fat only — saturated/trans/poly/mono splits and body-fat % must not bind here.
        val fat = exact("fat_g", "fat", "total_fat_g", "fats_g")
            ?: fallback {
                "fat" in it && "saturated" !in it && "trans" !in it && "poly" !in it &&
                    "mono" !in it && "body" !in it && "goal" !in it
            }

        val fibre = exact("fiber_g", "fibre_g", "dietary_fiber_g", "dietary_fibre_g", "fiber", "fibre")
            ?: fallback { ("fiber" in it || "fibre" in it) && "goal" !in it }

        val sugar = exact("sugar_g", "sugars_g", "sugar", "sugars")
            ?: fallback { "sugar" in it && "goal" !in it }

        val sodium = exact("sodium_mg", "sodium", "sodium_g")
            ?: fallback { "sodium" in it && "goal" !in it }
        val sodiumIsGrams = sodium != null &&
            (sodium.endsWith("_g") || "_grams" in sodium) && !sodium.endsWith("_mg")

        val caffeine = exact("caffeine_mg", "caffeine")
            ?: fallback { "caffeine" in it && "goal" !in it }

        val saturatedFat = exact("saturated_fat_g", "saturated_fat", "sat_fat_g")
            ?: fallback { "saturated" in it && "fat" in it && "goal" !in it }

        val weight = exact(
            "weight", "weight_kg", "body_weight", "bodyweight", "body_weight_kg",
            "weight_lb", "weight_lbs", "body_mass", "body_mass_kg",
        ) ?: fallback { "weight" in it && "goal" !in it }
        val weightIsPounds = weight != null &&
            (weight.endsWith("_lb") || weight.endsWith("_lbs") || "_lb_" in weight || "pound" in weight)

        if (calories == null && protein == null && carbs == null && fat == null &&
            fibre == null && sugar == null && sodium == null && caffeine == null &&
            saturatedFat == null && weight == null
        ) {
            return null
        }
        return NutritionColumns(
            date = date,
            calories = calories,
            protein = protein,
            carbs = carbs,
            fat = fat,
            weight = weight,
            weightIsPounds = weightIsPounds,
            meal = meal,
            fibre = fibre,
            sugar = sugar,
            sodium = sodium,
            sodiumIsGrams = sodiumIsGrams,
            caffeine = caffeine,
            saturatedFat = saturatedFat,
        )
    }

    // MARK: - Pure row parsing (JVM unit-testable)

    private class DayAcc {
        var calories: Double? = null
        var protein: Double? = null
        var carbs: Double? = null
        var fat: Double? = null
        var weight: Double? = null
    }

    /**
     * CSV table → long-format metricSeries rows. Intake values SUM across rows that share a
     * day (per-meal exports); weight takes the day's last non-blank value. Rows with no
     * parsable date and blank/negative/non-finite cells are skipped.
     */
    internal fun parse(table: CsvTable, deviceId: String): List<MetricSeriesRow> {
        val cols = resolveColumns(table.normalizedHeaders) ?: return emptyList()

        val byDay = LinkedHashMap<String, DayAcc>()
        for (row in table.rows) {
            val day = parseDay(row.cell(cols.date)) ?: continue
            val acc = byDay.getOrPut(day) { DayAcc() }

            fun intake(header: String?, get: () -> Double?, put: (Double) -> Unit) {
                header ?: return
                val v = row.double(header) ?: return
                if (!v.isFinite() || v < 0) return
                put((get() ?: 0.0) + v)
            }
            intake(cols.calories, { acc.calories }) { acc.calories = it }
            intake(cols.protein, { acc.protein }) { acc.protein = it }
            intake(cols.carbs, { acc.carbs }) { acc.carbs = it }
            intake(cols.fat, { acc.fat }) { acc.fat = it }

            cols.weight?.let { header ->
                val raw = row.double(header)
                if (raw != null && raw.isFinite() && raw > 0) {
                    acc.weight = if (cols.weightIsPounds) raw * LB_TO_KG else raw
                }
            }
        }

        val out = ArrayList<MetricSeriesRow>(byDay.size * 5)
        for ((day, acc) in byDay) {
            fun add(key: String, v: Double?) {
                if (v != null) out.add(MetricSeriesRow(deviceId, day, key, v))
            }
            add(KEY_CALORIES_IN, acc.calories)
            add(KEY_PROTEIN_G, acc.protein)
            add(KEY_CARBS_G, acc.carbs)
            add(KEY_FAT_G, acc.fat)
            add(KEY_WEIGHT, acc.weight)
        }
        return out
    }

    private class FoodDayAcc {
        var calories: Double? = null
        var protein: Double? = null
        var carbs: Double? = null
        var fat: Double? = null
        var fibre: Double? = null
        var sugar: Double? = null
        var sodiumMg: Double? = null
        var caffeineMg: Double? = null
        var saturatedFatG: Double? = null

        fun hasAny(): Boolean =
            calories != null || protein != null || carbs != null || fat != null ||
                fibre != null || sugar != null || sodiumMg != null || caffeineMg != null ||
                saturatedFatG != null
    }

    /**
     * CSV table → [FoodEntry] and [FoodDay] rows tagged with [SOURCE_ID] ("nutrition-csv").
     * Per-meal exports (rows with a non-blank meal column) become individual meal entries;
     * daily summary exports aggregate duplicate rows per day into a single "Daily total" entry.
     * Weight-only rows with no nutrition values are skipped.
     */
    internal fun parseFood(
        table: CsvTable,
        zone: ZoneId = ZoneId.systemDefault(),
        nowSec: Long = System.currentTimeMillis() / 1000L,
    ): ParsedFood {
        val cols = resolveColumns(table.normalizedHeaders) ?: return ParsedFood(emptyList(), emptyList())

        val entries = ArrayList<FoodEntry>()
        val perDayIndex = HashMap<String, Int>()
        val dailyTotals = LinkedHashMap<String, FoodDayAcc>()

        for (row in table.rows) {
            val day = parseDay(row.cell(cols.date)) ?: continue
            fun nonNegative(header: String?): Double? {
                header ?: return null
                val v = row.double(header) ?: return null
                return if (v.isFinite() && v >= 0.0) v else null
            }
            val cal = nonNegative(cols.calories)
            val pro = nonNegative(cols.protein)
            val carb = nonNegative(cols.carbs)
            val fat = nonNegative(cols.fat)
            val fibre = nonNegative(cols.fibre)
            val sugar = nonNegative(cols.sugar)
            val sodium = nonNegative(cols.sodium)?.let { if (cols.sodiumIsGrams) it * 1000.0 else it }
            val caffeine = nonNegative(cols.caffeine)
            val satFat = nonNegative(cols.saturatedFat)

            if (cal == null && pro == null && carb == null && fat == null &&
                fibre == null && sugar == null && sodium == null && caffeine == null && satFat == null
            ) {
                continue
            }

            val mealName = cols.meal?.let { row.cell(it)?.trim()?.takeIf(String::isNotEmpty) }
            if (mealName != null) {
                val idx = perDayIndex.getOrDefault(day, 0)
                perDayIndex[day] = idx + 1
                val mealType = mealTypeFromName(mealName)
                val ts = mealTimestampSec(day, mealType, idx, zone)
                val micros = if (satFat != null && satFat > 0.0) {
                    NutritionImporter.encodeMicronutrients(mapOf("saturated_fat_g" to satFat))
                } else {
                    null
                }
                entries.add(
                    FoodEntry(
                        hcRecordId = "$SOURCE_ID:$day:$idx",
                        day = day,
                        startTs = ts,
                        endTs = ts,
                        mealType = mealType,
                        name = mealName,
                        energyKcal = cal,
                        proteinG = pro,
                        carbsG = carb,
                        fatG = fat,
                        fibreG = fibre,
                        sugarG = sugar,
                        sodiumMg = sodium,
                        caffeineMg = caffeine,
                        micronutrientsJson = micros,
                        sourcePackage = SOURCE_ID,
                        updatedAt = nowSec,
                    ),
                )
            } else {
                val acc = dailyTotals.getOrPut(day) { FoodDayAcc() }
                fun add(cur: Double?, v: Double?): Double? = if (v == null) cur else (cur ?: 0.0) + v
                acc.calories = add(acc.calories, cal)
                acc.protein = add(acc.protein, pro)
                acc.carbs = add(acc.carbs, carb)
                acc.fat = add(acc.fat, fat)
                acc.fibre = add(acc.fibre, fibre)
                acc.sugar = add(acc.sugar, sugar)
                acc.sodiumMg = add(acc.sodiumMg, sodium)
                acc.caffeineMg = add(acc.caffeineMg, caffeine)
                acc.saturatedFatG = add(acc.saturatedFatG, satFat)
            }
        }

        for ((day, acc) in dailyTotals) {
            if (!acc.hasAny()) continue
            val idx = perDayIndex.getOrDefault(day, 0)
            perDayIndex[day] = idx + 1
            val ts = mealTimestampSec(day, mealType = 0, index = idx, zone = zone)
            val micros = acc.saturatedFatG?.takeIf { it > 0.0 }?.let {
                NutritionImporter.encodeMicronutrients(mapOf("saturated_fat_g" to it))
            }
            entries.add(
                FoodEntry(
                    hcRecordId = "$SOURCE_ID:$day:$idx",
                    day = day,
                    startTs = ts,
                    endTs = ts,
                    mealType = 0,
                    name = "Daily total",
                    energyKcal = acc.calories,
                    proteinG = acc.protein,
                    carbsG = acc.carbs,
                    fatG = acc.fat,
                    fibreG = acc.fibre,
                    sugarG = acc.sugar,
                    sodiumMg = acc.sodiumMg,
                    caffeineMg = acc.caffeineMg,
                    micronutrientsJson = micros,
                    sourcePackage = SOURCE_ID,
                    updatedAt = nowSec,
                ),
            )
        }

        val days = NutritionImporter.aggregateDays(entries, updatedAt = nowSec)
        return ParsedFood(entries = entries, days = days)
    }

    private fun mealTypeFromName(name: String): Int {
        val norm = name.lowercase()
        return when {
            "breakfast" in norm -> 1
            "lunch" in norm -> 2
            "dinner" in norm || "supper" in norm -> 3
            "snack" in norm -> 4
            else -> 0
        }
    }

    private fun mealTimestampSec(day: String, mealType: Int, index: Int, zone: ZoneId): Long {
        val date = LocalDate.parse(day)
        val hour = when (mealType) {
            1 -> 8
            2 -> 13
            3 -> 19
            4 -> 16
            else -> 12
        }
        return date.atTime(hour, 0).atZone(zone).toEpochSecond() + index.toLong()
    }

    // MARK: - Day parsing

    private val ISO_PREFIX = Regex("""^(\d{4})[-/](\d{1,2})[-/](\d{1,2})""")
    private val DMY_OR_MDY = Regex("""^(\d{1,2})[./-](\d{1,2})[./-](\d{4})""")

    /**
     * Parse a nutrition CSV date cell into "YYYY-MM-DD".
     *
     *   - "2026-06-01", "2026/6/1", "2026-06-01 08:30" → ISO prefix wins.
     *   - "06/02/2026" → month-first (US convention — MyFitnessPal et al), unless the first
     *     number is > 12 ("13/02/2026"), which forces day-first.
     *   - Full ISO-8601 datetimes (with Z / offsets) fall through to [WhoopTime] at UTC.
     */
    internal fun parseDay(raw: String?): String? {
        val s = raw?.trim() ?: return null
        if (s.isEmpty()) return null

        ISO_PREFIX.find(s)?.let { m ->
            val (y, mo, d) = m.destructured
            return validDay(y.toInt(), mo.toInt(), d.toInt())
        }
        DMY_OR_MDY.find(s)?.let { m ->
            val a = m.groupValues[1].toInt()
            val b = m.groupValues[2].toInt()
            val y = m.groupValues[3].toInt()
            // a > 12 can only be a day; otherwise default to US month-first.
            val (month, dayOfMonth) = if (a > 12) b to a else a to b
            return validDay(y, month, dayOfMonth)
        }
        WhoopTime.parseEpochSeconds(s, 0)?.let {
            return Instant.ofEpochSecond(it).atOffset(ZoneOffset.UTC).toLocalDate().toString()
        }
        return null
    }

    /** "YYYY-MM-DD" if the components form a real calendar date, else null. */
    private fun validDay(year: Int, month: Int, dayOfMonth: Int): String? = try {
        LocalDate.of(year, month, dayOfMonth).toString()
    } catch (_: Exception) {
        null
    }
}

// MARK: - Stream helper (file-private; WhoopCsvImporter's twin is not visible here)

