package com.noop.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.R
import com.noop.ble.WhoopBleClient
import com.noop.data.StorageFootprint
import com.noop.data.WhoopDatabase
import com.noop.data.WhoopRepository
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeIcons
import com.noop.ui.ridge.RidgeSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

// MARK: - RS-12g Settings pure helpers (JVM unit-testable)

/** Measured on-device storage breakdown for Settings -> Data -> Storage (RS-12g). */
internal data class SettingsStorageSnapshot(
    val dbBytes: Long,
    val streamBytes: Long,
    val rawCaptureBytes: Long,
) {
    /** Total on-disk bytes attributable to NOOP on this phone (DB + raw capture files). */
    val totalBytes: Long get() = (dbBytes + rawCaptureBytes).coerceAtLeast(0L)
}

/** Format a byte count for Settings -> Storage (e.g. "42.3 MB", "840 KB", "0 B"). */
internal fun formatStorageBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    if (gb >= 1.0) return String.format(Locale.US, "%.2f GB", gb)
    val mb = bytes / (1024.0 * 1024.0)
    if (mb >= 1.0) return String.format(Locale.US, "%.1f MB", mb)
    val kb = bytes / 1024.0
    if (kb >= 1.0) return String.format(Locale.US, "%.0f KB", kb)
    return "$bytes B"
}

/** Format a minute-of-day (0..1439) for the Automatic backups summary row. */
internal fun formatBackupScheduleTime(minuteOfDay: Int, is24h: Boolean): String {
    val clamped = ((minuteOfDay % 1440) + 1440) % 1440
    val hour = clamped / 60
    val minute = clamped % 60
    return if (is24h) {
        String.format(Locale.US, "%02d:%02d", hour, minute)
    } else {
        val h12 = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        val amPm = if (hour < 12) "AM" else "PM"
        String.format(Locale.US, "%d:%02d %s", h12, minute, amPm)
    }
}

/**
 * Format the RS-12g Automatic backups summary line:
 * `"Daily · <time> · <n> copies"` when enabled, or `"Off"` when disabled.
 */
internal fun formatAutomaticBackupSummary(
    enabled: Boolean,
    minuteOfDay: Int,
    keepCount: Int,
    is24h: Boolean,
): String {
    if (!enabled) return "Off"
    val time = formatBackupScheduleTime(minuteOfDay, is24h)
    return "Daily · $time · $keepCount copies"
}

/**
 * Measure NOOP's real on-phone storage footprint using [StorageFootprint] and the Room DB + raw
 * capture files on disk (same real probe used by Test Centre). Runs on [Dispatchers.IO].
 */
internal suspend fun measureSettingsStorage(
    context: Context,
    repo: WhoopRepository,
): SettingsStorageSnapshot = withContext(Dispatchers.IO) {
    val dbPath = context.getDatabasePath(WhoopDatabase.DB_NAME)
    var dbBytes = 0L
    for (suffix in listOf("", "-wal", "-shm")) {
        val f = File(dbPath.path + suffix)
        if (f.exists()) dbBytes += f.length()
    }
    val rowCounts = repo.storageRowCounts()
    val streamBytes = runCatching {
        StorageFootprint(WhoopDatabase.get(context))
            .byteEstimates(rowCounts)
            .values
            .sumOf { it.toLong() }
    }.getOrDefault(0L)
    var rawBytes = 0L
    for (name in listOf(
        WhoopBleClient.WHOOP5_CAPTURE_FILE,
        WhoopBleClient.WHOOP5_CAPTURE_FILE + ".1",
    )) {
        val f = File(context.filesDir, name)
        if (f.exists()) rawBytes += f.length()
    }
    SettingsStorageSnapshot(
        dbBytes = dbBytes,
        streamBytes = streamBytes,
        rawCaptureBytes = rawBytes,
    )
}

// MARK: - RS-12g / RS-12p1 Settings composables (`Settings.dc.html`)

private val SettingsHairline = Ridge.glassStroke
private val SettingsInsetFill = Ridge.bg000.copy(alpha = 0.45f)
private val SettingsInsetStroke = Ridge.glassStroke.copy(alpha = 0.55f)
internal val SettingsPrivacyTint = RidgeShade.c79C7F5

/** True inside a [SettingsGroupSection]'s shared GlassCard so [SettingsCard] renders as a flat grouped accordion row. */
internal val LocalSettingsInGroupCard = staticCompositionLocalOf { false }

/**
 * RS-12p1 (`Settings.dc.html`): Wear streak card at the top of Settings.
 * Bare 26dp flame in warm orange (`#F39A5B`), eyebrow + 22sp Playfair count, and right-aligned longest count.
 */
@Composable
internal fun SettingsWearStreakCard(current: Int, longest: Int) {
    GlassCard(
        Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                Icons.Filled.LocalFireDepartment,
                contentDescription = null,
                tint = Ridge.stateLow,
                modifier = Modifier.size(26.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    stringResource(R.string.settings_streak_title).uppercase(),
                    style = RidgeType.eyebrow,
                    color = Ridge.inkSubtle,
                )
                Text(
                    pluralStringResource(R.plurals.set_ridge_days, current, current),
                    style = RidgeType.titleSm.copy(fontSize = 22.sp, lineHeight = 26.sp, fontFeatureSettings = "lnum"),
                    color = Ridge.ink,
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    longest.toString(),
                    style = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
                    color = Ridge.ink,
                )
                Text(
                    stringResource(R.string.rs12p1_settings_longest_label),
                    style = TextStyle(fontSize = 11.sp, lineHeight = 14.sp),
                    color = Ridge.inkSubtle,
                )
            }
        }
    }
}

/** Group heading separating the four Settings groups (`Settings.dc.html`: uppercase `.nr-eyebrow`). */
@Composable
internal fun SettingsGroupHeader(title: String) {
    Text(
        text = title.uppercase(),
        style = RidgeType.eyebrow,
        color = Ridge.inkSubtle,
        modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp),
    )
}

/**
 * RS-12p1 (`Settings.dc.html`): one Settings group — uppercase eyebrow above a single shared [GlassCard]
 * (`padding = 2.dp 18.dp`) holding its rows separated by [SettingsGroupDivider].
 */
@Composable
internal fun SettingsGroupSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SettingsGroupHeader(title)
        GlassCard(
            Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 2.dp),
        ) {
            CompositionLocalProvider(LocalSettingsInGroupCard provides true) {
                Column(Modifier.fillMaxWidth(), content = content)
            }
        }
    }
}

/** 1 dp glass hairline separating rows inside a [SettingsGroupSection] card. */
@Composable
internal fun SettingsGroupDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(SettingsHairline))
}

/**
 * RS-12p1 (`Settings.dc.html`): one expandable setting row inside a [SettingsGroupSection] card.
 * Bare 22dp semantic-tinted icon, 16sp Inter Medium title + 12sp 1-line summary, 18dp rotating chevron,
 * and a dark inset rounded drawer (`rgba(8,16,21,0.32)`) when open.
 */
@Composable
internal fun SettingsGroupAccordionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    summary: String,
    initiallyExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by rememberSaveable(title) { mutableStateOf(initiallyExpanded) }
    val reduce = rememberReduceMotion()
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 62.dp)
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    title,
                    style = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
                    color = Ridge.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (summary.isNotEmpty()) {
                    Text(
                        summary,
                        style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                        color = Ridge.inkSubtle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                RidgeIcons.chevronDown,
                contentDescription = null,
                tint = Ridge.inkSubtle,
                modifier = Modifier.size(18.dp).rotate(if (expanded) 180f else 0f),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = if (reduce) expandVertically(androidx.compose.animation.core.snap()) else expandVertically() + fadeIn(),
            exit = if (reduce) shrinkVertically(androidx.compose.animation.core.snap()) else shrinkVertically() + fadeOut(),
        ) {
            CompositionLocalProvider(LocalFlatCards provides true) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SettingsInsetFill)
                        .border(1.dp, SettingsInsetStroke, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = content,
                )
            }
        }
    }
}

/**
 * RS-12p1 (`Settings.dc.html`): direct navigation row inside a [SettingsGroupSection] card.
 * Same 62dp `.np-row` density and bare 22dp icon as [SettingsGroupAccordionRow], with a trailing right chevron.
 */
@Composable
internal fun SettingsGroupNavRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    summary: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 62.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                title,
                style = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
                color = Ridge.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                summary,
                style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                color = Ridge.inkSubtle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(RidgeIcons.chevronRight, contentDescription = null, tint = Ridge.inkSubtle, modifier = Modifier.size(18.dp))
    }
}

/**
 * Clickable Settings navigation row card (standalone variant used by RS-12g snapshot and legacy callers).
 * Styled to match the RS-12p1 bare-icon row density.
 */
@Composable
internal fun SettingsNavRowCard(
    icon: ImageVector,
    eyebrow: String,
    title: String,
    summary: String,
    iconTint: Color = Ridge.brand,
    onClick: () -> Unit,
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 2.dp),
    ) {
        SettingsGroupNavRow(icon = icon, iconTint = iconTint, title = title, summary = summary, onClick = onClick)
    }
}

/**
 * RS-12p1 (`Settings.dc.html` `isStore`): Storage row in Settings -> Data, backed by [StorageFootprint].
 * Collapses to total space used on this phone; expands to show Playfair total, 12dp segmented colour bar,
 * and colour-coded breakdown rows for Database, Sensor streams, and Raw captures.
 */
@Composable
internal fun SettingsStorageCard(
    snapshot: SettingsStorageSnapshot?,
    loading: Boolean,
    initiallyExpanded: Boolean = false,
) {
    val summary = when {
        loading -> stringResource(R.string.rs12g_settings_storage_calculating)
        snapshot != null -> stringResource(R.string.rs12p1_settings_storage_on_phone, formatStorageBytes(snapshot.totalBytes))
        else -> stringResource(R.string.rs12g_settings_storage_empty)
    }
    SettingsCard(
        icon = Icons.Filled.Storage,
        iconTint = Ridge.dataHrv,
        title = stringResource(R.string.rs12g_settings_storage_title),
        eyebrow = SettingsGroup.DATA,
        ridgeEyebrow = stringResource(R.string.set_ridge_e_data),
        summary = summary,
        blurb = "",
        initiallyExpanded = initiallyExpanded,
    ) {
        SettingsStorageBreakdownContent(snapshot = snapshot, loading = loading)
    }
}

@Composable
internal fun SettingsStorageBreakdownContent(
    snapshot: SettingsStorageSnapshot?,
    loading: Boolean,
) {
    if (snapshot == null) {
        Text(
            stringResource(if (loading) R.string.rs12g_settings_storage_calculating else R.string.rs12g_settings_storage_empty),
            style = RidgeType.bodySm,
            color = Ridge.inkMuted,
        )
        return
    }
    val parts = buildList {
        if (snapshot.dbBytes > 0L) {
            add(Triple(stringResource(R.string.rs12g_settings_storage_db), stringResource(R.string.rs12p1_settings_storage_db_desc), snapshot.dbBytes to Ridge.dataHrv))
        }
        if (snapshot.streamBytes > 0L) {
            add(Triple(stringResource(R.string.rs12g_settings_storage_streams), stringResource(R.string.rs12p1_settings_storage_streams_desc), snapshot.streamBytes to Ridge.effort))
        }
        if (snapshot.rawCaptureBytes > 0L) {
            add(Triple(stringResource(R.string.rs12g_settings_storage_raw), stringResource(R.string.rs12p1_settings_storage_raw_desc), snapshot.rawCaptureBytes to Ridge.dataBreath))
        }
    }
    val barSum = parts.sumOf { it.third.first }.coerceAtLeast(1L)
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            formatStorageBytes(snapshot.totalBytes),
            style = RidgeType.titleLg.copy(fontSize = 30.sp, lineHeight = 34.sp, fontFeatureSettings = "lnum"),
            color = Ridge.ink,
        )
        if (parts.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(RoundedCornerShape(6.dp)),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                parts.forEach { (_, _, pair) ->
                    val weight = (pair.first.toFloat() / barSum.toFloat()).coerceAtLeast(0.03f)
                    Box(Modifier.weight(weight).fillMaxHeight().background(pair.second))
                }
            }
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            parts.forEach { (name, desc, pair) ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(pair.second),
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            name,
                            style = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
                            color = Ridge.ink,
                        )
                        Text(
                            desc,
                            style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                            color = Ridge.inkSubtle,
                        )
                    }
                    Text(
                        formatStorageBytes(pair.first),
                        style = RidgeType.titleSm.copy(fontSize = 17.sp, lineHeight = 20.sp, fontFeatureSettings = "lnum"),
                        color = Ridge.ink,
                    )
                }
            }
        }
    }
}

/**
 * RS-12g choice picker for settings with >3 options (such as Language): opens a [RidgeSheet]
 * in the Today pop-up sheet style instead of a legacy Material dialog.
 */
@Composable
internal fun RidgeChoiceSheetPicker(
    title: String,
    value: String,
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier
            .clip(RoundedCornerShape(Ridge.radiusPill))
            .background(Ridge.glassFillStrong)
            .border(1.dp, Ridge.glassStroke, RoundedCornerShape(Ridge.radiusPill))
            .clickable(role = Role.Button) { open = true }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(value, style = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium), color = Ridge.brand)
        Icon(RidgeIcons.chevronRight, contentDescription = null, tint = Ridge.inkSubtle, modifier = Modifier.size(16.dp))
    }
    if (open) {
        RidgeSheet(onDismiss = { open = false }) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    title,
                    style = RidgeType.titleSm.copy(fontSize = 24.sp, lineHeight = 28.sp),
                    color = Ridge.ink,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                options.forEachIndexed { idx, opt ->
                    if (idx > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(SettingsHairline))
                    val chosen = idx == selectedIndex
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .clickable(role = Role.Button) {
                                open = false
                                onSelected(idx)
                            }
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            opt,
                            style = TextStyle(
                                fontSize = 16.sp,
                                lineHeight = 21.sp,
                                fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = if (chosen) Ridge.brand else Ridge.ink,
                        )
                        if (chosen) {
                            Icon(Icons.Filled.Check, contentDescription = null, tint = Ridge.brand, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
