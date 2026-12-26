package com.noop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.analytics.MuscleLoadEngine
import com.noop.data.LiftMuscle
import com.noop.ui.ridge.BodySex
import com.noop.ui.ridge.BodySide
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.GlassTone
import com.noop.ui.ridge.MuscleBandColors
import com.noop.ui.ridge.MuscleFigure
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import com.noop.ui.ridge.RidgeEyebrow
import com.noop.ui.ridge.RidgeSegmentedPills
import com.noop.ui.ridge.RidgeSheet
import com.noop.ui.ridge.RidgeSheetPage
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

private enum class FigureViewMode(val label: String) {
    BOTH("Both"),
    FRONT("Front"),
    BACK("Back"),
}

/**
 * Ridge 2.0 Muscle map screen (`MuscleMap.dc.html`, `R2-S6-06`).
 *
 * Shows which muscles were worked recently against the user's own trailing 28-day usual across
 * four settled bands (Usual, Above usual, Well above, Not lately), with front/back vector figures,
 * tappable muscles, a per-muscle detail sheet, Push/Pull · Upper/Lower · Front/Back balance bars,
 * and a clear Learning-your-range state when history is under 28 days.
 */
@Composable
fun MuscleMapScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val workouts by vm.workouts.collectAsState()
    var liftData by remember { mutableStateOf(AppViewModel.LiftDataSnapshot()) }
    var window by rememberSaveable { mutableStateOf(MuscleLoadEngine.Window.HOURS_72) }
    var viewMode by rememberSaveable { mutableStateOf(FigureViewMode.BOTH) }
    var selectedMuscle by remember { mutableStateOf<LiftMuscle?>(null) }

    val nowSec = remember(workouts) { System.currentTimeMillis() / 1000L }
    val sex = remember { BodySex.fromProfileSex(ProfileStore.from(context).sex) }

    LaunchedEffect(Unit) {
        vm.loadWorkouts()
        // Load 90 days of lift sessions so `daysSinceLastWorked` and 28-day usual are both populated.
        val since90d = (System.currentTimeMillis() / 1000L) - 90L * 86_400L
        liftData = vm.loadLiftDataSince(since90d)
    }

    val snapshot = remember(workouts, liftData, window, nowSec) {
        MuscleLoadEngine.compute(
            workouts = workouts,
            liftSessions = liftData.sessions,
            liftSets = liftData.sets,
            liftExercises = liftData.exercises,
            window = window,
            nowSec = nowSec,
        )
    }

    val subtitle = remember(snapshot) {
        when {
            !snapshot.hasAnyData -> "No workouts recorded yet"
            snapshot.sessionCountInWindow == 0 -> "${snapshot.window.rangeDescription} · no sessions"
            snapshot.sessionCountInWindow == 1 -> "${snapshot.window.rangeDescription} · 1 session"
            else -> "${snapshot.window.rangeDescription} · ${snapshot.sessionCountInWindow} sessions"
        }
    }

    RidgeSheetPage(
        title = "Muscle map",
        subtitle = subtitle,
        backDescription = "Back",
        onClose = onBack,
    ) {
        // 1. Time window segmented pills: 24 h · 72 h · 7 days
        RidgeSegmentedPills(
            items = MuscleLoadEngine.Window.entries,
            selected = window,
            onSelect = { window = it },
            label = { it.label },
            fill = true,
            height = 44.dp,
        )

        // 2. Learning-your-range banner (< 28 days of history)
        if (snapshot.isLearningRange) {
            LearningRangeBanner(
                hasAnyData = snapshot.hasAnyData,
                historyDays = snapshot.historyDays,
            )
        }

        // 3. Body figure card (front/back + view toggle + 4-band legend)
        BodyFigureCard(
            sex = sex,
            viewMode = viewMode,
            onViewModeChange = { viewMode = it },
            statuses = snapshot.muscles,
            selectedMuscle = selectedMuscle,
            onSelectMuscle = { selectedMuscle = it },
        )

        // 4. Contextual non-medical callout (when not learning)
        snapshot.callout?.let { text ->
            EffortCalloutBanner(text = text)
        }

        // 5. Most worked list
        if (snapshot.mostWorked.isNotEmpty()) {
            MostWorkedSection(
                items = snapshot.mostWorked,
                isLearningRange = snapshot.isLearningRange,
                onSelect = { selectedMuscle = it.muscle },
            )
        }

        // 6. Not trained lately chips
        if (snapshot.notTrainedLately.isNotEmpty()) {
            NotTrainedLatelyCard(
                items = snapshot.notTrainedLately,
                onSelect = { selectedMuscle = it.muscle },
            )
        }

        // 7. Balance · 7 days (Push/Pull · Upper/Lower · Front/Back)
        BalanceSectionCard(balances = snapshot.balances)

        // 8. Honest methodology footnote (no medical/injury claims)
        Text(
            text = "Strength sets come from your lift log. Runs, rides and other sports are estimated from activity type, duration and Effort, so terrain and form are invisible. \"Recently worked\" is not a soreness or injury reading.",
            style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal),
            color = Ridge.inkSubtle,
            modifier = Modifier.padding(horizontal = Ridge.space1),
        )
    }

    // 9. Per-muscle detail bottom sheet
    selectedMuscle?.let { muscle ->
        val status = snapshot.muscles[muscle]
        if (status != null) {
            MuscleDetailSheet(
                status = status,
                isLearningRange = snapshot.isLearningRange,
                onDismiss = { selectedMuscle = null },
            )
        }
    }
}

@Composable
private fun LearningRangeBanner(hasAnyData: Boolean, historyDays: Int) {
    GlassCard(
        tone = GlassTone.Charge,
        contentPadding = PaddingValues(horizontal = Ridge.space4, vertical = Ridge.space3),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Learning your range",
                    style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                    color = Ridge.charge,
                )
                if (hasAnyData) {
                    Text(
                        text = "$historyDays of ${MuscleLoadEngine.BASELINE_DAYS} days",
                        style = RidgeType.bodySm,
                        color = Ridge.inkMuted,
                    )
                }
            }
            Text(
                text = if (!hasAnyData) {
                    "Log workouts or import your training history to build your 28-day personal range. Worked muscles will light up here as sessions arrive."
                } else {
                    "Your personal 28-day usual bands unlock once 28 days of history are recorded. Recently worked muscles are shown in neutral tint for now."
                },
                style = RidgeType.bodySm.copy(fontWeight = FontWeight.Normal),
                color = Ridge.inkMuted,
            )
        }
    }
}

@Composable
private fun BodyFigureCard(
    sex: BodySex,
    viewMode: FigureViewMode,
    onViewModeChange: (FigureViewMode) -> Unit,
    statuses: Map<LiftMuscle, MuscleLoadEngine.MuscleStatus>,
    selectedMuscle: LiftMuscle?,
    onSelectMuscle: (LiftMuscle) -> Unit,
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = Ridge.space3, vertical = Ridge.space4),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.radialGradient(
                        colors = listOf(RidgeShade.c465A64_a38, Color.Transparent),
                    ),
                ),
            verticalArrangement = Arrangement.spacedBy(Ridge.space3),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Ridge.space1),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Tap a muscle for detail",
                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                    color = Ridge.inkMuted,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FigureViewMode.entries.forEach { mode ->
                        val active = viewMode == mode
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(Ridge.radiusPill))
                                .background(if (active) Ridge.brand else Ridge.glassFill)
                                .border(
                                    1.dp,
                                    if (active) Ridge.brand else Ridge.glassStroke,
                                    RoundedCornerShape(Ridge.radiusPill),
                                )
                                .clickable(role = Role.Tab) { onViewModeChange(mode) }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = mode.label,
                                style = RidgeType.tab.copy(fontWeight = FontWeight.SemiBold),
                                color = if (active) Ridge.inkOnLiquid else Ridge.inkMuted,
                            )
                        }
                    }
                }
            }

            when (viewMode) {
                FigureViewMode.BOTH -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Ridge.space2),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(Ridge.space1),
                        ) {
                            RidgeEyebrow("Front")
                            MuscleFigure(
                                sex = sex,
                                side = BodySide.FRONT,
                                statuses = statuses,
                                selectedMuscle = selectedMuscle,
                                onSelectMuscle = onSelectMuscle,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.54f),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(Ridge.space1),
                        ) {
                            RidgeEyebrow("Back")
                            MuscleFigure(
                                sex = sex,
                                side = BodySide.BACK,
                                statuses = statuses,
                                selectedMuscle = selectedMuscle,
                                onSelectMuscle = onSelectMuscle,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.54f),
                            )
                        }
                    }
                }
                FigureViewMode.FRONT -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Ridge.space1),
                    ) {
                        RidgeEyebrow("Front")
                        MuscleFigure(
                            sex = sex,
                            side = BodySide.FRONT,
                            statuses = statuses,
                            selectedMuscle = selectedMuscle,
                            onSelectMuscle = onSelectMuscle,
                            modifier = Modifier
                                .fillMaxWidth(0.72f)
                                .aspectRatio(0.54f),
                        )
                    }
                }
                FigureViewMode.BACK -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Ridge.space1),
                    ) {
                        RidgeEyebrow("Back")
                        MuscleFigure(
                            sex = sex,
                            side = BodySide.BACK,
                            statuses = statuses,
                            selectedMuscle = selectedMuscle,
                            onSelectMuscle = onSelectMuscle,
                            modifier = Modifier
                                .fillMaxWidth(0.72f)
                                .aspectRatio(0.54f),
                        )
                    }
                }
            }

            // 4-band legend matching MuscleMap.dc.html
            BandLegendRow()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BandLegendRow() {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        LegendSwatch(label = "Usual", fill = MuscleBandColors.usualWorked, dashed = false)
        LegendSwatch(label = "Above usual", fill = MuscleBandColors.aboveUsual, dashed = false)
        LegendSwatch(label = "Well above", fill = MuscleBandColors.wellAbove, dashed = false)
        LegendSwatch(label = "Not lately", fill = MuscleBandColors.notLatelyStroke, dashed = true)
    }
}

@Composable
private fun LegendSwatch(label: String, fill: Color, dashed: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Canvas(modifier = Modifier.size(10.dp)) {
            if (dashed) {
                drawRoundRect(
                    color = fill,
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                    style = Stroke(
                        width = 1.2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f), 0f),
                    ),
                )
            } else {
                drawRoundRect(
                    color = fill,
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                )
            }
        }
        Text(
            text = label,
            style = RidgeType.tab,
            color = Ridge.inkMuted,
        )
    }
}

@Composable
private fun EffortCalloutBanner(text: String) {
    GlassCard(
        tone = GlassTone.Effort,
        contentPadding = PaddingValues(horizontal = Ridge.space4, vertical = 14.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Ridge.space3),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Filled.Bolt,
                contentDescription = null,
                tint = Ridge.effort,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(20.dp),
            )
            Text(
                text = text,
                style = RidgeType.bodySm.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = Ridge.ink,
            )
        }
    }
}

@Composable
private fun MostWorkedSection(
    items: List<MuscleLoadEngine.MuscleStatus>,
    isLearningRange: Boolean,
    onSelect: (MuscleLoadEngine.MuscleStatus) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Ridge.space2)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Ridge.space1),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RidgeEyebrow("Most worked")
            Text(
                text = if (isLearningRange) "recent sessions" else "vs your usual · 28 days",
                style = RidgeType.bodySm.copy(fontSize = 12.sp),
                color = Ridge.inkSubtle,
            )
        }
        GlassCard(contentPadding = PaddingValues(horizontal = Ridge.space4, vertical = 2.dp)) {
            Column(Modifier.fillMaxWidth()) {
                items.forEachIndexed { idx, status ->
                    if (idx > 0) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Ridge.glassStroke),
                        )
                    }
                    val swatch = MuscleBandColors.swatchFor(status.band)
                    val ratioColor = when (status.band) {
                        MuscleLoadEngine.MuscleBand.WELL_ABOVE -> MuscleBandColors.wellAbove
                        MuscleLoadEngine.MuscleBand.ABOVE_USUAL -> MuscleBandColors.aboveUsual
                        else -> Ridge.inkMuted
                    }
                    val fromSummary = status.contributingSessions
                        .take(2)
                        .joinToString(" · ") { "${it.title} (${it.detail})" }
                        .ifBlank { status.band.label }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { onSelect(status) }
                            .padding(vertical = Ridge.space3),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Ridge.space3),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 12.dp, height = 34.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(swatch),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = status.displayName,
                                style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                                color = Ridge.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = fromSummary,
                                style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                                color = Ridge.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = if (isLearningRange) "Worked" else formatRatio(status.ratioVsUsual),
                            style = if (isLearningRange) {
                                RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold)
                            } else {
                                RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 22.sp)
                            },
                            color = ratioColor,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotTrainedLatelyCard(
    items: List<MuscleLoadEngine.MuscleStatus>,
    onSelect: (MuscleLoadEngine.MuscleStatus) -> Unit,
) {
    GlassCard(contentPadding = PaddingValues(horizontal = Ridge.space4, vertical = 14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(Ridge.space2)) {
            Text(
                text = "Not trained lately",
                style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                color = Ridge.ink,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Ridge.space2),
                verticalArrangement = Arrangement.spacedBy(Ridge.space2),
            ) {
                items.forEach { status ->
                    val label = when (val d = status.daysSinceLastWorked) {
                        null -> status.displayName
                        else -> "${status.displayName} · $d days"
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(Ridge.radiusPill))
                            .background(Ridge.glassFill)
                            .border(1.dp, Ridge.inkSubtle.copy(alpha = 0.45f), RoundedCornerShape(Ridge.radiusPill))
                            .clickable(role = Role.Button) { onSelect(status) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = label,
                            style = RidgeType.bodySm.copy(fontSize = 12.sp),
                            color = Ridge.inkMuted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BalanceSectionCard(balances: List<MuscleLoadEngine.BalanceBar>) {
    GlassCard(contentPadding = PaddingValues(Ridge.space4)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Ridge.space3),
        ) {
            Text(
                text = "Balance · 7 days",
                style = RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 22.sp),
                color = Ridge.ink,
            )
            balances.forEach { bar ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (bar.hasData) "${bar.leftLabel} ${bar.leftPct}%" else bar.leftLabel,
                            style = RidgeType.bodySm,
                            color = Ridge.ink,
                        )
                        Text(
                            text = bar.verdict,
                            style = RidgeType.bodySm,
                            color = Ridge.inkMuted,
                        )
                        Text(
                            text = if (bar.hasData) "${bar.rightPct}% ${bar.rightLabel}" else bar.rightLabel,
                            style = RidgeType.bodySm,
                            color = Ridge.ink,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(RidgeShade.cBEDCEB_a1F),
                    ) {
                        if (bar.hasData) {
                            if (bar.leftPct > 0) {
                                Box(
                                    Modifier
                                        .weight(bar.leftPct.toFloat())
                                        .fillMaxHeight()
                                        .background(Ridge.effort),
                                )
                            }
                            if (bar.rightPct > 0) {
                                Box(
                                    Modifier
                                        .weight(bar.rightPct.toFloat())
                                        .fillMaxHeight()
                                        .background(Ridge.dataBreath),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MuscleDetailSheet(
    status: MuscleLoadEngine.MuscleStatus,
    isLearningRange: Boolean,
    onDismiss: () -> Unit,
) {
    val ratioColor = when (status.band) {
        MuscleLoadEngine.MuscleBand.WELL_ABOVE -> MuscleBandColors.wellAbove
        MuscleLoadEngine.MuscleBand.ABOVE_USUAL -> MuscleBandColors.aboveUsual
        else -> Ridge.inkMuted
    }
    val badgeText = when {
        status.band == MuscleLoadEngine.MuscleBand.NOT_LATELY -> "Not lately"
        isLearningRange && status.windowLoad > 0.0 -> "Worked"
        status.windowLoad <= 0.0 -> "Usual"
        else -> "${formatRatio(status.ratioVsUsual)} usual"
    }
    val lastWorkedLine = when (val ts = status.lastWorkedTs) {
        null -> "Not worked in your recorded history"
        else -> {
            val formatted = formatSessionTimestamp(ts)
            val days = status.daysSinceLastWorked ?: 0
            if (days >= MuscleLoadEngine.NOT_LATELY_DAYS) {
                "Last worked $days days ago ($formatted)"
            } else {
                "Last worked $formatted"
            }
        }
    }

    RidgeSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = status.displayName,
                    style = RidgeType.numeralMd,
                    color = Ridge.ink,
                )
                Text(
                    text = badgeText,
                    style = RidgeType.body.copy(fontWeight = FontWeight.Bold),
                    color = ratioColor,
                )
            }

            Text(
                text = lastWorkedLine,
                style = RidgeType.bodySm.copy(fontWeight = FontWeight.Normal),
                color = Ridge.inkMuted,
            )

            // Contributing sessions in this window
            Column(verticalArrangement = Arrangement.spacedBy(Ridge.space2)) {
                if (status.contributingSessions.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Ridge.glassFill)
                            .border(1.dp, Ridge.glassStroke, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("No sessions in this window", style = RidgeType.bodySm, color = Ridge.inkMuted)
                            Text("—", style = RidgeType.bodySm, color = Ridge.inkSubtle)
                        }
                    }
                } else {
                    status.contributingSessions.take(5).forEach { sess ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Ridge.glassFill)
                                .border(1.dp, Ridge.glassStroke, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = sess.title,
                                    style = RidgeType.bodySm.copy(fontSize = 14.sp),
                                    color = Ridge.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(Ridge.space2))
                                Text(
                                    text = "${formatShortDay(sess.timestampSec)} · ${sess.detail}",
                                    style = RidgeType.bodySm,
                                    color = Ridge.inkMuted,
                                )
                            }
                        }
                    }
                }
            }

            // This week vs 4-week average bar (50% mark = 1.0× 4-week average)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("This week", style = RidgeType.bodySm.copy(fontSize = 12.sp), color = Ridge.inkMuted)
                    Text("4-week average", style = RidgeType.bodySm.copy(fontSize = 12.sp), color = Ridge.inkMuted)
                }
                val weekRatio = when {
                    status.fourWeekAvgWeeklyLoad > 1e-6 -> status.thisWeekLoad / status.fourWeekAvgWeeklyLoad
                    status.thisWeekLoad > 0.0 -> 1.0
                    else -> 0.0
                }
                val barFraction = min(1f, (weekRatio * 0.5).toFloat()).coerceAtLeast(0f)
                val barColor = when (status.band) {
                    MuscleLoadEngine.MuscleBand.WELL_ABOVE -> MuscleBandColors.wellAbove
                    MuscleLoadEngine.MuscleBand.ABOVE_USUAL -> MuscleBandColors.aboveUsual
                    else -> RidgeShade.c6B7A82
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(16.dp),
                ) {
                    val trackTop = 2.dp.toPx()
                    val trackH = 12.dp.toPx()
                    val radius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    drawRoundRect(
                        color = RidgeShade.cBEDCEB_a1F,
                        topLeft = Offset(0f, trackTop),
                        size = Size(size.width, trackH),
                        cornerRadius = radius,
                    )
                    if (barFraction > 0f) {
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(0f, trackTop),
                            size = Size(size.width * barFraction, trackH),
                            cornerRadius = radius,
                        )
                    }
                    // 4-week average reference line at 50%
                    val refX = size.width * 0.5f
                    drawRoundRect(
                        color = Ridge.ink,
                        topLeft = Offset(refX - 1.dp.toPx(), 0f),
                        size = Size(2.dp.toPx(), size.height),
                        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                    )
                }
            }

            Text(
                text = status.howEstimated,
                style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal),
                color = Ridge.inkSubtle,
            )

            RidgeButton(
                text = "Close",
                onClick = onDismiss,
                kind = RidgeButtonKind.Secondary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun formatRatio(ratio: Double): String =
    String.format(Locale.US, "%.1f×", ratio)

private fun formatSessionTimestamp(tsSec: Long): String {
    val zdt = Instant.ofEpochSecond(tsSec).atZone(ZoneId.systemDefault())
    return zdt.format(DateTimeFormatter.ofPattern("EEEE HH:mm", Locale.getDefault()))
}

private fun formatShortDay(tsSec: Long): String {
    val zdt = Instant.ofEpochSecond(tsSec).atZone(ZoneId.systemDefault())
    return zdt.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault()))
}
