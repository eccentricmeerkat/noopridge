package com.noop.ui

import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.Icons
import kotlin.math.roundToInt
import androidx.compose.foundation.selection.selectable
import com.noop.ui.ridge.chart.PlotGeometry
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.R
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeEyebrow
import com.noop.ui.ridge.RidgeIcons
import com.noop.ui.ridge.RidgeSheet
import com.noop.ui.ridge.chart.Axis
import com.noop.ui.ridge.chart.RidgePlot
import com.noop.ui.ridge.chart.ScrubTip
import com.noop.ui.ridge.chart.calendarLabelSlots
import com.noop.ui.ridge.chart.dailyTrackedIndices
import com.noop.ui.ridge.chart.exploreLineAxis
import com.noop.ui.ridge.chart.lineRuns
import com.noop.ui.ridge.chart.ridgeBand
import com.noop.ui.ridge.chart.ridgeRollingBand
import com.noop.ui.ridge.chart.ridgeEndRing
import com.noop.ui.ridge.chart.ridgeGapJoinedLine
import com.noop.ui.ridge.chart.ridgeReadingDots
import com.noop.ui.ridge.chart.ridgeReferenceLine

// B2 Hub2a: the Insights board's Explore cards (`Insights.dc.html`). They take plain values, so the Explore screen keeps its own
// metric model, and the cards stay free of it.

/** One row of the metric picker sheet. */
internal data class PickerEntry(
    val key: String, val title: String, val category: String, val accent: Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    /** BS-x2-3 item 16: the metric has no reading in the last 90 days; its row says so. */
    val noData: Boolean = false,
)

/** The board's Deep Timeline entry: a glass card with a heart-pink border, a heart-line icon and one line. */
@Composable
internal fun RidgeDeepEntry(title: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Ridge.radiusLg)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Ridge.glassFill)
            .border(1.dp, Ridge.dataHeart.copy(alpha = 0.35f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("∿", style = RidgeType.titleSm, color = Ridge.dataHeart)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold), color = Ridge.ink)
            Text(stringResource(R.string.explore_ridge_deep_sub), style = TRN_LEGEND, color = Ridge.inkMuted)
        }
        Icon(RidgeIcons.chevronRight, contentDescription = null, tint = Ridge.inkSubtle, modifier = Modifier.size(18.dp))
    }
}

/** The metric picker: the category over the name, opening a bottom sheet of every metric grouped by category. */
@Composable
internal fun RidgeMetricPicker(entries: List<PickerEntry>, selected: PickerEntry, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(Ridge.radiusMd)
    val pickLabel = stringResource(R.string.explore_pick_metric)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Ridge.glassFillStrong)
            .border(1.dp, Ridge.brand.copy(alpha = 0.45f), shape)
            .clickable { open = true }
            .semantics { contentDescription = pickLabel; stateDescription = selected.title }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        selected.icon?.let { Icon(it, contentDescription = null, tint = selected.accent, modifier = Modifier.size(22.dp)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(selected.category.uppercase(), style = RidgeType.eyebrow, color = Ridge.brand)
            Text(selected.title, style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold, fontSize = 16.sp), color = Ridge.ink)
        }
        Icon(RidgeIcons.chevronDown, contentDescription = null, tint = Ridge.ink, modifier = Modifier.size(18.dp))
    }
    if (open) {
        RidgeSheet(onDismiss = { open = false }) {
            // RidgeSheet already scrolls; a second scroller under it measures with no height limit and crashes.
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.explore_ridge_pick_title), style = RidgeType.titleSm, color = Ridge.ink, modifier = Modifier.semantics { heading() })
                entries.groupBy { it.category }.forEach { (category, items) ->
                    Text(category.uppercase(), style = RidgeType.eyebrow, color = Ridge.brand, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    items.forEach { e ->
                        val on = e.key == selected.key
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (on) Ridge.brand.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable { onSelect(e.key); open = false }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (e.icon != null) Icon(e.icon, contentDescription = null, tint = e.accent, modifier = Modifier.size(20.dp))
                            else Box(Modifier.size(8.dp).clip(CircleShape).background(e.accent))
                            Text(e.title, style = RidgeType.body, color = if (on) Ridge.brand else Ridge.ink, modifier = Modifier.weight(1f))
                            // Right-aligned on the same line, small muted text like the card taglines. The row stays tappable.
                            if (e.noData) Text(stringResource(R.string.explore_ridge_no_data), style = TRN_LEGEND, color = Ridge.inkSubtle)
                        }
                    }
                }
            }
        }
    }
}

/** What the chart card needs, already formatted. */
internal class ExploreChartModel(
    val name: String,
    val description: String?,
    val accent: Color,
    val latest: String,
    val values: List<Double>,
    val dates: List<String>,
    val format: (Double) -> String,
    val normal: ClosedFloatingPointRange<Double>?,
    val stats: List<Pair<String, String>>,
    val a11y: String,
    /** BS-x2-4 item 20: draw daily bars that start at zero instead of a line (Sleep debt). */
    val bars: Boolean = false,
    /** RS-7-02: calendar-aligned series values (`null` on missing days, never zero-filled). */
    val seriesValues: List<Double?> = values.map { it },
    /** The normal range on each date of [seriesValues]; empty draws [normal] flat. */
    val bands: List<ClosedFloatingPointRange<Double>?> = emptyList(),
    /** The calendar month of each slot of [seriesValues]; non-empty draws the monthly averages over faded readings. */
    val months: List<Int> = emptyList(),
    /** RS-7-02: full date strings for scrub tooltips. */
    val tipDates: List<String> = dates,
    /** RS-7-02: draw light 1-day interval tick marks along the x-axis baseline. */
    val dailyTicks: Boolean = false,
    /** RS-7-01: optional dotted horizontal reference line (e.g. 100% sleep need), included in y bounds. */
    val referenceLine: Double? = null,
    /** RS-7-01: optional short right-aligned label above [referenceLine] (e.g. "Need"). */
    val referenceLabel: String? = null,
    /** RS-7-01: optional chart caption under the plot (e.g. "100% = your sleep need"). */
    val caption: String? = null,
)

/** One calendar month's mean, placed at the mean slot of its readings. */
internal data class MonthAverage(val slot: Double, val value: Double)

/** [months] names the month of each slot of [values]; a month with no reading gives no point. */
internal fun monthlyAverages(values: List<Double?>, months: List<Int>): List<MonthAverage> =
    values.indices.filter { values[it] != null }.groupBy { months[it] }.values.map { slots ->
        MonthAverage(slots.average(), slots.sumOf { values[it]!! } / slots.size)
    }

private fun List<MonthAverage>.nearest(slot: Int): MonthAverage = minBy { kotlin.math.abs(it.slot - slot) }

/** "October 2026" for a month number counted as year × 12 + month. */
private fun monthLabel(month: Int): String =
    java.time.YearMonth.of((month - 1) / 12, (month - 1) % 12 + 1)
        .format(java.time.format.DateTimeFormatter.ofPattern("LLLL yyyy", java.util.Locale.getDefault()))

/** The readings as faded dots, the monthly averages as a line with a dot a month, the latest ringed. */
private fun DrawScope.monthlyAverageLine(g: PlotGeometry, values: List<Double?>, months: List<MonthAverage>, color: Color) {
    values.forEachIndexed { i, v -> if (v != null) drawCircle(color.copy(alpha = 0.32f), 2.dp.toPx(), Offset(g.x(i), g.y(v))) }
    if (months.isEmpty()) return
    fun at(m: MonthAverage): Offset {
        val before = m.slot.toInt()
        val after = minOf(before + 1, values.lastIndex)
        val x = g.x(before) + (g.x(after) - g.x(before)) * (m.slot - before).toFloat()
        return Offset(x, g.y(m.value))
    }
    val path = Path()
    months.forEachIndexed { i, m -> at(m).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) } }
    drawPath(path, color, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round))
    months.forEachIndexed { i, m ->
        val last = i == months.lastIndex
        drawCircle(if (last) Ridge.ink else color, (if (last) 5.dp else 3.5.dp).toPx(), at(m))
    }
}

/**
 * The range pills and, beside them, the monthly-average tick box with its "i". The box is greyed under 3M, where a
 * month's average would say nothing.
 */
@Composable
internal fun RidgeExploreRangeRow(range: ExploreRange, onRange: (ExploreRange) -> Unit, average: Boolean, onAverage: (Boolean) -> Unit) {
    var info by rememberSaveable { mutableStateOf(false) }
    val possible = monthlyAveragePossible(range)
    val on = average && possible
    val pill = RoundedCornerShape(Ridge.radiusPill)
    Column(verticalArrangement = Arrangement.spacedBy(Ridge.space2)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Ridge.space2)) {
            // Narrower than the shared segmented pills, which cut "3M" to "3" beside the tick box.
            Row(
                Modifier.weight(1f).background(Ridge.glassFill, pill).border(1.dp, Ridge.glassStroke, pill).padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ExploreRange.entries.forEach { r ->
                    val picked = r == range
                    Box(
                        Modifier.weight(1f).height(36.dp).background(if (picked) Ridge.brand else Color.Transparent, pill)
                            .selectable(selected = picked, role = Role.Tab) { onRange(r) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            r.label, style = TRN_LEGEND.copy(fontWeight = FontWeight.SemiBold),
                            color = if (picked) Ridge.bg100 else Ridge.inkMuted, maxLines = 1, softWrap = false,
                        )
                    }
                }
            }
            val description = stringResource(if (possible) R.string.explore_avg_show else R.string.explore_avg_needs)
            val what = stringResource(R.string.explore_avg_what)
            Row(
                Modifier
                    .alpha(if (possible) 1f else 0.4f)
                    .background(if (on) Ridge.brand.copy(alpha = 0.12f) else Ridge.glassFill, pill)
                    .border(1.dp, if (on) Ridge.brand.copy(alpha = 0.55f) else Ridge.glassStroke, pill)
                    .height(44.dp)
                    .padding(start = 12.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Row(
                    Modifier.fillMaxHeight().toggleable(value = on, enabled = possible, role = Role.Checkbox, onValueChange = onAverage)
                        .semantics { contentDescription = description },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    val box = RoundedCornerShape(4.dp)
                    Box(
                        Modifier.size(14.dp).background(if (on) Ridge.brand else Color.Transparent, box)
                            .border(1.5.dp, if (on) Ridge.brand else Ridge.inkSubtle, box),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (on) Icon(RidgeIcons.check, contentDescription = null, tint = Ridge.bg100, modifier = Modifier.size(11.dp))
                    }
                    Text(stringResource(R.string.explore_avg_label), style = TRN_LEGEND.copy(fontWeight = FontWeight.SemiBold), color = if (on) Ridge.ink else Ridge.inkMuted)
                }
                Box(
                    Modifier.size(20.dp).border(1.dp, if (info) Ridge.brand else Ridge.glassStroke, CircleShape)
                        .clickable { info = !info }.semantics { contentDescription = what },
                    contentAlignment = Alignment.Center,
                ) { Text("i", style = TRN_LEGEND.copy(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic), color = Ridge.inkMuted) }
            }
        }
        if (info) {
            val shape = RoundedCornerShape(Ridge.radiusMd)
            Column(
                Modifier.fillMaxWidth().background(Ridge.glassFill, shape).border(1.dp, Ridge.glassStroke, shape)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(stringResource(R.string.explore_avg_title), style = RidgeType.titleSm.copy(fontSize = 15.sp, lineHeight = 20.sp), color = Ridge.ink)
                val body = stringResource(R.string.explore_avg_body)
                val longer = stringResource(R.string.explore_avg_longer)
                Text(if (possible) body else listOf(body, longer).joinToString(" "), style = TRN_SUB, color = Ridge.inkMuted)
            }
        }
    }
}

/** The monthly average needs about three months to draw a line worth reading. */
internal fun monthlyAveragePossible(range: ExploreRange): Boolean = range.days.let { it == null || it >= 90 }

/** The board's chart card: the name in the serif, a normal-range line, the latest value, the chart, four stats. */
@Composable
internal fun RidgeExploreChartCard(m: ExploreChartModel, monthlyAverage: Boolean = false) {
    val months = if (monthlyAverage) m.months else emptyList()
    val refMeasurer = rememberTextMeasurer()
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(m.name, style = RidgeType.titleSm, color = Ridge.ink, modifier = Modifier.semantics { heading() })
                    m.description?.let { Text(it, style = TRN_SUB, color = Ridge.inkMuted) }
                    val last = m.values.lastOrNull()
                    if (m.normal != null && last != null) {
                        val inside = last in m.normal
                        Text(
                            stringResource(if (inside) R.string.explore_ridge_inside else R.string.explore_ridge_outside),
                            style = TRN_SUB.copy(fontWeight = FontWeight.SemiBold),
                            color = if (inside) Ridge.brand else Ridge.stateLow,
                        )
                    }
                }
                Text(m.latest, style = RidgeType.titleSm, color = m.accent)
            }
            val tracked = dailyTrackedIndices(m.seriesValues)
            if (tracked.isNotEmpty()) {
                val realValues = tracked.map { m.seriesValues[it]!! }
                val n = m.seriesValues.size
                val axis = if (m.bars) {
                    val (axLo, axHi) = exploreBarBounds(realValues, m.normal)
                    Axis(axLo, axHi, listOf(axLo, (axLo + axHi) / 2, axHi))
                } else {
                    exploreLineAxis(realValues, bandSpan(m.bands + listOf(m.normal)), m.referenceLine)
                }
                val slots = calendarLabelSlots(n).map { it to m.dates.getOrElse(it) { "" } }
                val notTracked = stringResource(R.string.trends_ridge_not_tracked)
                val monthly = if (months.isEmpty()) emptyList() else monthlyAverages(m.seriesValues, months)
                RidgePlot(
                    n = n, axis = axis, height = 150.dp, yLabel = { "" }, xLabels = slots, bars = m.bars,
                    dailyTicks = m.dailyTicks,
                    caption = m.caption,
                    contentDescription = m.a11y, accent = m.accent, yLabels = false, gridlines = false, baseline = true,
                    // With the monthly average on, only the averages can be read: the touch snaps to the nearest month.
                    scrubSnap = if (monthly.isEmpty()) null else { i -> monthly.nearest(i).slot.roundToInt() },
                    scrubY = { i -> if (monthly.isEmpty()) m.seriesValues.getOrNull(i) else monthly.nearest(i).value },
                    tip = if (monthly.isNotEmpty()) { i ->
                        val month = monthly.nearest(i)
                        ScrubTip(m.format(month.value), monthLabel(months[month.slot.roundToInt()]))
                    } else { i ->
                        val date = m.tipDates.getOrElse(i) { m.dates.getOrElse(i) { "" } }
                        val v = m.seriesValues.getOrNull(i)
                        ScrubTip(if (v != null) m.format(v) else notTracked, date)
                    },
                ) { g ->
                    if (m.bands.isNotEmpty()) ridgeRollingBand(g, m.bands, Ridge.ink.copy(alpha = 0.09f))
                    else m.normal?.let { ridgeBand(g, it.start, it.endInclusive, Ridge.ink.copy(alpha = 0.07f)) }
                    m.referenceLine?.let { ref ->
                        ridgeReferenceLine(g, ref)
                        m.referenceLabel?.let { label ->
                            val measured = refMeasurer.measure(
                                label,
                                RidgeType.bodySm.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Normal),
                            )
                            val y = (g.y(ref) - measured.size.height - 2.dp.toPx()).coerceAtLeast(0f)
                            drawText(
                                measured,
                                color = Ridge.inkSubtle.copy(alpha = 0.75f),
                                topLeft = Offset((g.width - measured.size.width).coerceAtLeast(0f), y),
                            )
                        }
                    }
                    if (m.bars && months.isEmpty()) {
                        // Daily bars from zero on tracked days only; missing days stay empty (never 0).
                        val bw = g.barWidth
                        val lastIdx = tracked.last()
                        for (i in tracked) {
                            val top = g.y(m.seriesValues[i]!!)
                            drawRoundRect(
                                m.accent.copy(alpha = if (i == lastIdx) 1f else 0.82f), Offset(g.x(i) - bw / 2, top),
                                androidx.compose.ui.geometry.Size(bw, (g.y(0.0) - top).coerceAtLeast(1f)),
                                androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
                            )
                        }
                        return@RidgePlot
                    }
                    if (months.isNotEmpty()) {
                        monthlyAverageLine(g, m.seriesValues, monthly, m.accent)
                        return@RidgePlot
                    }
                    val fillBrush = Brush.verticalGradient(listOf(m.accent.copy(alpha = 0.18f), m.accent.copy(alpha = 0f)), startY = g.top, endY = g.bottom)
                    for (run in lineRuns(m.seriesValues, maxGap = 0)) {
                        if (run.size < 2) continue
                        val area = Path().apply {
                            moveTo(g.x(run.first()), g.bottom)
                            run.forEach { i -> lineTo(g.x(i), g.y(m.seriesValues[i]!!)) }
                            lineTo(g.x(run.last()), g.bottom)
                            close()
                        }
                        drawPath(area, fillBrush)
                    }
                    ridgeGapJoinedLine(g, m.seriesValues, m.accent, width = 2.25.dp)
                    ridgeReadingDots(g, m.seriesValues, m.accent)
                    val lastIdx = tracked.last()
                    ridgeEndRing(g, lastIdx, m.seriesValues[lastIdx]!!, m.accent)
                }
            } else {
                Text(stringResource(R.string.explore_ridge_none), style = TRN_SUB, color = Ridge.inkSubtle, modifier = Modifier.padding(vertical = 28.dp))
            }
            if (months.isNotEmpty() && tracked.isNotEmpty()) {
                val count = monthlyAverages(m.seriesValues, months).size
                Text(
                    stringResource(if (count == 1) R.string.explore_avg_note_one else R.string.explore_avg_note_many, count),
                    style = TRN_LEGEND, color = Ridge.inkSubtle,
                )
            }
        }
    }
}

/** A plain eyebrow-and-paragraph card, used by the other pages. */
@Composable
internal fun RidgeAboutCard(eyebrow: String, body: String) {
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            RidgeEyebrow(eyebrow)
            Text(body, style = RidgeType.bodySm.copy(fontSize = 14.sp, lineHeight = 21.sp), color = Ridge.inkMuted)
        }
    }
}

/** A titled paragraph card ("What it means"): an "i" disc in [accent], a serif title, then the text. */
@Composable
internal fun RidgeInfoCard(title: String, body: String, accent: Color) {
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.size(30.dp).clip(CircleShape).background(accent.copy(alpha = 0.12f))
                        .border(1.dp, accent.copy(alpha = 0.33f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.Info, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp)) }
                Text(title, style = RidgeType.titleSm.copy(fontSize = 19.sp, lineHeight = 24.sp), color = Ridge.ink, modifier = Modifier.semantics { heading() })
            }
            Text(body, style = RidgeType.body.copy(fontSize = 15.sp, lineHeight = 23.sp), color = Ridge.ink.copy(alpha = 0.88f))
        }
    }
}

/**
 * RS-12h + RS-14 #3: canonical "What it means" text (including higher/lower directionality) for an
 * Explore metric key, read from the single [RidgeMetricsRegistry].
 */
internal fun exploreAboutText(key: String): String? = RidgeMetricsRegistry.whatItMeansForExploreKey(key)

/** The text of the "What it means" card for an Explore metric key; null when the metric has none. */
internal fun exploreAboutRes(key: String): Int? = when (key) {
    "recovery" -> R.string.explore_ridge_about_recovery
    "strain" -> R.string.explore_ridge_about_strain
    "hrv" -> R.string.explore_ridge_about_hrv
    "rhr" -> R.string.explore_ridge_about_rhr
    "sleep" -> R.string.explore_ridge_about_sleep
    "sleep_score" -> R.string.explore_ridge_about_sleep_score
    "efficiency" -> R.string.explore_ridge_about_efficiency
    "spo2" -> R.string.explore_ridge_about_spo2
    "resp" -> R.string.explore_ridge_about_resp
    // BS-x2-4 item 21.
    "active_kcal" -> R.string.explore_ridge_about_calories
    "workout_kcal" -> R.string.explore_ridge_about_workout_kcal
    "hc_active_kcal" -> R.string.explore_ridge_about_hc_active
    "acwr" -> R.string.explore_ridge_about_acwr
    "ctl", "atl" -> R.string.explore_ridge_about_load
    "form" -> R.string.explore_ridge_about_form
    "sdnn" -> R.string.explore_ridge_about_sdnn
    "skin" -> R.string.explore_ridge_about_skin
    // RS-11e (C16) and RS-11a: food and mindful metrics.
    "calories_in" -> R.string.explore_ridge_about_calories_in
    "protein_g" -> R.string.explore_ridge_about_protein
    "carbs_g" -> R.string.explore_ridge_about_carbs
    "fat_g" -> R.string.explore_ridge_about_fat
    "fibre_g" -> R.string.explore_ridge_about_fibre
    "sugar_g" -> R.string.explore_ridge_about_sugar
    "sodium_mg" -> R.string.explore_ridge_about_sodium
    "caffeine_mg" -> R.string.explore_ridge_about_caffeine
    "mindful_min" -> R.string.explore_ridge_about_mindful_min
    "mindful_days" -> R.string.explore_ridge_about_mindful_days
    else -> null
}

/** What the Summary card needs, already formatted. Value strings carry their unit ("42 %"), split here as the board does. */
internal class ExploreSummaryModel(
    val span: String,
    val average: String,
    /** The mean of the monthly averages, read out in place of [average] while the chart shows them. */
    val monthlyAverage: String,
    val min: String,
    val max: String,
    val delta: String,
    val deltaPill: String?,
    val deltaGood: Boolean?,
    val deltaCaption: String,
    val latest: String,
    val accent: Color,
)

private fun splitUnit(v: String): Pair<String, String> {
    val i = v.indexOf(' ')
    return if (i < 0) v to "" else v.substring(0, i) to v.substring(i + 1)
}

/** The board's Summary card: the average beside the change on the previous window, then lowest, highest and latest. */
@Composable
internal fun RidgeExploreSummary(m: ExploreSummaryModel, monthly: Boolean) {
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RidgeEyebrow(stringResource(R.string.explore_summary), Modifier.weight(1f).semantics { heading() })
                Text(m.span, style = RidgeType.bodySm.copy(fontWeight = FontWeight.Medium, fontSize = 12.sp), color = Ridge.inkMuted)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                SummaryFigure(
                    stringResource(if (monthly) R.string.explore_sum_monthly_avg else R.string.explore_sum_daily_avg),
                    if (monthly) m.monthlyAverage else m.average, m.accent, 48, Alignment.Start, Modifier.weight(1f),
                )
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val good = when (m.deltaGood) { true -> Ridge.brand; false -> Ridge.stateLow; null -> Ridge.ink }
                    SummaryFigure(m.deltaCaption, m.delta, good, 48, Alignment.End)
                    m.deltaPill?.let { Text(it, style = TRN_LEGEND.copy(fontWeight = FontWeight.SemiBold), color = good, maxLines = 1) }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SummaryFigure(stringResource(R.string.explore_sum_lowest), m.min, Ridge.ink, 24, Alignment.Start)
                SummaryFigure(stringResource(R.string.explore_sum_highest), m.max, Ridge.ink, 24, Alignment.CenterHorizontally)
                SummaryFigure(stringResource(R.string.explore_latest), m.latest, Ridge.ink, 24, Alignment.End)
            }
        }
    }
}

@Composable
private fun SummaryFigure(label: String, value: String, color: Color, size: Int, align: Alignment.Horizontal, modifier: Modifier = Modifier) {
    val (num, unit) = splitUnit(value)
    Column(modifier, horizontalAlignment = align, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label.uppercase(), style = RidgeType.eyebrow.copy(fontSize = 10.sp), color = Ridge.inkMuted, maxLines = 1)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(num, style = RidgeType.numeralMd.copy(fontSize = size.sp, lineHeight = (size + 4).sp), color = color, maxLines = 1)
            if (unit.isNotEmpty()) Text(unit, style = RidgeType.bodySm.copy(fontWeight = FontWeight.Medium), color = Ridge.inkMuted, modifier = Modifier.padding(bottom = 6.dp))
        }
    }
}

/**
 * The value-axis bounds of a bar chart: zero at the bottom (bars start at zero), a tenth of headroom above the tallest
 * bar or the top of the normal band. Never collapses to nothing when every value is zero.
 */
internal fun exploreBarBounds(values: List<Double>, normal: ClosedFloatingPointRange<Double>?): Pair<Double, Double> {
    val top = maxOf(values.maxOrNull() ?: 0.0, normal?.endInclusive ?: 0.0, 0.0)
    return 0.0 to (if (top <= 0.0) 1.0 else top * 1.1)
}

/**
 * The window's points with a 0 for every calendar day that has none, from the first point's day up to [through]: the bars of a
 * metric that is only recorded on some days (Active calories) sit on their real days with empty slots between them.
 */
internal fun fillEmptyDays(points: List<SeriesPoint>, through: java.time.LocalDate): List<SeriesPoint> {
    if (points.isEmpty()) return points
    val byDay = points.associateBy { it.day }
    val first = runCatching { java.time.LocalDate.parse(points.minOf { it.day }) }.getOrNull() ?: return points
    val last = maxOf(through, runCatching { java.time.LocalDate.parse(points.maxOf { it.day }) }.getOrDefault(through))
    val out = ArrayList<SeriesPoint>()
    var d = first
    while (!d.isAfter(last)) {
        val key = d.toString()
        out.add(byDay[key] ?: SeriesPoint(key, 0.0))
        d = d.plusDays(1)
    }
    return out
}
