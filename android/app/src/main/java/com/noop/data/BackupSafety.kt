package com.noop.data

import java.io.File
import java.util.concurrent.atomic.AtomicReference

/**
 * Process-wide mutual exclusion between backup writes and restore imports (RS-12f).
 *
 * A scheduled or manual backup and a restore must never overlap: a restore closes and replaces the
 * live database file while a backup checkpoints and streams it. Pure JVM so unit tests can verify
 * every lock transition without Android components.
 */
object BackupOperationLock {

    /** Which backup/restore operation currently holds the lock. */
    enum class Operation { BACKUP, RESTORE }

    private val current = AtomicReference<Operation?>(null)

    /** Acquire the lock for [op]; returns false if any backup or restore is already running. */
    fun tryAcquire(op: Operation): Boolean = current.compareAndSet(null, op)

    /** Release the lock if currently held by [op]. */
    fun release(op: Operation) {
        current.compareAndSet(op, null)
    }

    /** The currently active operation, or null when idle. */
    fun active(): Operation? = current.get()

    /** Run [block] while holding [op], or return [onBusy] with the blocking operation if busy. */
    inline fun <T> withLock(
        op: Operation,
        onBusy: (Operation) -> T,
        block: () -> T,
    ): T {
        if (!tryAcquire(op)) {
            return onBusy(active() ?: op)
        }
        return try {
            block()
        } finally {
            release(op)
        }
    }
}

/**
 * Failure categories for backup and restore operations (RS-12f), each mapped by the UI to one clear
 * recovery action.
 */
enum class BackupFailureKind {
    FOLDER_UNAVAILABLE,
    NO_SPACE,
    UNREADABLE_OR_UNSUPPORTED,
    STOPPED_PART_WAY,
    BUSY,
    OTHER,
}

/**
 * Classify a backup or restore failure message / exception into a [BackupFailureKind] so the screen
 * can offer one targeted recovery action (choose folder, free space, choose another file, try again).
 */
fun classifyBackupFailure(message: String?, cause: Throwable? = null): BackupFailureKind {
    if (cause is SecurityException) return BackupFailureKind.FOLDER_UNAVAILABLE
    val text = buildString {
        if (message != null) append(message.lowercase())
        val causeMsg = cause?.message?.lowercase()
        if (causeMsg != null) {
            if (isNotEmpty()) append(' ')
            append(causeMsg)
        }
    }
    return when {
        text.contains("enospc") ||
            text.contains("no space") ||
            text.contains("out of space") ||
            text.contains("disk full") ||
            text.contains("file written was incomplete") -> BackupFailureKind.NO_SPACE

        text.contains("already running") ||
            text.contains("wait for it to finish") ||
            text.contains("currently running") -> BackupFailureKind.BUSY

        text.contains("cancelled") ||
            text.contains("stopped part-way") ||
            text.contains("interrupted") ||
            text.contains("rolled back") -> BackupFailureKind.STOPPED_PART_WAY

        text.contains("folder") ||
            text.contains("permission") ||
            text.contains("tree") -> BackupFailureKind.FOLDER_UNAVAILABLE

        text.contains("not a noop backup") ||
            text.contains("doesn't contain") ||
            text.contains("damaged") ||
            text.contains("corrupt") ||
            text.contains("newer version") ||
            text.contains("another noop app") ||
            text.contains("another app's database") ||
            text.contains("too large") ||
            text.contains("could not read") ||
            text.contains("could not open") -> BackupFailureKind.UNREADABLE_OR_UNSUPPORTED

        else -> BackupFailureKind.OTHER
    }
}

/**
 * Write a complete safety copy of [liveDb] to [sidecar] before a destructive restore begins.
 *
 * Returns true when [liveDb] does not exist (fresh install) or when [sidecar] was written and matches
 * [liveDb]'s exact byte length. Returns false (and cleans up any partial [sidecar]) if the copy
 * fails, so the caller can abort before touching [liveDb].
 */
fun writeSidecarOrAbort(
    liveDb: File,
    sidecar: File,
    copy: (src: File, dst: File) -> Unit = { src, dst -> src.copyTo(dst, overwrite = true) },
): Boolean {
    if (!liveDb.exists()) return true
    val expectedBytes = liveDb.length()
    return runCatching {
        sidecar.delete()
        copy(liveDb, sidecar)
        val ok = sidecar.exists() && sidecar.length() == expectedBytes
        if (!ok) sidecar.delete()
        ok
    }.getOrElse {
        runCatching { sidecar.delete() }
        false
    }
}

/** Outcome of checking for a restore that was interrupted mid-copy (e.g. process kill). */
enum class InterruptedRestoreOutcome {
    /** No interrupted-restore marker was present. */
    NONE,
    /** The live DB was healthy despite the marker; marker cleaned up. */
    COMPLETED_CLEAN,
    /** The live DB was missing or corrupt and was rolled back from the sidecar copy. */
    ROLLED_BACK,
    /** The live DB was corrupt and no usable sidecar existed to roll back from. */
    FAILED,
}

/**
 * Recover from a restore that was killed between overwriting [dbFile] and finishing verification.
 *
 * Pure filesystem logic with an injectable [isDbHealthy] probe so plain JVM unit tests can exercise
 * every branch without Android SQLite.
 */
fun recoverInterruptedRestore(
    dbFile: File,
    markerFile: File,
    sidecarFile: File,
    isDbHealthy: (File) -> Boolean,
): InterruptedRestoreOutcome {
    if (!markerFile.exists()) return InterruptedRestoreOutcome.NONE
    if (dbFile.exists() && runCatching { isDbHealthy(dbFile) }.getOrDefault(false)) {
        runCatching { markerFile.delete() }
        return InterruptedRestoreOutcome.COMPLETED_CLEAN
    }
    if (sidecarFile.exists()) {
        val restored = runCatching {
            sidecarFile.copyTo(dbFile, overwrite = true)
            File(dbFile.path + "-wal").delete()
            File(dbFile.path + "-shm").delete()
            true
        }.getOrDefault(false)
        if (restored) {
            runCatching { markerFile.delete() }
            return InterruptedRestoreOutcome.ROLLED_BACK
        }
    }
    runCatching { markerFile.delete() }
    return InterruptedRestoreOutcome.FAILED
}
