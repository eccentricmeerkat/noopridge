package com.noop.ui

import androidx.compose.material3.Icon
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.alarm.WindDownStore
import com.noop.data.DailyMetric
import com.noop.data.SleepSession
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.GlassTone
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import com.noop.ui.ridge.RidgeEyebrow
import com.noop.ui.ridge.RidgeToggle

/**
 * Tonight's plan from the Sleep page's own inputs, or null when there is not enough to say. Also hands the
 * result to the bedtime reminder, so the notification follows the time on screen.
 */
@Composable
internal fun rememberTonightPlan(
    vm: AppViewModel,
    days: List<DailyMetric>,
    sleeps: List<SleepSession>,
    model: SleepModel?,
    sourceClock: com.noop.analytics.LocalClock?,
): TonightPlanState {
    val context = LocalContext.current
    val alarmOn by vm.phoneAlarmEnabled.collectAsStateWithLifecycle()
    val alarmTarget by vm.phoneAlarmTargetMinutes.collectAsStateWithLifecycle()
    val alarmWindow by vm.phoneAlarmWindowMinutes.collectAsStateWithLifecycle()
    val alarmDays by vm.phoneAlarmWeekdays.collectAsStateWithLifecycle()
    val alarmOverrides by vm.phoneAlarmDayOverrides.collectAsStateWithLifecycle()
    val nextStart = remember(alarmTarget, alarmWindow, alarmDays, alarmOverrides) {
        com.noop.alarm.SmartAlarmScheduler.nextWindowStartMinutes(
            now = java.util.Calendar.getInstance(), weekdays = alarmDays, windowMinutes = alarmWindow,
            defaultTarget = alarmTarget,
        ) { alarmOverrides[it] ?: alarmTarget }
    }
    val wakes = remember(sleeps, sourceClock) {
        RecommendedBedtime.wakeMinutesForZoned(
            sleeps.filter { !it.isNapShaped }.map { it.endTs to resolveSleepZone(it, sourceClock) },
            System.currentTimeMillis() / 1000L,
        )
    }
    val wake = tonightWake(alarmOn, nextStart, alarmWindow)
    val typical = RecommendedBedtime.typicalWakeMin(wakes)
    val plan = TonightPlanner.plan(
        ridgeSleepNeedSplit(days, model), wake?.endMin, typical, wakes.size,
        TonightPlanner.recentEfficiency(days.map { it.efficiency }),
    )
    LaunchedEffect(plan?.inBedMin, plan?.bed, alarmWindow) {
        if (plan == null) return@LaunchedEffect
        val changed = WindDownStore.from(context).setPlan(
            inBedMinutes = plan.inBedMin, bedMinute = plan.bed.bedMin,
            typicalWakeMinute = if (plan.bed.fromAlarm) null else plan.bed.wakeMin,
            wakeShiftMinutes = if (plan.bed.fromAlarm) alarmWindow else 0,
        )
        // Re-arm only while reminders are on: enabling is what schedules them otherwise.
        if (changed && vm.windDownEnabled.value) vm.setWindDownEnabled(true)
    }
    return TonightPlanState(plan, alarmOn, wakes.size)
}

internal data class TonightPlanState(val plan: TonightPlan?, val alarmOn: Boolean, val nights: Int)

private val CARD_PADDING = PaddingValues(18.dp)

/** The minute the reminder fires: [WindDownStore.PLAN_LEAD] before bed. */
private fun reminderMinute(bedMin: Int) = Math.floorMod(bedMin - WindDownStore.PLAN_LEAD, 24 * 60)

/** The Sleep page's Tonight card: the bedtime, what it counts, and the way into the plan. */
@Composable
internal fun RidgeTonightCard(
    state: TonightPlanState,
    uses24Hour: Boolean,
    reminderOn: Boolean,
    onOpenPlan: () -> Unit,
) {
    val plan = state.plan
    GlassCard(Modifier.fillMaxWidth(), contentPadding = CARD_PADDING) {
        Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RidgeEyebrow(stringResource(R.string.sleep_ridge_tonight_eyebrow), Modifier.weight(1f).semantics { heading() })
                if (plan != null) {
                    Text(
                        stringResource(R.string.tonight_plan_need_short, hoursMinutesPadded(plan.split.totalMin)),
                        style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold), color = Ridge.brand,
                    )
                }
            }
            if (plan != null) {
                Column {
                    Text(stringResource(R.string.tonight_plan_be_in_bed_by), style = RidgeType.bodySm, color = Ridge.ink)
                    Text(clockOfMinutes(plan.bed.bedMin, uses24Hour), style = RidgeType.numeralMd.copy(fontSize = 40.sp, lineHeight = 44.sp), color = Ridge.ink)
                }
                val banks = hoursWithOneDecimal(plan.split.totalMin)
                val lines = listOfNotNull(
                    stringResource(if (plan.split.debtMin > 0) R.string.tonight_card_banks_debt else R.string.tonight_card_banks, banks),
                    if (reminderOn) stringResource(R.string.tonight_plan_reminder_at, clockOfMinutes(reminderMinute(plan.bed.bedMin), uses24Hour)) else null,
                )
                Text(lines.joinToString(" "), style = RidgeType.bodySm, color = Ridge.inkMuted)
                Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 36.dp).clickable(role = Role.Button, onClick = onOpenPlan),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.tonight_card_plan_row), style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                        color = Ridge.ink, modifier = Modifier.weight(1f),
                    )
                    Box(Modifier.size(30.dp).border(1.dp, Ridge.glassStroke, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(com.noop.ui.ridge.RidgeIcons.chevronRight, contentDescription = null, tint = Ridge.inkMuted, modifier = Modifier.size(14.dp))
                    }
                }
            } else {
                Text(stringResource(R.string.sleep_ridge_tonight_needs_nights, RecommendedBedtime.MIN_NIGHTS), style = RidgeType.bodySm, color = Ridge.inkMuted)
            }
        }
    }
}

/** Minutes as the board's "8.1" hours. */
private fun hoursWithOneDecimal(minutes: Double): String = String.format(java.util.Locale.getDefault(), "%.1f", minutes / 60.0)

/** The "Tonight's plan" page's four cards. */
internal fun androidx.compose.foundation.lazy.LazyListScope.tonightPlanContent(
    state: TonightPlanState,
    uses24Hour: Boolean,
    reminderOn: Boolean,
    onReminder: (Boolean) -> Unit,
    onHowNeedWorks: () -> Unit,
) {
    val plan = state.plan
    if (plan == null) {
        item {
            GlassCard(Modifier.fillMaxWidth(), contentPadding = CARD_PADDING) {
                Text(stringResource(R.string.sleep_ridge_tonight_needs_nights, RecommendedBedtime.MIN_NIGHTS), style = RidgeType.body, color = Ridge.inkMuted)
            }
        }
        return
    }
    val bedClock = clockOfMinutes(plan.bed.bedMin, uses24Hour)
    item {
        GlassCard(Modifier.fillMaxWidth(), tone = GlassTone.Rest, contentPadding = CARD_PADDING) {
            Column(verticalArrangement = Arrangement.spacedBy(Ridge.space2)) {
                RidgeEyebrow(stringResource(R.string.tonight_plan_be_in_bed_by), color = Ridge.brand)
                Text(bedClock, style = RidgeType.numeralMd.copy(fontSize = 48.sp, lineHeight = 52.sp), color = Ridge.ink)
                Text(
                    stringResource(
                        R.string.tonight_plan_summary, hoursMinutesPadded(plan.split.totalMin),
                        hoursMinutesPadded(plan.inBedMin.toDouble()), clockOfMinutes(plan.bed.wakeMin, uses24Hour),
                    ),
                    style = RidgeType.bodySm, color = Ridge.inkMuted,
                )
            }
        }
    }
    item {
        GlassCard(Modifier.fillMaxWidth(), contentPadding = CARD_PADDING) {
            Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
                RidgeEyebrow(stringResource(R.string.tonight_plan_options))
                Text(stringResource(R.string.tonight_plan_options_lead), style = RidgeType.body, color = Ridge.ink, modifier = Modifier.semantics { heading() })
                plan.options.forEachIndexed { i, option ->
                    if (i > 0) HorizontalDivider(color = Ridge.inkSubtle.copy(alpha = 0.2f))
                    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.tonight_plan_percent, option.percent),
                                style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                                color = if (option.percent == 100) Ridge.brand else Ridge.ink,
                            )
                            val note = when (option.percent) {
                                100 -> R.string.tonight_plan_full_need
                                85 -> R.string.tonight_plan_enough
                                else -> null
                            }
                            if (note != null) Text(stringResource(note), style = RidgeType.bodySm, color = Ridge.inkMuted)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(clockOfMinutes(option.bedMin, uses24Hour), style = RidgeType.titleSm, color = if (option.percent == 100) Ridge.brand else Ridge.ink)
                            Text(stringResource(R.string.tonight_plan_asleep, hoursMinutesPadded(option.asleepMin)), style = RidgeType.bodySm, color = Ridge.inkMuted)
                        }
                    }
                }
            }
        }
    }
    item { TonightNeedCard(plan.split, onHowNeedWorks) }
    item {
        GlassCard(Modifier.fillMaxWidth(), contentPadding = CARD_PADDING) {
            Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
                RidgeEyebrow(stringResource(R.string.tonight_plan_before_bed))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.tonight_plan_reminder_title), style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold), color = Ridge.ink)
                        Text(
                            stringResource(R.string.tonight_plan_reminder_body, clockOfMinutes(reminderMinute(plan.bed.bedMin), uses24Hour)),
                            style = RidgeType.bodySm, color = Ridge.inkMuted,
                        )
                    }
                    Spacer(Modifier.width(Ridge.space3))
                    RidgeToggle(reminderOn, onReminder, contentDescription = stringResource(R.string.tonight_plan_reminder_title))
                }
                HorizontalDivider(color = Ridge.inkSubtle.copy(alpha = 0.2f))
                Text(stringResource(R.string.tonight_plan_lights_down, bedClock), style = RidgeType.bodySm, color = Ridge.inkMuted)
            }
        }
    }
}

@Composable
private fun TonightNeedCard(split: SleepNeedSplit, onHowNeedWorks: () -> Unit) {
    val parts = listOf(
        Triple(R.string.tonight_plan_base, hoursMinutesPadded(split.baseMin), split.baseMin to Ridge.inkSubtle),
        Triple(R.string.tonight_plan_effort, split.effortMin?.let { hoursMinutesPadded(it.toDouble(), signed = true) } ?: "—", (split.effortMin ?: 0).toDouble() to Ridge.effort),
        Triple(R.string.tonight_plan_debt, hoursMinutesPadded(split.debtMin.toDouble(), signed = true), split.debtMin.toDouble() to Ridge.stateLow),
    )
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 18.dp, top = 18.dp, end = 18.dp, bottom = 6.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RidgeEyebrow(stringResource(R.string.tonight_plan_need_title), Modifier.weight(1f))
                Text(hoursMinutesPadded(split.totalMin), style = RidgeType.titleSm, color = Ridge.ink)
            }
            Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                parts.map { it.third }.filter { it.first > 0 }.forEach { (minutes, color) ->
                    Box(Modifier.weight(minutes.toFloat()).height(10.dp).background(color))
                }
            }
            RidgeNeedTiles(split)
            Text(
                stringResource(R.string.tonight_plan_how_need_works),
                style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline), color = Ridge.brand,
                modifier = Modifier.heightIn(min = 36.dp).clickable(onClick = onHowNeedWorks).wrapContentHeight(Alignment.CenterVertically),
            )
        }
    }
}

/** Base sleep, Effort and sleep debt as the board's three tiles; the plan page and the Sleep page share them. */
@Composable
internal fun RidgeNeedTiles(split: SleepNeedSplit, baseLabel: Int = R.string.tonight_plan_base) {
    val parts = buildList {
        add(Triple(baseLabel, hoursMinutesPadded(split.baseMin), Ridge.inkSubtle))
        split.effortMin?.let { add(Triple(R.string.tonight_plan_effort, hoursMinutesPadded(it.toDouble(), signed = true), Ridge.effort)) }
        add(Triple(R.string.tonight_plan_debt, hoursMinutesPadded(split.debtMin.toDouble(), signed = true), Ridge.stateLow))
        if (split.napMin > 0) add(Triple(R.string.tonight_plan_nap, "−" + hoursMinutesPadded(split.napMin.toDouble()), Ridge.brand))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ridge.space2)) {
        parts.forEach { (label, value, tint) -> RidgeFigureTile(value, stringResource(label), tint, Modifier.weight(1f)) }
    }
}

/** A Sleep need part: its figure over its name in a tinted box. */
@Composable
private fun RidgeFigureTile(value: String, label: String, tint: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(Ridge.radiusSm)
    Column(
        modifier.clip(shape).background(tint.copy(alpha = 0.12f)).border(1.dp, tint.copy(alpha = 0.4f), shape).padding(8.dp)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = RidgeType.titleSm.copy(fontSize = 16.sp), color = Ridge.ink, maxLines = 1)
        Text(label, style = RidgeType.bodySm, color = Ridge.inkMuted, textAlign = TextAlign.Center)
    }
}
