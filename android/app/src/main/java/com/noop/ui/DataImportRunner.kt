package com.noop.ui

import com.noop.data.ImportSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * RS-12g: live progress snapshot for a background data import dialog (`YourData.dc.html`).
 * Supports stepping through phases, hiding to the background, cancelling where safe, and showing
 * a completion summary before dismissal.
 */
internal data class ImportProgressState(
    val title: String,
    val steps: List<String>,
    val stepIndex: Int,
    val detail: String,
    val hidden: Boolean = false,
    val done: Boolean = false,
    val canCancel: Boolean = true,
) {
    val totalSteps: Int get() = steps.size.coerceAtLeast(1)
    val fraction: Float get() = if (done) 1f else ((stepIndex + 1).toFloat() / totalSteps).coerceIn(0.08f, 0.95f)
}

/**
 * RS-5g / FBF-05: one import at a time. [claim] takes the slot only when it is free and names what holds it; [release]
 * frees it. Pulled out of [DataImportRunner] so the claim and release rules are testable without a coroutine scope.
 */
internal class ImportSlot {
    private val _running = MutableStateFlow<String?>(null)

    /** The label of the import holding the slot, or null when none is running. */
    val running: StateFlow<String?> = _running

    /** Take the slot for [label]. False when another import holds it. */
    fun claim(label: String): Boolean = _running.compareAndSet(null, label)

    fun release() {
        _running.value = null
    }

    /** Run [block] holding the slot, releasing it however [block] ends. Null when the slot was taken. */
    suspend fun <T> runClaimed(label: String, block: suspend () -> T): T? {
        if (!claim(label)) return null
        try {
            return block()
        } finally {
            release()
        }
    }
}

/**
 * RS-5g / FBF-05 / RS-12g: runs a Health Connect or file import on the app's own scope, not a screen's.
 * On the screen's scope, leaving the screen cancelled the import mid-read and saved nothing, and two taps
 * could start two imports that overwrote each other. Supports optional live step progress, Hide, and Cancel.
 */
internal object DataImportRunner {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val slot = ImportSlot()
    private val _progress = MutableStateFlow<ImportProgressState?>(null)
    @Volatile private var activeJob: Job? = null

    /** The running import's label (for logs, never shown), or null. Screens disable their import buttons while it is set. */
    val running: StateFlow<String?> = slot.running

    /** Live progress dialog state for RS-12g Your data imports, or null when no dialog is active. */
    val progress: StateFlow<ImportProgressState?> = _progress.asStateFlow()

    /** Hide the progress dialog while the import continues running in the background. */
    fun hideProgress() {
        _progress.value = _progress.value?.copy(hidden = true)
    }

    /** Dismiss a finished progress dialog. */
    fun dismissProgress() {
        if (_progress.value?.done == true) _progress.value = null
    }

    /** Cancel the active import where safe and clear the progress dialog. */
    fun cancel() {
        val current = _progress.value
        if (current != null && !current.canCancel) return
        activeJob?.cancel()
        activeJob = null
        _progress.value = null
    }

    /**
     * Start [block] unless an import is already running (then returns false and nothing starts). A thrown error becomes
     * [onError]'s summary. [onDone] runs on the main thread when it ends, even if the screen that started it has gone.
     */
    fun start(
        label: String = "import",
        block: suspend () -> ImportSummary,
        onError: (Throwable) -> ImportSummary,
        onDone: suspend (ImportSummary) -> Unit,
    ): Boolean {
        if (!slot.claim(label)) return false
        activeJob = scope.launch {
            try {
                val summary = runCatching { block() }.getOrElse {
                    if (it is CancellationException) throw it
                    onError(it)
                }
                withContext(Dispatchers.Main) { onDone(summary) }
            } finally {
                activeJob = null
                slot.release()
            }
        }
        return true
    }

    /**
     * Start an import with RS-12g step progress (Reading -> Importing -> Rebuilding scores & baselines -> Finishing).
     * Calls [onRescore] after a successful import so Today and Trends update, then [onDone] on Main.
     */
    fun startWithProgress(
        label: String,
        title: String,
        steps: List<String>,
        block: suspend () -> ImportSummary,
        onRescore: suspend (ImportSummary) -> Unit = {},
        onError: (Throwable) -> ImportSummary,
        onDone: suspend (ImportSummary) -> Unit,
    ): Boolean {
        if (!slot.claim(label)) return false
        val safeSteps = steps.ifEmpty { listOf("Importing", "Rebuilding scores", "Finishing") }
        _progress.value = ImportProgressState(
            title = title,
            steps = safeSteps,
            stepIndex = 0,
            detail = safeSteps.first(),
            hidden = false,
            done = false,
            canCancel = true,
        )
        activeJob = scope.launch {
            try {
                val importIdx = (safeSteps.size / 2).coerceAtMost(safeSteps.lastIndex)
                _progress.value = _progress.value?.copy(
                    stepIndex = importIdx,
                    detail = safeSteps[importIdx],
                )
                val summary = runCatching { block() }.getOrElse {
                    if (it is CancellationException) throw it
                    onError(it)
                }
                if (summary.totalRows > 0) {
                    val rescoreIdx = (safeSteps.lastIndex - 1).coerceAtLeast(0)
                    _progress.value = _progress.value?.copy(
                        stepIndex = rescoreIdx,
                        detail = safeSteps[rescoreIdx],
                        canCancel = false,
                    )
                    runCatching { onRescore(summary) }
                }
                val current = _progress.value
                if (current != null && !current.hidden) {
                    _progress.value = current.copy(
                        stepIndex = safeSteps.lastIndex,
                        detail = summary.message,
                        done = true,
                        canCancel = false,
                    )
                } else {
                    _progress.value = null
                }
                withContext(Dispatchers.Main) { onDone(summary) }
            } catch (ce: CancellationException) {
                _progress.value = null
                throw ce
            } finally {
                activeJob = null
                slot.release()
            }
        }
        return true
    }
}
