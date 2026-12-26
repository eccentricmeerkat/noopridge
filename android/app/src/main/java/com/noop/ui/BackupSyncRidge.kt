package com.noop.ui

import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.R
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import com.noop.ui.ridge.RidgeEyebrow
import com.noop.ui.ridge.RidgeIcons
import com.noop.ui.ridge.RidgeSheet
import java.util.Locale

// MARK: - Backup & restore, Ridge board (RS-12f, Backup.dc.html)
//
// 1. Last backup card: shield icon, relative time, filename + size, inline stale warning, Back up now.
// 2. Schedule card: Daily backup switch, Time, Folder with Change, Keep 7 / 14 / 30 (off dims the rest),
//    followed by the unencrypted + no-Sage-API-key warning.
// 3. Restore section: red-tinted side-file banner + rows for WHOOP, Noop (Forge orange, Aura blue), OpenStrap.
// 4. Restore sheet: "Restore from X", found files + "Choose another file…", inline "Replace all current data?" confirm.

/** What the Ridge Backup page shows and does; the state stays in [BackupSyncScreen]. */
internal class BackupRidgeModel(
    val lastMs: Long,
    val folder: String?,
    val auto: Boolean,
    val stale: Boolean,
    val keep: Int,
    val backupMinute: Int,
    val busy: Boolean,
    val onAuto: (Boolean) -> Unit,
    val onPickFolder: () -> Unit,
    val onKeep: (Int) -> Unit,
    val onTime: (Int) -> Unit,
    val onBackupNow: () -> Unit,
    /** The Restore section's rows: WHOOP export, Noop backup, OpenStrap backup. */
    val restoreRows: List<RestoreSourceRow> = emptyList(),
    /** The restore row whose import runs, or null. */
    val restoreBusyKey: String? = null,
    /** Last backup's filename, if recorded on this device. */
    val lastFileName: String? = null,
    /** Last backup's compressed byte size (0 when unknown). */
    val lastFileBytes: Long = 0L,
    /** True when a folder URI is saved but its persisted SAF write grant is gone (e.g. after restore). */
    val folderPermissionLost: Boolean = false,
    /** One-shot notice shown if a previous restore was interrupted part-way and rolled back. */
    val interruptedRestoreNotice: String? = null,
    /** Dismiss callback for [interruptedRestoreNotice]. */
    val onDismissInterruptedNotice: () -> Unit = {},
)

/** One row of the Restore section: the source's tile, its name and line, and its done pill. */
internal class RestoreSourceRow(
    val key: String,
    val title: String,
    val description: androidx.compose.ui.text.AnnotatedString,
    /** The source's own app image; null draws the plain ring tile (no WHOOP mark, AGENTS.md). */
    @androidx.annotation.DrawableRes val art: Int?,
    val action: String,
    val doneLabel: String,
    val done: Boolean,
    val onClick: () -> Unit,
)

/** Retention choices offered on the RS-12f board; a stored count outside them is kept selectable. */
private val RIDGE_KEEP = listOf(7, 14, 30)

/** Format a byte count cleanly for backup cards and restore sheets (e.g. "38.0 MB" or "840 KB"). */
internal fun formatBackupSize(bytes: Long): String {
    if (bytes <= 0L) return ""
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
        String.format(Locale.getDefault(), "%.1f MB", mb)
    } else {
        val kb = (bytes / 1024.0).coerceAtLeast(1.0)
        String.format(Locale.getDefault(), "%.0f KB", kb)
    }
}

internal fun LazyListScope.backupRidgeItems(m: BackupRidgeModel) {
    item { BackupLastCard(m) }
    item {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RidgeEyebrow(
                stringResource(R.string.rs12f_backup_schedule_eyebrow),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            BackupSettingsCard(m)
            Text(
                stringResource(R.string.rs12f_backup_unencrypted_note),
                style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 17.sp),
                color = Ridge.inkSubtle,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
    if (m.restoreRows.isNotEmpty()) {
        item {
            Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RidgeEyebrow(
                    stringResource(R.string.rs12f_backup_restore_eyebrow),
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                Row(
                    Modifier.fillMaxWidth()
                        .background(Ridge.stateDepleted.copy(alpha = 0.08f), RoundedCornerShape(Ridge.radiusMd))
                        .border(1.dp, Ridge.stateDepleted.copy(alpha = 0.32f), RoundedCornerShape(Ridge.radiusMd))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        RidgeIcons.alertTriangle,
                        contentDescription = null,
                        tint = Ridge.stateDepleted,
                        modifier = Modifier.padding(top = 1.dp).size(18.dp),
                    )
                    Text(
                        stringResource(R.string.rs12f_backup_restore_banner),
                        style = RidgeType.bodySm.copy(fontSize = 13.sp, lineHeight = 19.sp),
                        color = Ridge.ink,
                        modifier = Modifier.weight(1f),
                    )
                }
                GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 2.dp)) {
                    Column(Modifier.fillMaxWidth()) {
                        m.restoreRows.forEachIndexed { i, r ->
                            if (i > 0) BackupHairline()
                            RestoreRow(r, working = m.restoreBusyKey == r.key, anyBusy = m.busy)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BackupLastCard(m: BackupRidgeModel) {
    val shieldTint = if (m.stale || m.folderPermissionLost) Ridge.stateLow else Ridge.brand
    val detailLine = remember(m.lastFileName, m.lastFileBytes, m.folder) {
        val sizeStr = formatBackupSize(m.lastFileBytes)
        when {
            !m.lastFileName.isNullOrBlank() && sizeStr.isNotEmpty() -> "${m.lastFileName} · $sizeStr"
            !m.lastFileName.isNullOrBlank() -> m.lastFileName
            !m.folder.isNullOrBlank() -> m.folder
            else -> null
        }
    }
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    RidgeIcons.shieldCheck,
                    contentDescription = null,
                    tint = shieldTint,
                    modifier = Modifier.size(26.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    RidgeEyebrow(stringResource(R.string.backup_ridge_last))
                    Text(
                        if (m.lastMs > 0L) {
                            DateUtils.getRelativeTimeSpanString(m.lastMs).toString()
                        } else {
                            stringResource(R.string.backup_ridge_none)
                        },
                        style = RidgeType.titleSm.copy(fontSize = 22.sp, lineHeight = 26.sp),
                        color = Ridge.ink,
                    )
                    if (detailLine != null) {
                        Text(
                            detailLine,
                            style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp),
                            color = Ridge.inkSubtle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (m.stale) {
                Text(
                    stringResource(R.string.rs12f_backup_stale),
                    style = RidgeType.bodySm.copy(fontSize = 13.sp, lineHeight = 19.sp),
                    color = Ridge.ink,
                    modifier = Modifier.fillMaxWidth()
                        .background(Ridge.stateLow.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                        .border(1.dp, Ridge.stateLow.copy(alpha = 0.40f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
            if (m.folderPermissionLost) {
                Column(
                    Modifier.fillMaxWidth()
                        .background(Ridge.stateLow.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                        .border(1.dp, Ridge.stateLow.copy(alpha = 0.40f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(R.string.rs12f_folder_perm_lost),
                        style = RidgeType.bodySm.copy(fontSize = 13.sp, lineHeight = 19.sp),
                        color = Ridge.ink,
                    )
                    RidgeButton(
                        text = stringResource(R.string.rs12f_action_choose_folder),
                        onClick = m.onPickFolder,
                        kind = RidgeButtonKind.Secondary,
                        enabled = !m.busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (m.interruptedRestoreNotice != null) {
                Column(
                    Modifier.fillMaxWidth()
                        .background(Ridge.stateDepleted.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                        .border(1.dp, Ridge.stateDepleted.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        m.interruptedRestoreNotice,
                        style = RidgeType.bodySm.copy(fontSize = 13.sp, lineHeight = 19.sp),
                        color = Ridge.ink,
                    )
                    Text(
                        stringResource(R.string.l10n_components_close_bbfa773e),
                        style = RidgeType.bodySm.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                        color = Ridge.brand,
                        modifier = Modifier.clickable(role = Role.Button, onClick = m.onDismissInterruptedNotice),
                    )
                }
            }
            RidgeButton(
                text = if (m.busy && m.restoreBusyKey == null) {
                    stringResource(R.string.rs12f_backup_backing_up)
                } else {
                    stringResource(R.string.backup_ridge_now)
                },
                onClick = m.onBackupNow,
                enabled = m.folder != null && !m.folderPermissionLost && !m.busy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun BackupSettingsCard(m: BackupRidgeModel) {
    val scheduleEnabled = m.auto && !m.busy
    val scheduleAlpha = if (m.auto) 1f else 0.45f
    val folderNeedsAction = m.folder == null || m.folderPermissionLost
    val folderAlpha = if (m.auto || folderNeedsAction) 1f else 0.45f

    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 2.dp)) {
        Column {
            // 1. Daily backup switch
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    RidgeIcons.backupHistory,
                    contentDescription = null,
                    tint = Ridge.brand,
                    modifier = Modifier.size(22.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        stringResource(R.string.rs12f_backup_daily_title),
                        style = RidgeType.body.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
                        color = Ridge.ink,
                    )
                    Text(
                        stringResource(R.string.rs12f_backup_daily_sub),
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp),
                        color = Ridge.inkSubtle,
                    )
                }
                RidgeSwitch(
                    on = m.auto,
                    description = stringResource(R.string.rs12f_backup_daily_title),
                    onChange = { next ->
                        if (m.busy) return@RidgeSwitch
                        if (next && folderNeedsAction) {
                            m.onPickFolder()
                        } else {
                            m.onAuto(next)
                        }
                    },
                )
            }

            // 2. Time
            BackupHairline()
            Row(
                Modifier.fillMaxWidth().alpha(scheduleAlpha).heightIn(min = 60.dp).padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    RidgeIcons.cycle,
                    contentDescription = null,
                    tint = Ridge.charge,
                    modifier = Modifier.size(22.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        stringResource(R.string.rs12f_backup_time_title),
                        style = RidgeType.body.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
                        color = Ridge.ink,
                    )
                    Text(
                        stringResource(R.string.rs12f_backup_time_sub),
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp),
                        color = Ridge.inkSubtle,
                    )
                }
                TimeChip(
                    minutes = m.backupMinute,
                    accessibilityLabel = stringResource(R.string.rs12f_backup_time_title),
                    onPicked = { if (scheduleEnabled) m.onTime(it) },
                    ridgeFigure = true,
                )
                Icon(
                    RidgeIcons.chevronRight,
                    contentDescription = null,
                    tint = Ridge.inkSubtle,
                    modifier = Modifier.size(16.dp),
                )
            }

            // 3. Folder
            BackupHairline()
            Row(
                Modifier.fillMaxWidth()
                    .alpha(folderAlpha)
                    .heightIn(min = 60.dp)
                    .clickable(role = Role.Button, enabled = !m.busy, onClick = m.onPickFolder)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    RidgeIcons.folder,
                    contentDescription = null,
                    tint = Ridge.effort,
                    modifier = Modifier.size(22.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        stringResource(R.string.rs12f_backup_folder_title),
                        style = RidgeType.body.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
                        color = Ridge.ink,
                    )
                    Text(
                        m.folder ?: stringResource(R.string.backup_ridge_no_folder),
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp),
                        color = Ridge.inkSubtle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    stringResource(if (folderNeedsAction) R.string.backup_ridge_choose else R.string.backup_ridge_change),
                    style = RidgeType.bodySm.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                    color = Ridge.brand,
                )
                Icon(
                    RidgeIcons.chevronRight,
                    contentDescription = null,
                    tint = Ridge.inkSubtle,
                    modifier = Modifier.size(16.dp),
                )
            }

            // 4. Keep (7, 14, 30)
            BackupHairline()
            Column(
                Modifier.fillMaxWidth().alpha(scheduleAlpha).padding(top = 14.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(
                        RidgeIcons.layers,
                        contentDescription = null,
                        tint = Ridge.dataHrv,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            stringResource(R.string.rs12f_backup_keep_title),
                            style = RidgeType.body.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
                            color = Ridge.ink,
                        )
                        Text(
                            stringResource(R.string.rs12f_backup_keep_sub),
                            style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp),
                            color = Ridge.inkSubtle,
                        )
                    }
                }
                val options = (RIDGE_KEEP + m.keep).distinct().sorted()
                val keepGroupA11y = stringResource(R.string.rs12f_backup_keep_a11y)
                Row(
                    Modifier.fillMaxWidth()
                        .padding(start = 36.dp)
                        .clip(RoundedCornerShape(Ridge.radiusPill))
                        .background(Ridge.glassFill)
                        .border(1.dp, Ridge.glassStroke, RoundedCornerShape(Ridge.radiusPill))
                        .padding(3.dp)
                        .semantics { contentDescription = keepGroupA11y },
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    options.forEach { n ->
                        val on = n == m.keep
                        Box(
                            Modifier.weight(1f)
                                .height(32.dp)
                                .clip(RoundedCornerShape(Ridge.radiusPill))
                                .background(if (on) Ridge.brand else Color.Transparent)
                                .clickable(role = Role.Button, enabled = scheduleEnabled) { m.onKeep(n) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                stringResource(R.string.rs12f_backup_keep_copies, n),
                                style = RidgeType.bodySm.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                                color = if (on) Ridge.inkOnLiquid else Ridge.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RestoreRow(r: RestoreSourceRow, working: Boolean, anyBusy: Boolean) {
    val a11y = if (r.done) {
        stringResource(R.string.backup_ridge_row_done_a11y, r.title, r.doneLabel)
    } else {
        stringResource(R.string.backup_ridge_row_a11y, r.action, r.title)
    }
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 68.dp)
            .clickable(role = Role.Button, enabled = !anyBusy, onClickLabel = a11y, onClick = r.onClick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (r.art == RIDGE_APP_ICON_ART) {
            RidgeAppIconArt(36.dp, 10.dp)
        } else if (r.art != null) {
            Image(
                painterResource(r.art),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)),
            )
        } else {
            // A plain ring on black, as on the Bring your history step; no WHOOP mark (AGENTS.md).
            Box(
                Modifier.size(36.dp).background(RidgeShade.c000000, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(18.dp).border(2.dp, RidgeShade.cFFFFFF, CircleShape))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                r.title,
                style = RidgeType.body.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
                color = Ridge.ink,
            )
            Text(
                r.description,
                style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 17.sp),
                color = Ridge.inkSubtle,
            )
        }
        if (working) {
            Box(
                Modifier.height(24.dp)
                    .clip(RoundedCornerShape(Ridge.radiusPill))
                    .background(Ridge.brand.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.backup_ridge_working),
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = Ridge.brand,
                )
            }
        } else if (r.done) {
            Box(
                Modifier.height(24.dp)
                    .clip(RoundedCornerShape(Ridge.radiusPill))
                    .background(Ridge.brand.copy(alpha = 0.12f))
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    r.doneLabel,
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = Ridge.brand,
                )
            }
        }
        Icon(
            RidgeIcons.chevronRight,
            contentDescription = null,
            tint = Ridge.inkSubtle,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun BackupHairline() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
}

/**
 * The board's "Restore from X" sheet: found backup files (newest first) plus "Choose another file…".
 * Selecting a file transitions inline to the "Replace all current data?" confirmation (Cancel left,
 * Replace right) for full-DB restores, or an additive-import confirmation for WHOOP / OpenStrap.
 */
@Composable
internal fun BackupRestoreSheet(
    sourceTitle: String = "Noop",
    replacesAllData: Boolean = true,
    snapshots: List<BackupSync.SnapshotDoc>,
    onChooseAnotherFile: () -> Unit = {},
    onRestore: (label: String, uri: android.net.Uri) -> Unit,
    onDismiss: () -> Unit,
) {
    var picked by remember { mutableStateOf<Pair<String, android.net.Uri>?>(null) }
    RidgeSheet(onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(R.string.rs12f_restore_sheet_title, sourceTitle),
                style = RidgeType.titleLg.copy(fontSize = 26.sp, lineHeight = 30.sp),
                color = Ridge.ink,
            )
            Text(
                stringResource(
                    if (replacesAllData) R.string.rs12f_restore_sheet_sub_folder
                    else R.string.rs12f_restore_sheet_sub_pick,
                ),
                style = RidgeType.bodySm,
                color = Ridge.inkMuted,
            )
            val choice = picked
            if (choice == null) {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    snapshots.forEach { snap ->
                        val whenLabel = if (snap.timeMs > 0L) {
                            DateUtils.getRelativeTimeSpanString(snap.timeMs).toString()
                        } else {
                            null
                        }
                        val sizeLabel = formatBackupSize(snap.sizeBytes)
                        val meta = listOfNotNull(sizeLabel.takeIf { it.isNotEmpty() }, whenLabel).joinToString(" · ")
                        BackupHairline()
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    snap.name,
                                    style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
                                    color = Ridge.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (meta.isNotEmpty()) {
                                    Text(meta, style = RidgeType.bodySm.copy(fontSize = 12.sp), color = Ridge.inkSubtle)
                                }
                            }
                            Text(
                                stringResource(R.string.backup_ridge_restore_one),
                                style = RidgeType.bodySm.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                                color = Ridge.brand,
                                modifier = Modifier.clip(RoundedCornerShape(Ridge.radiusSm))
                                    .clickable(role = Role.Button) { picked = snap.name to snap.uri }
                                    .padding(8.dp),
                            )
                        }
                    }
                    // Final row: "Choose another file…"
                    BackupHairline()
                    Row(
                        Modifier.fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable(role = Role.Button, onClick = onChooseAnotherFile)
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                stringResource(R.string.rs12f_restore_choose_other),
                                style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
                                color = Ridge.ink,
                            )
                            Text(
                                stringResource(R.string.rs12f_restore_choose_other_sub),
                                style = RidgeType.bodySm.copy(fontSize = 12.sp),
                                color = Ridge.inkSubtle,
                            )
                        }
                        Text(
                            stringResource(R.string.rs12f_restore_browse),
                            style = RidgeType.bodySm.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                            color = Ridge.brand,
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxWidth()
                        .background(Ridge.stateDepleted.copy(alpha = 0.08f), RoundedCornerShape(Ridge.radiusMd))
                        .border(1.dp, Ridge.stateDepleted.copy(alpha = 0.40f), RoundedCornerShape(Ridge.radiusMd))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        if (replacesAllData) {
                            stringResource(R.string.l10n_backup_sync_screen_replace_all_current_data_e9244799)
                        } else {
                            stringResource(R.string.rs12f_restore_add_confirm_title, sourceTitle)
                        },
                        style = RidgeType.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                        color = Ridge.ink,
                    )
                    Text(
                        if (replacesAllData) {
                            stringResource(R.string.l10n_backup_sync_screen_replace_all_current_data_with_label_b7799a16, choice.first)
                        } else {
                            stringResource(R.string.rs12f_restore_add_confirm_body)
                        },
                        style = RidgeType.bodySm.copy(fontSize = 13.sp, lineHeight = 19.sp),
                        color = Ridge.inkMuted,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RidgeButton(
                            text = stringResource(R.string.l10n_backup_sync_screen_cancel_77dfd213),
                            onClick = { picked = null },
                            kind = RidgeButtonKind.Secondary,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            Modifier.weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(Ridge.radiusPill))
                                .background(if (replacesAllData) Ridge.stateDepleted else Ridge.brand)
                                .clickable(role = Role.Button) { onRestore(choice.first, choice.second) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                stringResource(
                                    if (replacesAllData) R.string.l10n_backup_sync_screen_replace_a7cf7b25
                                    else R.string.backup_ridge_import,
                                ),
                                style = RidgeType.body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                                color = Ridge.inkOnLiquid,
                            )
                        }
                    }
                }
            }
        }
    }
}
