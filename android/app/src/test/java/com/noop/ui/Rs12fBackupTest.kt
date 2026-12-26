package com.noop.ui

import com.noop.data.BackupFailureKind
import com.noop.data.BackupOperationLock
import com.noop.data.BackupSettingsCodec
import com.noop.data.DataBackup
import com.noop.data.InterruptedRestoreOutcome
import com.noop.data.classifyBackupFailure
import com.noop.data.recoverInterruptedRestore
import com.noop.data.writeSidecarOrAbort
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.Calendar
import java.util.TimeZone
import java.util.zip.ZipInputStream

/**
 * RS-12f unit tests covering retention/pruning safety, temp-file-then-rename commit ordering,
 * timezone-aware schedule rescheduling, stale detection, mutual exclusion lock, side-file failure
 * abort, interrupted-restore recovery, failure classification, and the no-Sage-API-key guarantee.
 */
class Rs12fBackupTest {

    @get:Rule val tmp = TemporaryFolder()

    @After
    fun tearDown() {
        BackupOperationLock.release(BackupOperationLock.Operation.BACKUP)
        BackupOperationLock.release(BackupOperationLock.Operation.RESTORE)
    }

    // ── Retention & pruning: never delete newest, prune only after temp rename ──

    @Test
    fun pruneNeverDeletesNewestEvenWhenKeepIsZeroOrNegative() {
        val oldest = BackupSync.snapshotName(1_782_000_000_000L)
        val newest = BackupSync.snapshotName(1_782_000_600_000L)
        val prunedZero = BackupSync.snapshotsToPrune(listOf(oldest, newest), keep = 0)
        assertEquals(listOf(oldest), prunedZero)
        assertFalse("newest must never be pruned", prunedZero.contains(newest))

        val prunedNeg = BackupSync.snapshotsToPrune(listOf(oldest, newest), keep = -5)
        assertEquals(listOf(oldest), prunedNeg)
    }

    @Test
    fun pruneProtectsJustWrittenSnapshotAcrossClockSkew() {
        val futureClockSnap = BackupSync.snapshotName(1_782_100_000_000L)
        val midSnap = BackupSync.snapshotName(1_782_050_000_000L)
        val justWrittenOlderClock = BackupSync.snapshotName(1_782_000_000_000L)
        val pruned = BackupSync.snapshotsToPrune(
            names = listOf(futureClockSnap, midSnap, justWrittenOlderClock),
            keep = 1,
            protectedNewest = justWrittenOlderClock,
        )
        assertFalse(pruned.contains(futureClockSnap))
        assertFalse(pruned.contains(justWrittenOlderClock))
        assertEquals(listOf(midSnap), pruned)
    }

    @Test
    fun writeAndCommitSnapshotWritesTempThenRenamesBeforePrune() {
        val events = mutableListOf<String>()
        val tempName = BackupSync.tempSnapshotName(1_782_000_000_000L)
        val finalName = BackupSync.snapshotName(1_782_000_000_000L)
        assertFalse("temp name must not look like a .noopbak", BackupSync.isBackupFile(tempName))

        val committed = BackupSync.writeAndCommitSnapshot(
            tempName = tempName,
            finalName = finalName,
            createDoc = { name -> events.add("create:$name"); name },
            writeContent = { doc -> events.add("write:$doc") },
            renameDoc = { doc, target -> events.add("rename:$doc->$target"); target },
            deleteDoc = { doc -> events.add("delete:$doc") },
        )
        assertEquals(finalName, committed)
        assertEquals(
            listOf("create:$tempName", "write:$tempName", "rename:$tempName->$finalName"),
            events,
        )
    }

    @Test
    fun writeAndCommitSnapshotDeletesTempAndNeverRenamesOnWriteFailure() {
        val events = mutableListOf<String>()
        val tempName = BackupSync.tempSnapshotName(1_782_000_000_000L)
        val finalName = BackupSync.snapshotName(1_782_000_000_000L)

        val committed = BackupSync.writeAndCommitSnapshot(
            tempName = tempName,
            finalName = finalName,
            createDoc = { name -> events.add("create:$name"); name },
            writeContent = { throw IOException("ENOSPC: no space left on device") },
            renameDoc = { doc, target -> events.add("rename:$doc->$target"); target },
            deleteDoc = { doc -> events.add("delete:$doc") },
        )
        assertNull(committed)
        assertEquals(listOf("create:$tempName", "delete:$tempName"), events)
    }

    @Test
    fun writeAndCommitSnapshotFallsBackWhenRenameUnsupported() {
        val events = mutableListOf<String>()
        val tempName = BackupSync.tempSnapshotName(1_782_000_000_000L)
        val finalName = BackupSync.snapshotName(1_782_000_000_000L)

        val committed = BackupSync.writeAndCommitSnapshot(
            tempName = tempName,
            finalName = finalName,
            createDoc = { name -> events.add("create:$name"); name },
            writeContent = { doc -> events.add("write:$doc") },
            renameDoc = { _, _ -> null }, // SAF provider without FLAG_SUPPORTS_RENAME
            deleteDoc = { doc -> events.add("delete:$doc") },
        )
        assertEquals(finalName, committed)
        assertEquals(
            listOf("create:$tempName", "write:$tempName", "create:$finalName", "write:$finalName", "delete:$tempName"),
            events,
        )
    }

    // ── Schedule & timezone rescheduling ──

    @Test
    fun delayToNextBackupAdjustsAcrossTimeZones() {
        val nowUtc = 1_782_000_000_000L // fixed instant
        val targetMinute = 3 * 60 // 03:00 local

        val utc = TimeZone.getTimeZone("UTC")
        val ny = TimeZone.getTimeZone("America/New_York")
        val tokyo = TimeZone.getTimeZone("Asia/Tokyo")

        val delayUtc = BackupSync.delayToNextBackupMs(nowUtc, targetMinute, utc)
        val delayNy = BackupSync.delayToNextBackupMs(nowUtc, targetMinute, ny)
        val delayTokyo = BackupSync.delayToNextBackupMs(nowUtc, targetMinute, tokyo)

        assertTrue(delayUtc != delayNy)
        assertTrue(delayUtc != delayTokyo)

        listOf(utc to delayUtc, ny to delayNy, tokyo to delayTokyo).forEach { (tz, delay) ->
            assertTrue(delay in 1..(24L * 60 * 60 * 1000))
            val cal = Calendar.getInstance(tz).apply { timeInMillis = nowUtc + delay }
            assertEquals("hour in ${tz.id}", 3, cal.get(Calendar.HOUR_OF_DAY))
            assertEquals("minute in ${tz.id}", 0, cal.get(Calendar.MINUTE))
        }
    }

    // ── Stale warning ──

    @Test
    fun staleWarningTriggersAtThreeDays() {
        val last = 1_782_000_000_000L
        val dayMs = 24L * 60 * 60 * 1000
        assertFalse(BackupSync.isBackupStale(last, last + 2 * dayMs + 23 * 3_600_000L))
        assertTrue(BackupSync.isBackupStale(last, last + 3 * dayMs))
        assertTrue(BackupSync.isBackupStale(0L, last))
    }

    // ── Mutual exclusion lock ──

    @Test
    fun mutualExclusionBlocksBackupDuringRestoreAndReverse() {
        assertNull(BackupOperationLock.active())
        assertTrue(BackupOperationLock.tryAcquire(BackupOperationLock.Operation.BACKUP))
        assertEquals(BackupOperationLock.Operation.BACKUP, BackupOperationLock.active())
        assertFalse("restore must be blocked while backup runs", BackupOperationLock.tryAcquire(BackupOperationLock.Operation.RESTORE))
        assertFalse("second backup must be blocked", BackupOperationLock.tryAcquire(BackupOperationLock.Operation.BACKUP))

        BackupOperationLock.release(BackupOperationLock.Operation.BACKUP)
        assertNull(BackupOperationLock.active())

        assertTrue(BackupOperationLock.tryAcquire(BackupOperationLock.Operation.RESTORE))
        assertFalse("backup must be blocked while restore runs", BackupOperationLock.tryAcquire(BackupOperationLock.Operation.BACKUP))
        BackupOperationLock.release(BackupOperationLock.Operation.RESTORE)
        assertNull(BackupOperationLock.active())
    }

    @Test
    fun withLockReleasesEvenOnException() {
        runCatching {
            BackupOperationLock.withLock(
                op = BackupOperationLock.Operation.BACKUP,
                onBusy = { error("should not be busy") },
            ) {
                throw IllegalStateException("boom")
            }
        }
        assertNull("lock must be released after exception", BackupOperationLock.active())
    }

    // ── Side-file failure abort & interrupted-restore rollback ──

    @Test
    fun sideFileWriteFailureAbortsRestoreAndLeavesLiveDbUntouched() {
        val liveDb = tmp.newFile("whoop.db").apply { writeText("ORIGINAL_LIVE_DATA") }
        val sidecar = File(tmp.root, "whoop.db.import-bak")

        val ok = writeSidecarOrAbort(liveDb, sidecar) { _, dst ->
            dst.writeText("PARTIAL")
            throw IOException("ENOSPC: disk full")
        }
        assertFalse(ok)
        assertFalse("partial sidecar must be cleaned up", sidecar.exists())
        assertEquals("ORIGINAL_LIVE_DATA", liveDb.readText())
    }

    @Test
    fun sideFileTruncatedWriteIsRejected() {
        val liveDb = tmp.newFile("whoop.db").apply { writeText("ORIGINAL_LIVE_DATA") }
        val sidecar = File(tmp.root, "whoop.db.import-bak")

        val ok = writeSidecarOrAbort(liveDb, sidecar) { _, dst ->
            dst.writeText("SHORT")
        }
        assertFalse(ok)
        assertFalse(sidecar.exists())
    }

    @Test
    fun sideFileSucceedsWhenExactLengthMatches() {
        val liveDb = tmp.newFile("whoop.db").apply { writeText("ORIGINAL_LIVE_DATA") }
        val sidecar = File(tmp.root, "whoop.db.import-bak")

        assertTrue(writeSidecarOrAbort(liveDb, sidecar))
        assertEquals("ORIGINAL_LIVE_DATA", sidecar.readText())
    }

    @Test
    fun recoverInterruptedRestoreRollsBackCorruptDbFromSidecar() {
        val liveDb = tmp.newFile("whoop.db").apply { writeText("TORN_BYTES") }
        val marker = tmp.newFile("whoop.db.restore-in-progress").apply { writeText("12345") }
        val sidecar = tmp.newFile("whoop.db.import-bak").apply { writeText("SAFE_PREVIOUS_DB") }

        val outcome = recoverInterruptedRestore(liveDb, marker, sidecar) { false }
        assertEquals(InterruptedRestoreOutcome.ROLLED_BACK, outcome)
        assertEquals("SAFE_PREVIOUS_DB", liveDb.readText())
        assertFalse(marker.exists())
    }

    @Test
    fun recoverInterruptedRestoreNoOpWhenNoMarker() {
        val liveDb = tmp.newFile("whoop.db").apply { writeText("HEALTHY") }
        val marker = File(tmp.root, "whoop.db.restore-in-progress")
        val sidecar = File(tmp.root, "whoop.db.import-bak")

        assertEquals(
            InterruptedRestoreOutcome.NONE,
            recoverInterruptedRestore(liveDb, marker, sidecar) { true },
        )
    }

    // ── Failure classification ──

    @Test
    fun classifyBackupFailureMapsAllRequiredStates() {
        assertEquals(
            BackupFailureKind.FOLDER_UNAVAILABLE,
            classifyBackupFailure("Backup folder permission was lost."),
        )
        assertEquals(
            BackupFailureKind.FOLDER_UNAVAILABLE,
            classifyBackupFailure("failed", SecurityException("No persistable permission")),
        )
        assertEquals(
            BackupFailureKind.NO_SPACE,
            classifyBackupFailure("Couldn't finish: destination may be out of space (ENOSPC)"),
        )
        assertEquals(
            BackupFailureKind.UNREADABLE_OR_UNSUPPORTED,
            classifyBackupFailure("That file is not a NOOP backup"),
        )
        assertEquals(
            BackupFailureKind.STOPPED_PART_WAY,
            classifyBackupFailure("Import cancelled before anything changed."),
        )
        assertEquals(
            BackupFailureKind.BUSY,
            classifyBackupFailure("A backup is currently running. Wait for it to finish."),
        )
    }

    // ── No Sage API key guarantee ──

    @Test
    fun noSageApiKeyIsWhitelistedOrWrittenToBackupArchive() {
        val forbiddenTerms = listOf("api", "key", "token", "secret", "sage", "password", "credential")
        for (whitelistKey in BackupSettingsCodec.WHITELIST.keys) {
            val lower = whitelistKey.lowercase()
            for (term in forbiddenTerms) {
                assertFalse(
                    "Whitelist key '$whitelistKey' must not carry secrets ('$term')",
                    lower.contains(term),
                )
            }
        }

        val secretValue = "sk-ant-api03-SUPER-SECRET-SAGE-KEY-9999"
        val encoded = BackupSettingsCodec.encode(
            mapOf(
                "profile.age" to 35,
                "api_key" to secretValue,
                "sage.apiKey" to secretValue,
                "ai.api_key" to secretValue,
                "noop_ai_secure_prefs" to secretValue,
            ),
        )
        assertNotNull(encoded)
        assertFalse(encoded!!.contains(secretValue))
        assertFalse(encoded.contains("api_key"))
        assertFalse(encoded.contains("sage"))

        // Also verify a written .noopbak archive contains no secret value.
        val fakeDb = tmp.newFile("fake.sqlite").apply { writeText("SQLite format 3\u0000dummy") }
        val archive = File(tmp.root, "out.noopbak")
        DataBackup.writeBackupZip(fakeDb, archive, settingsJson = encoded)
        ZipInputStream(archive.inputStream()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val bytes = zip.readBytes().toString(Charsets.UTF_8)
                assertFalse("Archive entry ${entry.name} must never contain API key", bytes.contains(secretValue))
                entry = zip.nextEntry
            }
        }
    }
}
