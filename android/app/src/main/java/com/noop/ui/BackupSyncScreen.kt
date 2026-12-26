package com.noop.ui

import com.noop.R
import androidx.compose.ui.res.stringResource
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Warning
import com.noop.ui.haptic.AlertDialog
import com.noop.ui.haptic.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.noop.data.BackupFailureKind
import com.noop.data.DataBackup
import com.noop.data.classifyBackupFailure
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.ingest.WhoopCsvImporter
import com.noop.ingest.OpenStrapImporter
import com.noop.data.ImportSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Backup & Sync (Phase 1 - folder). Apple mirror of `BackupSyncView`: pick a folder, turn on the
 * opt-in daily auto-backup, back up now, or restore. Snapshots are the existing `.noopbak` whole-DB
 * format ([DataBackup]). Point the folder at a Google Drive / Dropbox sync app for off-device backup
 * with no in-app cloud account.
 *
 * Must-fixes baked in here:
 *  1. Restore lists the snapshots in the CHOSEN folder (newest-first) and lets the user pick one,
 *     rather than re-prompting with an unrelated document picker. A tightened file fallback exists
 *     only for folders we can't enumerate / legacy files.
 *  2. An explicit in-app confirm dialog fires before any destructive restore call.
 *  3. The file-fallback picker is tightened off the all-files wildcard to the backup MIME types, and
 *     the live [DataBackup.importFrom] now also rejects a foreign-but-valid SQLite (Mac/GRDB or other-app DB).
 */
@Composable
fun BackupSyncScreen(vm: AppViewModel? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var treeUri by remember { mutableStateOf(BackupSyncPrefs.treeUri(context)) }
    var auto by remember { mutableStateOf(BackupSyncPrefs.autoEnabled(context)) }
    var lastMs by remember { mutableStateOf(BackupSyncPrefs.lastBackupMs(context)) }
    var lastFileName by remember { mutableStateOf(BackupSyncPrefs.lastBackupName(context)) }
    var lastFileBytes by remember { mutableStateOf(BackupSyncPrefs.lastBackupBytes(context)) }
    var folderPermLost by remember {
        mutableStateOf(treeUri != null && !BackupSync.hasFolderPermission(context, treeUri))
    }
    var interruptedNotice by remember { mutableStateOf(BackupSyncPrefs.interruptedRestoreNotice(context)) }
    var busy by remember { mutableStateOf(false) }
    // #1014 family & RS-12f: classified failure with one clear recovery action.
    var backupFailure by remember { mutableStateOf<Pair<BackupFailureKind, String>?>(null) }
    // How many dated snapshots to keep; pruning deletes the oldest beyond this (BackupSync.snapshotsToPrune).
    var keep by remember { mutableStateOf(BackupSyncPrefs.keepCount(context)) }
    var keepMenu by remember { mutableStateOf(false) }
    // Time-of-day the daily backup runs (minutes since midnight); default 01:00, user-adjustable.
    var backupMinute by remember { mutableStateOf(BackupSyncPrefs.backupMinute(context)) }

    // Restore sheet state: which source is open ("noop", "whoop", "openstrap"), found snapshots, and pending confirm.
    var activeRestoreSource by remember { mutableStateOf<String?>(null) }
    var snapshots by remember { mutableStateOf<List<BackupSync.SnapshotDoc>>(emptyList()) }

    // The Restore section (Backup.dc.html, 20.12): WHOOP and OpenStrap files add to this phone's history through the
    // shared import runner; a Noop backup goes through the restore below. Done states read what is already stored.
    var restoreKey by remember { mutableStateOf<String?>(null) }
    var whoopDays by remember { mutableStateOf(0) }
    var openStrapDays by remember { mutableStateOf(0) }
    val importRunning by DataImportRunner.running.collectAsStateWithLifecycle()
    suspend fun refreshRestoreCounts() {
        val repo = vm?.repo ?: return
        whoopDays = repo.appleDailyCount(WhoopCsvImporter.WHOOP_DEVICE, "0000-01-01", "9999-12-31")
        openStrapDays = repo.metricSeriesKeyCount(OpenStrapImporter.SOURCE_ID, OpenStrapImporter.DAY_KEY)
    }
    LaunchedEffect(vm) { refreshRestoreCounts() }
    fun runFileImport(key: String, block: suspend () -> ImportSummary) {
        restoreKey = key
        val started = DataImportRunner.start(
            block = block,
            onError = { ImportSummary.failure("Import", it.message ?: "failed") },
        ) { summary ->
            refreshRestoreCounts()
            Toast.makeText(context, summary.message, Toast.LENGTH_LONG).show()
        }
        if (!started) Toast.makeText(context, context.getString(R.string.import_already_running), Toast.LENGTH_LONG).show()
    }
    val whoopFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val repo = vm?.repo
        if (uri != null && repo != null) runFileImport("whoop") { WhoopCsvImporter.importZip(context, uri, repo) }
    }
    val openStrapFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val v = vm
        if (uri != null && v != null) runFileImport("openstrap") { OpenStrapImporter.importExport(context, uri, v.repo).also { v.loadWorkouts() } }
    }
    var showSnapshotPicker by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<Pair<String, Uri>?>(null) }

    // Runs the actual destructive restore for a chosen backup Uri. [BackupImportRunner] does the work off the main thread
    // on the app's own scope, shows the progress dialog, and restarts the app itself when the database was swapped (#57: a
    // long-lived repository and strap link would otherwise keep a DAO on the old, closed database).
    fun runRestore(uri: Uri) {
        busy = true // stays set through the restart rather than accepting taps against a database swapped underneath it
        BackupImportRunner.start(context, uri) { r ->
            busy = false
            when (r) {
                is DataBackup.ImportResult.NeedsRestart -> Unit // the runner restarts the app itself
                is DataBackup.ImportResult.Failed -> backupFailure = classifyBackupFailure(r.message) to r.message
                is DataBackup.ImportResult.TooLarge -> backupFailure = BackupFailureKind.UNREADABLE_OR_UNSUPPORTED to r.message
            }
        }
    }

    val pickFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        BackupSyncPrefs.setTreeUri(context, uri)
        treeUri = uri
        folderPermLost = !BackupSync.hasFolderPermission(context, uri)
        runCatching { BackupSync.reschedule(context) }
    }

    // Must-fix #1 + #3: the FILE fallback is tightened to the backup MIME types (was `*/*`). Used only
    // when the chosen folder holds no snapshots, or to restore a one-off file from elsewhere. The chosen
    // file still passes through importFrom's full validation (magic + Room/GRDB-origin) and the same
    // confirm dialog before it overwrites anything.
    val pickRestoreFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        pendingRestore = "the selected file" to uri
    }

    fun backupNow() {
        busy = true
        scope.launch {
            try {
                when (val result = withContext(Dispatchers.IO) { BackupSync.backupNowDetailed(context) }) {
                    is BackupSync.BackupRunResult.Success -> {
                        lastMs = BackupSyncPrefs.lastBackupMs(context)
                        lastFileName = result.fileName
                        lastFileBytes = result.sizeBytes
                        folderPermLost = false
                        val sizeText = formatBackupSize(result.sizeBytes).ifEmpty { result.fileName }
                        Toast.makeText(
                            context,
                            context.getString(R.string.rs12f_backup_written, sizeText),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                    is BackupSync.BackupRunResult.Busy -> {
                        backupFailure = BackupFailureKind.BUSY to context.getString(R.string.rs12f_backup_busy)
                    }
                    is BackupSync.BackupRunResult.Failed -> {
                        if (result.kind == BackupFailureKind.FOLDER_UNAVAILABLE) {
                            folderPermLost = treeUri != null && !BackupSync.hasFolderPermission(context, treeUri)
                        }
                        backupFailure = result.kind to result.message
                    }
                }
            } finally {
                busy = false
            }
        }
    }

    fun openRestoreFor(source: String) {
        if (!ridgeShell) {
            val tree = treeUri
            if (tree == null) {
                pickRestoreFile.launch(RESTORE_MIME_TYPES)
            } else {
                scope.launch {
                    val found = withContext(Dispatchers.IO) {
                        runCatching { BackupSync.listSnapshotDocs(context, tree) }
                            .getOrDefault(emptyList())
                    }
                    if (found.isEmpty()) {
                        pickRestoreFile.launch(RESTORE_MIME_TYPES)
                    } else {
                        snapshots = found
                        showSnapshotPicker = true
                    }
                }
            }
            return
        }
        if (source == "noop" || source == "ridge") {
            val tree = treeUri
            scope.launch {
                val found = if (tree != null) {
                    withContext(Dispatchers.IO) {
                        runCatching { BackupSync.listSnapshotDocs(context, tree) }
                            .getOrDefault(emptyList())
                    }
                } else {
                    emptyList()
                }
                snapshots = found
                activeRestoreSource = source
                showSnapshotPicker = true
            }
        } else {
            snapshots = emptyList()
            activeRestoreSource = source
            showSnapshotPicker = true
        }
    }

    val restoreRows = if (vm == null) emptyList() else listOf(
        RestoreSourceRow(
            "whoop", "WHOOP", androidx.compose.ui.text.AnnotatedString(stringResource(R.string.backup_ridge_whoop_d)), null,
            stringResource(R.string.backup_ridge_import), stringResource(R.string.backup_ridge_imported), whoopDays > 0,
        ) { openRestoreFor("whoop") },
        RestoreSourceRow(
            "ridge", "Ridge", androidx.compose.ui.text.AnnotatedString(stringResource(R.string.restore_ridge_d)), RIDGE_APP_ICON_ART,
            stringResource(R.string.backup_ridge_restore_b), stringResource(R.string.backup_ridge_restored), false,
        ) { openRestoreFor("ridge") },
        RestoreSourceRow(
            "noop", "Noop", noopRestoreLine(), R.drawable.ridge_src_noop,
            stringResource(R.string.backup_ridge_restore_b), stringResource(R.string.backup_ridge_restored), false,
        ) { openRestoreFor("noop") },
        RestoreSourceRow(
            "openstrap", "OpenStrap", androidx.compose.ui.text.AnnotatedString(stringResource(R.string.backup_ridge_openstrap_d)),
            R.drawable.ridge_src_openstrap,
            stringResource(R.string.backup_ridge_restore_b), stringResource(R.string.backup_ridge_restored), openStrapDays > 0,
        ) { openRestoreFor("openstrap") },
    )

    LazyScreenScaffold(
        title = if (ridgeShell) stringResource(R.string.rs12f_backup_title) else uiString(R.string.l10n_backup_sync_screen_backup_sync_81758ffa),
        subtitle = if (ridgeShell) stringResource(R.string.rs12f_backup_subtitle) else "Save a full backup to a folder you choose - point it at Google Drive / Dropbox for off-device sync.",
    ) {
        // 1 · Destination folder
        val folderBlock: LazyListScope.() -> Unit = { item {
            NoopCard(padding = 20.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(uiString(R.string.l10n_backup_sync_screen_backup_folder_2a33df93), style = NoopType.headline, color = Palette.textPrimary)
                    Text(
                        treeUri?.let { "Saving to: ${folderLabel(it)}" }
                            ?: "No folder chosen yet. Pick one your cloud app already syncs, or any local folder.",
                        style = NoopType.footnote, color = Palette.textTertiary,
                    )
                    if (!ridgeShell) Text(
                        uiString(R.string.l10n_backup_sync_screen_tip_a_desktop_drive_dropbox_app_2eaff1e3) +
                            " folder a sync app (e.g. FolderSync / Autosync) keeps in your cloud.",
                        style = NoopType.caption, color = Palette.accent,
                    )
                    // #644: these .noopbak snapshots are a plain, unencrypted ZIP — pointing this folder
                    // at a cloud sync app (per the tip above) also uploads that readable file there.
                    // Say so plainly next to the folder picker, before anyone turns auto-backup on.
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            Icons.Filled.Warning,
                            contentDescription = null,
                            tint = Palette.statusWarning,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            uiString(R.string.l10n_backup_sync_screen_these_backups_are_unencrypted_too_if_53e70fe8),
                            style = NoopType.caption, color = Palette.statusWarning,
                        )
                    }
                    NoopButton(
                        text = if (treeUri == null) "Choose folder" else "Change folder",
                        leadingIcon = Icons.Filled.FolderOpen,
                        kind = NoopButtonKind.Secondary,
                        enabled = !busy,
                        onClick = { pickFolder.launch(null) },
                    )
                }
            }
        } }

        // 2 · Auto-backup + back up now
        val autoBlock: LazyListScope.() -> Unit = { item {
            NoopCard(padding = 20.dp, tint = if (auto && treeUri != null) Palette.accent else null) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (ridgeShell) {
                        Text(stringResource(R.string.backup_ridge_last), style = RidgeType.eyebrow, color = Ridge.inkSubtle)
                        Text(
                            if (lastMs > 0L) DateUtils.getRelativeTimeSpanString(lastMs).toString() else stringResource(R.string.backup_ridge_none),
                            style = RidgeType.titleSm, color = Ridge.ink,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(uiString(R.string.l10n_backup_sync_screen_daily_auto_backup_e5627357), style = NoopType.body, color = Palette.textPrimary)
                            Text(
                                if (ridgeShell) stringResource(R.string.backup_ridge_auto_sub) else uiString(R.string.l10n_backup_sync_screen_writes_a_fresh_dated_backup_to_bd964fc5) +
                                    " the latest $keep. Off by default - flip it on if you want it.",
                                style = NoopType.footnote, color = Palette.textTertiary,
                            )
                        }
                        Spacer(Modifier.width(16.dp))
                        Switch(
                            checked = auto,
                            enabled = treeUri != null && !busy,
                            onCheckedChange = {
                                auto = it
                                BackupSyncPrefs.setAutoEnabled(context, it)
                                runCatching { BackupSync.reschedule(context) }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Palette.surfaceBase,
                                checkedTrackColor = Palette.accent,
                                uncheckedThumbColor = Palette.textSecondary,
                                uncheckedTrackColor = Palette.surfaceInset,
                                uncheckedBorderColor = Palette.hairline,
                            ),
                        )
                    }
                    // Retention: how many dated snapshots to keep. Wired to the existing setKeepCount; the
                    // next backup (auto or "Back up now") prunes the oldest beyond this count.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(uiString(R.string.l10n_backup_sync_screen_keep_last_snapshots_cd5c9ea9), style = NoopType.body, color = Palette.textPrimary)
                            Text(
                                if (ridgeShell) stringResource(R.string.backup_ridge_keep_sub) else uiString(R.string.l10n_backup_sync_screen_older_backups_beyond_this_many_are_00b7daa6) +
                                    " daily backups). For recovery: if data ever corrupts, grab the newest snapshot.",
                                style = NoopType.footnote, color = Palette.textTertiary,
                            )
                        }
                        Spacer(Modifier.width(16.dp))
                        Box {
                            TextButton(
                                enabled = treeUri != null && !busy,
                                onClick = { keepMenu = true },
                            ) {
                                Text(uiString(R.string.l10n_backup_sync_screen_keep_1addd33c, keep), style = NoopType.body, color = Palette.accent)
                            }
                            DropdownMenu(
                                expanded = keepMenu,
                                onDismissRequest = { keepMenu = false },
                            ) {
                                KEEP_OPTIONS.forEach { n ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                uiString(R.string.l10n_backup_sync_screen_n_9e03569f, n),
                                                style = NoopType.body,
                                                color = if (n == keep) Palette.accent else Palette.textPrimary,
                                            )
                                        },
                                        onClick = {
                                            keep = n
                                            BackupSyncPrefs.setKeepCount(context, n)
                                            keepMenu = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                    // Backup time-of-day. Picking a new time re-anchors the schedule immediately
                    // (BackupSync.applyTimeChange); WorkManager isn't exact so it's best-effort.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(uiString(R.string.l10n_backup_sync_screen_backup_time_81557aaa), style = NoopType.body, color = Palette.textPrimary)
                            Text(
                                uiString(R.string.l10n_backup_sync_screen_roughly_when_the_daily_backup_runs_71de04e1),
                                style = NoopType.footnote, color = Palette.textTertiary,
                            )
                        }
                        Spacer(Modifier.width(16.dp))
                        TimeChip(
                            minutes = backupMinute,
                            accessibilityLabel = "Daily backup time",
                            onPicked = { m ->
                                backupMinute = m
                                BackupSyncPrefs.setBackupMinute(context, m)
                                runCatching { BackupSync.applyTimeChange(context) }
                            },
                        )
                    }
                    if (!ridgeShell) Text(
                        if (lastMs > 0L) {
                            "Last backup: ${DateUtils.getRelativeTimeSpanString(lastMs)}"
                        } else {
                            "No backup yet."
                        },
                        style = NoopType.caption, color = Palette.textTertiary,
                    )
                    // Auto is ON but the last SUCCESSFUL backup is stale — the daily catch-up isn't landing
                    // (a lost folder grant, or the app hasn't been opened in a while). backupNow only stamps
                    // lastMs on success, so this surfaces a silently-failing auto-backup instead of it being
                    // discovered only at restore.
                    if (auto && treeUri != null && lastMs > 0L &&
                        BackupSync.isBackupStale(lastMs, System.currentTimeMillis())
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(
                                Icons.Filled.Warning,
                                contentDescription = null,
                                tint = Palette.statusWarning,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                uiString(R.string.l10n_backup_sync_screen_auto_backup_hasn_t_run_in_e3cd484e),
                                style = NoopType.caption, color = Palette.statusWarning,
                                // weight(1f) so the long warning wraps within the Row instead of overflowing
                                // the card on a narrow screen (parity with the iOS row's fixedSize wrap).
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    NoopButton(
                        text = if (busy) "Working…" else "Back up now",
                        leadingIcon = Icons.Filled.CloudUpload,
                        fullWidth = true,
                        enabled = treeUri != null && !busy,
                        onClick = { backupNow() },
                    )
                }
            }
        } }

        // 3 · Restore (must-fix #1: from the chosen folder, newest-first)
        val restoreBlock: LazyListScope.() -> Unit = { item {
            NoopCard(padding = 20.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(uiString(R.string.l10n_backup_sync_screen_restore_3cbe6d6b), style = NoopType.headline, color = Palette.textPrimary)
                    Text(
                        uiString(R.string.l10n_backup_sync_screen_replace_this_device_s_data_with_b8679c51) +
                            " so back up first if unsure.",
                        style = NoopType.footnote, color = Palette.textTertiary,
                    )
                    NoopButton(
                        text = uiString(R.string.l10n_backup_sync_screen_restore_from_a_backup_c28917c6),
                        leadingIcon = Icons.Filled.Restore,
                        kind = NoopButtonKind.Secondary,
                        enabled = !busy,
                        onClick = { openRestoreFor("noop") },
                    )
                }
            }
        } }

        // B2 Hub4 (Backup.dc.html): under Ridge the last backup and the daily switch lead, then the folder, then Restore.
        if (ridgeShell) {
            backupRidgeItems(
                BackupRidgeModel(
                    lastMs = lastMs,
                    folder = treeUri?.let { folderLabel(it) },
                    auto = auto,
                    stale = auto && treeUri != null && lastMs > 0L && BackupSync.isBackupStale(lastMs, System.currentTimeMillis()),
                    keep = keep,
                    backupMinute = backupMinute,
                    busy = busy || importRunning != null,
                    onAuto = {
                        auto = it
                        BackupSyncPrefs.setAutoEnabled(context, it)
                        runCatching { BackupSync.reschedule(context) }
                    },
                    onPickFolder = { pickFolder.launch(null) },
                    onKeep = {
                        keep = it
                        BackupSyncPrefs.setKeepCount(context, it)
                    },
                    onTime = { m ->
                        backupMinute = m
                        BackupSyncPrefs.setBackupMinute(context, m)
                        runCatching { BackupSync.applyTimeChange(context) }
                    },
                    onBackupNow = { backupNow() },
                    restoreRows = restoreRows,
                    restoreBusyKey = restoreKey?.takeIf { importRunning != null },
                    lastFileName = lastFileName,
                    lastFileBytes = lastFileBytes,
                    folderPermissionLost = folderPermLost,
                    interruptedRestoreNotice = interruptedNotice,
                    onDismissInterruptedNotice = {
                        interruptedNotice = null
                        BackupSyncPrefs.setInterruptedRestoreNotice(context, null)
                    },
                ),
            )
        } else { folderBlock(); autoBlock(); restoreBlock() }
    }

    // Must-fix #1 & RS-12f: "Restore from X" sheet with found files + "Choose another file…".
    if (showSnapshotPicker && ridgeShell) {
        val src = activeRestoreSource ?: "noop"
        val sourceTitle = when (src) {
            "whoop" -> "WHOOP"
            "openstrap" -> "OpenStrap"
            "ridge" -> "Ridge"
            else -> "Noop"
        }
        BackupRestoreSheet(
            sourceTitle = sourceTitle,
            replacesAllData = src == "noop" || src == "ridge",
            snapshots = snapshots,
            onChooseAnotherFile = {
                showSnapshotPicker = false
                when (src) {
                    "whoop" -> whoopFile.launch(arrayOf("*/*"))
                    "openstrap" -> openStrapFile.launch(arrayOf("*/*"))
                    else -> pickRestoreFile.launch(RESTORE_MIME_TYPES)
                }
            },
            onRestore = { _, uri ->
                showSnapshotPicker = false
                runRestore(uri)
            },
            onDismiss = { showSnapshotPicker = false },
        )
    } else if (showSnapshotPicker) {
        AlertDialog(
            onDismissRequest = { showSnapshotPicker = false },
            containerColor = Palette.surfaceOverlay,
            title = {
                Text(uiString(R.string.l10n_backup_sync_screen_choose_a_backup_2fbfb0d6), style = NoopType.title2, color = Palette.textPrimary)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        uiString(R.string.l10n_backup_sync_screen_newest_first_restoring_replaces_this_device_97dbcd8b),
                        style = NoopType.footnote, color = Palette.textSecondary,
                    )
                    snapshots.forEach { snap ->
                        // Label + confirmation come from the resolved timeMs carried through from
                        // listSnapshotDocs, so a hand-named / date-only backup still shows a friendly date
                        // (its file-modification date) instead of the raw filename - parity with Swift. Only
                        // when the date is genuinely unknown (timeMs == 0) do we fall back to the name.
                        val whenLabel = if (snap.timeMs > 0L) {
                            DateUtils.getRelativeTimeSpanString(snap.timeMs).toString()
                        } else {
                            snap.name
                        }
                        Text(
                            text = whenLabel,
                            style = NoopType.body,
                            color = Palette.textPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showSnapshotPicker = false
                                    pendingRestore = if (snap.timeMs > 0L) {
                                        "the backup from $whenLabel"
                                    } else {
                                        snap.name
                                    } to snap.uri
                                }
                                .padding(vertical = 10.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSnapshotPicker = false }) {
                    Text(uiString(R.string.l10n_backup_sync_screen_cancel_77dfd213), style = NoopType.body, color = Palette.textSecondary)
                }
            },
        )
    }

    // Must-fix #2: explicit in-app confirm BEFORE any destructive restore call, on every restore path.
    pendingRestore?.let { (label, uri) ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            containerColor = Palette.surfaceOverlay,
            title = {
                Text(uiString(R.string.l10n_backup_sync_screen_replace_all_current_data_e9244799), style = NoopType.title2, color = Palette.textPrimary)
            },
            text = {
                Text(
                    uiString(R.string.l10n_backup_sync_screen_replace_all_current_data_with_label_b7799a16, label),
                    style = NoopType.subhead, color = Palette.textSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    runRestore(uri)
                }) {
                    Text(uiString(R.string.l10n_backup_sync_screen_replace_a7cf7b25), style = NoopType.body, color = Palette.statusCritical)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) {
                    Text(uiString(R.string.l10n_backup_sync_screen_cancel_77dfd213), style = NoopType.body, color = Palette.textSecondary)
                }
            },
        )
    }

    backupFailure?.let { (kind, failure) ->
        val actionLabel = when (kind) {
            BackupFailureKind.FOLDER_UNAVAILABLE -> stringResource(R.string.rs12f_action_choose_folder)
            BackupFailureKind.NO_SPACE -> stringResource(R.string.rs12f_action_free_space)
            BackupFailureKind.UNREADABLE_OR_UNSUPPORTED -> stringResource(R.string.rs12f_action_choose_file)
            BackupFailureKind.STOPPED_PART_WAY -> stringResource(R.string.rs12f_action_try_again)
            BackupFailureKind.BUSY, BackupFailureKind.OTHER -> null
        }
        if (actionLabel != null) {
            AlertDialog(
                onDismissRequest = { backupFailure = null },
                containerColor = Palette.surfaceOverlay,
                text = { Text(failure, style = NoopType.subhead, color = Palette.textSecondary) },
                confirmButton = {
                    TextButton(onClick = {
                        backupFailure = null
                        when (kind) {
                            BackupFailureKind.FOLDER_UNAVAILABLE, BackupFailureKind.NO_SPACE -> pickFolder.launch(null)
                            BackupFailureKind.UNREADABLE_OR_UNSUPPORTED -> pickRestoreFile.launch(RESTORE_MIME_TYPES)
                            BackupFailureKind.STOPPED_PART_WAY -> openRestoreFor("noop")
                            BackupFailureKind.BUSY, BackupFailureKind.OTHER -> Unit
                        }
                    }) {
                        Text(actionLabel, color = Palette.accent)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { backupFailure = null }) {
                        Text(uiString(R.string.l10n_components_close_bbfa773e), color = Palette.textSecondary)
                    }
                },
            )
        } else {
            BackupFailureDialog(message = failure, onDismiss = { backupFailure = null })
        }
    }
}

/**
 * Must-fix #3: the restore file fallback is tightened off the all-files wildcard to the backup
 * container MIME types: the .noopbak ZIP (octet-stream / zip) and a legacy plain SQLite. Anything that
 * slips through still meets importFrom's magic-byte + Room/GRDB-origin validation before it can touch
 * the live DB.
 */
/** Retention choices for the "Keep last snapshots" menu. Each snapshot is a dated .noopbak; the daily
 *  job keeps this many and prunes the oldest. Kept modest — a few days of rollback without hoarding. */
private val KEEP_OPTIONS = listOf(1, 3, 5, 7, 10, 14, 30)

private val RESTORE_MIME_TYPES = arrayOf(
    "application/octet-stream",
    "application/zip",
    "application/x-sqlite3",
)

/** A short, human label for a SAF tree Uri (the part after the volume colon). */
private fun folderLabel(treeUri: Uri): String {
    val seg = treeUri.lastPathSegment ?: return "selected folder"
    return seg.substringAfterLast(':').ifBlank { seg }
}

/** The Noop row's line: the board names the two backup kinds Ridge reads, each in its own colour. */
@Composable
private fun noopRestoreLine(): androidx.compose.ui.text.AnnotatedString {
    val lead = stringResource(R.string.rs12f_backup_noop_lead)
    val forge = "Forge"
    val aura = "Aura"
    val tail = stringResource(R.string.rs12f_backup_noop_supports, forge, aura)
    return androidx.compose.ui.text.buildAnnotatedString {
        append(lead)
        append(' ')
        val start = length
        append(tail)
        listOf(forge to RidgeShade.cFF9F43, aura to Ridge.effort).forEach { (name, colour) ->
            val at = tail.indexOf(name)
            if (at >= 0) {
                addStyle(
                    androidx.compose.ui.text.SpanStyle(color = colour, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
                    start + at, start + at + name.length,
                )
            }
        }
    }
}
