package com.noop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.noop.R
import com.noop.analytics.DetoxKind
import com.noop.analytics.WidgetLimit
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import com.noop.ui.ridge.RidgeEyebrow
import com.noop.ui.ridge.RidgeIcons
import com.noop.ui.ridge.RidgeSegmentedPills
import com.noop.ui.ridge.RidgeSheet
import com.noop.ui.ridge.RidgeStepper
import kotlin.math.roundToInt

// RS-12b: the sheets that choose what a pick-your-own widget shows.

/** The widgets whose content the user picks. In edit mode, tapping one opens its sheet. */
internal val TodayWidgetType.hasPicker: Boolean
    get() = this == TodayWidgetType.TARGETS || idPrefix != null

/** Opens the sheet for [placement]; [onChange] hands back the placement as the user left it. */
@Composable
internal fun WidgetConfigSheet(
    placement: TodayWidgetPlacement,
    data: TodayWidgetsData,
    onChange: (TodayWidgetPlacement) -> Unit,
    onSetLimit: (WidgetLimit, Double) -> Unit,
    onDismiss: () -> Unit,
) {
    fun with(vararg pairs: Pair<String, String>) = placement.copy(config = placement.config + pairs)
    RidgeSheet(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val metric = placement.config[TodayWidgetPlacement.CONFIG_METRIC]
            when (placement.type) {
                TodayWidgetType.ANY_METRIC -> {
                    SheetHeading(R.string.widget_any_metric, R.string.wp_pick_metric, R.string.wp_pick_metric_sub)
                    val current = WidgetMetric.fromKey(metric, WidgetMetric.forAnyMetric)
                    WidgetMetric.forAnyMetric.forEach { m ->
                        val now = data.extras.series[m.key]?.let { latestPair(it, data.today) }?.first
                        PickRow(m.icon, m.accent, stringResource(m.titleRes), now?.let(m::formatWithUnit), m == current) {
                            onChange(with(TodayWidgetPlacement.CONFIG_METRIC to m.key)); onDismiss()
                        }
                    }
                }
                TodayWidgetType.WEEK -> {
                    SheetHeading(R.string.widget_week, R.string.wp_pick_metric, R.string.wp_pick_week_sub)
                    val current = WidgetMetric.fromKey(metric, WidgetMetric.forWeek)
                    WidgetMetric.forWeek.forEach { m ->
                        PickRow(m.icon, m.accent, stringResource(m.titleRes), null, m == current) {
                            onChange(with(TodayWidgetPlacement.CONFIG_METRIC to m.key)); onDismiss()
                        }
                    }
                }
                TodayWidgetType.BURN_UP -> {
                    SheetHeading(R.string.widget_burn_up, R.string.wp_pick_target, R.string.wp_pick_target_sub)
                    val current = BurnMetric.fromKey(metric)
                    BurnMetric.entries.forEach { m ->
                        val target = data.burnReading(m).target
                        val sub = target?.let { stringResource(R.string.wp_target_value, m.formatWithUnit(it)) }
                        PickRow(m.icon, m.accent, stringResource(m.titleRes), sub ?: stringResource(R.string.wp_no_target), m == current) {
                            onChange(with(TodayWidgetPlacement.CONFIG_METRIC to m.key)); onDismiss()
                        }
                    }
                }
                TodayWidgetType.LIMIT -> {
                    SheetHeading(R.string.widget_limit, R.string.wp_pick_limit, R.string.wp_pick_limit_sub)
                    // The stepper below changes the chosen one, so choosing does not close the sheet.
                    val current = WidgetLimit.fromKey(placement.config[TodayWidgetPlacement.CONFIG_LIMIT])
                    WidgetLimit.entries.forEach { l ->
                        val max = "${widgetNumber(data.limitMax(l))} ${l.unit}"
                        PickRow(l.icon, l.accent, stringResource(l.titleRes), stringResource(R.string.wp_max_value, max), l == current) {
                            onChange(with(TodayWidgetPlacement.CONFIG_LIMIT to l.key))
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.wp_your_limit), style = RidgeType.body, color = Ridge.ink, modifier = Modifier.weight(1f))
                        val step = current.step.roundToInt()
                        RidgeStepper(
                            value = data.limitMax(current).roundToInt(),
                            onValueChange = { onSetLimit(current, it.toDouble()) },
                            range = step..(current.defaultMax * 4).roundToInt(),
                            label = stringResource(R.string.wp_your_limit),
                            step = step,
                            unit = current.unit,
                        )
                    }
                    DoneButton(onDismiss)
                }
                TodayWidgetType.DETOX -> {
                    SheetHeading(R.string.widget_detox, R.string.wd_pick, R.string.wd_pick_sub)
                    val p = data.detoxProgress(placement)
                    Text(stringResource(R.string.wd_length), style = RidgeType.bodySm, color = Ridge.inkMuted, modifier = Modifier.padding(top = 4.dp))
                    RidgeSegmentedPills(
                        items = DetoxKind.LENGTHS,
                        selected = p.length,
                        onSelect = { onChange(with(TodayWidgetPlacement.CONFIG_LENGTH to it.toString())) },
                        label = { it.toString() },
                        fill = true,
                        itemPadding = 6.dp,
                    )
                    val current = placement.detoxKind()
                    DetoxKind.entries.forEach { k ->
                        val sub = if (k == current && p.done > 0) stringResource(R.string.wd_day_of, p.done, p.length) else stringResource(R.string.wd_starts_today)
                        PickRow(k.icon, k.accent, stringResource(k.titleRes), sub, k == current) {
                            // Giving up something else is a new run; picking the same one again changes nothing.
                            if (k != current) {
                                onChange(with(TodayWidgetPlacement.CONFIG_KIND to k.key, TodayWidgetPlacement.CONFIG_START_DAY to data.today.toString()))
                            }
                        }
                    }
                    if (p.done > 0) {
                        Text(
                            stringResource(R.string.wd_restart),
                            style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold), color = Ridge.brand,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(Ridge.radiusSm))
                                .clickable(role = Role.Button) { onChange(with(TodayWidgetPlacement.CONFIG_START_DAY to data.today.toString())) }
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 8.dp, vertical = 14.dp),
                        )
                    }
                    DoneButton(onDismiss)
                }
                TodayWidgetType.TARGETS -> TargetChoice(placement, onChange, onDismiss)
                else -> Unit
            }
        }
    }
}

@Composable
private fun ColumnScope.TargetChoice(placement: TodayWidgetPlacement, onChange: (TodayWidgetPlacement) -> Unit, onDismiss: () -> Unit) {
    SheetHeading(R.string.widget_targets, R.string.wp_choose_targets, R.string.wp_choose_targets_sub)
    var chosen by remember { mutableStateOf(WidgetTarget.chosen(placement.targetKeys).toSet()) }
    WidgetTarget.entries.forEach { t ->
        val on = t in chosen
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                // The last one stays: a card with no bars would be an empty box.
                .toggleable(on, enabled = !on || chosen.size > 1, role = Role.Checkbox) { chosen = if (it) chosen + t else chosen - t }
                .heightIn(min = 52.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(t.accent))
            Text(stringResource(t.titleRes), style = RidgeType.body, color = Ridge.ink, modifier = Modifier.weight(1f))
            Box(
                Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (on) Ridge.brand else Color.Transparent)
                    .border(2.dp, if (on) Ridge.brand else Ridge.glassStroke, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center,
            ) { if (on) Icon(RidgeIcons.check, contentDescription = null, tint = Ridge.inkOnLiquid, modifier = Modifier.size(14.dp)) }
        }
    }
    DoneButton {
        onChange(placement.copy(targetKeys = WidgetTarget.entries.filter { it in chosen }.map { it.key }))
        onDismiss()
    }
}

@Composable
private fun SheetHeading(eyebrow: Int, title: Int, sub: Int) {
    Column(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        RidgeEyebrow(stringResource(eyebrow))
        Text(stringResource(title), style = RidgeType.titleLg, color = Ridge.ink)
        Text(stringResource(sub), style = RidgeType.bodySm, color = Ridge.inkMuted)
    }
}

@Composable
private fun DoneButton(onClick: () -> Unit) {
    RidgeButton(
        text = stringResource(R.string.wp_done), onClick = onClick, kind = RidgeButtonKind.Primary,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
}

@Composable
private fun PickRow(icon: ImageVector, accent: Color, title: String, sub: String?, on: Boolean, onPick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (on) accent.copy(alpha = 0.09f) else Color.Transparent)
            .then(if (on) Modifier.border(1.dp, accent.copy(alpha = 0.60f), shape) else Modifier)
            .selectable(selected = on, role = Role.RadioButton, onClick = onPick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(accent.copy(alpha = 0.14f)).border(1.dp, accent.copy(alpha = 0.40f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(17.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold), color = Ridge.ink)
            if (sub != null) Text(sub, style = RidgeType.bodySm, color = Ridge.inkMuted)
        }
        Box(
            Modifier.size(18.dp).clip(CircleShape).border(2.dp, if (on) Ridge.brand else TRACK_RING, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (on) Box(Modifier.size(9.dp).clip(CircleShape).background(Ridge.brand)) }
    }
}

private val TRACK_RING = Color(190, 220, 235).copy(alpha = 0.35f)
