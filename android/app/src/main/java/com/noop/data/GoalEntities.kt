package com.noop.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A user-configured goal (`goal` table, Room v45, Ridge-S8).
 *
 * Hierarchy:
 *  - `kind == KIND_LONG`: a multi-week expedition goal (e.g. Get younger, VO₂ max, target weight).
 *  - `kind == KIND_MONTHLY`: a calendar-month target.
 *  - `kind == KIND_WEEKLY`: a calendar-week target; may carry [parentGoalId] when created as a
 *    weekly sub-activity of a long-term goal (Ridge-S10).
 *
 * FIELD ORDER IS THE CONTRACT: Room emits `CREATE TABLE` columns in declaration order, matching
 * `MIGRATION_44_45` and `schema_oracle.json`.
 */
@Entity(
    tableName = "goal",
    indices = [
        Index(name = "idx_goal_kind_status", value = ["kind", "status"]),
        Index(name = "idx_goal_parentGoalId", value = ["parentGoalId"]),
    ],
)
data class GoalRow(
    @PrimaryKey
    val id: String,
    /** `"LONG"`, `"MONTHLY"`, or `"WEEKLY"`. */
    val kind: String,
    /** Optional parent long-term goal ID when this row is a sub-activity (S10). */
    val parentGoalId: String? = null,
    /** User-facing title (e.g. `"Nights of 7 h or more"`). */
    val title: String,
    /** Canonical metric key resolved by `GoalEngine` (e.g. `"sleep_nights_7h"`, `"workouts_count"`). */
    val metricKey: String,
    /** `"GTE"` (at least target) or `"LTE"` (at most target, e.g. resting HR, body age, stress). */
    val comparator: String = COMP_GTE,
    /** Target value in canonical SI/storage units. */
    val target: Double,
    /** Display/semantic unit token (e.g. `"days"`, `"min"`, `"km"`, `"kg"`, `"bpm"`, `"steps"`, `"years"`). */
    val unit: String,
    /** Cadence token: `"WEEKLY"`, `"MONTHLY"`, `"LONG"`, or `"DAILY"`. */
    val cadence: String,
    /** Optional S10 pace mode: `"Easy"`, `"Steady"`, `"Hard"`, `"Custom"`, or null. */
    val mode: String? = null,
    /** Local calendar date `YYYY-MM-DD` when the goal starts. */
    val startDate: String,
    /** Optional local calendar date `YYYY-MM-DD` when the goal ends (used by long-term goals). */
    val endDate: String? = null,
    /** Lifecycle status: `"active"`, `"paused"`, `"completed"`, or `"archived"`. */
    val status: String = STATUS_ACTIVE,
    /** User-defined display ordering within a section (ascending). */
    val sortOrder: Int = 0,
    /** Unix epoch seconds when the goal was created. */
    val createdAt: Long,
    /** Unix epoch seconds when the goal was last updated. */
    val updatedAt: Long,
) {
    companion object {
        const val KIND_LONG = "LONG"
        const val KIND_MONTHLY = "MONTHLY"
        const val KIND_WEEKLY = "WEEKLY"

        const val COMP_GTE = "GTE"
        const val COMP_LTE = "LTE"

        const val CADENCE_WEEKLY = "WEEKLY"
        const val CADENCE_MONTHLY = "MONTHLY"
        const val CADENCE_LONG = "LONG"
        const val CADENCE_DAILY = "DAILY"

        const val STATUS_ACTIVE = "active"
        const val STATUS_PAUSED = "paused"
        const val STATUS_COMPLETED = "completed"
        const val STATUS_ARCHIVED = "archived"

        const val MODE_EASY = "Easy"
        const val MODE_STEADY = "Steady"
        const val MODE_HARD = "Hard"
        const val MODE_CUSTOM = "Custom"
    }
}

/**
 * One evaluated period (week, month, or long-term span) for a [GoalRow] (`goalPeriod` table, Room v45).
 *
 * `value` is nullable so a period with no underlying data stays null rather than fabricating 0.0.
 *
 * FIELD ORDER IS THE CONTRACT: Room emits `CREATE TABLE` columns in declaration order, matching
 * `MIGRATION_44_45` and `schema_oracle.json`.
 */
@Entity(
    tableName = "goalPeriod",
    primaryKeys = ["goalId", "periodStart"],
)
data class GoalPeriodRow(
    val goalId: String,
    /** Local calendar date `YYYY-MM-DD` of the first day of the period (inclusive). */
    val periodStart: String,
    /** Local calendar date `YYYY-MM-DD` of the last day of the period (inclusive). */
    val periodEnd: String,
    /** Measured metric value for this period, or null when the data source had no readings. */
    val value: Double? = null,
    /** True when [value] satisfied the goal's comparator & target. Never true when [value] is null. */
    val met: Boolean = false,
    /** Unix epoch seconds when this period snapshot was last recomputed. */
    val updatedAt: Long,
)

/**
 * An immutable audit/celebration event for a [GoalRow] (`goalEvent` table, Room v45).
 *
 * FIELD ORDER IS THE CONTRACT: Room emits `CREATE TABLE` columns in declaration order, matching
 * `MIGRATION_44_45` and `schema_oracle.json`.
 */
@Entity(
    tableName = "goalEvent",
    indices = [
        Index(name = "idx_goalEvent_goalId_at", value = ["goalId", "at"]),
    ],
)
data class GoalEventRow(
    @PrimaryKey
    val id: String,
    val goalId: String,
    /** `"reached"`, `"missed"`, or `"edited"`. */
    val type: String,
    /** Unix epoch seconds when the event occurred. */
    val at: Long,
    /** Optional JSON metadata payload (e.g. previous target, period bounds, streak length). */
    val metaJson: String? = null,
) {
    companion object {
        const val TYPE_REACHED = "reached"
        const val TYPE_MISSED = "missed"
        const val TYPE_EDITED = "edited"
    }
}
