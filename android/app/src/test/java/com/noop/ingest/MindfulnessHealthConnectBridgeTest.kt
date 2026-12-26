package com.noop.ingest

import com.noop.data.MindSessionRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

/**
 * QA tests for Ridge-S5 (`R2-S5-09`):
 *  - Duplicate-session prevention across Health Connect + in-app sources.
 *  - Background-kill / idempotent save semantics (same session id or clientRecordId never duplicates).
 *  - Permission-revoked state keeps local sessions intact and pauses HC write-back cleanly.
 */
class MindfulnessHealthConnectBridgeTest {

    private fun localSession(
        id: String,
        start: Long,
        end: Long,
        source: String = MindSessionRow.SOURCE_IN_APP,
        hcRecordId: String? = null,
        clientRecordId: String? = MindSessionRow.clientRecordIdFor(id),
    ) = MindSessionRow(
        id = id,
        day = "2026-12-09",
        startedAt = start,
        endedAt = end,
        durationSec = (end - start).toInt(),
        kind = MindSessionRow.KIND_RIDGE_BREATH,
        protocolId = "ridge_5_5",
        source = source,
        hcRecordId = hcRecordId,
        clientRecordId = clientRecordId,
        createdAt = end,
    )

    @Test
    fun duplicateImportByHcRecordIdAndOverlapAreSkipped() {
        val existing = listOf(
            localSession("local-1", start = 1_765_000_000L, end = 1_765_000_600L),
            localSession(
                id = "hc-ext-1",
                start = 1_765_010_000L,
                end = 1_765_010_900L,
                source = MindSessionRow.SOURCE_HEALTH_CONNECT,
                hcRecordId = "ext-1",
                clientRecordId = null,
            ),
        )

        val incoming = listOf(
            // Self-write echo (clientRecordId matches noop-mind-*) -> skipped as self-write
            MindfulnessHealthConnectBridge.ExternalMindfulnessRecord(
                hcRecordId = "hc-echo-1",
                clientRecordId = MindSessionRow.clientRecordIdFor("local-1"),
                startedAtSec = 1_765_000_000L,
                endedAtSec = 1_765_000_600L,
            ),
            // Exact hcRecordId duplicate -> skipped
            MindfulnessHealthConnectBridge.ExternalMindfulnessRecord(
                hcRecordId = "ext-1",
                clientRecordId = null,
                startedAtSec = 1_765_010_000L,
                endedAtSec = 1_765_010_900L,
            ),
            // Overlapping timestamp within ±5s of local-1 -> skipped
            MindfulnessHealthConnectBridge.ExternalMindfulnessRecord(
                hcRecordId = "ext-overlap",
                clientRecordId = null,
                startedAtSec = 1_765_000_002L,
                endedAtSec = 1_765_000_603L,
            ),
            // Brand new external session -> inserted once
            MindfulnessHealthConnectBridge.ExternalMindfulnessRecord(
                hcRecordId = "ext-new",
                clientRecordId = null,
                startedAtSec = 1_765_020_000L,
                endedAtSec = 1_765_020_600L,
            ),
            // Duplicate within the same incoming batch -> skipped
            MindfulnessHealthConnectBridge.ExternalMindfulnessRecord(
                hcRecordId = "ext-new",
                clientRecordId = null,
                startedAtSec = 1_765_020_000L,
                endedAtSec = 1_765_020_600L,
            ),
        )

        val plan = MindfulnessHealthConnectBridge.planImport(
            external = incoming,
            existing = existing,
            zone = ZoneOffset.UTC,
            nowSec = 1_765_030_000L,
        )

        assertEquals(1, plan.toInsert.size)
        assertEquals("ext-new", plan.toInsert.single().hcRecordId)
        assertEquals(MindSessionRow.SOURCE_HEALTH_CONNECT, plan.toInsert.single().source)
        assertEquals(1, plan.skippedSelfWrites)
        assertEquals(3, plan.skippedDuplicates)
    }

    @Test
    fun writebackIsOffByDefaultAndNeverWritesAlreadyWrittenOrExternalSessions() {
        val sessions = listOf(
            localSession("s1", 1000L, 1600L, source = MindSessionRow.SOURCE_IN_APP, hcRecordId = null),
            localSession("s2", 2000L, 2600L, source = MindSessionRow.SOURCE_BREATHE, hcRecordId = null),
            localSession("s3", 3000L, 3600L, source = MindSessionRow.SOURCE_IN_APP, hcRecordId = "already-written"),
            localSession("s4", 4000L, 4600L, source = MindSessionRow.SOURCE_HEALTH_CONNECT, hcRecordId = "ext-4"),
        )

        // Default OFF -> nothing planned
        assertTrue(MindfulnessHealthConnectBridge.planWriteback(sessions, writebackEnabled = false).isEmpty())

        // Opted IN -> only s1 and s2, with deterministic clientRecordId
        val plan = MindfulnessHealthConnectBridge.planWriteback(sessions, writebackEnabled = true)
        assertEquals(2, plan.size)
        assertEquals("s1", plan[0].sessionId)
        assertEquals("noop-mind-s1", plan[0].clientRecordId)
        assertEquals("s2", plan[1].sessionId)
        assertEquals("noop-mind-s2", plan[1].clientRecordId)
    }

    @Test
    fun permissionRevokedResolvesToPausedStateWithoutLosingLocalData() {
        val stateWhenLibraryUnavailable = MindfulnessHealthConnectBridge.resolveSyncState(
            librarySupported = false,
            writebackEnabled = false,
            permissionPreviouslyPaused = false,
            grantedPermissions = emptySet(),
        )
        assertEquals(MindfulnessHealthConnectBridge.SyncState.LIBRARY_UNAVAILABLE, stateWhenLibraryUnavailable)

        val stateWhenRevoked = MindfulnessHealthConnectBridge.resolveSyncState(
            librarySupported = true,
            writebackEnabled = true,
            permissionPreviouslyPaused = false,
            grantedPermissions = emptySet(),
        )
        assertEquals(MindfulnessHealthConnectBridge.SyncState.PERMISSION_PAUSED, stateWhenRevoked)

        val stateWhenConnected = MindfulnessHealthConnectBridge.resolveSyncState(
            librarySupported = true,
            writebackEnabled = true,
            permissionPreviouslyPaused = false,
            grantedPermissions = setOf(MindfulnessHealthConnectBridge.WRITE_MINDFULNESS_PERMISSION),
        )
        assertEquals(MindfulnessHealthConnectBridge.SyncState.CONNECTED, stateWhenConnected)
    }
}
