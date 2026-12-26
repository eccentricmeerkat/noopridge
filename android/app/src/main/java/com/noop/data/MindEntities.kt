package com.noop.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One persisted mindfulness or breathing session (`mindSession` table, Ridge-S5).
 *
 * Combines in-app guided/unguided sessions (`source = "in-app"`), Breathe screen sessions
 * (`source = "breathe"`), and external Health Connect `MindfulnessSessionRecord` imports
 * (`source = "health-connect"`).
 *
 * Idempotence:
 *  - `hcRecordId` prevents importing the same Health Connect record twice.
 *  - `clientRecordId` prevents writing an in-app session to Health Connect twice (and prevents
 *    self-write echo on import).
 *
 * FIELD ORDER IS THE CONTRACT: Room emits `CREATE TABLE` columns in declaration order, matching
 * `MIGRATION_42_43` and `schema_oracle.json`.
 */
@Entity(
    tableName = "mindSession",
    indices = [
        Index(name = "idx_mindSession_day", value = ["day"]),
        Index(name = "idx_mindSession_hcRecordId", value = ["hcRecordId"]),
    ],
)
data class MindSessionRow(
    @PrimaryKey
    val id: String,
    /** Local calendar date `YYYY-MM-DD` when the session started. */
    val day: String,
    /** Unix epoch seconds at session start. */
    val startedAt: Long,
    /** Unix epoch seconds at session end. */
    val endedAt: Long,
    /** Active duration in seconds (at least 0). */
    val durationSec: Int,
    /** Session kind token: `"ridge_breath"`, `"body_scan"`, `"unguided"`, `"breathe"`, `"meditation"`. */
    val kind: String,
    /** Optional protocol ID from `BreathProtocolCatalog` (e.g. `"coherence_5_5"`). */
    val protocolId: String? = null,
    /** Origin source: `"in-app"`, `"breathe"`, or `"health-connect"`. */
    val source: String,
    /** Health Connect record UUID if imported from or written back to Health Connect. */
    val hcRecordId: String? = null,
    /** Deterministic client record ID for idempotent Health Connect write-back (`noop-mind-<id>`). */
    val clientRecordId: String? = null,
    /** Unix epoch seconds when this row was first persisted. */
    val createdAt: Long,
) {
    companion object {
        const val SOURCE_IN_APP = "in-app"
        const val SOURCE_BREATHE = "breathe"
        const val SOURCE_HEALTH_CONNECT = "health-connect"

        const val KIND_RIDGE_BREATH = "ridge_breath"
        const val KIND_BODY_SCAN = "body_scan"
        const val KIND_UNGUIDED = "unguided"
        const val KIND_BREATHE = "breathe"
        const val KIND_MEDITATION = "meditation"

        /** Deterministic clientRecordId used for idempotent Health Connect write-back. */
        fun clientRecordIdFor(sessionId: String): String = "noop-mind-$sessionId"
    }
}
