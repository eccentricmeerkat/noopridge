package com.noop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.noop.analytics.Sport
import com.noop.analytics.SportMuscleCatalog
import com.noop.analytics.TopSportEntry
import com.noop.analytics.WorkoutSport
import com.noop.analytics.WorkoutsCalendarCell
import com.noop.analytics.WorkoutsEffortBand
import com.noop.analytics.WorkoutsRangeOption
import com.noop.analytics.WorkoutsRangeSummary
import com.noop.data.WorkoutRow
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import com.noop.ui.ridge.RidgeEyebrow
import com.noop.ui.ridge.RidgeSheet
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Red heat ramp for the RS-12c Calories burned calendar (`Workouts.dc.html`): darker red for more. */
internal val rs12cCalendarRedRamp: List<Color> = listOf(
    RidgeShade.cE53848_a38, // level 1 (< 300 kcal)
    RidgeShade.cE53848_a73, // level 2 (300–499 kcal)
    RidgeShade.cDE2E40_aB8, // level 3 (500–899 kcal)
    RidgeShade.cD3202F,     // level 4 (900+ kcal)
)

/** Page size for the RS-12c All sessions paginated table (`Workouts.dc.html`). */
internal const val RS12C_SESSIONS_PAGE_SIZE = 5

/**
 * RS-12c recording banner, shown at the top of the Workouts page ONLY while a live workout
 * is in progress. Tapping "End workout" reveals the inline confirmation ("End and save this
 * workout?" with Keep going and End & save).
 */
@Composable
internal fun Rs12cRecordingBanner(
    sportName: String,
    elapsedSeconds: Long,
    liveHeartRate: Int?,
    isPaused: Boolean,
    onTogglePause: () -> Unit,
    onOpenLive: () -> Unit,
    onEndAndSave: () -> Unit,
) {
    var confirmEnd by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(Ridge.radiusLg)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(Ridge.brand.copy(alpha = 0.18f), Ridge.glassFill),
                ),
            )
            .border(1.dp, Ridge.brand.copy(alpha = 0.45f), shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatePill(
                title = uiString(R.string.recording_chip_title_recording),
                tone = StrandTone.Accent,
                pulsing = !isPaused,
            )
            Text(
                text = sportName,
                style = RidgeType.bodySm.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                color = Ridge.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onOpenLive),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = elapsedClock(elapsedSeconds),
                style = RidgeType.numeralLg.copy(fontSize = 46.sp, lineHeight = 50.sp),
                color = Ridge.ink,
            )
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = liveHeartRate?.toString() ?: "—",
                    style = RidgeType.numeralMd.copy(fontSize = 26.sp, lineHeight = 30.sp),
                    color = Ridge.dataHeart,
                )
                Text(
                    text = "bpm",
                    style = RidgeType.tab.copy(fontSize = 12.sp),
                    color = Ridge.inkMuted,
                )
            }
        }
        if (confirmEnd) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.rs12c_end_confirm_title),
                    style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                    color = Ridge.ink,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RidgeButton(
                        text = stringResource(R.string.rs12c_keep_going),
                        onClick = { confirmEnd = false },
                        modifier = Modifier.weight(1f),
                        kind = RidgeButtonKind.Secondary,
                    )
                    RidgeButton(
                        text = stringResource(R.string.rs12c_end_and_save),
                        onClick = {
                            confirmEnd = false
                            onEndAndSave()
                        },
                        modifier = Modifier.weight(1f),
                        kind = RidgeButtonKind.Primary,
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RidgeButton(
                    text = if (isPaused) uiString(R.string.workout_action_resume) else uiString(R.string.workout_action_pause),
                    onClick = onTogglePause,
                    modifier = Modifier.weight(1f),
                    kind = RidgeButtonKind.Secondary,
                )
                Box(
                    modifier = Modifier
                        .weight(1.4f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(Ridge.radiusPill))
                        .background(Ridge.stateDepleted)
                        .clickable(role = Role.Button) { confirmEnd = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.rs12c_end_workout),
                        style = RidgeType.button,
                        color = Ridge.inkOnLiquid,
                    )
                }
            }
        }
    }
}

/** RS-12c 3-option range selector: 7 days, 30 days, 60 days (`Workouts.dc.html`). */
@Composable
internal fun Rs12cRangeSelector(
    selected: WorkoutsRangeOption,
    onSelect: (WorkoutsRangeOption) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Ridge.radiusPill))
            .background(Ridge.glassFill)
            .border(1.dp, Ridge.glassStroke, RoundedCornerShape(Ridge.radiusPill))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        WorkoutsRangeOption.entries.forEach { opt ->
            val on = opt == selected
            val label = when (opt) {
                WorkoutsRangeOption.DAYS_7 -> stringResource(R.string.rs12c_range_7d)
                WorkoutsRangeOption.DAYS_30 -> stringResource(R.string.rs12c_range_30d)
                WorkoutsRangeOption.DAYS_60 -> stringResource(R.string.rs12c_range_60d)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(Ridge.radiusPill))
                    .background(if (on) Ridge.brand else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onSelect(opt) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                    color = if (on) Ridge.inkOnLiquid else Ridge.inkMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

/** RS-12c Hero (Effort orb + status chip + one-line summary) and 2x2 Overview KPI grid. */
@Composable
internal fun Rs12cHeroAndOverview(
    summary: WorkoutsRangeSummary,
    effortScale: EffortScale,
) {
    val avgEff = summary.avgEffort
    val fraction = ((avgEff ?: 0.0) / 100.0).coerceIn(0.0, 1.0)
    val orbDisplay = if (avgEff != null && !summary.isEmpty) {
        val scaled = UnitFormatter.effortValue(avgEff, effortScale)
        if (effortScale == EffortScale.WHOOP) String.format(Locale.US, "%.1f", scaled)
        else scaled.roundToInt().toString()
    } else {
        "—"
    }
    val (chipLabel, chipColor) = when (summary.effortBand) {
        WorkoutsEffortBand.LIGHT -> stringResource(R.string.rs12c_band_light) to Ridge.dataBreath
        WorkoutsEffortBand.MODERATE -> stringResource(R.string.rs12c_band_moderate) to Ridge.effort
        WorkoutsEffortBand.HIGH -> stringResource(R.string.rs12c_band_high) to Ridge.stateModerate
        WorkoutsEffortBand.ALL_OUT -> stringResource(R.string.rs12c_band_all_out) to Ridge.stateDepleted
        WorkoutsEffortBand.NONE -> stringResource(R.string.rs12c_band_none) to Ridge.inkSubtle
    }
    val leadLine = when {
        summary.isEmpty -> stringResource(R.string.rs12c_hero_empty)
        summary.workoutCount == 1 -> stringResource(
            R.string.rs12c_hero_lead_one,
            summary.topSportName ?: "",
        )
        else -> stringResource(
            R.string.rs12c_hero_lead_many,
            summary.workoutCount,
            summary.topSportName ?: "",
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Hero orb + status chip + lead line
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LiquidOrb(
                fraction = fraction,
                display = orbDisplay,
                liquid = RidgeLiquid.EFFORT,
                diameter = 92.dp,
                animated = avgEff != null && !summary.isEmpty,
                glass = true,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(Ridge.radiusPill))
                        .background(chipColor.copy(alpha = 0.14f))
                        .border(1.dp, chipColor.copy(alpha = 0.35f), RoundedCornerShape(Ridge.radiusPill))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = chipLabel,
                        style = RidgeType.tab.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = chipColor,
                    )
                }
                Text(
                    text = leadLine,
                    style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                    color = Ridge.ink,
                )
            }
        }

        // 2x2 Overview cards: Workouts, Time, Calories, Zones 4-5 (cardio only)
        val workoutsSub = when {
            summary.isEmpty -> "—"
            summary.rangeDays <= 7 -> stringResource(R.string.rs12c_stat_this_week)
            else -> stringResource(R.string.rs12c_stat_per_week, String.format(Locale.US, "%.1f", summary.workoutsPerWeek))
        }
        val timeValue = if (summary.isEmpty) "—" else formatHmShort(summary.totalMinutes)
        val timeSub = summary.avgMinutesPerWorkout?.let {
            stringResource(R.string.rs12c_stat_min_each, it.roundToInt())
        } ?: "—"
        val kcalValue = summary.totalCaloriesKcal?.let { groupedInt(it.roundToInt()) } ?: "—"
        val kcalUnit = if (summary.totalCaloriesKcal != null) " kcal" else ""
        val kcalSub = summary.avgCaloriesPerWorkout?.let {
            stringResource(R.string.rs12c_stat_kcal_each, groupedInt(it.roundToInt()))
        } ?: "—"
        val z45Value = if (summary.isEmpty) "—" else formatHmShort(summary.zones45CardioMinutes)

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OverviewStatTile(
                    label = stringResource(R.string.rs12c_stat_workouts),
                    value = if (summary.isEmpty) "—" else summary.workoutCount.toString(),
                    unit = "",
                    sub = workoutsSub,
                    modifier = Modifier.weight(1f),
                )
                OverviewStatTile(
                    label = stringResource(R.string.rs12c_stat_time),
                    value = timeValue,
                    unit = "",
                    sub = timeSub,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OverviewStatTile(
                    label = stringResource(R.string.rs12c_stat_calories),
                    value = kcalValue,
                    unit = kcalUnit,
                    sub = kcalSub,
                    modifier = Modifier.weight(1f),
                )
                OverviewStatTile(
                    label = stringResource(R.string.rs12c_stat_zones45),
                    value = z45Value,
                    unit = "",
                    sub = stringResource(R.string.rs12c_stat_cardio_only),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun OverviewStatTile(
    label: String,
    value: String,
    unit: String,
    sub: String,
    modifier: Modifier = Modifier,
) {
    GlassCard(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = label,
                style = RidgeType.bodySm.copy(fontSize = 12.sp),
                color = Ridge.inkMuted,
                maxLines = 1,
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    style = RidgeType.titleSm.copy(fontSize = 22.sp, lineHeight = 26.sp),
                    color = Ridge.ink,
                    maxLines = 1,
                )
                if (unit.isNotEmpty()) {
                    Text(
                        text = unit,
                        style = RidgeType.bodySm.copy(fontSize = 12.sp),
                        color = Ridge.inkMuted,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
            }
            Text(
                text = sub,
                style = RidgeType.bodySm.copy(fontSize = 12.sp),
                color = Ridge.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** RS-12c Top workouts by time card (`Workouts.dc.html`). */
@Composable
internal fun Rs12cTopWorkoutsCard(summary: WorkoutsRangeSummary) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RidgeEyebrow(stringResource(R.string.rs12c_top_workouts))
                Text(
                    text = stringResource(R.string.rs12c_by_time),
                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                    color = Ridge.ink,
                )
            }
            if (summary.topSports.isEmpty()) {
                Text(
                    text = stringResource(R.string.rs12c_no_workouts_range),
                    style = RidgeType.bodySm,
                    color = Ridge.inkMuted,
                )
            } else {
                summary.topSports.forEach { entry ->
                    TopSportRow(entry)
                }
            }
        }
    }
}

@Composable
private fun TopSportRow(entry: TopSportEntry) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = sportIcon(entry.sport),
                contentDescription = null,
                tint = Ridge.effort,
                modifier = Modifier.size(20.dp),
            )
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = entry.displayName,
                    style = RidgeType.body.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                    color = Ridge.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.rs12c_times_count, entry.sessionCount),
                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                    color = Ridge.inkMuted,
                )
            }
            Text(
                text = formatHmShort(entry.totalMinutes),
                style = RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 20.sp),
                color = Ridge.ink,
                maxLines = 1,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 30.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(RidgeShade.cBEDCEB_a1A),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(entry.fractionOfMax)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Ridge.effort),
            )
        }
    }
}

/**
 * RS-12c Calories burned calendar (`Workouts.dc.html`): darker red for more calories.
 * Selecting a day reveals a bottom card naming all sports on that day (two sports are both named)
 * and opening the session on tap.
 */
@Composable
internal fun Rs12cCaloriesCalendarCard(
    summary: WorkoutsRangeSummary,
    onOpenSession: (WorkoutRow) -> Unit,
    initialSelectedDate: LocalDate? = null,
) {
    var selectedDate by remember(summary.rangeDays, summary.anchorDate, initialSelectedDate) {
        mutableStateOf(initialSelectedDate)
    }
    val selectedCell = selectedDate?.let { d ->
        summary.calendarDays.firstOrNull { it.date == d && it.hasWorkouts }
    }
    val cellHeight = when {
        summary.rangeDays <= 7 -> 44.dp
        summary.rangeDays <= 30 -> 40.dp
        else -> 34.dp
    }
    val dowLabels = listOf("M", "T", "W", "T", "F", "S", "S")
    val dayDetailFmt = remember { DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault()) }
    val monthFirstFmt = remember { DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()) }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RidgeEyebrow(stringResource(R.string.rs12c_cal_burned))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.rs12c_cal_less),
                        style = RidgeType.tab,
                        color = Ridge.inkSubtle,
                    )
                    rs12cCalendarRedRamp.forEach { c ->
                        Box(
                            Modifier
                                .size(12.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(c),
                        )
                    }
                    Text(
                        text = stringResource(R.string.rs12c_cal_more),
                        style = RidgeType.tab,
                        color = Ridge.inkSubtle,
                    )
                }
            }

            // Weekday header M T W T F S S
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                dowLabels.forEach { w ->
                    Text(
                        text = w,
                        style = RidgeType.tab,
                        color = Ridge.inkSubtle,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Monday-aligned calendar rows
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                summary.calendarDays.chunked(7).forEach { week ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        week.forEach { cell ->
                            val isSelected = selectedDate == cell.date && cell.hasWorkouts
                            val bgColor = if (cell.level in 1..4) {
                                rs12cCalendarRedRamp[cell.level - 1]
                            } else {
                                Color.Transparent
                            }
                            val borderColor = when {
                                isSelected -> Ridge.ink
                                cell.isToday -> Ridge.ink.copy(alpha = 0.4f)
                                else -> Color.Transparent
                            }
                            val textColor = when {
                                !cell.inRange -> RidgeShade.cBEDCEB_a33
                                cell.hasWorkouts -> Ridge.ink
                                else -> Ridge.inkSubtle
                            }
                            val cellLabel = if (cell.date.dayOfMonth == 1) {
                                cell.date.format(monthFirstFmt)
                            } else {
                                cell.date.dayOfMonth.toString()
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(cellHeight)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bgColor)
                                    .border(1.5.dp, borderColor, RoundedCornerShape(10.dp))
                                    .then(
                                        if (cell.hasWorkouts) {
                                            Modifier.clickable(role = Role.Button) {
                                                selectedDate = if (isSelected) null else cell.date
                                            }
                                        } else {
                                            Modifier
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = cellLabel,
                                    style = RidgeType.tab.copy(
                                        fontSize = 11.sp,
                                        fontWeight = if (cell.hasWorkouts) FontWeight.SemiBold else FontWeight.Normal,
                                    ),
                                    color = textColor,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            // Selected day detail card opening the session
            if (selectedCell != null) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) {
                            selectedCell.sessions.firstOrNull()?.let(onOpenSession)
                        }
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = selectedCell.combinedSportLabel,
                            style = RidgeType.bodySm.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                            color = Ridge.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = selectedCell.date.format(dayDetailFmt),
                            style = RidgeType.bodySm.copy(fontSize = 12.sp),
                            color = Ridge.inkMuted,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = if (selectedCell.totalKcal > 0.0) groupedInt(selectedCell.totalKcal.roundToInt()) else "—",
                                style = RidgeType.titleSm.copy(fontSize = 20.sp, lineHeight = 24.sp),
                                color = Ridge.ink,
                            )
                            if (selectedCell.totalKcal > 0.0) {
                                Text(
                                    text = stringResource(R.string.ws_kcal),
                                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                                    color = Ridge.inkMuted,
                                    modifier = Modifier.padding(bottom = 2.dp),
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = Ridge.inkSubtle,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * RS-12c All sessions paginated table (`Workouts.dc.html`).
 * Always displays the complete de-duplicated session list (unaffected by the 7/30/60 range),
 * with prev/next paging, multi-select merge/delete, and per-row actions.
 */
@Composable
internal fun Rs12cAllSessionsCard(
    rows: List<WorkoutRow>,
    selectionMode: Boolean,
    selectedKeys: Set<String>,
    onToggleSelectMode: () -> Unit,
    onToggleRow: (WorkoutRow) -> Unit,
    onMerge: (List<WorkoutRow>) -> Unit,
    onBulkDelete: (List<WorkoutRow>) -> Unit,
    onCancelSelect: () -> Unit,
    onOpenSession: (WorkoutRow) -> Unit,
    onEdit: (WorkoutRow, Boolean) -> Unit,
    onRelabel: (WorkoutRow, String) -> Unit,
    onDismiss: (WorkoutRow) -> Unit,
    onDelete: (WorkoutRow) -> Unit,
    rowMenu: @Composable (WorkoutRow) -> Unit,
) {
    var pageIndex by remember(rows.size) { mutableIntStateOf(0) }
    val totalPages = maxOf(1, ceil(rows.size.toDouble() / RS12C_SESSIONS_PAGE_SIZE).toInt())
    val safePage = pageIndex.coerceIn(0, totalPages - 1)
    val startIdx = safePage * RS12C_SESSIONS_PAGE_SIZE
    val pageRows = rows.drop(startIdx).take(RS12C_SESSIONS_PAGE_SIZE)
    val anySelectable = rows.any { WorkoutMerge.isMergeable(it) }
    val chosen = rows.filter { "${it.startTs}|${it.sport}" in selectedKeys }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (selectionMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Ridge.radiusMd))
                    .background(Ridge.effort.copy(alpha = 0.10f))
                    .border(1.dp, Ridge.effort.copy(alpha = 0.30f), RoundedCornerShape(Ridge.radiusMd))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val canMerge = WorkoutMerge.canMerge(chosen)
                Text(
                    text = stringResource(R.string.rs12c_merge_count, chosen.size),
                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                    color = if (canMerge) Ridge.effort else Ridge.inkSubtle,
                    modifier = Modifier.then(if (canMerge) Modifier.clickable { onMerge(chosen) } else Modifier),
                )
                Text(
                    text = stringResource(R.string.rs12c_delete_count, chosen.size),
                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                    color = if (chosen.isNotEmpty()) Ridge.stateDepleted else Ridge.inkSubtle,
                    modifier = Modifier.then(if (chosen.isNotEmpty()) Modifier.clickable { onBulkDelete(chosen) } else Modifier),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = uiString(R.string.l10n_workouts_screen_cancel_77dfd213),
                    style = RidgeType.bodySm,
                    color = Ridge.inkMuted,
                    modifier = Modifier.clickable(onClick = onCancelSelect),
                )
            }
        }

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
        ) {
            Column(Modifier.fillMaxWidth()) {
                // Header: ALL SESSIONS + N total + Select
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    RidgeEyebrow(uiString(R.string.l10n_workouts_screen_all_sessions_03bc4eb4))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.rs12c_sessions_total, rows.size),
                            style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                            color = Ridge.ink,
                        )
                        if (anySelectable) {
                            Text(
                                text = if (selectionMode) uiString(R.string.l10n_today_screen_done_e9b450d1) else stringResource(R.string.rs12c_select),
                                style = RidgeType.tab.copy(fontWeight = FontWeight.SemiBold),
                                color = if (selectionMode) Ridge.effort else Ridge.brand,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(Ridge.radiusPill))
                                    .background(Ridge.glassFillStrong)
                                    .clickable(role = Role.Button, onClick = onToggleSelectMode)
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }

                // Table column headers
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (selectionMode) Spacer(Modifier.width(26.dp))
                    Text(stringResource(R.string.rs12c_col_date), style = RidgeType.tab, color = Ridge.inkSubtle, modifier = Modifier.width(58.dp))
                    Text(stringResource(R.string.rs12c_col_sport), style = RidgeType.tab, color = Ridge.inkSubtle, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.rs12c_col_dur), style = RidgeType.tab, color = Ridge.inkSubtle, textAlign = TextAlign.End, modifier = Modifier.width(46.dp))
                    Text(stringResource(R.string.rs12c_col_hr), style = RidgeType.tab, color = Ridge.inkSubtle, textAlign = TextAlign.End, modifier = Modifier.width(34.dp))
                    Text(stringResource(R.string.rs12c_col_kcal), style = RidgeType.tab, color = Ridge.inkSubtle, textAlign = TextAlign.End, modifier = Modifier.width(46.dp))
                    Spacer(Modifier.width(28.dp))
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))

                if (pageRows.isEmpty()) {
                    Text(
                        text = stringResource(R.string.rs12c_no_sessions),
                        style = RidgeType.bodySm,
                        color = Ridge.inkMuted,
                        modifier = Modifier.padding(vertical = 18.dp),
                    )
                } else {
                    pageRows.forEachIndexed { idx, row ->
                        val selectable = WorkoutMerge.isMergeable(row)
                        val isSelected = "${row.startTs}|${row.sport}" in selectedKeys
                        if (idx > 0) {
                            Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clickable(role = Role.Button) {
                                    if (selectionMode) {
                                        if (selectable) onToggleRow(row)
                                    } else {
                                        onOpenSession(row)
                                    }
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (selectionMode) {
                                Icon(
                                    imageVector = when {
                                        !selectable -> Icons.Filled.Lock
                                        isSelected -> Icons.Filled.CheckCircle
                                        else -> Icons.Filled.RadioButtonUnchecked
                                    },
                                    contentDescription = null,
                                    tint = when {
                                        !selectable -> Ridge.inkSubtle.copy(alpha = 0.5f)
                                        isSelected -> Ridge.effort
                                        else -> Ridge.inkSubtle
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Column(modifier = Modifier.width(58.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = dateLabel(row.startTs),
                                    style = RidgeType.bodySm.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                                    color = Ridge.ink,
                                    maxLines = 1,
                                )
                                Text(
                                    text = shortTimeLabel(row.startTs),
                                    style = RidgeType.tab,
                                    color = Ridge.inkMuted,
                                    maxLines = 1,
                                )
                            }
                            Row(
                                modifier = Modifier.weight(1f).padding(end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = sportIcon(row.sport),
                                    contentDescription = null,
                                    tint = Ridge.effort,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = WorkoutEditing.displaySport(row.sport),
                                    style = RidgeType.bodySm.copy(fontSize = 13.sp),
                                    color = Ridge.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = formatDurCompact(row.durationS ?: (row.endTs - row.startTs).toDouble()),
                                style = RidgeType.bodySm.copy(fontSize = 13.sp),
                                color = Ridge.ink,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                modifier = Modifier.width(46.dp),
                            )
                            Text(
                                text = row.avgHr?.toString() ?: "—",
                                style = RidgeType.titleSm.copy(fontSize = 16.sp, lineHeight = 20.sp),
                                color = if (row.avgHr != null) Ridge.dataHeart else Ridge.inkSubtle,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                modifier = Modifier.width(34.dp),
                            )
                            Text(
                                text = row.energyKcal?.takeIf { it > 0.0 }?.let { groupedInt(it.roundToInt()) } ?: "—",
                                style = RidgeType.titleSm.copy(fontSize = 16.sp, lineHeight = 20.sp),
                                color = if ((row.energyKcal ?: 0.0) > 0.0) Ridge.dataEnergy else Ridge.inkSubtle,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                modifier = Modifier.width(46.dp),
                            )
                            if (selectionMode) {
                                Spacer(Modifier.width(28.dp))
                            } else {
                                Box(Modifier.width(28.dp), contentAlignment = Alignment.CenterEnd) {
                                    rowMenu(row)
                                }
                            }
                        }
                    }
                }

                // Pagination footer
                Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
                val canPrev = safePage > 0
                val canNext = safePage < totalPages - 1
                val pageLabel = if (rows.isEmpty()) {
                    stringResource(R.string.rs12c_no_sessions)
                } else {
                    stringResource(
                        R.string.rs12c_page_range,
                        startIdx + 1,
                        minOf(rows.size, startIdx + RS12C_SESSIONS_PAGE_SIZE),
                        rows.size,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PagingCircleButton(
                        enabled = canPrev,
                        contentDescription = stringResource(R.string.rs12c_prev_sessions),
                        onClick = { if (canPrev) pageIndex = safePage - 1 },
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = null,
                            tint = if (canPrev) Ridge.ink else RidgeShade.cBEDCEB_a4D,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        text = pageLabel,
                        style = RidgeType.bodySm.copy(fontSize = 12.sp),
                        color = Ridge.inkMuted,
                    )
                    PagingCircleButton(
                        enabled = canNext,
                        contentDescription = stringResource(R.string.rs12c_next_sessions),
                        onClick = { if (canNext) pageIndex = safePage + 1 },
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = if (canNext) Ridge.ink else RidgeShade.cBEDCEB_a4D,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PagingCircleButton(
    enabled: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .border(
                1.dp,
                if (enabled) RidgeShade.cBEDCEB_a47 else RidgeShade.cBEDCEB_a1A,
                CircleShape,
            )
            .then(if (enabled) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * RS-12c Start workout sheet in the Today pop-up sheet style (`RidgeSheet`), with the board's
 * 6 quick-pick sport tiles plus search across the full catalogue and GPS toggle.
 */
@Composable
internal fun Rs12cStartWorkoutSheet(
    onDismiss: () -> Unit,
    onStart: (Sport, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val quickNames = listOf("Running", "Padel", "Strength", "Cycling", "Swimming", "Yoga")
    val quickSports = remember {
        quickNames.map { name ->
            WorkoutSport.all.firstOrNull { it.name.equals(name, ignoreCase = true) }
                ?: WorkoutSport.all.firstOrNull { it.name.contains(name, ignoreCase = true) }
                ?: Sport(
                    exerciseType = WorkoutSport.default.exerciseType,
                    name = name,
                    isDistanceSport = name in setOf("Running", "Cycling", "Swimming"),
                )
        }
    }
    var selected by remember { mutableStateOf(quickSports.first()) }
    var query by remember { mutableStateOf("") }
    var gpsOn by remember(selected) { mutableStateOf(selected.isDistanceSport) }
    val filtered = remember(query) {
        if (query.isBlank()) emptyList()
        else WorkoutSport.all.filter { it.name.contains(query, ignoreCase = true) }
    }

    RidgeSheet(onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                text = uiString(R.string.l10n_workout_start_start_workout_d0f3f2cd),
                style = RidgeType.titleLg.copy(fontSize = 26.sp, lineHeight = 30.sp),
                color = Ridge.ink,
            )

            // 3x2 quick-pick tiles matching Workouts.dc.html
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                quickSports.chunked(3).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        row.forEach { sp ->
                            val on = sp.name.equals(selected.name, ignoreCase = true)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 76.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (on) Ridge.brand.copy(alpha = 0.12f) else Ridge.glassFill)
                                    .border(
                                        1.dp,
                                        if (on) Ridge.brand else Ridge.glassStroke,
                                        RoundedCornerShape(16.dp),
                                    )
                                    .clickable(role = Role.RadioButton) {
                                        selected = sp
                                        gpsOn = sp.isDistanceSport
                                    }
                                    .padding(horizontal = 4.dp, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = sportIcon(sp.name),
                                    contentDescription = null,
                                    tint = if (on) Ridge.brand else Ridge.ink,
                                    modifier = Modifier.size(22.dp),
                                )
                                Text(
                                    text = sp.name,
                                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (on) Ridge.brand else Ridge.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // Search for any other sport in the full catalogue
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = {
                    Text(
                        uiString(R.string.l10n_workout_start_search_sport_004b7928),
                        style = RidgeType.bodySm,
                        color = Ridge.inkSubtle,
                    )
                },
                singleLine = true,
                textStyle = RidgeType.body.copy(color = Ridge.ink),
                modifier = Modifier.fillMaxWidth(),
            )
            if (filtered.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 160.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    filtered.forEach { sp ->
                        val on = sp.name.equals(selected.name, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selected = sp
                                    gpsOn = sp.isDistanceSport
                                    query = ""
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                sportIcon(sp.name),
                                contentDescription = null,
                                tint = if (on) Ridge.brand else Ridge.inkMuted,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                sp.name,
                                style = RidgeType.body,
                                color = if (on) Ridge.brand else Ridge.ink,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = uiString(R.string.l10n_workout_start_track_gps_route_133861c5),
                    style = RidgeType.bodySm,
                    color = Ridge.ink,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = gpsOn, onCheckedChange = { gpsOn = it })
            }

            Text(
                text = stringResource(R.string.rs12c_start_hint),
                style = RidgeType.bodySm.copy(fontSize = 13.sp, lineHeight = 19.sp),
                color = Ridge.inkSubtle,
            )

            RidgeButton(
                text = uiString(R.string.l10n_workout_start_start_selected_name_10603889, selected.name),
                onClick = {
                    RecentSportsPrefs.record(context, selected.name)
                    onStart(selected, gpsOn)
                },
                modifier = Modifier.fillMaxWidth(),
                kind = RidgeButtonKind.Primary,
            )
        }
    }
}

/**
 * RS-12c bottom Start / Add action bar (hidden Start while a live workout is recording).
 */
@Composable
internal fun Rs12cStartActionRow(
    isRecording: Boolean,
    isStrapBonded: Boolean,
    onStartWorkout: () -> Unit,
    onAddWorkout: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!isRecording && isStrapBonded) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                RidgeButton(
                    text = uiString(R.string.l10n_workout_start_start_workout_d0f3f2cd),
                    onClick = onStartWorkout,
                    modifier = Modifier.weight(1.2f),
                    kind = RidgeButtonKind.Primary,
                )
                RidgeButton(
                    text = uiString(R.string.l10n_workouts_screen_add_workout_a196a2cc),
                    onClick = onAddWorkout,
                    modifier = Modifier.weight(1f),
                    kind = RidgeButtonKind.Secondary,
                )
            }
        } else {
            RidgeButton(
                text = uiString(R.string.l10n_workouts_screen_add_workout_a196a2cc),
                onClick = onAddWorkout,
                modifier = Modifier.fillMaxWidth(),
                kind = if (isRecording) RidgeButtonKind.Secondary else RidgeButtonKind.Primary,
            )
        }
    }
}

/**
 * Stateless RS-12c Workouts page body in exact board order, shared by `WorkoutsScreen` and
 * `Rs12cWorkoutsSnapshotTest` so snapshots capture the real composable tree.
 */
@Composable
internal fun Rs12cWorkoutsPageBody(
    summary: WorkoutsRangeSummary,
    selectedRange: WorkoutsRangeOption,
    onSelectRange: (WorkoutsRangeOption) -> Unit,
    effortScale: EffortScale,
    onOpenSession: (WorkoutRow) -> Unit,
    onOpenMuscleMap: (() -> Unit)?,
    initialCardioExpanded: Boolean = false,
    initialStrengthExpanded: Boolean = false,
    initialSelectedCalendarDate: LocalDate? = null,
    initialSelectedVolumeIndex: Int? = null,
    recordingBanner: (@Composable () -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        recordingBanner?.invoke()
        Rs12cRangeSelector(selected = selectedRange, onSelect = onSelectRange)
        Rs12cHeroAndOverview(summary = summary, effortScale = effortScale)
        Rs12cTopWorkoutsCard(summary = summary)
        Rs12cCaloriesCalendarCard(
            summary = summary,
            onOpenSession = onOpenSession,
            initialSelectedDate = initialSelectedCalendarDate,
        )
        WorkoutsCardioCard(
            cardio = summary.breakdown.cardio,
            rangeDays = summary.rangeDays,
            initialExpanded = initialCardioExpanded,
        )
        WorkoutsStrengthCard(
            strength = summary.breakdown.strength,
            rangeDays = summary.rangeDays,
            onOpenMuscleMap = onOpenMuscleMap,
            initialExpanded = initialStrengthExpanded,
            initialSelectedVolumeIndex = initialSelectedVolumeIndex,
        )
        Rs12cAllSessionsCard(
            rows = summary.allDedupedSessions,
            selectionMode = false,
            selectedKeys = emptySet(),
            onToggleSelectMode = {},
            onToggleRow = {},
            onMerge = {},
            onBulkDelete = {},
            onCancelSelect = {},
            onOpenSession = onOpenSession,
            onEdit = { _, _ -> },
            onRelabel = { _, _ -> },
            onDismiss = {},
            onDelete = {},
            rowMenu = {},
        )
    }
}

/** Route helper: strength sessions route to RS-12d hook when provided, else existing workout detail. */
internal fun routeWorkoutRow(
    row: WorkoutRow,
    onOpenStrengthWorkout: ((WorkoutRow) -> Unit)?,
    onOpenWorkout: ((WorkoutRow) -> Unit)?,
    onOpenSheet: (WorkoutRow) -> Unit,
) {
    if (SportMuscleCatalog.isStrengthSport(row.sport) && onOpenStrengthWorkout != null) {
        onOpenStrengthWorkout(row)
    } else if (onOpenWorkout != null) {
        onOpenWorkout(row)
    } else {
        onOpenSheet(row)
    }
}

private fun formatHmShort(minutes: Double): String {
    val total = minutes.roundToInt().coerceAtLeast(0)
    val h = total / 60
    val m = total % 60
    return if (h > 0) "${h}h ${m.toString().padStart(2, '0')}m" else "${m}m"
}

private fun formatDurCompact(seconds: Double): String {
    val totalMin = (seconds / 60.0).roundToInt().coerceAtLeast(0)
    val h = totalMin / 60
    val m = totalMin % 60
    return when {
        h == 0 -> "${m}m"
        m == 0 -> "${h}h"
        else -> "${h}h ${m}m"
    }
}

private fun groupedInt(v: Int): String = NumberFormat.getIntegerInstance(Locale.US).format(v)

private val rs12cShortTimeFmt: DateTimeFormatter =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        .withLocale(Locale.getDefault())
        .withZone(ZoneId.systemDefault())

private fun shortTimeLabel(ts: Long): String = rs12cShortTimeFmt.format(Instant.ofEpochSecond(ts))
