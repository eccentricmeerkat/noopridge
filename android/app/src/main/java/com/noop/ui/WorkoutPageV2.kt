package com.noop.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.analytics.ActivityCost
import com.noop.analytics.HeartRateRecovery
import com.noop.data.WorkoutRow
import com.noop.analytics.WorkoutSport
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import com.noop.ui.ridge.RidgeEyebrow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * The V2 workout page (RS-9, `WorkoutDetail.dc.html`). Every card is drawn from stored data and stays hidden
 * without it. The board's target check, timed intervals and per-km pace have no data behind them (no planned
 * target, interval timer or timestamped route is stored), so they are not drawn.
 */

/** How the session's zone time was spread, for the one line under the Effort figure. */
internal enum class WorkoutShape { HARD, EASY, MODERATE }

internal fun workoutShape(zoneMinutes: List<Double>): WorkoutShape? {
    val total = zoneMinutes.sum()
    if (zoneMinutes.size < 5 || total <= 0.0) return null
    return when {
        (zoneMinutes[3] + zoneMinutes[4]) / total >= 0.5 -> WorkoutShape.HARD
        (zoneMinutes[0] + zoneMinutes[1]) / total >= 0.5 -> WorkoutShape.EASY
        else -> WorkoutShape.MODERATE
    }
}

/** The most recent earlier session of the same sport, or null. */
internal fun previousSameSport(rows: List<WorkoutRow>, row: WorkoutRow): WorkoutRow? =
    rows.filter { it.startTs < row.startTs - 60 && sameSport(it.sport, row.sport) }.maxByOrNull { it.startTs }

/** A mergeable session that starts or ends within an hour of [row], or null. */
internal fun mergeNeighbour(rows: List<WorkoutRow>, row: WorkoutRow): WorkoutRow? {
    if (!WorkoutMerge.isMergeable(row)) return null
    fun gap(other: WorkoutRow) = maxOf(0L, other.startTs - row.endTs, row.startTs - other.endTs)
    return rows.filter { !(it.startTs == row.startTs && it.sport == row.sport) && WorkoutMerge.isMergeable(it) && gap(it) <= 3600 }
        .minByOrNull { gap(it) }
}

private fun sameSport(a: String, b: String): Boolean =
    WorkoutEditing.displaySport(a).equals(WorkoutEditing.displaySport(b), ignoreCase = true)

/** Average seconds per [unitKm] kilometres, or null without a usable distance and duration. */
internal fun paceSeconds(row: WorkoutRow, unitKm: Double): Int? {
    val metres = row.distanceM ?: return null
    val seconds = row.durationS ?: (row.endTs - row.startTs).toDouble()
    if (metres < 100.0 || seconds <= 0.0) return null
    return (seconds / (metres / 1000.0 / unitKm)).roundToInt()
}

private fun clockText(seconds: Int): String {
    val s = abs(seconds)
    val tail = String.format(Locale.US, "%02d:%02d", (s % 3600) / 60, s % 60).removePrefix("0")
    return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60) else tail
}

private fun signedText(v: Int): String = if (v > 0) "+$v" else if (v < 0) "−${-v}" else "0"

private const val FEEL_PREFS = "workout_feel"

private data class WorkoutReads(
    val hr: List<Double> = emptyList(),
    val hrTs: List<Long> = emptyList(),
    val zoneMinutes: List<Double>? = null,
    val zonesFromImport: Boolean = false,
    val hrr: HeartRateRecovery.Result? = null,
    val steps: Int? = null,
)

@Composable
private fun PageCard(content: @Composable ColumnScope.() -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3), content = content)
    }
}

@Composable
private fun CardHead(eyebrow: String, title: String, color: androidx.compose.ui.graphics.Color = Ridge.inkMuted) {
    Column(verticalArrangement = Arrangement.spacedBy(Ridge.space1)) {
        RidgeEyebrow(eyebrow, color = color)
        Text(title, style = RidgeType.titleSm, color = Ridge.ink)
    }
}

@Composable
private fun Figure(label: String, value: String, modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = Ridge.ink, compact: Boolean = false) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value, style = if (compact) RidgeType.titleSm.copy(fontSize = 18.sp) else RidgeType.titleSm, color = color, maxLines = 1)
        Text(label, style = RidgeType.bodySm, color = Ridge.inkMuted)
    }
}

@Composable
internal fun RidgeWorkoutPage(
    vm: AppViewModel,
    startTs: Long,
    onOpenZoneSettings: () -> Unit = {},
    onPlanTonight: () -> Unit = {},
    onAskSage: () -> Unit = {},
) {
    var row by remember(startTs) { mutableStateOf<WorkoutRow?>(null) }
    var loaded by remember(startTs) { mutableStateOf(false) }
    var editing by remember { mutableStateOf<WorkoutRow?>(null) }
    var merging by remember { mutableStateOf<WorkoutRow?>(null) }
    LaunchedEffect(startTs) {
        row = runCatching {
            // RS-11: imported lifting logs and GPX / TCX / FIT files live under their own sources, which the
            // shared union leaves out, so tapping one of those sessions found nothing.
            val imported = listOf(com.noop.ingest.LiftingImporter.SOURCE_ID, com.noop.ingest.ActivityFileImporter.SOURCE_ID)
                .flatMap { vm.repo.workouts(it, startTs - 1, startTs + 1) }
            WorkoutEditing.dedupCrossSource(vm.repo.workoutsAllSources(vm.deviceId, startTs - 1, startTs + 1) + imported)
                .firstOrNull { it.startTs == startTs }
        }.getOrNull()
        loaded = true
    }
    LaunchedEffect(Unit) { vm.loadWorkouts() }
    val all by vm.workouts.collectAsStateWithLifecycle()
    val days by vm.recentDays.collectAsStateWithLifecycle()
    val costs = remember(all, days) { computeActivityCosts(all, days) }
    val ctx = LocalContext.current
    val back = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val showDayCycleBackground = remember { NoopPrefs.showDayCycleBackground(ctx) }
    CompositionLocalProvider(LocalGlassCards provides true) {
        LazyScreenScaffold(title = null, topBackground = screenBackdropSlot(showDayCycleBackground, false)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Ridge.space2)) {
                    com.noop.ui.ridge.RidgeBackButton(uiString(R.string.l10n_onboarding_screen_back_b52b36b7), onClick = { back?.onBackPressed() })
                    Column(verticalArrangement = Arrangement.spacedBy(Ridge.space1), modifier = Modifier.weight(1f)) {
                        RidgeEyebrow(row?.let { headerDate(it.startTs) } ?: uiString(R.string.workout_page_eyebrow))
                        Text(
                            row?.let { WorkoutEditing.displaySport(it.sport) } ?: uiString(R.string.nav_workouts),
                            style = RidgeType.titleLg, color = Ridge.ink,
                        )
                    }
                    row?.let { r ->
                        IconButton(onClick = { editing = r }) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.wkt_v2_edit_a11y), tint = Ridge.inkMuted)
                        }
                        Box(
                            Modifier.size(44.dp).clip(CircleShape).background(Ridge.effort.copy(alpha = 0.16f))
                                .border(1.dp, Ridge.effort.copy(alpha = 0.4f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { Icon(sportIcon(r.sport), contentDescription = null, tint = Ridge.effort, modifier = Modifier.size(22.dp)) }
                    }
                }
            }
            val r = row
            if (r == null) {
                if (loaded) item { DataPendingNote(title = uiString(R.string.workout_not_found), body = uiString(R.string.workout_not_found_body)) }
            } else {
                item(key = "body-${r.startTs}") {
                    WorkoutBody(
                        vm = vm,
                        row = r,
                        all = all,
                        cost = costs.firstOrNull { sameSport(it.sport, r.sport) },
                        onOpenZoneSettings = onOpenZoneSettings,
                        onPlanTonight = onPlanTonight,
                        onAskSage = onAskSage,
                        onEdit = { editing = r },
                        onMerge = mergeNeighbour(all, r)?.let { other -> { merging = other } },
                    )
                }
            }
        }
    }
    editing?.let { target ->
        ManualWorkoutDialog(
            vm = vm,
            editing = target,
            onDismiss = { editing = null },
            onSave = { saved, replacing ->
                vm.saveManualWorkout(saved, replacing)
                row = saved
                editing = null
            },
        )
    }
    val current = row
    val other = merging
    if (current != null && other != null) {
        AlertDialog(
            onDismissRequest = { merging = null },
            containerColor = Ridge.bg000,
            title = { Text(stringResource(R.string.wkt_v2_merge_title), style = RidgeType.titleSm, color = Ridge.ink) },
            text = {
                Text(
                    stringResource(R.string.wkt_v2_merge_body, WorkoutEditing.displaySport(other.sport), headerDate(other.startTs)),
                    style = RidgeType.bodySm, color = Ridge.inkMuted,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val pair = listOf(current, other)
                    vm.mergeWorkouts(pair, WorkoutMerge.resolvedSport(pair) ?: current.sport)
                    merging = null
                    back?.onBackPressed()
                }) { Text(stringResource(R.string.wkt_v2_merge), color = Ridge.brand) }
            },
            dismissButton = {
                TextButton(onClick = { merging = null }) { Text(stringResource(R.string.wkt_v2_cancel), color = Ridge.inkMuted) }
            },
        )
    }
}

private val headerDateFmt: DateTimeFormatter
    get() = DateTimeFormatter.ofPattern("EEE d MMM · HH:mm", Locale.getDefault()).withZone(ZoneId.systemDefault())

private fun headerDate(ts: Long): String = headerDateFmt.format(Instant.ofEpochSecond(ts))

@Composable
private fun WorkoutBody(
    vm: AppViewModel,
    row: WorkoutRow,
    all: List<WorkoutRow>,
    cost: ActivityCost?,
    onOpenZoneSettings: () -> Unit,
    onPlanTonight: () -> Unit,
    onAskSage: () -> Unit,
    onEdit: () -> Unit,
    onMerge: (() -> Unit)?,
) {
    val ctx = LocalContext.current
    var reads by remember(row.startTs, row.endTs) { mutableStateOf(WorkoutReads()) }
    LaunchedEffect(row.startTs, row.endTs) {
        val buckets = vm.workoutHrBuckets(row.startTs, row.endTs, row.source, row.deviceId)
        val minutes = (row.durationS ?: (row.endTs - row.startTs).toDouble()) / 60.0
        val imported = parseZonePercents(row.zonesJSON)?.takeIf { minutes > 0.0 }?.map { minutes * it / 100.0 }
        reads = WorkoutReads(
            hr = buckets.map { it.avgBpm },
            hrTs = buckets.map { it.bucket },
            zoneMinutes = imported ?: vm.workoutZoneMinutes(row.startTs, row.endTs, row.source, row.deviceId),
            zonesFromImport = imported != null,
            hrr = vm.workoutHeartRateRecovery(row.startTs, row.endTs, row.source, row.deviceId),
            steps = if (WorkoutSport.isOnFoot(row.sport)) vm.workoutSteps(row.startTs, row.endTs) else null,
        )
    }
    val previous = remember(all, row.startTs) { previousSameSport(all, row) }
    var previousHrr by remember(row.startTs) { mutableStateOf<Int?>(null) }
    var typicalHrr by remember(row.startTs) { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(all, row.startTs) {
        val earlier = all.filter { it.startTs < row.startTs - 60 && sameSport(it.sport, row.sport) }
            .sortedByDescending { it.startTs }.take(12)
        val values = earlier.map { it to vm.workoutHeartRateRecovery(it.startTs, it.endTs, it.source, it.deviceId)?.after1Minute }
        previousHrr = values.firstOrNull { it.first.startTs == previous?.startTs }?.second
        val known = values.mapNotNull { it.second }.sorted()
        typicalHrr = if (known.size >= 3) known[known.size / 2] to known.size else null
    }

    val unit = UnitPrefs.distanceSystem(ctx)
    val unitKm = if (unit == UnitSystem.IMPERIAL) 1.609344 else 1.0
    val effortScale = UnitPrefs.effortScale(ctx)
    val effortText = row.strain?.let {
        val shown = UnitFormatter.effortValue(it, effortScale)
        if (effortScale == EffortScale.WHOOP) String.format(Locale.US, "%.1f", shown) else shown.roundToInt().toString()
    }

    Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
        // Workout effort: the session's captured strain, a plain line about the zone spread, and the headline figures.
        PageCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Ridge.space2)) {
                Box(Modifier.weight(1f)) { RidgeEyebrow(stringResource(R.string.wkt_v2_effort), color = Ridge.effort) }
                Chip(stringResource(workoutSourceChipRes(row.deviceId, row.source)))
            }
            if (row.routePolyline != null) Chip(stringResource(R.string.wkt_v2_chip_route))
            if (effortText != null) {
                Text(effortText, style = RidgeType.numeralLg.copy(fontSize = 56.sp, lineHeight = 60.sp), color = Ridge.effort)
                reads.zoneMinutes?.let { workoutShape(it) }?.let { shape ->
                    Text(
                        stringResource(
                            when (shape) {
                                WorkoutShape.HARD -> R.string.wkt_v2_line_hard
                                WorkoutShape.EASY -> R.string.wkt_v2_line_easy
                                WorkoutShape.MODERATE -> R.string.wkt_v2_line_moderate
                            },
                        ),
                        style = RidgeType.body, color = Ridge.ink,
                    )
                }
            }
            val figures = buildList {
                add(stringResource(R.string.wkt_v2_time) to clockText((row.durationS ?: (row.endTs - row.startTs).toDouble()).roundToInt()))
                row.distanceM?.let { add(stringResource(R.string.wkt_v2_distance) to UnitFormatter.distanceFromKilometers(it / 1000.0, unit)) }
                row.avgHr?.let { add(stringResource(R.string.wkt_v2_avg_bpm) to it.toString()) }
                row.maxHr?.let { add(stringResource(R.string.wkt_v2_peak_bpm) to it.toString()) }
                row.energyKcal?.let { add(stringResource(R.string.wkt_v2_kcal) to grouped(it)) }
                paceSeconds(row, unitKm)?.takeIf { WorkoutSport.isOnFoot(row.sport) }?.let {
                    add(stringResource(R.string.wkt_v2_pace, UnitFormatter.distanceUnit(unit)) to clockText(it))
                }
                reads.steps?.let { add(stringResource(R.string.wkt_v2_steps) to grouped(it.toDouble())) }
            }
            figures.chunked(4).forEach { line ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ridge.space3)) {
                    line.forEach { (label, value) -> Figure(label, value, Modifier.weight(1f), compact = true) }
                    repeat(4 - line.size) { Box(Modifier.weight(1f)) }
                }
            }
        }

        var highlight by remember(row.startTs) { mutableStateOf<Int?>(null) }
        if (reads.hr.size > 1) PageCard {
            CardHead(stringResource(R.string.workouts_ridge_hr_eyebrow), stringResource(R.string.workouts_ridge_hr_title))
            RidgeWorkoutHrChart(values = reads.hr, timestamps = reads.hrTs, zones = vm.hrZoneSet, highlightZone = highlight)
            // #18: an edited average that no longer matches the recorded trace is said plainly; nothing is re-scored from it.
            val traceMean = reads.hr.sum() / reads.hr.size
            val captured = row.strain != null || !row.zonesJSON.isNullOrEmpty()
            if (captured && row.avgHr != null && abs(row.avgHr - traceMean) > 3.0) {
                Text(uiString(R.string.l10n_workouts_screen_the_average_above_was_edited_the_0a7881f0), style = RidgeType.bodySm, color = Ridge.inkSubtle)
            }
        }

        reads.zoneMinutes?.takeIf { it.sum() > 0.0 }?.let { minutes ->
            val total = minutes.sum()
            val top = minutes.indices.maxBy { minutes[it] }
            val zoneSet = vm.hrZoneSet
            PageCard {
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        CardHead(stringResource(R.string.wkt_v2_zones), stringResource(R.string.wkt_v2_zones_title, top + 1))
                    }
                    Text(stringResource(R.string.wkt_v2_zones_total, clockText((total * 60).roundToInt())), style = RidgeType.bodySm, color = Ridge.inkMuted)
                }
                (5 downTo 1).forEach { n ->
                    val m = minutes[n - 1]
                    val share = m / total
                    val zone = zoneSet.zones.getOrNull(n - 1)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(Ridge.radiusSm))
                            .background(if (highlight == n) Ridge.glassFill else androidx.compose.ui.graphics.Color.Transparent)
                            .selectable(selected = highlight == n, role = Role.Button) { highlight = if (highlight == n) null else n }
                            .padding(vertical = 6.dp),
                    ) {
                        Column(Modifier.width(86.dp)) {
                            Text(stringResource(R.string.wkt_v2_zone, n), style = RidgeType.body, color = Ridge.hrZone(n))
                            zone?.let {
                                Text(stringResource(R.string.wkt_v2_range, it.lower.roundToInt(), it.upper.roundToInt()), style = RidgeType.bodySm, color = Ridge.inkSubtle)
                            }
                        }
                        Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(Ridge.glassFill)) {
                            Box(Modifier.fillMaxWidth(share.toFloat().coerceIn(0f, 1f)).height(10.dp).background(Ridge.hrZone(n)))
                        }
                        Column(Modifier.width(56.dp), horizontalAlignment = Alignment.End) {
                            Text(clockText((m * 60).roundToInt()), style = RidgeType.body, color = Ridge.ink)
                            Text(stringResource(R.string.sleep_ridge_stage_percent, (share * 100).roundToInt()), style = RidgeType.bodySm, color = Ridge.inkSubtle)
                        }
                    }
                }
                val max = zoneSet.maxHR.roundToInt()
                Text(
                    when {
                        reads.zonesFromImport -> stringResource(R.string.wkt_v2_zones_import)
                        zoneSet.source == "tanaka" -> stringResource(R.string.wkt_v2_zones_estimated, max)
                        else -> stringResource(R.string.wkt_v2_zones_set, max)
                    },
                    style = RidgeType.bodySm, color = Ridge.inkSubtle,
                )
                if (!reads.zonesFromImport && zoneSet.source == "tanaka") {
                    Link(stringResource(R.string.wkt_v2_set_max), onOpenZoneSettings)
                }
            }
        }

        val hrr = reads.hrr
        val oneMinute = hrr?.after1Minute
        if (hrr != null && oneMinute != null) PageCard {
            RidgeEyebrow(stringResource(R.string.wkt_v2_hrr))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Ridge.space1)) {
                    Text(stringResource(R.string.wkt_v2_bpm_pair, hrr.endHr, hrr.endHr - oneMinute), style = RidgeType.titleSm, color = Ridge.ink)
                    typicalHrr?.let { (median, n) ->
                        Text(stringResource(R.string.wkt_v2_hrr_typical, signedText(-median), n), style = RidgeType.bodySm, color = Ridge.inkMuted)
                    }
                }
                Text(
                    stringResource(R.string.wkt_v2_bpm_delta, signedText(-oneMinute)), style = RidgeType.titleLg,
                    color = if (oneMinute >= 0) Ridge.brand else Ridge.stateModerate,
                )
            }
            val later = listOfNotNull(
                hrr.after2Minutes?.let { stringResource(R.string.wkt_v2_hrr_later, 2, signedText(-it)) },
                hrr.after5Minutes?.let { stringResource(R.string.wkt_v2_hrr_later, 5, signedText(-it)) },
            )
            if (later.isNotEmpty()) Text(later.joinToString(" · "), style = RidgeType.bodySm, color = Ridge.inkMuted)
            Text(uiString(R.string.l10n_workouts_screen_hrr_explanation_516), style = RidgeType.bodySm, color = Ridge.inkSubtle)
        }

        if (cost != null) PageCard {
            val points = cost.delta.roundToInt()
            CardHead(
                stringResource(R.string.wkt_v2_cost),
                when {
                    points >= 1 -> stringResource(R.string.wkt_v2_cost_lower, points)
                    points <= -1 -> stringResource(R.string.wkt_v2_cost_higher, -points)
                    else -> stringResource(R.string.wkt_v2_cost_flat)
                },
                color = Ridge.charge,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ridge.space3)) {
                Figure(stringResource(R.string.wkt_v2_next_charge), cost.meanNextMorning.roundToInt().toString(), Modifier.weight(1f))
                Figure(
                    stringResource(R.string.wkt_v2_back_to_normal),
                    cost.daysToBaseline?.let { stringResource(R.string.wkt_v2_days, it) } ?: "–",
                    Modifier.weight(1f),
                )
                effortText?.let { Figure(stringResource(R.string.wkt_v2_effort_added), it, Modifier.weight(1f), Ridge.effort) }
            }
            Text(stringResource(R.string.wkt_v2_cost_note, cost.n), style = RidgeType.bodySm, color = Ridge.inkSubtle)
            Link(stringResource(R.string.wkt_v2_plan_tonight), onPlanTonight)
        }

        previous?.let { prev ->
            val lines = buildList {
                val pa = paceSeconds(prev, unitKm)
                val pb = paceSeconds(row, unitKm)
                if (pa != null && pb != null && WorkoutSport.isOnFoot(row.sport)) {
                    val d = pb - pa
                    add(Compared(stringResource(R.string.wkt_v2_pace, UnitFormatter.distanceUnit(unit)), clockText(pa), clockText(pb),
                        (if (d > 0) "+" else if (d < 0) "−" else "") + clockText(d)))
                }
                val ta = (prev.durationS ?: (prev.endTs - prev.startTs).toDouble()).roundToInt()
                val tb = (row.durationS ?: (row.endTs - row.startTs).toDouble()).roundToInt()
                add(Compared(stringResource(R.string.wkt_v2_time), clockText(ta), clockText(tb),
                    (if (tb > ta) "+" else if (tb < ta) "−" else "") + clockText(tb - ta)))
                val ha = prev.avgHr
                val hb = row.avgHr
                if (ha != null && hb != null) add(Compared(stringResource(R.string.wkt_v2_avg_bpm), "$ha", "$hb", signedText(hb - ha)))
                val ra = previousHrr
                if (ra != null && oneMinute != null) {
                    add(Compared(stringResource(R.string.wkt_v2_hrr_short), signedText(-ra), signedText(-oneMinute), signedText(oneMinute - ra)))
                }
            }
            PageCard {
                CardHead(stringResource(R.string.wkt_v2_vs_last), headerDate(prev.startTs))
                CompareLine("", stringResource(R.string.wkt_v2_last), stringResource(R.string.wkt_v2_this), "Δ", header = true)
                lines.forEach { CompareLine(it.label, it.then, it.now, it.delta) }
            }
        }

        FeelCard(row)

        row.routePolyline?.let { RouteExportCard(row, it) }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ridge.space2)) {
            RidgeButton(stringResource(R.string.wkt_v2_edit), onEdit, Modifier.weight(1f), kind = RidgeButtonKind.Secondary)
            onMerge?.let { RidgeButton(stringResource(R.string.wkt_v2_merge), it, Modifier.weight(1f), kind = RidgeButtonKind.Secondary) }
            RidgeButton(stringResource(R.string.wkt_v2_ask_sage), onAskSage, Modifier.weight(1f))
        }
    }
}

private data class Compared(val label: String, val then: String, val now: String, val delta: String)

@Composable
private fun CompareLine(label: String, then: String, now: String, delta: String, header: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ridge.space2)) {
        val muted = if (header) Ridge.inkSubtle else Ridge.inkMuted
        Text(label, style = RidgeType.bodySm, color = Ridge.ink, modifier = Modifier.weight(1f))
        Text(then, style = RidgeType.bodySm, color = muted, textAlign = TextAlign.End, modifier = Modifier.width(62.dp))
        Text(now, style = RidgeType.bodySm, color = if (header) muted else Ridge.ink, textAlign = TextAlign.End, modifier = Modifier.width(62.dp))
        Text(delta, style = RidgeType.bodySm, color = muted, textAlign = TextAlign.End, modifier = Modifier.width(52.dp))
    }
}

@Composable
private fun Chip(text: String) {
    Text(
        text, style = RidgeType.bodySm, color = Ridge.inkMuted,
        modifier = Modifier.clip(RoundedCornerShape(Ridge.radiusPill)).background(Ridge.glassFill)
            .border(1.dp, Ridge.glassStroke, RoundedCornerShape(Ridge.radiusPill))
            .padding(horizontal = 12.dp, vertical = 5.dp),
    )
}

@Composable
private fun Link(text: String, onClick: () -> Unit) {
    val label = "$text ›"
    Text(label, style = RidgeType.bodySm, color = Ridge.brand, modifier = Modifier.clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp))
}

/** The effort rating (1-10) and a free note, kept on this phone and keyed by the session's start time. */
@Composable
private fun FeelCard(row: WorkoutRow) {
    val prefs = LocalContext.current.getSharedPreferences(FEEL_PREFS, Context.MODE_PRIVATE)
    var rpe by remember(row.startTs) { mutableStateOf(prefs.getInt("rpe_${row.startTs}", 0)) }
    var note by remember(row.startTs) { mutableStateOf(prefs.getString("note_${row.startTs}", null) ?: row.notes.orEmpty()) }
    PageCard {
        CardHead(
            stringResource(R.string.wkt_v2_feel),
            if (rpe == 0) stringResource(R.string.wkt_v2_rpe_unset) else stringResource(
                R.string.wkt_v2_rpe_value,
                rpe,
                stringResource(
                    when {
                        rpe <= 3 -> R.string.wkt_v2_rpe_easy
                        rpe <= 6 -> R.string.wkt_v2_rpe_moderate
                        rpe <= 8 -> R.string.wkt_v2_rpe_hard
                        else -> R.string.wkt_v2_rpe_max
                    },
                ),
            ),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            (1..10).forEach { n ->
                val on = rpe == n
                Box(
                    Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(Ridge.radiusSm))
                        .background(if (on) Ridge.brand else Ridge.glassFill)
                        .border(1.dp, Ridge.glassStroke, RoundedCornerShape(Ridge.radiusSm))
                        .selectable(selected = on, role = Role.RadioButton) {
                            rpe = if (on) 0 else n
                            prefs.edit().putInt("rpe_${row.startTs}", rpe).apply()
                        },
                    contentAlignment = Alignment.Center,
                ) { Text(n.toString(), style = RidgeType.bodySm, color = if (on) Ridge.inkOnLiquid else Ridge.ink) }
            }
        }
        OutlinedTextField(
            value = note,
            onValueChange = {
                note = it
                prefs.edit().putString("note_${row.startTs}", it).apply()
            },
            placeholder = { Text(stringResource(R.string.wkt_v2_note_hint), style = RidgeType.bodySm, color = Ridge.inkSubtle) },
            textStyle = RidgeType.body.copy(color = Ridge.ink),
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
        )
    }
}
