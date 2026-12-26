package com.noop.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Individual meal / nutrition record imported from Health Connect (Ridge-S4 / R2-S4-02).
 *
 * Health Connect is the sole food source in Ridge. Records are de-duplicated by [hcRecordId]
 * (`metadata.id`), then by `(sourcePackage, startTs, endTs)`, and across apps when two apps write
 * the same meal. [micronutrientsJson] carries optional micronutrients (Biotin, Calcium, Chloride,
 * Vitamin D, etc.) as a flat JSON object (`{"biotin_mcg": 14.0, ...}`) to power the Full nutrients
 * sheet without adding 35+ sparse columns.
 */
@Entity(
    tableName = "foodEntry",
    indices = [
        Index(value = ["day"], name = "idx_foodEntry_day"),
    ],
)
data class FoodEntry(
    @PrimaryKey val hcRecordId: String,
    /** Local calendar day ("yyyy-MM-dd") derived from the record's own startZoneOffset when present. */
    val day: String,
    /** Meal start timestamp in UNIX seconds. */
    val startTs: Long,
    /** Meal end timestamp in UNIX seconds. */
    val endTs: Long,
    /** Health Connect MealType int (0=unknown, 1=breakfast, 2=lunch, 3=dinner, 4=snack). */
    val mealType: Int = 0,
    /** Optional meal/food title from the source logging app. */
    val name: String? = null,
    val energyKcal: Double? = null,
    val proteinG: Double? = null,
    val carbsG: Double? = null,
    val fatG: Double? = null,
    val fibreG: Double? = null,
    val sugarG: Double? = null,
    val sodiumMg: Double? = null,
    val caffeineMg: Double? = null,
    /** Flat JSON object of optional micronutrient values, keyed by canonical nutrient id. */
    val micronutrientsJson: String? = null,
    /** Source app package name from Health Connect `metadata.dataOrigin.packageName`. */
    val sourcePackage: String,
    /** Last import/update timestamp in UNIX seconds. */
    val updatedAt: Long,
)

/**
 * Per-day aggregated nutrition totals derived from de-duplicated [FoodEntry] rows (Ridge-S4 / R2-S4-02).
 *
 * Water is intentionally NOT stored here — Food reads [com.noop.analytics.HydrationStore] directly so
 * Food and Hydration never diverge.
 */
@Entity(tableName = "foodDay")
data class FoodDay(
    @PrimaryKey val day: String,
    val energyKcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fibreG: Double,
    val sugarG: Double,
    val sodiumMg: Double,
    val caffeineMg: Double,
    val mealCount: Int,
    /** Comma-separated sorted distinct source package names contributing to this day. */
    val sourcePackages: String,
    /** Last aggregation timestamp in UNIX seconds. */
    val updatedAt: Long,
)
