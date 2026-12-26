package com.noop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.R
import com.noop.analytics.HrZones
import com.noop.analytics.WorkoutsBreakdownLogic
import com.noop.analytics.WorkoutsSummaryEngine
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeEyebrow
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Collapsible Cardio analytics section matching `Workouts.dc.html` (`R2-S6-08`).
 * Uses `RidgeType`, `Ridge.hrZone(1..5)`, and `Units.kt` formatting.
 */
@Composable
internal fun WorkoutsCardioCard(
    cardio: WorkoutsBreakdownLogic.CardioBreakdown,
    rangeDays: Int,
    initialExpanded: Boolean = true,
) {
    val context = LocalContext.current
    val distanceUnit = remember { UnitPrefs.distanceSystem(context) }
    val profile = remember { ProfileStore.from(context) }
    val hrZoneSet = remember(profile.age, profile.hrMaxOverride) {
        HrZones.zones(
            age = profile.age.toDouble(),
            maxHROverride = profile.hrMaxOverride.takeIf { it > 0 }?.toDouble(),
        )
    }

    var expanded by rememberSaveable(initialExpanded) { mutableStateOf(initialExpanded) }
    val summaryLine = remember(cardio, distanceUnit) {
        if (cardio.sessionCount == 0) {
            "No cardio in this range"
        } else {
            val sWord = if (cardio.sessionCount == 1) "session" else "sessions"
            val distPart = if (cardio.totalDistanceMeters > 0.0) {
                " · ${UnitFormatter.distanceFromMeters(cardio.totalDistanceMeters, distanceUnit)}"
            } else {
                ""
            }
            "${cardio.sessionCount} $sWord · ${formatHm(cardio.totalMinutes)}$distPart"
        }
    }

    CollapsibleAnalyticsCard(
        title = "Cardio",
        summary = summaryLine,
        icon = Icons.Filled.FavoriteBorder,
        iconTint = Ridge.dataHeart,
        expanded = expanded,
        onToggle = { expanded = !expanded },
    ) {
        // 1. 3x2 KPI Grid
        val distStr = if (cardio.totalDistanceMeters > 0.0) {
            UnitFormatter.distanceFromMeters(cardio.totalDistanceMeters, distanceUnit)
        } else {
            "—"
        }
        val paceStr = if (cardio.runningPaceSecPerKm != null) {
            UnitFormatter.paceFromSecPerKm(cardio.runningPaceSecPerKm, distanceUnit).substringBefore(" ")
        } else {
            "—"
        }
        val paceUnitLabel = if (cardio.runningPaceSecPerKm != null) {
            "running / ${UnitFormatter.distanceUnit(distanceUnit)}"
        } else {
            "no runs"
        }
        val kpis = listOf(
            KpiCell(
                "Sessions",
                cardio.sessionCount.toString(),
                if (rangeDays <= 7) "this week" else "${oneDec(cardio.sessionsPerWeek)} a week",
                Ridge.ink,
            ),
            KpiCell("Distance", distStr, "recorded", Ridge.ink),
            KpiCell("Avg pace", paceStr, paceUnitLabel, Ridge.ink),
            KpiCell("Avg HR", cardio.avgHr?.toString() ?: "—", "bpm average", Ridge.dataHeart),
            KpiCell("Max HR", cardio.maxHr?.toString() ?: "—", "bpm, highest", Ridge.dataHeart),
            KpiCell("Time", formatHm(cardio.totalMinutes), "moving", Ridge.ink),
        )
        KpiGrid3x2(kpis)

        // 2. Time in heart-rate zones (Z1-Z5 via Ridge.hrZone(1..5))
        if (cardio.totalZoneMinutes > 0.0) {
            SectionDivider()
            CardioHrZoneSection(cardio = cardio, hrZoneSet = hrZoneSet)
        }

        // 3. Zones over time stacked bar chart
        if (cardio.buckets.isNotEmpty() && cardio.totalZoneMinutes > 0.0) {
            SectionDivider()
            ZonesOverTimeChart(cardio = cardio)
        }

        // 4. Cardio sessions frequency bar chart
        if (cardio.buckets.isNotEmpty()) {
            SectionDivider()
            CardioSessionsChart(cardio = cardio, rangeDays = rangeDays)
        }

        // 5. Aerobic distribution (Easy / Moderate / Hard)
        if (cardio.verdict != null) {
            SectionDivider()
            AerobicDistributionSection(cardio = cardio)
        }
    }
}

/**
 * Collapsible Strength analytics section matching `Workouts.dc.html` (`R2-S6-08`).
 * Uses `RidgeType`, `Units.kt` formatting, and exposes `onOpenMuscleMap` CTA.
 */
@Composable
internal fun WorkoutsStrengthCard(
    strength: WorkoutsBreakdownLogic.StrengthBreakdown,
    rangeDays: Int,
    onOpenMuscleMap: (() -> Unit)?,
    initialExpanded: Boolean = true,
    initialSelectedVolumeIndex: Int? = null,
) {
    val context = LocalContext.current
    val bodyUnit = remember { UnitPrefs.system(context) }

    var expanded by rememberSaveable(initialExpanded) { mutableStateOf(initialExpanded) }
    val summaryLine = remember(strength, bodyUnit) {
        if (strength.sessionCount == 0) {
            "No strength sessions in this range"
        } else {
            val sWord = if (strength.sessionCount == 1) "session" else "sessions"
            val parts = mutableListOf("${strength.sessionCount} $sWord")
            if (strength.totalSets > 0) parts += "${strength.totalSets} sets"
            if (strength.totalVolumeKg > 0.0) parts += formatMassRounded(strength.totalVolumeKg, bodyUnit)
            parts.joinToString(" · ")
        }
    }

    CollapsibleAnalyticsCard(
        title = "Strength",
        summary = summaryLine,
        icon = Icons.Filled.FitnessCenter,
        iconTint = Ridge.effort,
        expanded = expanded,
        onToggle = { expanded = !expanded },
    ) {
        val massUnitLabel = UnitFormatter.massUnit(bodyUnit)
        val volDisplay = if (strength.totalVolumeKg > 0.0) {
            formatVolumeCompact(strength.totalVolumeKg, bodyUnit)
        } else {
            "—"
        }
        val perSessDisplay = if (strength.avgVolumePerSessionKg > 0.0) {
            groupedNumber(convertKg(strength.avgVolumePerSessionKg, bodyUnit).roundToInt())
        } else {
            "—"
        }
        val kpis = listOf(
            KpiCell(
                "Sessions",
                strength.sessionCount.toString(),
                if (rangeDays <= 7) "this week" else "${oneDec(strength.sessionsPerWeek)} a week",
                Ridge.ink,
            ),
            KpiCell(
                "Sets",
                strength.totalSets.toString(),
                if (strength.sessionCount > 0) "${(strength.totalSets.toDouble() / strength.sessionCount).roundToInt()} a session" else "—",
                Ridge.ink,
            ),
            KpiCell(
                "Reps",
                groupedNumber(strength.totalReps),
                if (strength.sessionCount > 0) "${(strength.totalReps.toDouble() / strength.sessionCount).roundToInt()} a session" else "—",
                Ridge.ink,
            ),
            KpiCell("Volume", volDisplay, "sets × reps × $massUnitLabel", Ridge.effort),
            KpiCell("Per session", perSessDisplay, "$massUnitLabel lifted", Ridge.ink),
            KpiCell(
                "Time",
                formatHm(strength.totalMinutes),
                if (strength.sessionCount > 0) "${(strength.totalMinutes / strength.sessionCount).roundToInt()} min each" else "—",
                Ridge.ink,
            ),
        )
        KpiGrid3x2(kpis)

        // Training volume chart (RS-14 #6: scrollable/scrubbable tooltip)
        if (strength.volumeBuckets.isNotEmpty() && strength.totalVolumeKg > 0.0) {
            SectionDivider()
            TrainingVolumeChart(
                strength = strength,
                rangeDays = rangeDays,
                bodyUnit = bodyUnit,
                initialSelectedIndex = initialSelectedVolumeIndex,
            )
        }

        // Consistency circles
        if (strength.consistencyWeeks.isNotEmpty()) {
            SectionDivider()
            StrengthConsistencySection(strength = strength)
        }

        // Muscle groups trained + direct CTA to Muscle map
        SectionDivider()
        MuscleGroupsTrainedSection(
            strength = strength,
            onOpenMuscleMap = onOpenMuscleMap,
        )
    }
}

// MARK: - Shared card shell & KPI grid

@Composable
private fun CollapsibleAnalyticsCard(
    title: String,
    summary: String,
    icon: ImageVector,
    iconTint: Color,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    val reduce = rememberReduceMotion()
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(0.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onToggle)
                    .padding(Ridge.space4),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Ridge.space3),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(iconTint.copy(alpha = 0.12f))
                        .border(1.dp, iconTint.copy(alpha = 0.30f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = RidgeType.titleSm.copy(fontSize = 20.sp, lineHeight = 24.sp), color = Ridge.ink)
                    Text(
                        text = summary,
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                        color = Ridge.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = Ridge.inkSubtle,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(if (expanded) 180f else 0f),
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = if (reduce) expandVertically(snap()) else expandVertically() + fadeIn(),
                exit = if (reduce) shrinkVertically(snap()) else shrinkVertically() + fadeOut(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(width = 0.dp, color = Color.Transparent)
                        .padding(start = Ridge.space4, end = Ridge.space4, bottom = Ridge.space4),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
                    content()
                }
            }
        }
    }
}

private data class KpiCell(val label: String, val value: String, val sub: String, val valueColor: Color)

@Composable
private fun KpiGrid3x2(cells: List<KpiCell>) {
    Column(verticalArrangement = Arrangement.spacedBy(Ridge.space2)) {
        cells.chunked(3).forEach { rowCells ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Ridge.space2),
            ) {
                rowCells.forEach { cell ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Ridge.glassFillStrong)
                            .border(1.dp, Ridge.glassStroke, RoundedCornerShape(14.dp))
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = cell.label.uppercase(),
                            style = RidgeType.eyebrow.copy(fontSize = 10.sp, letterSpacing = 0.10.sp),
                            color = Ridge.inkSubtle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = cell.value,
                            style = RidgeType.titleSm.copy(fontSize = 19.sp, lineHeight = 24.sp),
                            color = cell.valueColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = cell.sub,
                            style = RidgeType.tab.copy(fontWeight = FontWeight.Normal),
                            color = Ridge.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
}

// MARK: - Cardio sub-sections

@Composable
private fun CardioHrZoneSection(
    cardio: WorkoutsBreakdownLogic.CardioBreakdown,
    hrZoneSet: com.noop.analytics.HrZoneSet,
) {
    val zoneNames = listOf("Z1 Easy", "Z2 Aerobic", "Z3 Tempo", "Z4 Threshold", "Z5 Max")
    val zSum = cardio.totalZoneMinutes.coerceAtLeast(1e-6)

    Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RidgeEyebrow("Time in heart-rate zones")
            Text(
                text = "${formatHm(cardio.totalZoneMinutes)} total",
                style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                color = Ridge.inkMuted,
            )
        }

        // 22dp 5-segment stacked bar using Ridge.hrZone(1..5)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .clip(RoundedCornerShape(8.dp)),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            cardio.zoneMinutes.forEachIndexed { i, mins ->
                if (mins > 0.0) {
                    Box(
                        modifier = Modifier
                            .weight((mins / zSum).toFloat().coerceAtLeast(0.01f))
                            .fillMaxHeight()
                            .background(Ridge.hrZone(i + 1)),
                    )
                }
            }
        }

        // 5 zone rows
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            cardio.zoneMinutes.forEachIndexed { i, mins ->
                val zColor = Ridge.hrZone(i + 1)
                val pct = ((mins / zSum) * 100.0).roundToInt()
                val zObj = hrZoneSet.zones.getOrNull(i)
                val bpmLabel = when {
                    zObj == null -> ""
                    i == 0 -> "under ${zObj.upper.roundToInt()} bpm"
                    i == 4 -> "${zObj.lower.roundToInt()}+ bpm"
                    else -> "${zObj.lower.roundToInt()}–${zObj.upper.roundToInt()} bpm"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.width(96.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(zColor))
                            Text(
                                text = zoneNames[i],
                                style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                                color = Ridge.ink,
                                maxLines = 1,
                            )
                        }
                        if (bpmLabel.isNotEmpty()) {
                            Text(
                                text = bpmLabel,
                                style = RidgeType.tab.copy(fontWeight = FontWeight.Normal),
                                color = Ridge.inkSubtle,
                                maxLines = 1,
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(RidgeShade.cBEDCEB_a1A),
                    ) {
                        if (mins > 0.0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth((mins / zSum).toFloat().coerceIn(0.02f, 1f))
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(zColor),
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.width(58.dp),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = formatHm(mins),
                            style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                            color = Ridge.ink,
                            maxLines = 1,
                        )
                        Text(
                            text = "$pct%",
                            style = RidgeType.tab.copy(fontWeight = FontWeight.Normal),
                            color = Ridge.inkMuted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ZonesOverTimeChart(cardio: WorkoutsBreakdownLogic.CardioBreakdown) {
    Column(verticalArrangement = Arrangement.spacedBy(Ridge.space2)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RidgeEyebrow("Zones over time")
            Text(
                text = if (cardio.isDailyBuckets) "Minutes a day" else "Minutes a week, oldest to newest",
                style = RidgeType.tab,
                color = Ridge.inkSubtle,
            )
        }
        Box(modifier = Modifier.fillMaxWidth().height(128.dp)) {
            Canvas(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
                val n = cardio.buckets.size.coerceAtLeast(1)
                val gap = 5.dp.toPx()
                val colW = ((size.width - gap * (n - 1)) / n).coerceAtLeast(4f)
                val chartH = size.height - 2.dp.toPx()

                // Dashed top reference line
                drawLine(
                    color = RidgeShade.cBEDCEB_a29,
                    start = Offset(0f, 1f),
                    end = Offset(size.width, 1f),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f),
                )
                // Axis baseline
                drawLine(
                    color = RidgeShade.cBEDCEB_a33,
                    start = Offset(0f, size.height - 1f),
                    end = Offset(size.width, size.height - 1f),
                    strokeWidth = 1.dp.toPx(),
                )

                val maxM = cardio.maxBucketMinutes.coerceAtLeast(1.0)
                cardio.buckets.forEachIndexed { idx, bucket ->
                    val x = idx * (colW + gap)
                    var yBottom = chartH
                    for (zi in 0 until 5) {
                        val m = bucket.zoneMinutes[zi]
                        if (m <= 0.0) continue
                        val segH = ((m / maxM) * (chartH - 8.dp.toPx())).toFloat().coerceAtLeast(2.dp.toPx())
                        val top = (yBottom - segH).coerceAtLeast(0f)
                        drawRoundRect(
                            color = Ridge.hrZone(zi + 1),
                            topLeft = Offset(x, top),
                            size = Size(colW, yBottom - top),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                        )
                        yBottom = top - 1.dp.toPx()
                    }
                }
            }
            Text(
                text = formatHm(cardio.maxBucketMinutes),
                style = RidgeType.tab.copy(fontSize = 10.sp),
                color = Ridge.inkSubtle,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .background(Ridge.bg200.copy(alpha = 0.85f))
                    .padding(end = 4.dp, top = 2.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            cardio.buckets.forEach { b ->
                Text(
                    text = b.label,
                    style = RidgeType.tab.copy(fontSize = 10.sp),
                    color = Ridge.inkSubtle,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun CardioSessionsChart(cardio: WorkoutsBreakdownLogic.CardioBreakdown, rangeDays: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(Ridge.space2)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RidgeEyebrow("Cardio sessions")
            Text(
                text = if (rangeDays <= 7) "${cardio.sessionCount} this week" else "avg ${oneDec(cardio.sessionsPerWeek)} a week",
                style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                color = Ridge.dataHeart,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .padding(bottom = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            val maxS = cardio.maxBucketSessions.coerceAtLeast(1)
            cardio.buckets.forEach { b ->
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    if (b.sessionCount > 0) {
                        Text(
                            text = b.sessionCount.toString(),
                            style = RidgeType.tab.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                            color = Ridge.inkMuted,
                        )
                    }
                    val hDp = if (b.sessionCount > 0) {
                        ((b.sessionCount.toFloat() / maxS) * 48f).coerceAtLeast(5f).dp
                    } else {
                        2.dp
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.75f)
                            .height(hDp)
                            .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                            .background(
                                if (b.sessionCount > 0) {
                                    Brush.verticalGradient(listOf(RidgeShade.cFF9DB0, Ridge.dataHeart))
                                } else {
                                    Brush.verticalGradient(listOf(RidgeShade.cBEDCEB_a24, RidgeShade.cBEDCEB_a24))
                                },
                            ),
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(RidgeShade.cBEDCEB_a33))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            cardio.buckets.forEach { b ->
                Text(
                    text = b.label,
                    style = RidgeType.tab.copy(fontSize = 10.sp),
                    color = Ridge.inkSubtle,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun AerobicDistributionSection(cardio: WorkoutsBreakdownLogic.CardioBreakdown) {
    val verdict = cardio.verdict ?: return
    val chipColor = when (verdict) {
        WorkoutsBreakdownLogic.AerobicVerdict.WELL_POLARISED -> Ridge.brand
        WorkoutsBreakdownLogic.AerobicVerdict.SLIGHTLY_MODERATE -> Ridge.stateModerate
        WorkoutsBreakdownLogic.AerobicVerdict.TOO_MUCH_MIDDLE -> Ridge.stateLow
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RidgeEyebrow("Aerobic distribution")
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(Ridge.radiusPill))
                    .background(chipColor.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = verdict.label,
                    style = RidgeType.tab.copy(fontWeight = FontWeight.SemiBold),
                    color = chipColor,
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp)),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (cardio.easyPct > 0) {
                Box(Modifier.weight(cardio.easyPct.toFloat()).fillMaxHeight().background(Ridge.hrZone(2)))
            }
            if (cardio.moderatePct > 0) {
                Box(Modifier.weight(cardio.moderatePct.toFloat()).fillMaxHeight().background(Ridge.hrZone(3)))
            }
            if (cardio.hardPct > 0) {
                Box(Modifier.weight(cardio.hardPct.toFloat()).fillMaxHeight().background(Ridge.hrZone(4)))
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AerobicTriCell("Easy", "Zones 1–2", "${cardio.easyPct}%", Modifier.weight(1f))
            AerobicTriCell("Moderate", "Zone 3", "${cardio.moderatePct}%", Modifier.weight(1f))
            AerobicTriCell("Hard", "Zones 4–5", "${cardio.hardPct}%", Modifier.weight(1f))
        }
        Text(
            text = verdict.note,
            style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal),
            color = Ridge.inkMuted,
        )
    }
}

@Composable
private fun AerobicTriCell(title: String, sub: String, pct: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(pct, style = RidgeType.titleSm.copy(fontSize = 17.sp, lineHeight = 22.sp), color = Ridge.ink)
        Text(title, style = RidgeType.bodySm.copy(fontSize = 12.sp), color = Ridge.ink)
        Text(sub, style = RidgeType.tab.copy(fontWeight = FontWeight.Normal), color = Ridge.inkSubtle)
    }
}

// MARK: - Strength sub-sections

@Composable
private fun TrainingVolumeChart(
    strength: WorkoutsBreakdownLogic.StrengthBreakdown,
    rangeDays: Int,
    bodyUnit: UnitSystem,
    initialSelectedIndex: Int? = null,
) {
    val buckets = strength.volumeBuckets
    var selectedIdx by remember(buckets, initialSelectedIndex) {
        mutableStateOf(initialSelectedIndex?.takeIf { it in buckets.indices })
    }
    var chartWidthPx by remember { mutableStateOf(0) }

    fun indexForX(x: Float): Int {
        if (buckets.isEmpty() || chartWidthPx <= 0) return 0
        val frac = (x / chartWidthPx.toFloat()).coerceIn(0f, 0.9999f)
        return (frac * buckets.size).toInt().coerceIn(0, buckets.lastIndex)
    }

    val avgLabel = if (rangeDays <= 7) {
        "${formatMassRounded(strength.totalVolumeKg, bodyUnit)} this week"
    } else {
        "avg ${formatMassRounded(strength.avgWeeklyVolumeKg, bodyUnit)} a week"
    }
    Column(verticalArrangement = Arrangement.spacedBy(Ridge.space2)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RidgeEyebrow("Training volume")
            Text(
                text = avgLabel,
                style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                color = Ridge.effort,
            )
        }
        // RS-14 #6: Scrubbable / scrollable tooltip pill ("DDD ## MMM - x kg lifted")
        val activeBucket = selectedIdx?.let { buckets.getOrNull(it) }
        if (activeBucket != null) {
            val tooltipDate = activeBucket.endDate ?: LocalDate.now()
            val tooltipText = WorkoutsSummaryEngine.formatStrengthVolumeTooltip(
                date = tooltipDate,
                volumeKg = activeBucket.volumeKg,
                system = bodyUnit,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Ridge.radiusPill))
                    .background(Ridge.effort.copy(alpha = 0.16f))
                    .border(1.dp, Ridge.effort.copy(alpha = 0.45f), RoundedCornerShape(Ridge.radiusPill))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .semantics { contentDescription = tooltipText },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = tooltipText,
                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                    color = Ridge.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .onSizeChanged { chartWidthPx = it.width }
                .pointerInput(buckets) {
                    detectTapGestures { offset ->
                        val idx = indexForX(offset.x)
                        selectedIdx = if (selectedIdx == idx) null else idx
                    }
                }
                .pointerInput(buckets) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset -> selectedIdx = indexForX(offset.x) },
                        onHorizontalDrag = { change, _ ->
                            selectedIdx = indexForX(change.position.x)
                        },
                    )
                },
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            val maxV = strength.maxBucketVolumeKg.coerceAtLeast(1.0)
            val showTopLabels = buckets.size <= 7
            buckets.forEachIndexed { idx, b ->
                val isSelected = selectedIdx == idx
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    if (showTopLabels && b.volumeKg > 0.0) {
                        Text(
                            text = formatVolumeCompact(b.volumeKg, bodyUnit),
                            style = RidgeType.tab.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                            color = if (isSelected) Ridge.ink else Ridge.inkMuted,
                            maxLines = 1,
                        )
                    }
                    val hDp = if (b.volumeKg > 0.0) {
                        ((b.volumeKg / maxV) * 96.0).toFloat().coerceAtLeast(5f).dp
                    } else {
                        2.dp
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.75f)
                            .height(hDp)
                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                            .then(
                                if (isSelected) {
                                    Modifier.border(
                                        1.5.dp,
                                        Ridge.ink,
                                        RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp),
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .background(
                                if (b.volumeKg > 0.0) {
                                    Brush.verticalGradient(listOf(RidgeShade.c8DB8FF, Ridge.effort))
                                } else {
                                    Brush.verticalGradient(listOf(RidgeShade.cBEDCEB_a24, RidgeShade.cBEDCEB_a24))
                                },
                            ),
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(RidgeShade.cBEDCEB_a33))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            buckets.forEach { b ->
                Text(
                    text = b.label,
                    style = RidgeType.tab.copy(fontSize = 10.sp),
                    color = Ridge.inkSubtle,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Text(
            text = stringResource(R.string.rs12c_volume_drag_hint),
            style = RidgeType.tab.copy(fontWeight = FontWeight.Normal),
            color = Ridge.inkSubtle,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StrengthConsistencySection(strength: WorkoutsBreakdownLogic.StrengthBreakdown) {
    val chipColor = if (strength.consistencyPct >= 60) Ridge.brand else Ridge.stateModerate
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RidgeEyebrow("Consistency")
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(Ridge.radiusPill))
                    .background(chipColor.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "${strength.consistencyPct}%",
                    style = RidgeType.tab.copy(fontWeight = FontWeight.SemiBold),
                    color = chipColor,
                )
            }
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "${strength.weeksHitTarget} of ${strength.consistencyWeeks.size} weeks",
                style = RidgeType.titleSm,
                color = Ridge.ink,
            )
            Text(
                text = "with 2 or more sessions",
                style = RidgeType.bodySm,
                color = Ridge.inkMuted,
                modifier = Modifier.padding(bottom = 2.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            strength.consistencyWeeks.forEach { w ->
                val hit = w.sessionCount >= 2
                val partial = w.sessionCount == 1
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .then(
                                when {
                                    hit -> Modifier.background(Ridge.brand)
                                    partial -> Modifier.border(1.5.dp, Ridge.charge, CircleShape)
                                    else -> Modifier.border(1.dp, RidgeShade.cBEDCEB_a4D, CircleShape)
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = w.sessionCount.toString(),
                            style = RidgeType.tab.copy(fontWeight = FontWeight.Bold),
                            color = when {
                                hit -> Ridge.inkOnLiquid
                                partial -> Ridge.charge
                                else -> RidgeShade.cBEDCEB_a66
                            },
                        )
                    }
                    Text(
                        text = w.label,
                        style = RidgeType.tab.copy(fontSize = 10.sp),
                        color = Ridge.inkSubtle,
                        maxLines = 1,
                    )
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ConsistencyLegendDot("2+ sessions", fill = Ridge.brand, stroke = null)
            ConsistencyLegendDot("1 session", fill = null, stroke = Ridge.charge)
            ConsistencyLegendDot("None", fill = null, stroke = RidgeShade.cBEDCEB_a4D)
        }
    }
}

@Composable
private fun ConsistencyLegendDot(label: String, fill: Color?, stroke: Color?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .then(if (fill != null) Modifier.background(fill) else Modifier)
                .then(if (stroke != null) Modifier.border(1.5.dp, stroke, CircleShape) else Modifier),
        )
        Text(label, style = RidgeType.tab, color = Ridge.inkSubtle)
    }
}

@Composable
private fun MuscleGroupsTrainedSection(
    strength: WorkoutsBreakdownLogic.StrengthBreakdown,
    onOpenMuscleMap: (() -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RidgeEyebrow("Muscle groups trained")
            if (onOpenMuscleMap != null) {
                Text(
                    text = "Muscle map ›",
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = Ridge.brand,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onOpenMuscleMap)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }

        val maxSets = strength.maxWeeklyMuscleSets.coerceAtLeast(10.0)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            strength.muscleGroups.forEach { row ->
                val meta = if (row.totalSets > 0.0) {
                    "${oneDec(row.totalSets)} sets · ${oneDec(row.weeklyAvgSets)} a week"
                } else {
                    "Not trained"
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (onOpenMuscleMap != null) Modifier.clickable(role = Role.Button, onClick = onOpenMuscleMap) else Modifier),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(row.group.displayName, style = RidgeType.bodySm.copy(fontSize = 14.sp), color = Ridge.ink)
                        Text(meta, style = RidgeType.bodySm.copy(fontSize = 13.sp), color = Ridge.inkMuted)
                    }
                    Canvas(modifier = Modifier.fillMaxWidth().height(12.dp)) {
                        val barTop = 2.dp.toPx()
                        val barH = 8.dp.toPx()
                        val r = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                        drawRoundRect(
                            color = RidgeShade.cBEDCEB_a1A,
                            topLeft = Offset(0f, barTop),
                            size = Size(size.width, barH),
                            cornerRadius = r,
                        )
                        val frac = (row.weeklyAvgSets / maxSets).toFloat().coerceIn(0f, 1f)
                        if (frac > 0f) {
                            drawRoundRect(
                                brush = Brush.horizontalGradient(listOf(Ridge.effortDeep, Ridge.effort)),
                                topLeft = Offset(0f, barTop),
                                size = Size(size.width * frac, barH),
                                cornerRadius = r,
                            )
                        }
                        // 10-set weekly target tick
                        val tickX = size.width * (10.0 / maxSets).toFloat().coerceIn(0f, 1f)
                        drawLine(
                            color = Ridge.ink.copy(alpha = 0.55f),
                            start = Offset(tickX, 0f),
                            end = Offset(tickX, size.height),
                            strokeWidth = 1.5.dp.toPx(),
                        )
                    }
                }
            }
        }
        Text(
            text = "Weekly average sets per muscle group. The line marks 10 sets a week, a common target. Tap for the full muscle map.",
            style = RidgeType.tab.copy(fontWeight = FontWeight.Normal),
            color = Ridge.inkSubtle,
        )
    }
}

// MARK: - Formatting helpers (Units.kt compliant)

private fun formatHm(minutes: Double): String {
    val total = minutes.roundToInt().coerceAtLeast(0)
    val h = total / 60
    val m = total % 60
    return if (h > 0) "${h}h ${m.toString().padStart(2, '0')}m" else "${m}m"
}

private fun oneDec(v: Double): String = String.format(Locale.US, "%.1f", v)

private fun groupedNumber(n: Int): String = NumberFormat.getIntegerInstance(Locale.US).format(n)

private fun convertKg(kg: Double, system: UnitSystem): Double =
    if (system == UnitSystem.IMPERIAL) UnitFormatter.kgToPounds(kg) else kg

private fun formatMassRounded(kg: Double, system: UnitSystem): String {
    val v = convertKg(kg, system).roundToInt()
    return "${groupedNumber(v)} ${UnitFormatter.massUnit(system)}"
}

private fun formatVolumeCompact(kg: Double, system: UnitSystem): String {
    val v = convertKg(kg, system)
    return if (system == UnitSystem.METRIC) {
        if (v >= 1000.0) String.format(Locale.US, "%.1f t", v / 1000.0)
        else "${v.roundToInt()} kg"
    } else {
        if (v >= 1000.0) String.format(Locale.US, "%.1fk lb", v / 1000.0)
        else "${v.roundToInt()} lb"
    }
}
