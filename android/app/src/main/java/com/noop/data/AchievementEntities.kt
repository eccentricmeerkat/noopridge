package com.noop.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Persisted achievement progress and unlock state (`achievement` table, Room v46, Ridge-S12).
 *
 * Invariants:
 *  - **Unlock once only:** once [unlockedAt] is non-null, subsequent evaluations preserve the
 *    original [unlockedAt] timestamp and keep [progress] pinned at `1.0` (never downgraded or
 *    re-unlocked).
 *  - **Silent history backfill:** rows unlocked during the initial history backfill are written
 *    with [notified] = `true` so existing users are not flooded with celebration modals at launch;
 *    fresh live unlocks start with [notified] = `false` until the celebration is shown/dismissed.
 *
 * FIELD ORDER IS THE CONTRACT: Room emits `CREATE TABLE` columns in declaration order, matching
 * `MIGRATION_45_46` and `schema_oracle.json`.
 */
@Entity(
    tableName = "achievement",
    indices = [
        Index(name = "idx_achievement_tier", value = ["tier"]),
        Index(name = "idx_achievement_unlockedAt", value = ["unlockedAt"]),
    ],
)
data class AchievementRow(
    @PrimaryKey
    val id: String,
    /** Tier token: `"blue"`, `"bronze"`, `"silver"`, `"gold"`, or `"platinum"`. */
    val tier: String,
    /** Unix epoch seconds when first unlocked, or null while locked / in progress. */
    val unlockedAt: Long? = null,
    /** Normalized progress in `0.0..1.0` (`1.0` once unlocked). */
    val progress: Double = 0.0,
    /** Best observed numeric value toward this achievement (SI/canonical units), or null if no data. */
    val bestValue: Double? = null,
    /** True once the unlock celebration has been shown or suppressed (e.g. silent history backfill). */
    val notified: Boolean = false,
    /** Unix epoch seconds when this row was last evaluated/updated. */
    val updatedAt: Long,
) {
    /** True when this achievement has been permanently unlocked. */
    val isUnlocked: Boolean get() = unlockedAt != null

    companion object {
        const val TIER_BLUE = "blue"
        const val TIER_BRONZE = "bronze"
        const val TIER_SILVER = "silver"
        const val TIER_GOLD = "gold"
        const val TIER_PLATINUM = "platinum"

        val ALL_TIERS: List<String> = listOf(
            TIER_BLUE,
            TIER_BRONZE,
            TIER_SILVER,
            TIER_GOLD,
            TIER_PLATINUM,
        )
    }
}
