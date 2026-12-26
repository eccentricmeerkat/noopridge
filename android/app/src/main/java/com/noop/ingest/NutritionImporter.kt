package com.noop.ingest

import androidx.health.connect.client.records.NutritionRecord
import com.noop.data.FoodDay
import com.noop.data.FoodEntry
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.abs

/**
 * Pure, JVM-testable nutrition import, de-duplication, and daily aggregation pipeline
 * (Ridge-S4 / R2-S4-03).
 *
 * Health Connect is the sole food source in Ridge. De-duplication follows three deterministic stages:
 *  1. By `metadata.id` ([RawNutritionRecord.hcRecordId]) when non-blank (latest `updatedAt` wins).
 *  2. By `(sourcePackage, startTs, endTs)` (same app writing the exact same time window).
 *  3. Cross-app same-meal guard: when two different apps write overlapping/matching meals within
 *     [CROSS_APP_TIME_TOLERANCE_SEC] with matching energy (within [CROSS_APP_ENERGY_TOLERANCE_KCAL]),
 *     keep the richer record (more populated nutrient fields, then deterministic package tie-break)
 *     so a meal synced between two logging apps is never double-counted.
 */
object NutritionImporter {

    /** Maximum start/end difference (seconds) for two records from different apps to be considered the same meal. */
    internal const val CROSS_APP_TIME_TOLERANCE_SEC = 60L

    /** Maximum energy difference (kcal) for two cross-app records at the same time to be considered duplicates. */
    internal const val CROSS_APP_ENERGY_TOLERANCE_KCAL = 5.0

    /** Below this energy two differently-named items are never treated as one meal across apps. */
    internal const val TINY_ITEM_KCAL = 25.0

    /**
     * RS-11g (C8.7): the end of the nutrition read window: the start of tomorrow, not "now". Logging apps stamp a meal with a fixed
     * slot time (breakfast 10:00, lunch 10:00), so a read that stopped at the current moment left out anything logged for a later
     * time today, and that meal never arrived until a later pull.
     */
    fun readWindowEnd(today: java.time.LocalDate, zone: ZoneId): java.time.Instant =
        today.plusDays(1).atStartOfDay(zone).toInstant()

    /** What the last foreground pull found, for the refresh button's message. Read only; never persisted. */
    @Volatile var lastPull: PullStats = PullStats(0, 0, 0)

    /** [recordsRead] raw Health Connect records, [mealsKept] after merging true duplicates, [failed] records that could not be read. */
    data class PullStats(val recordsRead: Int, val mealsKept: Int, val failed: Int)

    /** Health Connect nutrition import window (days), covering D / W / M / 3M / Y views. */
    const val NUTRITION_WINDOW_DAYS = 365L

    /**
     * SDK-independent representation of a Health Connect [NutritionRecord] so all de-duplication,
     * time-zone bucketing, and aggregation logic is unit-testable on the plain JVM.
     */
    data class RawNutritionRecord(
        val hcRecordId: String,
        val sourcePackage: String,
        val startTs: Long,
        val endTs: Long,
        val startZoneOffsetSec: Int? = null,
        val mealType: Int = 0,
        val name: String? = null,
        val energyKcal: Double? = null,
        val proteinG: Double? = null,
        val carbsG: Double? = null,
        val fatG: Double? = null,
        val fibreG: Double? = null,
        val sugarG: Double? = null,
        val sodiumMg: Double? = null,
        val caffeineMg: Double? = null,
        val micronutrients: Map<String, Double> = emptyMap(),
        val updatedAt: Long = 0L,
    )

    /** Map a real Health Connect [NutritionRecord] into a [RawNutritionRecord]. */
    fun fromHealthConnect(record: NutritionRecord, fallbackUpdatedAt: Long = System.currentTimeMillis() / 1000L): RawNutritionRecord {
        val micros = LinkedHashMap<String, Double>()
        fun putIfPositive(key: String, value: Double?) {
            if (value != null && value.isFinite() && value > 0.0) micros[key] = value
        }
        putIfPositive("biotin_mcg", record.biotin?.inMicrograms)
        putIfPositive("caffeine_mg", record.caffeine?.inMilligrams)
        putIfPositive("calcium_mg", record.calcium?.inMilligrams)
        putIfPositive("chloride_g", record.chloride?.inGrams)
        putIfPositive("cholesterol_mg", record.cholesterol?.inMilligrams)
        putIfPositive("chromium_mcg", record.chromium?.inMicrograms)
        putIfPositive("copper_mg", record.copper?.inMilligrams)
        putIfPositive("dietary_fiber_g", record.dietaryFiber?.inGrams)
        putIfPositive("folic_acid_mcg", record.folicAcid?.inMicrograms)
        putIfPositive("iodine_mcg", record.iodine?.inMicrograms)
        putIfPositive("iron_mg", record.iron?.inMilligrams)
        putIfPositive("magnesium_mg", record.magnesium?.inMilligrams)
        putIfPositive("manganese_mg", record.manganese?.inMilligrams)
        putIfPositive("molybdenum_mcg", record.molybdenum?.inMicrograms)
        putIfPositive("niacin_mg", record.niacin?.inMilligrams)
        putIfPositive("pantothenic_acid_mg", record.pantothenicAcid?.inMilligrams)
        putIfPositive("phosphorus_mg", record.phosphorus?.inMilligrams)
        putIfPositive("potassium_mg", record.potassium?.inMilligrams)
        putIfPositive("riboflavin_mg", record.riboflavin?.inMilligrams)
        putIfPositive("saturated_fat_g", record.saturatedFat?.inGrams)
        putIfPositive("selenium_mcg", record.selenium?.inMicrograms)
        putIfPositive("sodium_mg", record.sodium?.inMilligrams)
        putIfPositive("sugar_g", record.sugar?.inGrams)
        putIfPositive("thiamin_mg", record.thiamin?.inMilligrams)
        putIfPositive("vitamin_a_mcg", record.vitaminA?.inMicrograms)
        putIfPositive("vitamin_b6_mg", record.vitaminB6?.inMilligrams)
        putIfPositive("vitamin_b12_mcg", record.vitaminB12?.inMicrograms)
        putIfPositive("vitamin_c_mg", record.vitaminC?.inMilligrams)
        putIfPositive("vitamin_d_mcg", record.vitaminD?.inMicrograms)
        putIfPositive("vitamin_e_mg", record.vitaminE?.inMilligrams)
        putIfPositive("vitamin_k_mcg", record.vitaminK?.inMicrograms)
        putIfPositive("zinc_mg", record.zinc?.inMilligrams)

        val updatedSec = record.metadata.lastModifiedTime.epochSecond.takeIf { it > 0L } ?: fallbackUpdatedAt
        return RawNutritionRecord(
            hcRecordId = record.metadata.id,
            sourcePackage = record.metadata.dataOrigin.packageName,
            startTs = record.startTime.epochSecond,
            endTs = record.endTime.epochSecond,
            startZoneOffsetSec = record.startZoneOffset?.totalSeconds,
            mealType = record.mealType,
            name = record.name?.trim()?.takeIf { it.isNotEmpty() },
            energyKcal = record.energy?.inKilocalories?.takeIf { it.isFinite() && it >= 0.0 },
            proteinG = record.protein?.inGrams?.takeIf { it.isFinite() && it >= 0.0 },
            carbsG = record.totalCarbohydrate?.inGrams?.takeIf { it.isFinite() && it >= 0.0 },
            fatG = record.totalFat?.inGrams?.takeIf { it.isFinite() && it >= 0.0 },
            fibreG = record.dietaryFiber?.inGrams?.takeIf { it.isFinite() && it >= 0.0 },
            sugarG = record.sugar?.inGrams?.takeIf { it.isFinite() && it >= 0.0 },
            sodiumMg = record.sodium?.inMilligrams?.takeIf { it.isFinite() && it >= 0.0 },
            caffeineMg = record.caffeine?.inMilligrams?.takeIf { it.isFinite() && it >= 0.0 },
            micronutrients = micros,
            updatedAt = updatedSec,
        )
    }

    /**
     * Local calendar day ("yyyy-MM-dd") for a nutrition record.
     * Prefers the record's own [startZoneOffsetSec] (the time zone where the meal was logged) so meals
     * near midnight or recorded while travelling stay on the calendar day the user ate them.
     */
    fun dayKeyFor(startTs: Long, startZoneOffsetSec: Int?, deviceZone: ZoneId = ZoneId.systemDefault()): String {
        val zone: ZoneId = startZoneOffsetSec?.let { ZoneOffset.ofTotalSeconds(it) } ?: deviceZone
        return Instant.ofEpochSecond(startTs).atZone(zone).toLocalDate().toString()
    }

    /**
     * De-duplicate raw nutrition records:
     *  1. By non-blank `hcRecordId` (keeping the richer / newer record).
     *  2. By `(sourcePackage, startTs, endTs, name, energy)` (same app, same interval, same food).
     *  3. Across different apps when two records represent the same meal (overlapping / matching
     *     timestamps within [CROSS_APP_TIME_TOLERANCE_SEC] and matching energy within
     *     [CROSS_APP_ENERGY_TOLERANCE_KCAL]).
     */
    fun deduplicate(records: List<RawNutritionRecord>): List<RawNutritionRecord> {
        if (records.isEmpty()) return emptyList()

        // Stage 1: deduplicate by hcRecordId (when non-blank).
        val byId = LinkedHashMap<String, RawNutritionRecord>()
        val noId = ArrayList<RawNutritionRecord>()
        for (r in records) {
            if (r.hcRecordId.isBlank()) {
                noId.add(r)
            } else {
                val existing = byId[r.hcRecordId]
                if (existing == null || prefers(r, existing)) {
                    byId[r.hcRecordId] = r
                }
            }
        }
        val stage1 = byId.values.toList() + noId

        // Stage 2: deduplicate by (sourcePackage, startTs, endTs).
        // RS-11a: logging apps stamp every item of one meal with the same window (coffee + toast +
        // yoghurt all "08:00-08:00"). The window alone therefore cannot say two records are the same
        // food, and collapsing on it silently dropped the coffee / snacks. Same window now also needs
        // the same name and the same energy (to the kcal) to count as a duplicate.
        data class SourceWindowKey(
            val pkg: String, val startTs: Long, val endTs: Long, val name: String, val kcal: Long?,
        )
        val byWindow = LinkedHashMap<SourceWindowKey, RawNutritionRecord>()
        for (r in stage1) {
            val key = SourceWindowKey(
                r.sourcePackage, r.startTs, r.endTs,
                r.name?.trim()?.lowercase().orEmpty(), r.energyKcal?.let { Math.round(it) },
            )
            val existing = byWindow[key]
            if (existing == null || prefers(r, existing)) {
                byWindow[key] = r
            }
        }
        val stage2 = byWindow.values.sortedWith(
            compareBy<RawNutritionRecord>({ it.startTs }, { it.endTs }, { it.sourcePackage }, { it.hcRecordId }),
        )

        // Stage 3: cross-app duplicate meal protection.
        val kept = ArrayList<RawNutritionRecord>(stage2.size)
        for (candidate in stage2) {
            val dupIndex = kept.indexOfFirst { existing ->
                existing.sourcePackage != candidate.sourcePackage && isCrossAppDuplicate(existing, candidate)
            }
            if (dupIndex < 0) {
                kept.add(candidate)
            } else if (prefers(candidate, kept[dupIndex])) {
                kept[dupIndex] = candidate
            }
        }
        return kept
    }

    /** True when two records from different packages represent the same meal. */
    private fun isCrossAppDuplicate(a: RawNutritionRecord, b: RawNutritionRecord): Boolean {
        val startClose = abs(a.startTs - b.startTs) <= CROSS_APP_TIME_TOLERANCE_SEC
        val endClose = abs(a.endTs - b.endTs) <= CROSS_APP_TIME_TOLERANCE_SEC
        val intervalsOverlap = a.startTs < b.endTs && b.startTs < a.endTs
        if (!(startClose && endClose) && !intervalsOverlap) return false

        // RS-11a: two apps may name one meal differently ("Lunch" vs "Chicken bowl"), so names alone
        // cannot veto a match. But a pair of TINY differently-named items (a 2 kcal coffee next to
        // another app's 3 kcal tea) is two drinks, not one meal: the energy test is meaningless there.
        val na = a.name?.trim()?.lowercase().orEmpty()
        val nb = b.name?.trim()?.lowercase().orEmpty()
        val tiny = (a.energyKcal ?: 0.0) < TINY_ITEM_KCAL && (b.energyKcal ?: 0.0) < TINY_ITEM_KCAL
        if (tiny && na.isNotEmpty() && nb.isNotEmpty() && na != nb) return false

        val ea = a.energyKcal
        val eb = b.energyKcal
        if (ea != null && eb != null) {
            return abs(ea - eb) <= CROSS_APP_ENERGY_TOLERANCE_KCAL
        }
        // If energy is absent on both, require exact mealType match and close timestamps.
        return startClose && endClose && a.mealType != 0 && a.mealType == b.mealType
    }

    /** Deterministic preference when collapsing duplicates: richer nutrient payload wins, then newer timestamp, then package name. */
    private fun prefers(candidate: RawNutritionRecord, existing: RawNutritionRecord): Boolean {
        val cScore = richnessScore(candidate)
        val eScore = richnessScore(existing)
        if (cScore != eScore) return cScore > eScore
        if (candidate.updatedAt != existing.updatedAt) return candidate.updatedAt > existing.updatedAt
        return candidate.sourcePackage < existing.sourcePackage
    }

    private fun richnessScore(r: RawNutritionRecord): Int {
        var score = r.micronutrients.size
        if (r.energyKcal != null) score += 2
        if (r.proteinG != null) score += 1
        if (r.carbsG != null) score += 1
        if (r.fatG != null) score += 1
        if (r.fibreG != null) score += 1
        if (r.sugarG != null) score += 1
        if (r.sodiumMg != null) score += 1
        if (r.caffeineMg != null) score += 1
        if (!r.name.isNullOrBlank()) score += 1
        return score
    }

    /** Convert de-duplicated raw records into Room [FoodEntry] rows, filtered to [fromDay]..[toDay]. */
    fun toFoodEntries(
        records: List<RawNutritionRecord>,
        deviceZone: ZoneId = ZoneId.systemDefault(),
        fromDay: String? = null,
        toDay: String? = null,
        nowSec: Long = System.currentTimeMillis() / 1000L,
    ): List<FoodEntry> {
        val deduped = deduplicate(records)
        return deduped.mapIndexedNotNull { idx, r ->
            val day = dayKeyFor(r.startTs, r.startZoneOffsetSec, deviceZone)
            if (fromDay != null && day < fromDay) return@mapIndexedNotNull null
            if (toDay != null && day > toDay) return@mapIndexedNotNull null
            val stableId = r.hcRecordId.takeIf { it.isNotBlank() }
                ?: "${r.sourcePackage}:${r.startTs}:${r.endTs}:$idx"
            FoodEntry(
                hcRecordId = stableId,
                day = day,
                startTs = r.startTs,
                endTs = r.endTs,
                mealType = r.mealType,
                name = r.name,
                energyKcal = r.energyKcal,
                proteinG = r.proteinG,
                carbsG = r.carbsG,
                fatG = r.fatG,
                fibreG = r.fibreG,
                sugarG = r.sugarG,
                sodiumMg = r.sodiumMg,
                caffeineMg = r.caffeineMg,
                micronutrientsJson = encodeMicronutrients(r.micronutrients),
                sourcePackage = r.sourcePackage,
                updatedAt = r.updatedAt.takeIf { it > 0L } ?: nowSec,
            )
        }
    }

    /** Aggregate [FoodEntry] rows into one [FoodDay] per calendar day present in [entries]. */
    fun aggregateDays(
        entries: List<FoodEntry>,
        updatedAt: Long = System.currentTimeMillis() / 1000L,
    ): List<FoodDay> {
        if (entries.isEmpty()) return emptyList()
        return entries.groupBy { it.day }
            .toSortedMap()
            .map { (day, dayEntries) ->
                val sources = dayEntries.mapNotNull { it.sourcePackage.takeIf(String::isNotBlank) }
                    .distinct()
                    .sorted()
                    .joinToString(",")
                FoodDay(
                    day = day,
                    energyKcal = dayEntries.sumOf { it.energyKcal ?: 0.0 },
                    proteinG = dayEntries.sumOf { it.proteinG ?: 0.0 },
                    carbsG = dayEntries.sumOf { it.carbsG ?: 0.0 },
                    fatG = dayEntries.sumOf { it.fatG ?: 0.0 },
                    fibreG = dayEntries.sumOf { it.fibreG ?: 0.0 },
                    sugarG = dayEntries.sumOf { it.sugarG ?: 0.0 },
                    sodiumMg = dayEntries.sumOf { it.sodiumMg ?: 0.0 },
                    caffeineMg = dayEntries.sumOf { it.caffeineMg ?: 0.0 },
                    mealCount = dayEntries.size,
                    sourcePackages = sources,
                    updatedAt = updatedAt,
                )
            }
    }

    /** Encode a non-empty micronutrient map to compact deterministic JSON, or null when empty. */
    fun encodeMicronutrients(map: Map<String, Double>): String? {
        if (map.isEmpty()) return null
        val obj = JSONObject()
        for (key in map.keys.sorted()) {
            val v = map[key] ?: continue
            if (v.isFinite() && v > 0.0) obj.put(key, v)
        }
        return if (obj.length() == 0) null else obj.toString()
    }

    /** Parse [FoodEntry.micronutrientsJson] back into a map; returns empty on null/malformed JSON. */
    fun decodeMicronutrients(json: String?): Map<String, Double> {
        if (json.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(json)
            val out = LinkedHashMap<String, Double>(obj.length())
            val it = obj.keys()
            while (it.hasNext()) {
                val k = it.next()
                val v = obj.optDouble(k, Double.NaN)
                if (v.isFinite() && v >= 0.0) out[k] = v
            }
            out
        }.getOrDefault(emptyMap())
    }
}
