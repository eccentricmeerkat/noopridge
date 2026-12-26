package com.noop.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.R
import com.noop.analytics.AgreementState
import com.noop.analytics.FusionSource
import com.noop.ingest.AiAssistantExporter
import com.noop.ui.haptic.Dialog
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import com.noop.ui.ridge.RidgeIcons
import com.noop.ui.ridge.RidgeSegmentedPills
import com.noop.ui.ridge.RidgeSheet

// MARK: - RS-12g pure helpers & models

/** The three Take data out export flows on the RS-12g Your data board (`YourData.dc.html`). */
internal enum class TakeDataOutKind { SPREADSHEET, PDF_REPORT, AI_ASSISTANT }

/** One tile in the "Latest imports" 2-column grid on "Where your numbers come from". */
internal data class LatestImportTile(
    val label: String,
    val value: String,
    val source: String,
)

/**
 * Resolve the provenance [MetricDataTag] (`Strap`, `Imported`, `Derived`, `Ridge Formula`) for a
 * fused metric key using [RidgeMetricsRegistry] as the single source of truth, with a safe fallback
 * for any key not directly listed in the registry.
 */
internal fun provenanceTagForMetric(metricKey: String, winningSource: FusionSource?): MetricDataTag {
    val norm = metricKey.lowercase().trim()
    val registryKey = when (norm) {
        "charge", "recovery" -> "charge"
        "effort", "strain" -> "effort"
        "rest", "sleep_score" -> "rest"
        "hrv", "avg_hrv" -> "hrv"
        "rhr", "resting_hr" -> "rhr"
        "sleep", "sleep_total_min", "sleep_duration" -> "sleep"
        "steps" -> "steps"
        "spo2", "blood_oxygen" -> "spo2"
        "resp", "resp_rate", "respiratory_rate" -> "resp"
        "skin_temp", "skin_temp_dev" -> "temp"
        "weight" -> "weight"
        "vo2max" -> "vo2"
        "active_kcal", "calories" -> "active"
        else -> norm
    }
    val entry = RidgeMetricsRegistry.entries.firstOrNull {
        it.key == registryKey || norm in it.exploreKeys
    }
    if (entry != null) return entry.tag
    return when (winningSource) {
        FusionSource.APPLE_HEALTH, FusionSource.HEALTH_CONNECT -> MetricDataTag.IMPORTED
        FusionSource.NOOP_COMPUTED, FusionSource.WHOOP_IMPORT -> MetricDataTag.DERIVED
        else -> MetricDataTag.DERIVED
    }
}

/** Human-readable trust tier label for the "Sources differ" comparison dialog. */
internal fun trustLevelLabel(tier: Int): String = when {
    tier <= 1 -> "High"
    tier == 2 -> "Medium"
    else -> "Low"
}

/** Format a conflict count into the subtitle on the "Where your numbers come from" card. */
internal fun conflictCountSummary(conflicts: Int, oneText: String, manyText: String, defaultText: String): String =
    when {
        conflicts <= 0 -> defaultText
        conflicts == 1 -> oneText
        else -> manyText
    }

// MARK: - SVG icon paths matching YourData.dc.html

private const val ICON_HIST = "M4 7h16v13H4zM3 4h18v3H3zM10 11h4"
private const val ICON_HC = "M12 20s-7.5-4.6-7.5-10A4.3 4.3 0 0 1 12 7.4 4.3 4.3 0 0 1 19.5 10c0 5.4-7.5 10-7.5 10zM6.5 12h3l1.5-2.5 2 4 1.5-1.5h2.5"
private const val ICON_FILE = "M13 3H6v18h12V8zM13 3v5h5M12 11v6M9.500 14.500 12 17l2.500-2.500"
private const val ICON_STEPS = "M8.2 3.5c1.7 0 2.8 2.2 2.8 4.6S9.8 12 8.2 12 5.4 10.4 5.4 8.1 6.5 3.5 8.2 3.5zM16.2 9c1.7 0 2.8 2.2 2.8 4.6s-1.2 3.9-2.8 3.9-2.8-1.6-2.8-3.9S14.5 9 16.2 9zM6.5 15h3.4v2.5a1.7 1.7 0 0 1-3.4 0zM14.5 20.2h3.4v.3a1.7 1.7 0 0 1-3.4 0z"
private const val ICON_OUT_CSV = "M4 5h16v14H4zM4 10h16M4 14.500h16M10 5v14"
private const val ICON_OUT_PDF = "M13 3H6v18h12V8zM13 3v5h5M9 13h6M9 16.500h6"
private const val ICON_OUT_AI = "M12 3l1.900 5.600L19.500 10.500l-5.600 1.900L12 18l-1.900-5.600L4.500 10.500l5.600-1.900zM19 16v4M17 18h4"
private const val ICON_FROM = "M5 4v4a4 4 0 0 0 4 4h6a4 4 0 0 1 4 4v4M19 4v4a4 4 0 0 1-4 4M16 17l3 3 3-3"

private val YourDataHairline = Color(190, 220, 235).copy(alpha = 0.14f)
private val YourDataInsetFill = Color(0x52081015)
private val YourDataInsetStroke = Color(0x14BEDCEB)

// MARK: - Main Your data view (single page, replacing the three tabs)

/** State holder for the pure [YourDataMainContent] composable so it is cleanly snapshot-testable. */
internal data class YourDataMainUiState(
    val whoopSubtitle: String,
    val whoopImported: Boolean,
    val whoopWorking: Boolean,
    val hcConnected: Boolean,
    val hcSubtitle: String,
    val hcOpen: Boolean,
    val anotherAppOpen: Boolean,
    val anotherAppImportedCount: Int,
    val anotherAppRows: List<WearableImportRow>,
    val anotherAppBusyKey: String?,
    val phoneStepsOn: Boolean,
    val conflictCount: Int,
    val busy: Boolean,
)

/**
 * RS-12g single-page **Your data** body (`YourData.dc.html`):
 * 1. Bring data in (WHOOP history, Health Connect expandable, Another app or file expandable, Count steps with this phone)
 * 2. Take data out (Spreadsheet, PDF report, For your AI assistant)
 * 3. Where your numbers come from (sub-view entry row)
 * 4. Backup and Restore card (opens RS-12f)
 */
@Composable
internal fun YourDataMainContent(
    state: YourDataMainUiState,
    onImportWhoop: () -> Unit,
    onToggleHc: () -> Unit,
    hcExpandedContent: @Composable () -> Unit,
    onToggleAnotherApp: () -> Unit,
    onTogglePhoneSteps: (Boolean) -> Unit,
    onOpenTakeOut: (TakeDataOutKind) -> Unit,
    onOpenWhereFrom: () -> Unit,
    onOpenBackup: () -> Unit,
    appleRemoveAction: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // --- 1. Bring data in ---
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.rs12g_bring_data_in),
                style = RidgeType.titleSm.copy(fontSize = 22.sp, lineHeight = 28.sp),
                color = Ridge.ink,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 2.dp)) {
                Column(Modifier.fillMaxWidth()) {
                    // Row 1: WHOOP history
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RidgeMetricSvgIcon(ICON_HIST, size = 22.dp, color = Ridge.effort)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                stringResource(R.string.data_ridge_whoop),
                                style = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
                                color = Ridge.ink,
                            )
                            Text(
                                state.whoopSubtitle,
                                style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                                color = Ridge.inkSubtle,
                            )
                        }
                        RidgeImportPill(
                            label = when {
                                state.whoopWorking -> stringResource(R.string.data_ridge_w_working)
                                state.whoopImported -> stringResource(R.string.data_ridge_imported)
                                else -> stringResource(R.string.data_ridge_w_import)
                            },
                            done = state.whoopImported && !state.whoopWorking,
                            enabled = !state.busy,
                            working = state.whoopWorking,
                            description = stringResource(R.string.data_ridge_whoop),
                            onClick = onImportWhoop,
                        )
                    }

                    // Row 2: Health Connect (expandable)
                    Box(Modifier.fillMaxWidth().height(1.dp).background(YourDataHairline))
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 64.dp)
                                .clickable(role = Role.Button, onClick = onToggleHc)
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RidgeMetricSvgIcon(
                                ICON_HC,
                                size = 22.dp,
                                color = if (state.hcConnected) Ridge.brand else Ridge.inkSubtle,
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    stringResource(R.string.data_ridge_hc),
                                    style = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
                                    color = Ridge.ink,
                                )
                                Text(
                                    state.hcSubtitle,
                                    style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                                    color = Ridge.inkSubtle,
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    stringResource(if (state.hcConnected) R.string.rs12g_hc_on else R.string.rs12g_hc_off),
                                    style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
                                    color = Ridge.inkMuted,
                                )
                                Icon(
                                    if (state.hcOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = Ridge.inkSubtle,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        if (state.hcOpen) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 14.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(YourDataInsetFill)
                                    .border(1.dp, YourDataInsetStroke, RoundedCornerShape(16.dp))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                hcExpandedContent()
                            }
                        }
                    }

                    // Row 3: Another app or file (expandable)
                    Box(Modifier.fillMaxWidth().height(1.dp).background(YourDataHairline))
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 64.dp)
                                .clickable(role = Role.Button, onClick = onToggleAnotherApp)
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RidgeMetricSvgIcon(ICON_FILE, size = 22.dp, color = Ridge.dataHrv)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    stringResource(R.string.rs12g_another_app_title),
                                    style = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
                                    color = Ridge.ink,
                                )
                                Text(
                                    stringResource(R.string.rs12g_another_app_sub),
                                    style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                                    color = Ridge.inkSubtle,
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (state.anotherAppImportedCount > 0) {
                                    Text(
                                        stringResource(R.string.data_ridge_wear_n, state.anotherAppImportedCount),
                                        style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
                                        color = Ridge.inkMuted,
                                    )
                                }
                                Icon(
                                    if (state.anotherAppOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = Ridge.inkSubtle,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        if (state.anotherAppOpen) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 14.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(YourDataInsetFill)
                                    .border(1.dp, YourDataInsetStroke, RoundedCornerShape(16.dp))
                                    .padding(horizontal = 14.dp, vertical = 4.dp),
                            ) {
                                state.anotherAppRows.forEachIndexed { idx, row ->
                                    if (idx > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(YourDataHairline))
                                    AnotherAppImportRow(
                                        row = row,
                                        working = state.anotherAppBusyKey == row.key,
                                        anyBusy = state.busy,
                                    )
                                }
                                appleRemoveAction?.invoke()
                            }
                        }
                    }

                    // Row 4: Count steps with this phone
                    Box(Modifier.fillMaxWidth().height(1.dp).background(YourDataHairline))
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 64.dp)
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RidgeMetricSvgIcon(ICON_STEPS, size = 22.dp, color = Ridge.stateGood)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    stringResource(R.string.rs12g_phone_steps_title),
                                    style = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
                                    color = Ridge.ink,
                                )
                                Text(
                                    stringResource(R.string.rs12g_phone_steps_sub),
                                    style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                                    color = Ridge.inkSubtle,
                                )
                            }
                            RidgeSwitch(
                                on = state.phoneStepsOn,
                                description = stringResource(R.string.rs12g_phone_steps_title),
                                onChange = onTogglePhoneSteps,
                            )
                        }
                        if (state.phoneStepsOn) {
                            Text(
                                text = stringResource(R.string.rs12g_phone_steps_note),
                                style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
                                color = Ridge.inkMuted,
                                modifier = Modifier.padding(start = 36.dp, bottom = 14.dp),
                            )
                        }
                    }
                }
            }
        }

        // --- 2. Take data out ---
        Column(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.rs12g_take_data_out),
                style = RidgeType.titleSm.copy(fontSize = 22.sp, lineHeight = 28.sp),
                color = Ridge.ink,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 2.dp)) {
                Column(Modifier.fillMaxWidth()) {
                    TakeDataOutRow(
                        iconPath = ICON_OUT_CSV,
                        tint = Ridge.brand,
                        title = stringResource(R.string.rs12g_out_csv_title),
                        subtitle = stringResource(R.string.rs12g_out_csv_sub),
                        onClick = { onOpenTakeOut(TakeDataOutKind.SPREADSHEET) },
                    )
                    Box(Modifier.fillMaxWidth().height(1.dp).background(YourDataHairline))
                    TakeDataOutRow(
                        iconPath = ICON_OUT_PDF,
                        tint = Ridge.dataHeart,
                        title = stringResource(R.string.rs12g_out_pdf_title),
                        subtitle = stringResource(R.string.rs12g_out_pdf_sub),
                        onClick = { onOpenTakeOut(TakeDataOutKind.PDF_REPORT) },
                    )
                    Box(Modifier.fillMaxWidth().height(1.dp).background(YourDataHairline))
                    TakeDataOutRow(
                        iconPath = ICON_OUT_AI,
                        tint = Ridge.dataHrv,
                        title = stringResource(R.string.rs12g_out_ai_title),
                        subtitle = stringResource(R.string.rs12g_out_ai_sub),
                        onClick = { onOpenTakeOut(TakeDataOutKind.AI_ASSISTANT) },
                    )
                }
            }
        }

        // --- 3. Where your numbers come from ---
        val fromSub = conflictCountSummary(
            conflicts = state.conflictCount,
            oneText = stringResource(R.string.rs12g_from_diff_one),
            manyText = stringResource(R.string.rs12g_from_diff_many, state.conflictCount),
            defaultText = stringResource(R.string.rs12g_from_subtitle),
        )
        GlassCard(
            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpenWhereFrom),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RidgeMetricSvgIcon(ICON_FROM, size = 22.dp, color = Ridge.inkMuted)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        stringResource(R.string.rs12g_from_title),
                        style = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
                        color = Ridge.ink,
                    )
                    Text(
                        fromSub,
                        style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                        color = if (state.conflictCount > 0) Ridge.stateLow else Ridge.inkSubtle,
                    )
                }
                Icon(RidgeIcons.chevronRight, contentDescription = null, tint = Ridge.inkSubtle, modifier = Modifier.size(18.dp))
            }
        }

        // --- 4. Backup and Restore card ---
        RidgeBackupLinkCard(onOpenBackup)
    }
}

@Composable
private fun AnotherAppImportRow(row: WearableImportRow, working: Boolean, anyBusy: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(row.icon, contentDescription = null, tint = row.tint, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                row.title,
                style = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
                color = Ridge.ink,
            )
            Text(
                row.description,
                style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                color = Ridge.inkSubtle,
            )
        }
        val label = when {
            !row.available -> stringResource(R.string.data_ridge_w_soon)
            working -> stringResource(R.string.data_ridge_w_working)
            row.imported -> stringResource(R.string.data_ridge_imported)
            else -> stringResource(R.string.data_ridge_w_import)
        }
        val a11y = if (row.imported) {
            stringResource(R.string.data_ridge_w_imported_a11y, row.title)
        } else {
            stringResource(R.string.data_ridge_w_import_a11y, row.title)
        }
        RidgeImportPill(
            label = label,
            done = row.imported && row.available && !working,
            enabled = row.available && !anyBusy,
            working = working,
            description = a11y,
            onClick = row.onImport,
        )
    }
}

@Composable
private fun TakeDataOutRow(
    iconPath: String,
    tint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RidgeMetricSvgIcon(iconPath, size = 22.dp, color = tint)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                title,
                style = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
                color = Ridge.ink,
            )
            Text(
                subtitle,
                style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                color = Ridge.inkSubtle,
            )
        }
        Icon(RidgeIcons.chevronRight, contentDescription = null, tint = Ridge.inkSubtle, modifier = Modifier.size(18.dp))
    }
}

// MARK: - Sub-view: Where your numbers come from

/**
 * RS-12g sub-view "Where your numbers come from" (`YourData.dc.html` `isFrom`):
 * Day owner chip, fused metrics with [MetricDataTagPill] + agreement + Compare,
 * Latest imports 2-column grid, Chart these in Insights button, What the labels mean link,
 * and 4.0 vs 5.0/MG link.
 */
@Composable
internal fun YourDataFromSubView(
    record: FusedRecord,
    dayLabel: String,
    latestImports: List<LatestImportTile>,
    onCompare: (FusedRow) -> Unit,
    onOpenInsights: () -> Unit,
    onOpenLabels: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Day owner row
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.data_ridge_f_owner, dayLabel).uppercase(),
                style = RidgeType.eyebrow,
                color = Ridge.inkSubtle,
            )
            RidgeSourcePill(
                text = record.dayOwner?.displayName ?: stringResource(R.string.data_ridge_f_none),
                tone = if (record.dayOwner != null) SourceTone.ON else SourceTone.OFF,
            )
        }

        // Fused metrics card with provenance pills
        if (record.rows.isEmpty()) {
            GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(R.string.data_ridge_f_empty_title),
                        style = RidgeType.titleSm.copy(fontSize = 16.sp, lineHeight = 20.sp),
                        color = Ridge.ink,
                    )
                    Text(
                        stringResource(R.string.data_ridge_f_empty_body),
                        style = RidgeType.bodySm,
                        color = Ridge.inkMuted,
                    )
                }
            }
        } else {
            GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp)) {
                Column(Modifier.fillMaxWidth()) {
                    record.rows.forEachIndexed { idx, row ->
                        if (idx > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(YourDataHairline))
                        val point = row.point
                        val tag = provenanceTagForMetric(point.metric, point.winningSource)
                        val other = point.contributors.drop(1).firstOrNull()
                        val conflict = point.agreement == AgreementState.CONFLICT
                        val agree = when {
                            other == null -> stringResource(R.string.data_ridge_f_only)
                            point.agreement == AgreementState.AGREE ->
                                stringResource(
                                    R.string.data_ridge_f_agrees,
                                    other.source.displayName,
                                    FusionFormat.value(other.value, point.metric),
                                )
                            else ->
                                stringResource(
                                    R.string.data_ridge_f_says,
                                    other.source.displayName,
                                    FusionFormat.value(other.value, point.metric),
                                )
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 74.dp)
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        row.label,
                                        style = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
                                        color = Ridge.ink,
                                    )
                                    MetricDataTagPill(tag = tag)
                                }
                                Text(
                                    agree,
                                    style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                                    color = if (conflict) Ridge.stateLow else Ridge.inkSubtle,
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    FusionFormat.value(point.value, point.metric),
                                    style = RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 22.sp),
                                    color = Ridge.ink,
                                    maxLines = 1,
                                )
                                if (conflict) {
                                    Text(
                                        stringResource(R.string.data_ridge_f_compare),
                                        style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
                                        color = Ridge.stateLow,
                                        modifier = Modifier.clickable(role = Role.Button) { onCompare(row) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Latest imports section
        Text(
            stringResource(R.string.rs12g_from_latest_imports),
            style = RidgeType.titleSm.copy(fontSize = 22.sp, lineHeight = 28.sp),
            color = Ridge.ink,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        )
        if (latestImports.isEmpty()) {
            GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(R.string.data_ridge_none_title),
                        style = RidgeType.titleSm.copy(fontSize = 16.sp, lineHeight = 20.sp),
                        color = Ridge.ink,
                    )
                    Text(
                        stringResource(R.string.data_ridge_none_body),
                        style = RidgeType.bodySm,
                        color = Ridge.inkMuted,
                    )
                }
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                latestImports.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { t ->
                            GlassCard(Modifier.weight(1f), radius = Ridge.radiusMd, contentPadding = PaddingValues(12.dp)) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(t.label.uppercase(), style = RidgeType.eyebrow.copy(fontSize = 9.sp), color = Ridge.inkSubtle, maxLines = 1)
                                    Text(t.value, style = RidgeType.titleSm.copy(fontSize = 20.sp, lineHeight = 24.sp), color = Ridge.ink, maxLines = 1)
                                    Text(t.source, style = TextStyle(fontSize = 11.sp, lineHeight = 14.sp), color = Ridge.inkSubtle)
                                }
                            }
                        }
                        if (pair.size == 1) Box(Modifier.weight(1f))
                    }
                }
            }
        }

        // Chart these in Insights
        RidgeSourceButton(stringResource(R.string.rs12g_from_chart_insights), onClick = onOpenInsights)

        // Footer links: What the labels mean (RS-12h #kinds) + 4.0 vs 5.0/MG (About)
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                stringResource(R.string.rs12g_from_labels_link),
                style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
                color = Ridge.brand,
                textAlign = TextAlign.Center,
                modifier = Modifier.clickable(role = Role.Button, onClick = onOpenLabels).padding(8.dp),
            )
            Text(
                stringResource(R.string.rs12g_from_models_link),
                style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
                color = Ridge.brand,
                textAlign = TextAlign.Center,
                modifier = Modifier.clickable(role = Role.Button, onClick = onOpenAbout).padding(8.dp),
            )
        }
    }
}

// MARK: - Compare dialog (with trust level)

/** RS-12g "Sources differ" compare dialog listing every reading with its trust level and why one is shown. */
@Composable
internal fun YourDataCompareDialog(row: FusedRow, onDismiss: () -> Unit) {
    val point = row.point
    Dialog(onDismissRequest = onDismiss) {
        val shape = RoundedCornerShape(28.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Ridge.bg400)
                .border(1.dp, Ridge.glassStroke, shape)
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.rs12g_sources_differ), style = RidgeType.eyebrow, color = Ridge.stateLow)
                Text(row.label, style = RidgeType.titleSm.copy(fontSize = 24.sp, lineHeight = 28.sp), color = Ridge.ink)
            }
            Column(Modifier.fillMaxWidth()) {
                point.contributors.forEach { contrib ->
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                contrib.source.displayName,
                                style = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
                                color = Ridge.ink,
                            )
                            Text(
                                stringResource(R.string.rs12g_from_trust_line, trustLevelLabel(contrib.tier)),
                                style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                                color = Ridge.inkMuted,
                            )
                        }
                        Text(
                            FusionFormat.value(contrib.value, point.metric),
                            style = RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 22.sp),
                            color = Ridge.ink,
                        )
                    }
                }
            }
            point.contributors.firstOrNull()?.let { winner ->
                Text(
                    uiString(
                        R.string.l10n_fused_record_screen_noop_shows_the_winner_source_displayname_4a3892cc,
                        winner.source.displayName,
                        winner.reason,
                    ),
                    style = TextStyle(fontSize = 13.sp, lineHeight = 19.sp),
                    color = Ridge.inkMuted,
                )
            }
            RidgeButton(
                text = stringResource(R.string.rs12g_imp_done),
                kind = RidgeButtonKind.Primary,
                modifier = Modifier.fillMaxWidth(),
                onClick = onDismiss,
            )
        }
    }
}

// MARK: - Take data out Ridge sheet

/**
 * RS-12g Take data out sheet (Spreadsheet, PDF report, or For your AI assistant).
 * Creates the file in `Documents/NOOP`, warns clearly, and offers Share only after creation.
 * Nothing is ever sent automatically.
 */
@Composable
internal fun TakeDataOutSheet(
    kind: TakeDataOutKind,
    aiDays: Int,
    onSelectAiDays: (Int) -> Unit,
    creating: Boolean,
    savedFileName: String?,
    savedLocation: String?,
    errorMessage: String?,
    onCreate: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    val title = when (kind) {
        TakeDataOutKind.SPREADSHEET -> stringResource(R.string.rs12g_out_csv_title)
        TakeDataOutKind.PDF_REPORT -> stringResource(R.string.rs12g_out_pdf_title)
        TakeDataOutKind.AI_ASSISTANT -> stringResource(R.string.rs12g_out_ai_title)
    }
    val body = when (kind) {
        TakeDataOutKind.SPREADSHEET -> stringResource(R.string.rs12g_out_csv_body)
        TakeDataOutKind.PDF_REPORT -> stringResource(R.string.rs12g_out_pdf_body)
        TakeDataOutKind.AI_ASSISTANT -> stringResource(R.string.rs12g_out_ai_body)
    }
    val warning = when (kind) {
        TakeDataOutKind.AI_ASSISTANT -> stringResource(R.string.rs12g_out_warn_ai)
        else -> stringResource(R.string.rs12g_out_warn_unencrypted)
    }

    RidgeSheet(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, style = RidgeType.titleSm.copy(fontSize = 26.sp, lineHeight = 30.sp), color = Ridge.ink)
                Text(body, style = TextStyle(fontSize = 14.sp, lineHeight = 21.sp), color = Ridge.inkMuted)
            }

            if (kind == TakeDataOutKind.AI_ASSISTANT && savedFileName == null) {
                val dayLabels = AiAssistantExporter.ALLOWED_WINDOWS.associateWith {
                    stringResource(R.string.rs12g_out_days_opt, it)
                }
                RidgeSegmentedPills(
                    items = AiAssistantExporter.ALLOWED_WINDOWS,
                    selected = aiDays,
                    onSelect = onSelectAiDays,
                    label = { dayLabels.getValue(it) },
                    fill = true,
                )
            }

            if (savedFileName != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Ridge.brand.copy(alpha = 0.10f))
                        .border(1.dp, Ridge.brand.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = Ridge.brand, modifier = Modifier.size(20.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            savedFileName,
                            style = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
                            color = Ridge.ink,
                        )
                        val location = savedLocation ?: DEFAULT_EXPORT_LOCATION
                        Text(
                            stringResource(R.string.rs12g_out_saved_to, location),
                            style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                            color = Ridge.inkSubtle,
                        )
                    }
                }
            }

            if (errorMessage != null) {
                Text(errorMessage, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), color = Ridge.stateDepleted)
            }

            Text(warning, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), color = Ridge.stateLow)

            RidgeButton(
                text = when {
                    savedFileName != null -> stringResource(R.string.rs12g_out_share)
                    creating -> stringResource(R.string.rs12g_out_creating)
                    else -> stringResource(R.string.rs12g_out_create_file)
                },
                kind = RidgeButtonKind.Primary,
                enabled = !creating,
                modifier = Modifier.fillMaxWidth(),
                onClick = { if (savedFileName != null) onShare() else onCreate() },
            )
        }
    }
}

// MARK: - Background import progress dialog

/** RS-12g segmented step progress dialog for background imports (`YourData.dc.html` `imp.show`). */
@Composable
internal fun YourDataImportProgressDialog(
    state: ImportProgressState,
    onCancel: () -> Unit,
    onHide: () -> Unit,
    onDone: () -> Unit,
) {
    if (state.hidden) return
    Dialog(onDismissRequest = { if (state.done) onDone() else onHide() }) {
        val shape = RoundedCornerShape(28.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Ridge.bg400)
                .border(1.dp, Ridge.glassStroke, shape)
                .padding(horizontal = 22.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = if (state.done) stringResource(R.string.rs12g_imp_complete_title) else state.title,
                style = RidgeType.titleSm.copy(fontSize = 24.sp, lineHeight = 28.sp),
                color = Ridge.ink,
            )
            val currentStepName = state.steps.getOrElse(state.stepIndex) { "" }
            Text(
                text = if (state.done) {
                    stringResource(R.string.rs12g_imp_all_done, state.totalSteps)
                } else {
                    stringResource(R.string.rs12g_imp_step_line, state.stepIndex + 1, state.totalSteps, currentStepName)
                },
                style = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
                color = Ridge.ink,
            )
            // Segmented progress bar
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (i in 0 until state.totalSteps) {
                    val filled = state.done || i <= state.stepIndex
                    Box(
                        Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (filled) Ridge.brand else Color(190, 220, 235).copy(alpha = 0.2f)),
                    )
                }
            }
            Text(
                text = state.detail,
                style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
                color = Ridge.inkMuted,
            )
            Text(
                text = stringResource(if (state.done) R.string.rs12g_imp_note_done else R.string.rs12g_imp_note_busy),
                style = TextStyle(fontSize = 13.sp, lineHeight = 19.sp),
                color = Ridge.inkMuted,
            )
            if (state.done) {
                RidgeButton(
                    text = stringResource(R.string.rs12g_imp_done),
                    kind = RidgeButtonKind.Primary,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onDone,
                )
            } else {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.canCancel) {
                        Text(
                            stringResource(R.string.rs12g_imp_cancel),
                            style = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
                            color = Ridge.inkMuted,
                            modifier = Modifier.clickable(role = Role.Button, onClick = onCancel).padding(vertical = 8.dp, horizontal = 4.dp),
                        )
                    } else {
                        Box(Modifier.size(1.dp))
                    }
                    Text(
                        stringResource(R.string.rs12g_imp_hide),
                        style = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
                        color = Ridge.brand,
                        modifier = Modifier.clickable(role = Role.Button, onClick = onHide).padding(vertical = 8.dp, horizontal = 4.dp),
                    )
                }
            }
        }
    }
}

// MARK: - Broadcast heart rate card (moved from Your data -> Devices in RS-12g)

/**
 * RS-12g: Broadcast heart rate card moved to [DevicesScreen] with its battery warning so it is
 * never missing when Your data moves to the new single-page board.
 */
@Composable
internal fun BroadcastHeartRateCard(
    enabled: Boolean,
    advertising: Boolean,
    subscribers: Int,
    statusNote: String?,
    onToggle: (Boolean) -> Unit,
) {
    val devices = if (subscribers == 1) {
        stringResource(R.string.data_ridge_devices_1)
    } else {
        stringResource(R.string.data_ridge_devices_n, subscribers)
    }
    RidgeSourceCard(
        title = stringResource(R.string.data_ridge_bc),
        description = stringResource(R.string.data_ridge_bc_d),
        state = when {
            !enabled -> stringResource(R.string.data_ridge_off)
            advertising -> stringResource(R.string.data_ridge_broadcasting)
            else -> stringResource(R.string.data_ridge_starting)
        },
        tone = when {
            enabled && advertising -> SourceTone.ON
            enabled -> SourceTone.BUSY
            else -> SourceTone.OFF
        },
    ) {
        RidgeToggleRow(stringResource(R.string.data_ridge_bc_row), null, enabled, onToggle)
        if (enabled) {
            Text(
                stringResource(R.string.data_ridge_bc_warn, devices),
                style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
                color = Ridge.stateLow,
            )
        }
        statusNote?.let { note ->
            Text(note, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), color = Ridge.stateLow)
        }
    }
}

private const val DEFAULT_EXPORT_LOCATION = "Documents/NOOP"
