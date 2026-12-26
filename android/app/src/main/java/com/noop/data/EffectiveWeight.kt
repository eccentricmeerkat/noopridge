package com.noop.data

/**
 * Latest valid imported body weight reading from an external health source
 * (`health-connect` or `apple-health`).
 */
data class ImportedWeight(
    val kg: Double,
    val day: String,
    val sourceId: String,
)

/**
 * Single-source resolution of the user's active body weight across Noop (RS-7-03).
 *
 * Whenever a valid imported weight (> 0, finite) is available from Health Connect or Apple Health,
 * it takes precedence over the typed `ProfileStore.weightKg` for calculations and displays.
 */
data class ResolvedWeight(
    val kg: Double,
    val isImported: Boolean,
    val sourceId: String? = null,
    val day: String? = null,
)

/**
 * Pure weight-precedence resolver shared by `ProfileStore`, `AppViewModel`, `WhoopBleClient`,
 * `TodayMetricsLogic`, and the Profile Weight info dialog.
 */
object EffectiveWeight {

    /**
     * Pick the newest valid imported body weight across Apple Health and Health Connect.
     *
     * Days are ISO `yyyy-MM-dd`, so lexicographic comparison matches chronological order.
     * On a same-day tie, Health Connect wins because it is the live Android source while Apple
     * Health is an export.
     */
    fun latestImported(
        apple: List<AppleDaily>,
        healthConnect: List<AppleDaily>,
    ): ImportedWeight? {
        val hcBest = healthConnect
            .asSequence()
            .filter { r -> val w = r.weightKg; w != null && w.isFinite() && w > 0.0 }
            .maxByOrNull { it.day }
        val appleBest = apple
            .asSequence()
            .filter { r -> val w = r.weightKg; w != null && w.isFinite() && w > 0.0 }
            .maxByOrNull { it.day }
        val winner = when {
            hcBest == null -> appleBest
            appleBest == null -> hcBest
            hcBest.day >= appleBest.day -> hcBest
            else -> appleBest
        } ?: return null
        return ImportedWeight(
            kg = winner.weightKg!!,
            day = winner.day,
            sourceId = winner.deviceId,
        )
    }

    /** The weight of a newest reading in [trendKg]: 0.2 is about a 9-day span (alpha = 2 / (N + 1)). */
    const val TREND_ALPHA = 0.2

    /**
     * Exponentially weighted trend: a weigh-in a day after the last takes [TREND_ALPHA] of the result. The trend so far
     * fades once for every day of the gap ([daysSince]), so a reading from months ago carries almost nothing (owner).
     */
    fun updateTrendWeight(prevTrendKg: Double?, newWeighInKg: Double, daysSince: Long = 1, alpha: Double = TREND_ALPHA): Double {
        if (prevTrendKg == null) return newWeighInKg
        val kept = Math.pow(1.0 - alpha, daysSince.coerceAtLeast(1).toDouble())
        return (1.0 - kept) * newWeighInKg + kept * prevTrendKg
    }

    /**
     * The weight every calculation uses, so one heavy evening or post-meal reading barely moves VO₂ max or calories:
     * [updateTrendWeight] folded over each day's imported reading, oldest first. Health Connect wins a shared day, as
     * in [latestImported], whose day and source the result carries. Charts and displays keep the raw readings.
     */
    fun trendImported(apple: List<AppleDaily>, healthConnect: List<AppleDaily>): ImportedWeight? {
        val byDay = (apple + healthConnect)
            .filter { r -> val w = r.weightKg; w != null && w.isFinite() && w > 0.0 }
            .associateBy { it.day }
        val latest = latestImported(apple, healthConnect) ?: return null
        var trend: Double? = null
        var previous: java.time.LocalDate? = null
        for (day in byDay.keys.sorted()) {
            val date = runCatching { java.time.LocalDate.parse(day) }.getOrNull() ?: continue
            val gap = previous?.let { java.time.temporal.ChronoUnit.DAYS.between(it, date) } ?: 1
            trend = updateTrendWeight(trend, byDay.getValue(day).weightKg!!, gap)
            previous = date
        }
        return latest.copy(kg = trend ?: latest.kg)
    }

    /**
     * Resolve the effective body weight: imported weight takes precedence over [typedWeightKg]
     * whenever a valid (> 0, finite) imported reading is present.
     */
    fun resolve(typedWeightKg: Double, imported: ImportedWeight?): ResolvedWeight =
        if (imported != null && imported.kg.isFinite() && imported.kg > 0.0) {
            ResolvedWeight(
                kg = imported.kg,
                isImported = true,
                sourceId = imported.sourceId,
                day = imported.day,
            )
        } else {
            ResolvedWeight(
                kg = typedWeightKg,
                isImported = false,
                sourceId = null,
                day = null,
            )
        }
}
