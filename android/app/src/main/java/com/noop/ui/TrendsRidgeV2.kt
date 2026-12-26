package com.noop.ui

import com.noop.ui.ridge.chart.ScrubTip
import com.noop.ui.ridge.chart.RidgePlot
import com.noop.ui.ridge.chart.Axis
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.R
import com.noop.metrics.DayKey
import com.noop.metrics.MetricId
import com.noop.metrics.MetricRegistry
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeIcons
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

// RS-9 (V2 board `Trends2.dc.html`): the week-against-week card, the two collapsible groups, and the Workouts and
// Mindfulness cards. Every figure is read, none is estimated; a day with no reading is left out of its mean.

/** A week's change under this many percent reads as steady. */
internal const val WEEK_STEADY_PCT = 3

/** Today, the mean of the last 7 days, and the mean of the 7 before. */
internal data class WeekStat(val today: Double?, val week: Double?, val last: Double?) {
    val percent: Int? get() = week?.let { w -> last?.takeIf { it != 0.0 }?.let { ((w - it) / abs(it) * 100).roundToInt() } }
}

/** [values] is one slot per day, oldest first, ending today. */
internal fun weekStat(values: List<Double?>): WeekStat {
    fun mean(xs: List<Double?>) = xs.filterNotNull().takeIf { it.isNotEmpty() }?.average()
    return WeekStat(values.lastOrNull(), mean(values.takeLast(7)), mean(values.dropLast(7).takeLast(7)))
}

internal data class WeekKpis(
    val charge: WeekStat,
    val effort: WeekStat,
    val rest: WeekStat,
    val sleepMin: WeekStat,
    val restingHr: WeekStat,
    val hrv: WeekStat,
)

internal fun buildWeekKpis(registry: MetricRegistry, today: LocalDate): WeekKpis {
    val from = DayKey(today.minusDays(13))
    fun stat(id: MetricId) = weekStat(registry.series(id, from, DayKey(today)).map { it.value })
    return WeekKpis(
        stat(MetricId.CHARGE), stat(MetricId.EFFORT), stat(MetricId.REST),
        stat(MetricId.SLEEP_DURATION), stat(MetricId.RESTING_HR), stat(MetricId.HRV),
    )
}

/** One logged session: its logical day, the activity and its minutes. */
internal data class ActivityDay(val day: LocalDate, val name: String, val minutes: Double)

private class Tile(
    val name: String, val color: Color, val unit: String, val stat: WeekStat,
    /** +1 when higher is better, -1 when lower is, 0 when neither. */
    val better: Int, val metric: String, val format: (Double) -> String,
)

@Composable
internal fun RidgeWeekCard(k: WeekKpis, effortScale: EffortScale, onOpen: (String) -> Unit) {
    val whole: (Double) -> String = { it.roundToInt().toString() }
    val tiles = listOf(
        Tile(stringResource(R.string.trends_v2_charge), Ridge.charge, "", k.charge, 1, "recovery", whole),
        Tile(stringResource(R.string.trends_v2_effort), Ridge.effort, "", k.effort, 0, "strain") { UnitFormatter.effortDisplay(it, effortScale) },
        Tile(stringResource(R.string.trends_v2_rest), Ridge.brand, "%", k.rest, 1, "sleep_score", whole),
        Tile(stringResource(R.string.trends_v2_sleep), Ridge.dataHydration, "", k.sleepMin, 1, "sleep", ::hoursMinutes),
        Tile(stringResource(R.string.trends_v2_rhr), Ridge.dataHeart, "bpm", k.restingHr, -1, "rhr", whole),
        Tile(stringResource(R.string.trends_v2_hrv), Ridge.dataHrv, "ms", k.hrv, 1, "hrv", whole),
    )
    fun steady(p: Int?) = p == null || abs(p) < WEEK_STEADY_PCT
    fun worse(t: Tile): Boolean {
        val p = t.stat.percent ?: return false
        return !steady(p) && t.better != 0 && (if (p > 0) 1 else -1) != t.better
    }
    // Solid under the glass: this card sits on the page's mountain art, which tinted it unlike the cards below.
    GlassCard(
        Modifier.fillMaxWidth().background(Ridge.bg100, RoundedCornerShape(Ridge.radiusLg)),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
            Text(stringResource(R.string.trends_v2_week_title), style = TRN_H2, color = Ridge.ink, modifier = Modifier.semantics { heading() })
            tiles.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Ridge.space2)) {
                    pair.forEach { t ->
                        val p = t.stat.percent
                        val tone = if (steady(p) || t.better == 0) Ridge.inkSubtle else if (worse(t)) Ridge.stateLow else Ridge.brand
                        val chip = when {
                            p == null -> null
                            steady(p) -> "→ 0%"
                            p > 0 -> "↑ +$p%"
                            else -> "↓ −${abs(p)}%"
                        }
                        fun fmt(v: Double?) = v?.let(t.format) ?: "—"
                        val shape = RoundedCornerShape(Ridge.radiusSm)
                        // Outline only, so the tile sits on the card's own ground, as the Sleep stage tiles do (owner).
                        Column(
                            Modifier.weight(1f).fillMaxHeight().clip(shape).border(1.dp, Ridge.glassStroke, shape)
                                .clickable { onOpen(t.metric) }.padding(horizontal = 10.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(t.name.uppercase(), style = RidgeType.eyebrow.copy(fontSize = 10.sp, letterSpacing = 0.8.sp), color = t.color, maxLines = 1, modifier = Modifier.weight(1f))
                                if (chip != null) {
                                    Text(
                                        chip, style = RidgeType.eyebrow.copy(fontSize = 10.sp, letterSpacing = 0.sp), color = tone, maxLines = 1,
                                        modifier = Modifier.border(1.dp, tone.copy(alpha = 0.33f), RoundedCornerShape(Ridge.radiusPill))
                                            .background(tone.copy(alpha = 0.12f), RoundedCornerShape(Ridge.radiusPill))
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(fmt(t.stat.today), style = RidgeType.titleSm.copy(fontSize = 28.sp, lineHeight = 32.sp), color = Ridge.ink, maxLines = 1)
                                if (t.unit.isNotEmpty() && t.stat.today != null) {
                                    Text(t.unit, style = TRN_SUB, color = Ridge.inkMuted, modifier = Modifier.padding(start = 4.dp, bottom = 3.dp))
                                }
                            }
                            Text(stringResource(R.string.trends_v2_avg_was, fmt(t.stat.week), fmt(t.stat.last)), style = TRN_LEGEND.copy(fontSize = 11.sp), color = Ridge.inkSubtle)
                        }
                    }
                }
            }
            val flagged = tiles.filter(::worse)
            if (flagged.isNotEmpty()) {
                val list = flagged.joinToString(", ") { t -> "${t.name} ${if (t.stat.percent!! > 0) "+" else "−"}${abs(t.stat.percent!!)}%" }
                val shape = RoundedCornerShape(16.dp)
                Row(
                    Modifier.fillMaxWidth().background(Ridge.stateLow.copy(alpha = 0.08f), shape)
                        .border(1.dp, Ridge.stateLow.copy(alpha = 0.3f), shape).padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.padding(top = 5.dp).size(8.dp).background(Ridge.stateLow, CircleShape))
                    Text(stringResource(R.string.trends_v2_flag, list), style = TRN_SUB, color = Ridge.inkMuted)
                }
            }
        }
    }
}

/**
 * One of the two groups, a single card: its header opens and closes it, and when open the range pills and each card
 * follow inside it as hairline-separated sections.
 */
@Composable
internal fun TrendsGroup(
    title: String,
    summary: String,
    tint: Color,
    open: Boolean,
    onToggle: () -> Unit,
    range: RidgeTrendsRange,
    onRange: (RidgeTrendsRange) -> Unit,
    content: @Composable () -> Unit,
) {
    val state = stringResource(if (open) R.string.trends_v2_expanded else R.string.trends_v2_collapsed)
    val shape = RoundedCornerShape(Ridge.radiusLg)
    Column(
        Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(0f to tint.copy(alpha = 0.10f), 0.4f to Ridge.glassFill), shape)
            .border(1.dp, tint.copy(alpha = 0.3f), shape)
            .clip(shape),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onToggle).semantics { stateDescription = state }
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(10.dp).background(tint, CircleShape))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = RidgeType.titleSm.copy(fontSize = 22.sp, lineHeight = 26.sp), color = Ridge.ink, modifier = Modifier.semantics { heading() })
                Text(summary, style = TRN_SUB.copy(fontSize = 12.sp, lineHeight = 16.sp), color = Ridge.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(RidgeIcons.chevronDown, contentDescription = null, tint = Ridge.inkMuted, modifier = Modifier.size(20.dp).rotate(if (open) 180f else 0f))
        }
        if (open) {
            Box(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 16.dp)) { RidgeTrendsPills(range, onRange) }
            CompositionLocalProvider(LocalTrendsGrouped provides true) { content() }
        }
    }
}

/** One bar a day, oldest first; a day with nothing is a faint stub. A touch shows the day above its bar, as the other charts do. */
@Composable
private fun DayBars(values: List<Double>, color: Color, description: String, days: List<LocalDate>) {
    val max = (values.maxOrNull() ?: 0.0).coerceAtLeast(20.0)
    val locale = java.util.Locale.getDefault()
    val dayFormat = remember(locale) { java.time.format.DateTimeFormatter.ofPattern("EEE MMM d", locale) }
    val minutes = values.map { stringResource(R.string.trends_v2_min, it.roundToInt()) }
    val stub = Ridge.glassStroke
    RidgePlot(
        n = values.size,
        axis = Axis(0.0, max, emptyList()),
        height = 116.dp,
        yLabel = { "" },
        xLabels = emptyList(),
        contentDescription = description,
        accent = color,
        tip = { i -> days.getOrNull(i)?.let { ScrubTip(minutes[i], it.format(dayFormat)) } },
        bars = true,
        scrubY = { values[it] },
        yLabels = false,
        gridlines = false,
        dimOnScrub = true,
    ) { g ->
        val width = (g.width / g.n.coerceAtLeast(1) - (if (g.n > 14) 2.dp else 4.dp).toPx()).coerceAtLeast(2f)
        values.forEachIndexed { i, v ->
            val height = if (v > 0.0) (g.bottom - g.y(v)).coerceAtLeast(6.dp.toPx()) else 3.dp.toPx()
            val base = if (v > 0.0) color else stub
            drawRoundRect(
                if (g.scrub != null && g.scrub != i) base.copy(alpha = 0.45f) else base,
                Offset(g.x(i) - width / 2, g.bottom - height),
                Size(width, height),
                CornerRadius(4.dp.toPx()),
            )
        }
    }
}

private fun windowDays(today: LocalDate, days: Int): List<LocalDate> = (days - 1 downTo 0).map { today.minusDays(it.toLong()) }

@Composable
internal fun RidgeWorkoutsCard(sessions: List<ActivityDay>, days: Int, today: LocalDate, onOpen: (() -> Unit)?) {
    val window = windowDays(today, days)
    val inWindow = sessions.filter { it.day in window.first()..today }
    val byDay = inWindow.groupBy { it.day }
    val perDay = window.map { d -> byDay[d]?.sumOf { it.minutes } ?: 0.0 }
    val total = perDay.sum().roundToInt()
    val top = inWindow.groupBy { it.name }.map { (name, s) -> name to s.sumOf { it.minutes } }.sortedByDescending { it.second }.take(3)
    TrendCard(
        eyebrow = stringResource(R.string.trends_v2_workouts_eyebrow),
        title = stringResource(R.string.trends_v2_minutes, total),
        subSpan = stringResource(R.string.trends_v2_min, (total.toDouble() / days).roundToInt()).let { perDay ->
            val count = inWindow.size.toString()
            highlighted(stringResource(R.string.trends_v2_workouts_sub, inWindow.size, perDay), Ridge.effort, count, perDay)
        },
        onOpen = onOpen,
    ) {
        DayBars(perDay, Ridge.effort, stringResource(R.string.trends_v2_minutes, total), window)
        if (top.isNotEmpty()) {
            Stats(top.map { (name, min) -> Triple(name, stringResource(R.string.trends_v2_min, min.roundToInt()), Ridge.ink) })
        }
        if (onOpen != null) {
            Text(
                stringResource(R.string.trends_v2_all_workouts),
                style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold), color = Ridge.brand,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onOpen).padding(top = 14.dp),
            )
        }
    }
}

@Composable
internal fun RidgeMindCard(sessions: List<ActivityDay>, days: Int, today: LocalDate, onOpen: (() -> Unit)?) {
    val window = windowDays(today, days)
    val byDay = sessions.filter { it.day in window.first()..today }.groupBy { it.day }
    val perDay = window.map { d -> byDay[d]?.sumOf { it.minutes } ?: 0.0 }
    val week = sessions.filter { it.day in today.minusDays(6)..today }
    val title = stringResource(R.string.trends_v2_mind_title, week.map { it.day }.distinct().size, week.sumOf { it.minutes }.roundToInt())
    TrendCard(
        eyebrow = stringResource(R.string.trends_v2_mind_eyebrow),
        title = title,
        subSpan = stringResource(R.string.trends_v2_min, (byDay.values.sumOf { day -> day.sumOf { it.minutes } } / days).roundToInt()).let { perDay ->
            val count = byDay.values.sumOf { it.size }
            highlighted(stringResource(R.string.trends_v2_mind_sub, count, perDay), Ridge.dataMindfulness, count.toString(), perDay)
        },
        onOpen = onOpen,
    ) {
        DayBars(perDay, Ridge.dataMindfulness, title, window)
        Stats(
            listOf(
                Triple(stringResource(R.string.trends_v2_stat_minutes), perDay.sum().roundToInt().toString(), Ridge.dataMindfulness),
                Triple(stringResource(R.string.trends_v2_stat_sessions), byDay.values.sumOf { it.size }.toString(), Ridge.ink),
                Triple(stringResource(R.string.trends_v2_stat_days), stringResource(R.string.trends_v2_days_of, byDay.size, days), Ridge.ink),
            ),
        )
    }
}
