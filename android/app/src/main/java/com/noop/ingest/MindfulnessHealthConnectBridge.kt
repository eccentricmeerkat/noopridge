package com.noop.ingest

import android.content.Context
import com.noop.data.MindPrefs
import com.noop.data.MindSessionRow
import com.noop.data.WhoopRepository
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlin.math.abs

/**
 * Health Connect Mindfulness bridge (Ridge-S5, R2-S5-01 / R2-S5-03).
 *
 * Compiles cleanly on `connect-client:1.1.0-alpha07` (where `MindfulnessSessionRecord` is absent)
 * and automatically detects `1.1.0-alpha11+` at runtime via [isLibrarySupported]. When the
 * coordinator upgrades `connect-client` + `--write-locks`, [isLibrarySupported] becomes true and
 * the UI's "Write to Health Connect" switch unlocks with zero schema or API churn.
 *
 * Guarantees:
 *  - **Idempotent import:** external records are deduplicated by `hcRecordId`, by `clientRecordId`
 *    (never re-importing NOOP's own write-backs), and by overlapping `(startedAt, endedAt)` window
 *    (±5 s tolerance).
 *  - **Idempotent write-back:** opt-in only (default OFF in [MindPrefs.hcWritebackEnabled]); each
 *    in-app/Breathe session carries a deterministic `clientRecordId = "noop-mind-<id>"` and stores
 *    its returned `hcRecordId` so it is never written twice.
 *  - **Permission-revoked resilience:** revoking Health Connect permissions keeps all local
 *    `mindSession` rows intact, pauses write-back, and surfaces a clear paused state.
 */
object MindfulnessHealthConnectBridge {

    const val READ_MINDFULNESS_PERMISSION = "android.permission.health.READ_MINDFULNESS"
    const val WRITE_MINDFULNESS_PERMISSION = "android.permission.health.WRITE_MINDFULNESS"

    val PERMISSIONS: Set<String> = setOf(
        READ_MINDFULNESS_PERMISSION,
        WRITE_MINDFULNESS_PERMISSION,
    )

    private const val MINDFULNESS_RECORD_CLASS =
        "androidx.health.connect.client.records.MindfulnessSessionRecord"

    /**
     * True when `androidx.health.connect:connect-client:1.1.0-alpha11+` (containing
     * `MindfulnessSessionRecord`) is on the classpath. False on `1.1.0-alpha07`, which keeps
     * the UI's Health Connect mindfulness switch hidden cleanly.
     */
    val isLibrarySupported: Boolean by lazy {
        runCatching { Class.forName(MINDFULNESS_RECORD_CLASS) }.isSuccess
    }

    /** Normalized external record read from Health Connect `MindfulnessSessionRecord`. */
    data class ExternalMindfulnessRecord(
        val hcRecordId: String,
        val clientRecordId: String? = null,
        val startedAtSec: Long,
        val endedAtSec: Long,
        val title: String? = null,
        val sourcePackage: String? = null,
        val startZoneOffset: ZoneOffset? = null,
        val sessionType: Int? = null,
    )

    /** Result of deduplicating and planning an import batch against existing local rows. */
    data class ImportPlan(
        val toInsert: List<MindSessionRow>,
        val skippedDuplicates: Int,
        val skippedSelfWrites: Int,
    )

    /** Result of planning an idempotent write-back batch to Health Connect. */
    data class WritebackItem(
        val sessionId: String,
        val clientRecordId: String,
        val startedAtSec: Long,
        val endedAtSec: Long,
        val kind: String,
    )

    /** Current Health Connect availability/permission state for the Mindfulness UI. */
    enum class SyncState {
        /** `connect-client` < `1.1.0-alpha11` — hide HC mindfulness switch; local-only mode. */
        LIBRARY_UNAVAILABLE,
        /** Library present, write-back switch OFF. */
        LOCAL_ONLY,
        /** Library present, user enabled write-back and permissions are granted. */
        CONNECTED,
        /** User previously enabled HC sync, but permission was revoked; local rows remain intact. */
        PERMISSION_PAUSED,
    }

    private const val OVERLAP_TOLERANCE_SEC = 5L
    private val ISO_DAY = DateTimeFormatter.ISO_LOCAL_DATE

    /**
     * Pure deduplication planner for incoming Health Connect mindfulness records.
     *
     * Skips:
     *  1. Any record whose [ExternalMindfulnessRecord.clientRecordId] matches an existing
     *     in-app session's `clientRecordId` (or starts with `"noop-mind-"`).
     *  2. Any record whose [ExternalMindfulnessRecord.hcRecordId] already exists locally.
     *  3. Any record whose `(startedAtSec, endedAtSec)` matches an existing session within
     *     [OVERLAP_TOLERANCE_SEC] seconds.
     */
    fun planImport(
        external: List<ExternalMindfulnessRecord>,
        existing: List<MindSessionRow>,
        zone: ZoneId = ZoneId.systemDefault(),
        nowSec: Long = System.currentTimeMillis() / 1000L,
    ): ImportPlan {
        val existingHcIds = existing.mapNotNull { it.hcRecordId }.toMutableSet()
        val existingClientIds = existing.mapNotNull { it.clientRecordId }.toSet()
        val existingWindows = existing.map { it.startedAt to it.endedAt }.toMutableList()

        val toInsert = ArrayList<MindSessionRow>()
        var skippedDuplicates = 0
        var skippedSelfWrites = 0

        for (rec in external) {
            if (rec.endedAtSec <= rec.startedAtSec) {
                skippedDuplicates++
                continue
            }
            val cid = rec.clientRecordId
            if (cid != null && (cid in existingClientIds || cid.startsWith("noop-mind-"))) {
                skippedSelfWrites++
                continue
            }
            val effectiveHcId = rec.hcRecordId.ifBlank { "${rec.startedAtSec}-${rec.endedAtSec}" }
            if (effectiveHcId in existingHcIds) {
                skippedDuplicates++
                continue
            }
            val overlapsExisting = existingWindows.any { (s, e) ->
                abs(s - rec.startedAtSec) <= OVERLAP_TOLERANCE_SEC &&
                    abs(e - rec.endedAtSec) <= OVERLAP_TOLERANCE_SEC
            }
            if (overlapsExisting) {
                skippedDuplicates++
                continue
            }

            val recordZone: ZoneId = rec.startZoneOffset ?: zone
            val day = Instant.ofEpochSecond(rec.startedAtSec).atZone(recordZone).toLocalDate().format(ISO_DAY)
            val durationSec = (rec.endedAtSec - rec.startedAtSec).toInt().coerceAtLeast(0)
            val row = MindSessionRow(
                id = "hc-$effectiveHcId",
                day = day,
                startedAt = rec.startedAtSec,
                endedAt = rec.endedAtSec,
                durationSec = durationSec,
                kind = kindFor(rec.sessionType),
                protocolId = sourceAppLabel(rec.sourcePackage),
                source = MindSessionRow.SOURCE_HEALTH_CONNECT,
                hcRecordId = effectiveHcId,
                clientRecordId = rec.clientRecordId,
                createdAt = nowSec,
            )
            toInsert.add(row)
            existingHcIds.add(effectiveHcId)
            existingWindows.add(rec.startedAtSec to rec.endedAtSec)
        }

        return ImportPlan(
            toInsert = toInsert,
            skippedDuplicates = skippedDuplicates,
            skippedSelfWrites = skippedSelfWrites,
        )
    }

    /**
     * Pure planner for idempotent write-back of local sessions to Health Connect.
     *
     * Returns an empty list if [writebackEnabled] is false (default OFF). Only includes local
     * sessions (`source` in `in-app`, `breathe`) that have not yet been written (`hcRecordId == null`)
     * and have positive duration.
     */
    fun planWriteback(
        sessions: List<MindSessionRow>,
        writebackEnabled: Boolean,
    ): List<WritebackItem> {
        if (!writebackEnabled) return emptyList()
        return sessions
            .filter {
                (it.source == MindSessionRow.SOURCE_IN_APP || it.source == MindSessionRow.SOURCE_BREATHE) &&
                    it.hcRecordId == null &&
                    it.durationSec > 0 &&
                    it.endedAt > it.startedAt
            }
            .map { s ->
                WritebackItem(
                    sessionId = s.id,
                    clientRecordId = s.clientRecordId ?: MindSessionRow.clientRecordIdFor(s.id),
                    startedAtSec = s.startedAt,
                    endedAtSec = s.endedAt,
                    kind = s.kind,
                )
            }
    }

    /**
     * Compute the UI sync state given library support, user toggle, and granted permissions.
     */
    fun resolveSyncState(
        librarySupported: Boolean = isLibrarySupported,
        writebackEnabled: Boolean,
        permissionPreviouslyPaused: Boolean,
        grantedPermissions: Set<String> = emptySet(),
    ): SyncState {
        if (!librarySupported) return SyncState.LIBRARY_UNAVAILABLE
        val hasWrite = WRITE_MINDFULNESS_PERMISSION in grantedPermissions
        if (writebackEnabled && !hasWrite) return SyncState.PERMISSION_PAUSED
        if (permissionPreviouslyPaused && !hasWrite) return SyncState.PERMISSION_PAUSED
        return if (writebackEnabled && hasWrite) SyncState.CONNECTED else SyncState.LOCAL_ONLY
    }

    /**
     * Handle a permission-revoked event: keeps ALL local `mindSession` rows intact, disables active
     * write-back, and records the paused flag so the UI shows a clear "Health Connect paused" state.
     */
    fun onPermissionRevoked(context: Context) {
        MindPrefs.setHcWritebackEnabled(context, false)
        MindPrefs.setHcPermissionPaused(context, true)
    }

    /**
     * Persist an imported batch into [WhoopRepository] using [planImport] deduplication.
     */
    suspend fun applyImport(
        repo: WhoopRepository,
        external: List<ExternalMindfulnessRecord>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): ImportPlan {
        val existing = repo.mindSessionsAll()
        val plan = planImport(external, existing, zone = zone)
        if (plan.toInsert.isNotEmpty()) {
            repo.upsertMindSessions(plan.toInsert)
        }
        return plan
    }

    /**
     * Record that a local session has been written to Health Connect so it will never be written twice.
     */
    suspend fun markWritten(
        repo: WhoopRepository,
        sessionId: String,
        hcRecordId: String,
        clientRecordId: String = MindSessionRow.clientRecordIdFor(sessionId),
    ) {
        repo.markMindSessionWrittenToHc(sessionId, hcRecordId, clientRecordId)
    }

    /**
     * RS-11a/b (A2.2): write local sessions that are not in Health Connect yet, when the user turned
     * write-back on, the library supports it and the write permission is granted. Idempotent: each
     * row carries a deterministic client record id and is marked written with the id Health Connect
     * returns. Returns how many records were written; never throws.
     */
    suspend fun flushWriteback(context: Context, repo: WhoopRepository): Int = runCatching {
        if (!isLibrarySupported || !MindPrefs.hcWritebackEnabled(context)) return@runCatching 0
        if (androidx.health.connect.client.HealthConnectClient.getSdkStatus(context) !=
            androidx.health.connect.client.HealthConnectClient.SDK_AVAILABLE
        ) return@runCatching 0
        val client = androidx.health.connect.client.HealthConnectClient.getOrCreate(context)
        val granted = client.permissionController.getGrantedPermissions()
        if (WRITE_MINDFULNESS_PERMISSION !in granted) return@runCatching 0
        val items = planWriteback(repo.mindSessionsAll(), writebackEnabled = true)
        var written = 0
        for (item in items) {
            val start = Instant.ofEpochSecond(item.startedAtSec)
            val end = Instant.ofEpochSecond(item.endedAtSec)
            val zone = ZoneId.systemDefault().rules
            val record = androidx.health.connect.client.records.MindfulnessSessionRecord(
                startTime = start,
                startZoneOffset = zone.getOffset(start),
                endTime = end,
                endZoneOffset = zone.getOffset(end),
                mindfulnessSessionType = typeFor(item.kind),
                title = "Ridge",
                notes = null,
                metadata = androidx.health.connect.client.records.metadata.Metadata.unknownRecordingMethod(clientRecordId = item.clientRecordId, clientRecordVersion = 0L),
            )
            val id = client.insertRecords(listOf(record)).recordIdsList.firstOrNull() ?: continue
            markWritten(repo, item.sessionId, id, item.clientRecordId)
            written++
        }
        written
    }.getOrDefault(0)

    private fun typeFor(kind: String): Int = when (kind) {
        MindSessionRow.KIND_RIDGE_BREATH, "breathe" ->
            androidx.health.connect.client.records.MindfulnessSessionRecord.MINDFULNESS_SESSION_TYPE_BREATHING
        "unguided" ->
            androidx.health.connect.client.records.MindfulnessSessionRecord.MINDFULNESS_SESSION_TYPE_UNGUIDED
        else ->
            androidx.health.connect.client.records.MindfulnessSessionRecord.MINDFULNESS_SESSION_TYPE_MEDITATION
    }

    /** Map Health Connect `MindfulnessSessionRecord.mindfulnessSessionType` to a [MindSessionRow.kind] token. */
    internal fun kindFor(sessionType: Int?): String = when (sessionType) {
        androidx.health.connect.client.records.MindfulnessSessionRecord.MINDFULNESS_SESSION_TYPE_BREATHING ->
            MindSessionRow.KIND_BREATHE
        androidx.health.connect.client.records.MindfulnessSessionRecord.MINDFULNESS_SESSION_TYPE_UNGUIDED ->
            MindSessionRow.KIND_UNGUIDED
        else -> MindSessionRow.KIND_MEDITATION
    }

    /** Friendly source app label for well-known Health Connect mindfulness writers (stored in `protocolId` for HC rows). */
    internal fun sourceAppLabel(packageName: String?): String? {
        val pkg = packageName?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            pkg.contains("headspace") -> "Headspace"
            pkg.contains("calm") -> "Calm"
            pkg.contains("zentimer") || pkg.contains("insighttimer") -> "Insight Timer"
            pkg.contains("wakingup") -> "Waking Up"
            pkg.contains("tenpercent") -> "Ten Percent"
            pkg.contains("elevatelabs.balance") -> "Balance"
            pkg.contains("fitbit") -> "Fitbit"
            pkg.contains("shealth") -> "Samsung Health"
            pkg.contains("apps.fitness") -> "Google Fit"
            else -> null
        }
    }

    /** Generate a fresh unique session ID for a new in-app or Breathe session. */
    fun newSessionId(): String = UUID.randomUUID().toString()
}
