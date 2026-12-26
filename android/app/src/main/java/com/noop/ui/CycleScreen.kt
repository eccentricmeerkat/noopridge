package com.noop.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.analytics.CyclePhaseEngine
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import com.noop.ui.ridge.RidgeEyebrow
import com.noop.ui.ridge.RidgeIcons
import com.noop.ui.ridge.RidgeRowDivider
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle as ChronoTextStyle
import java.util.Locale

/**
 * R2-S3-06 (`Cycle.dc.html`): full-screen Ridge Cycle tracker promoted from [CycleTrackerDialog],
 * linked from Body › More (`BodyMore.dc.html`). Private, on-device only; never makes fertility or
 * contraception claims.
 */
@Composable
fun CycleScreen(
    vm: AppViewModel,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val enabled by vm.cycleTrackingEnabled.collectAsStateWithLifecycle()
    val starts by vm.periodStarts.collectAsStateWithLifecycle()
    val signals by vm.v5Signals.collectAsStateWithLifecycle()
    val result = signals?.cycle

    val today = remember { LocalDate.now() }
    val recentDays = remember(today) { (6L downTo 0L).map { today.minusDays(it) } }
    var selectedDayIso by rememberSaveable { mutableStateOf(today.toString()) }
    var confirmingDeleteAll by rememberSaveable { mutableStateOf(false) }

    val selectedDay = runCatching { LocalDate.parse(selectedDayIso) }.getOrDefault(today)
    val alreadyLogged = selectedDayIso in starts
    val shortFormatter = remember { DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()) }

    val under: @Composable () -> Unit = {
        Text(
            text = stringResource(R.string.cycle_ridge_sub),
            style = RidgeType.bodySm,
            color = Ridge.inkMuted,
        )
    }

    CompositionLocalProvider(
        LocalRidgeTitleOverride provides stringResource(R.string.cycle_tracker_title),
        LocalRidgeUnderTitle provides under,
    ) {
        ScreenScaffold(title = stringResource(R.string.cycle_tracker_title), subtitle = null) {
            if (!enabled) {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(22.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Ridge.space3),
                    ) {
                        LiquidOrb(
                            fraction = 0.40,
                            display = " ",
                            liquid = RidgeLiquid.REST,
                            diameter = 110.dp,
                        )
                        Text(
                            text = stringResource(R.string.cycle_ridge_off_heading),
                            style = RidgeType.titleSm.copy(fontSize = 24.sp, lineHeight = 28.sp),
                            color = Ridge.ink,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            text = stringResource(R.string.cycle_ridge_off_body),
                            style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 21.sp),
                            color = Ridge.inkMuted,
                            textAlign = TextAlign.Center,
                        )
                        RidgeButton(
                            text = stringResource(R.string.cycle_ridge_turn_on),
                            onClick = { vm.setCycleTrackingEnabled(true) },
                            modifier = Modifier.fillMaxWidth(),
                            kind = RidgeButtonKind.Primary,
                        )
                    }
                }
            } else {
                // Current estimate card
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Ridge.dataHeart.copy(alpha = 0.35f), RoundedCornerShape(Ridge.radiusLg)),
                    contentPadding = PaddingValues(18.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        RidgeEyebrow(stringResource(R.string.cycle_tracker_current_estimate))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Text(
                                text = result?.let { cyclePhaseLabel(it.phase) }
                                    ?: stringResource(R.string.cycle_phase_learning),
                                style = RidgeType.numeralMd,
                                color = Ridge.ink,
                            )
                            result?.let { cycleDayLabel(it) }?.let { dayText ->
                                Text(
                                    text = dayText,
                                    style = RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 22.sp),
                                    color = Ridge.dataHeart,
                                )
                            }
                        }
                        val windowLine = result?.nextPeriodWindow?.let { w ->
                            stringResource(
                                R.string.cycle_tracker_likely_window,
                                formatCycleDate(w.earliestDay),
                                formatCycleDate(w.latestDay),
                            )
                        } ?: result?.note
                        if (!windowLine.isNullOrBlank()) {
                            Text(
                                text = windowLine,
                                style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                                color = Ridge.inkMuted,
                            )
                        }
                    }
                }

                // Log a period start card
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(18.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
                        Text(
                            text = stringResource(R.string.cycle_tracker_log_heading),
                            style = RidgeType.titleSm,
                            color = Ridge.ink,
                            modifier = Modifier.semantics { heading() },
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            recentDays.forEach { day ->
                                val isPicked = day == selectedDay
                                val chipShape = RoundedCornerShape(14.dp)
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(chipShape)
                                        .background(
                                            if (isPicked) Ridge.dataHeart.copy(alpha = 0.16f) else Ridge.glassFill,
                                        )
                                        .border(
                                            1.dp,
                                            if (isPicked) Ridge.dataHeart else Ridge.glassStroke,
                                            chipShape,
                                        )
                                        .clickable(role = Role.Button) { selectedDayIso = day.toString() }
                                        .semantics { selected = isPicked }
                                        .padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = day.dayOfWeek.getDisplayName(ChronoTextStyle.SHORT, Locale.getDefault()),
                                        style = RidgeType.tab.copy(fontSize = 10.sp, lineHeight = 12.sp),
                                        color = Ridge.inkMuted,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = day.dayOfMonth.toString(),
                                        style = RidgeType.titleSm.copy(fontSize = 16.sp, lineHeight = 20.sp),
                                        color = Ridge.ink,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        val buttonText = if (alreadyLogged) {
                            stringResource(R.string.cycle_tracker_already_logged)
                        } else {
                            stringResource(R.string.cycle_ridge_log_date, selectedDay.format(shortFormatter))
                        }
                        RidgeButton(
                            text = buttonText,
                            onClick = { vm.logPeriodStart(selectedDayIso) },
                            modifier = Modifier.fillMaxWidth(),
                            kind = RidgeButtonKind.Primary,
                            enabled = !alreadyLogged,
                        )
                        RidgeButton(
                            text = stringResource(R.string.cycle_ridge_pick_earlier),
                            onClick = {
                                DatePickerDialog(
                                    context,
                                    { _, year, month, dayOfMonth ->
                                        selectedDayIso = LocalDate.of(year, month + 1, dayOfMonth).toString()
                                    },
                                    selectedDay.year,
                                    selectedDay.monthValue - 1,
                                    selectedDay.dayOfMonth,
                                ).apply { datePicker.maxDate = System.currentTimeMillis() }.show()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            kind = RidgeButtonKind.Text,
                        )
                        Text(
                            text = stringResource(R.string.cycle_tracker_anchor_help),
                            style = RidgeType.bodySm.copy(fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
                            color = Ridge.inkSubtle,
                        )
                    }
                }

                // Logged starts card
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RidgeEyebrow(stringResource(R.string.cycle_tracker_logged_starts))
                            if (starts.isNotEmpty()) {
                                Text(
                                    text = stringResource(R.string.cycle_tracker_delete_all),
                                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
                                    color = Ridge.stateDepleted,
                                    modifier = Modifier
                                        .clickable(role = Role.Button) { confirmingDeleteAll = true }
                                        .padding(6.dp),
                                )
                            }
                        }
                        if (starts.isEmpty()) {
                            Text(
                                text = stringResource(R.string.cycle_tracker_empty),
                                style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                                color = Ridge.inkMuted,
                                modifier = Modifier.padding(vertical = 10.dp),
                            )
                        } else {
                            starts.asReversed().forEach { day ->
                                RidgeRowDivider()
                                val pretty = formatCycleDate(day)
                                val deleteCd = stringResource(R.string.cycle_tracker_delete_day, pretty)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = pretty,
                                        style = RidgeType.body.copy(fontWeight = FontWeight.Medium),
                                        color = Ridge.ink,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Icon(
                                        imageVector = RidgeIcons.close,
                                        contentDescription = null,
                                        tint = Ridge.inkSubtle,
                                        modifier = Modifier
                                            .clickable(role = Role.Button) { vm.deletePeriodStart(day) }
                                            .semantics { contentDescription = deleteCd }
                                            .padding(8.dp)
                                            .size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Inline delete-all confirmation banner
                if (confirmingDeleteAll) {
                    val alertShape = RoundedCornerShape(Ridge.radiusLg)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(alertShape)
                            .background(Ridge.stateDepleted.copy(alpha = 0.08f))
                            .border(1.dp, Ridge.stateDepleted.copy(alpha = 0.40f), alertShape)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.cycle_tracker_delete_title),
                            style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                            color = Ridge.ink,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Ridge.space2),
                        ) {
                            RidgeButton(
                                text = stringResource(R.string.cycle_tracker_cancel),
                                onClick = { confirmingDeleteAll = false },
                                modifier = Modifier.weight(1f),
                                kind = RidgeButtonKind.Secondary,
                            )
                            Text(
                                text = stringResource(R.string.cycle_tracker_delete_all),
                                style = RidgeType.button,
                                color = Ridge.inkOnLiquid,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(Ridge.radiusPill))
                                    .background(Ridge.stateDepleted)
                                    .clickable(role = Role.Button) {
                                        confirmingDeleteAll = false
                                        vm.deleteAllPeriodStarts()
                                    }
                                    .padding(vertical = 14.dp),
                            )
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.cycle_ridge_privacy_short),
                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 18.sp),
                    color = Ridge.inkSubtle,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Ridge.space2),
                ) {
                    RidgeButton(
                        text = stringResource(R.string.cycle_ridge_turn_off),
                        onClick = { vm.setCycleTrackingEnabled(false) },
                        modifier = Modifier.weight(1f),
                        kind = RidgeButtonKind.Text,
                    )
                    RidgeButton(
                        text = stringResource(R.string.cycle_tracker_done),
                        onClick = onClose,
                        modifier = Modifier.weight(1f),
                        kind = RidgeButtonKind.Secondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun cyclePhaseLabel(phase: CyclePhaseEngine.Phase): String = when (phase) {
    CyclePhaseEngine.Phase.FOLLICULAR -> stringResource(R.string.cycle_phase_follicular)
    CyclePhaseEngine.Phase.PERI_OVULATORY -> stringResource(R.string.cycle_phase_mid_cycle)
    CyclePhaseEngine.Phase.LUTEAL -> stringResource(R.string.cycle_phase_luteal)
    CyclePhaseEngine.Phase.UNKNOWN -> stringResource(R.string.cycle_phase_unclear)
    CyclePhaseEngine.Phase.LEARNING -> stringResource(R.string.cycle_phase_learning)
}

@Composable
private fun cycleDayLabel(result: CyclePhaseEngine.Result): String? {
    val lo = result.cycleDayLow ?: return null
    val hi = result.cycleDayHigh ?: return null
    return if (lo == hi) stringResource(R.string.cycle_tracker_day_single, lo)
    else stringResource(R.string.cycle_tracker_day_range, lo, hi)
}

private fun formatCycleDate(day: String): String = runCatching {
    LocalDate.parse(day).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()))
}.getOrDefault(day)
