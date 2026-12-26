package com.noop.ui

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.noop.R
import com.noop.analytics.DaytimeStress
import com.noop.analytics.HrvFreqDomain
import com.noop.analytics.StressIndex
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import com.noop.ui.ridge.RidgeEyebrow
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// RS-9 (V2 board `Stress.dc.html`): the Ridge Stress page. Presentation only; every value comes from the
// same StressModel / DaytimeStress reads the previous layout used.

private val CARD_PADDING = PaddingValues(18.dp)

private fun oneDecimal(v: Double) = String.format(Locale.US, "%.1f", v)

@Composable
private fun CardHeading(eyebrow: String, title: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        RidgeEyebrow(eyebrow)
        Text(title, style = RidgeType.titleSm, color = Ridge.ink, modifier = Modifier.semantics { heading() })
    }
}

/** The reading on its own, centred: glass orb, band word, and where it sits on the 0-3 scale. */
@Composable
internal fun RidgeStressHero(score: Double, word: String, modifier: Modifier = Modifier) {
    val value = oneDecimal(score)
    val label = stringResource(R.string.stress_score_accessibility, value, word)
    Column(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Ridge.space2),
    ) {
        LiquidOrb(fraction = (score / 3.0).coerceIn(0.0, 1.0), display = value, liquid = RidgeLiquid.CHARGE, diameter = 150.dp, glass = true)
        Text(word, style = RidgeType.titleSm, color = StressRamp.color(score))
        Text(stringResource(R.string.stress_ridge_of_scale, value), style = RidgeType.bodySm, color = Ridge.inkMuted)
    }
}

/** Resting HR and HRV, two-up, each against its 30-day baseline. */
@Composable
internal fun RidgeStressMarkers(rhr: Int?, rhrDelta: Double?, hrv: Double?, hrvDelta: Double?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ridge.space2)) {
        Marker(stringResource(R.string.l10n_stress_screen_resting_hr_26677094), rhr?.toString(), "bpm", rhrDelta, true, Modifier.weight(1f))
        Marker("HRV", hrv?.roundToInt()?.toString(), "ms", hrvDelta, false, Modifier.weight(1f))
    }
}

@Composable
private fun Marker(label: String, value: String?, unit: String, delta: Double?, higherIsStress: Boolean, modifier: Modifier) {
    GlassCard(modifier, radius = Ridge.radiusMd, contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(Ridge.space1)) {
            RidgeEyebrow(label)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(value ?: "—", style = RidgeType.titleSm, color = Ridge.ink, modifier = Modifier.alignByBaseline())
                if (value != null) Text(unit, style = RidgeType.bodySm, color = Ridge.inkMuted, modifier = Modifier.alignByBaseline())
            }
            // No delta line without both a reading and a baseline to stand it against.
            if (delta != null) {
                val rounded = delta.roundToInt()
                val text = if (rounded == 0) stringResource(R.string.stress_ridge_at_baseline)
                else stringResource(R.string.stress_ridge_vs_baseline, (if (rounded > 0) "+" else "−") + abs(rounded))
                val color = when {
                    rounded == 0 -> Ridge.inkSubtle
                    (rounded > 0) == higherIsStress -> Ridge.stateLow
                    else -> Ridge.brand
                }
                Text(text, style = RidgeType.bodySm, color = color)
            }
        }
    }
}

/** Today hour by hour: one bar per hour, then how the scored hours split between the three zones. */
@Composable
internal fun RidgeStressTimeline(day: DaytimeStress.Result, modifier: Modifier = Modifier) {
    val levels = day.hours.associate { it.hour to it.level }
    val first = minOf(7, day.hours.minOfOrNull { it.hour } ?: 7)
    val last = maxOf(20, day.hours.maxOfOrNull { it.hour } ?: 20)
    val slots = (first..last).toList()
    val scored = day.hours.mapNotNull { it.level }
    // The same thresholds and hour-per-point counting as the 7-day card, so the two agree.
    val settled = scored.count { it < 1.0 } * 60
    val raised = scored.count { it >= 1.0 && it < DaytimeStress.highBandFloor } * 60
    val high = scored.count { it >= DaytimeStress.highBandFloor } * 60
    val zones = listOf(
        Triple(stringResource(R.string.stress_ridge_settled), settled, Ridge.brand),
        Triple(stringResource(R.string.stress_ridge_raised), raised, Ridge.stateModerate),
        Triple(stringResource(R.string.stress_ridge_high), high, Ridge.stressHigh),
    )
    val summary = zones.joinToString { "${it.first} ${formatStressZoneMinutes(it.second)}" }
    GlassCard(modifier.fillMaxWidth(), contentPadding = CARD_PADDING) {
        Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
            CardHeading(stringResource(R.string.stress_ridge_intraday), stringResource(R.string.stress_ridge_timeline))
            Canvas(Modifier.fillMaxWidth().height(96.dp).semantics { contentDescription = summary }) {
                val gap = 3.dp.toPx()
                val w = (size.width - gap * (slots.size - 1)) / slots.size
                slots.forEachIndexed { i, hour ->
                    val level = levels[hour]
                    val h = if (level == null) 6.dp.toPx() else maxOf(6.dp.toPx(), (level / 3.0).toFloat() * size.height)
                    val color = when {
                        level == null -> Ridge.inkSubtle.copy(alpha = 0.18f)
                        level >= DaytimeStress.highBandFloor -> Ridge.stressHigh
                        level >= 1.0 -> Ridge.stateModerate
                        else -> Ridge.brand
                    }
                    drawRoundRect(color, Offset(i * (w + gap), size.height - h), androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf(first, first + (last - first) / 3, first + (last - first) * 2 / 3, last).forEach {
                    Text(hourLabel(it), style = RidgeType.bodySm, color = Ridge.inkSubtle)
                }
            }
            if (scored.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    zones.filter { it.second > 0 }.forEach { (_, minutes, color) ->
                        Box(Modifier.weight(minutes.toFloat()).height(10.dp).background(color))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    zones.forEach { (name, minutes, _) ->
                        Text(listOf(name, formatStressZoneMinutes(minutes)).joinToString(" "), style = RidgeType.bodySm, color = Ridge.inkMuted)
                    }
                }
            }
            val lastScored = day.hours.filter { it.level != null }.maxOfOrNull { it.hour }
            if (lastScored != null && lastScored < last) {
                Text(stringResource(R.string.stress_ridge_scored_through, hourLabel(lastScored)), style = RidgeType.bodySm, color = Ridge.inkSubtle)
            }
        }
    }
}

/** Shown only while the recent hours stay in the high band. */
@Composable
internal fun RidgeStressSustained(onBreathe: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), contentPadding = CARD_PADDING) {
        Column(verticalArrangement = Arrangement.spacedBy(Ridge.space2)) {
            Text(stringResource(R.string.stress_ridge_sustained_title), style = RidgeType.body, color = Ridge.ink)
            Text(stringResource(R.string.stress_ridge_sustained_body), style = RidgeType.bodySm, color = Ridge.inkMuted)
            RidgeButton(stringResource(R.string.l10n_stress_screen_start_a_breathe_session_9619e5c0), onBreathe, Modifier.fillMaxWidth())
        }
    }
}

/** The extra HRV lenses, revealed on request. They never change the score. */
@Composable
internal fun RidgeStressAdvanced(stressIndex: StressIndex.Components?, freqHrv: HrvFreqDomain.Bands?) {
    var shown by rememberSaveable { mutableStateOf(false) }
    val values = buildList {
        stressIndex?.let { add(Triple(R.string.stress_ridge_baevsky, "${it.si.roundToInt()}", "")) }
        freqHrv?.lfhf?.let { add(Triple(null, oneDecimal(it), "")) }
        freqHrv?.takeIf { it.hf > 0 }?.let { add(Triple(R.string.l10n_stress_screen_hf_power_3a9fd8c9, "${it.hf.roundToInt()}", "ms²")) }
    }
    GlassCard(Modifier.fillMaxWidth(), contentPadding = CARD_PADDING) {
        Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
            // The eyebrow has its own line: beside the button it was cut off.
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                RidgeEyebrow(stringResource(R.string.stress_ridge_on_demand))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.stress_ridge_advanced), style = RidgeType.titleSm, color = Ridge.ink, modifier = Modifier.weight(1f).semantics { heading() })
                    if (!shown) RidgeButton(stringResource(R.string.stress_ridge_read_now), { shown = true }, kind = RidgeButtonKind.Secondary, compact = true)
                }
            }
            if (shown) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ridge.space2)) {
                    values.forEach { (label, value, unit) ->
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            // LF/HF is the same in every language, so it is not a string resource.
                            RidgeEyebrow(if (label == null) "LF/HF" else stringResource(label))
                            Text(listOf(value, unit).filter { it.isNotEmpty() }.joinToString(" "), style = RidgeType.titleSm, color = Ridge.ink)
                        }
                    }
                }
            }
            Text(stringResource(R.string.stress_ridge_advanced_note), style = RidgeType.bodySm, color = Ridge.inkSubtle)
        }
    }
}

/** The last 14 scored days. */
@Composable
internal fun RidgeStressTrend(history: List<StressModel.TrendPoint>, modifier: Modifier = Modifier) {
    val points = history.takeLast(14)
    GlassCard(modifier.fillMaxWidth(), contentPadding = CARD_PADDING) {
        Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
            CardHeading(stringResource(R.string.stress_ridge_history, 14), stringResource(R.string.stress_ridge_trend))
            if (points.size < 2) {
                Text(
                    stringResource(R.string.l10n_stress_screen_not_enough_recent_days_to_chart_c072bade),
                    style = RidgeType.bodySm, color = Ridge.inkSubtle, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
                return@Column
            }
            val peak = points.maxBy { it.value }
            val peakDay = runCatching { LocalDate.parse(peak.day).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }.getOrDefault("")
            val caption = stringResource(R.string.stress_ridge_avg_peak, oneDecimal(points.map { it.value }.average()), oneDecimal(peak.value), peakDay)
            Text(caption, style = RidgeType.bodySm, color = Ridge.inkMuted)
            Canvas(Modifier.fillMaxWidth().height(90.dp).semantics { contentDescription = caption }) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 5.dp.toPx()))
                listOf(1f, 2f).forEach {
                    val y = size.height * (1f - it / 3f)
                    drawLine(Ridge.inkSubtle.copy(alpha = 0.2f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = dash)
                }
                val path = Path()
                points.forEachIndexed { i, p ->
                    val x = size.width * i / (points.size - 1)
                    val y = size.height * (1f - (p.value / 3.0).toFloat().coerceIn(0f, 1f))
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawLine(Ridge.inkSubtle.copy(alpha = 0.3f), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
                drawPath(path, Ridge.stateModerate, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            }
            // The x-axis: four dates spread from the first reading to the last.
            val format = java.time.format.DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                (0..3).map { it * (points.size - 1) / 3 }.distinct().forEach { i ->
                    val date = runCatching { LocalDate.parse(points[i].day).format(format) }.getOrDefault("")
                    Text(date, style = RidgeType.bodySm.copy(fontSize = 11.sp), color = Ridge.inkSubtle)
                }
            }
        }
    }
}

@Composable
internal fun RidgeStressMethod(usingStored: Boolean) {
    RidgeInfoCard(
        stringResource(R.string.stress_ridge_how_eyebrow),
        stringResource(if (usingStored) R.string.stress_ridge_how_stored else R.string.stress_ridge_how_derived),
        Ridge.stateModerate,
    )
}
