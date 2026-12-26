package com.noop.ui

import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.composed
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.sp
import com.noop.ui.ridge.chart.PlotGeometry
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.noop.R
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeEyebrow
import com.noop.ui.ridge.chart.Axis
import com.noop.ui.ridge.chart.RidgePlot
import com.noop.ui.ridge.chart.ScrubTip
import com.noop.ui.ridge.chart.axisLabelSlots
import com.noop.ui.ridge.chart.ridgeGapBar
import com.noop.ui.ridge.chart.ridgeStack
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.roundToInt

// MARK: - Ridge Sleep (R6, F-01 / F-02, `Sleep.dc.html`)
//
// A reskin that keeps every v10 Sleep action and note (UX-SLP-1/2/3). R6-1: the Ridge header, the Rest hero orb and
// the sleep-debt chart (F-02). Every number is the one the v10 tab already shows: the night's Rest score, its time
// asleep, and the per-day debt [buildSleepModel] computes (SleepDebt.debtSeries, imported debt winning per day).

/** The debt chart's window (05 §11, the board's "14 nights"). */
internal const val DEBT_NIGHTS = 14

/** 05 §11: the debt scale is `max(120 min, max)`, so a small debt never fills the chart. */
internal const val DEBT_SCALE_FLOOR_MIN = 120.0

internal data class DebtChart(
    val days: List<LocalDate>,
    /** Debt in minutes per night; null when the night has no recorded sleep (drawn as a dashed outline, R3). */
    val debtMin: List<Double?>,
) {
    private val tracked: List<Double> get() = debtMin.filterNotNull()
    val trackedNights: Int get() = tracked.size
    val lastNight: Double? get() = debtMin.lastOrNull { it != null }
    val average: Double? get() = tracked.takeIf { it.isNotEmpty() }?.average()
    val worst: Double? get() = tracked.maxOrNull()
    val scaleMax: Double get() = maxOf(DEBT_SCALE_FLOOR_MIN, worst ?: 0.0)

    /** The night drawn burnt orange: the worst one, and only when it carries some debt (the first of equal nights). */
    val worstIndex: Int? get() = debtMin.withIndex().filter { (it.value ?: 0.0) > 0.0 }.maxByOrNull { it.value!! }?.index
}

/**
 * The 14 nights ending [lastDay], each its v10 per-day debt when that night has recorded sleep ([trackedDays]),
 * else a gap. A day with no sleep is a gap, never a zero-debt night.
 */
internal fun buildDebtChart(debtByDay: Map<String, Double>, trackedDays: Set<String>, lastDay: LocalDate): DebtChart {
    val days = (0 until DEBT_NIGHTS).map { lastDay.minusDays((DEBT_NIGHTS - 1 - it).toLong()) }
    return DebtChart(days, days.map { d -> d.toString().takeIf { it in trackedDays }?.let { debtByDay[it] } })
}

/** "Last night · Tue 10 Nov" over the Playfair "Sleep" (board header). */
@Composable
internal fun RidgeSleepHeader(eyebrow: String) {
    // Sleep 2.0: the hero lettering over the mountains, spaced capitals then the page name.
    Column(Modifier.padding(start = 2.dp), verticalArrangement = Arrangement.spacedBy(Ridge.space2)) {
        Text(
            eyebrow.uppercase(java.util.Locale.getDefault()),
            style = RidgeType.eyebrow.copy(fontSize = 12.5.sp, lineHeight = 16.sp, letterSpacing = 0.24.em, fontWeight = FontWeight.Medium),
            color = Ridge.ink.copy(alpha = 0.94f),
        )
        Text(
            stringResource(R.string.nav_sleep), style = RidgeType.titleXl.copy(fontSize = 36.sp, lineHeight = 40.sp), color = Ridge.ink,
            modifier = Modifier.semantics { heading() },
        )
    }
}

/**
 * The Rest hero: the night's v10 Rest score (sleep performance, 0–100) in the glass Rest orb, its band word, time
 * asleep, and where the score came from (as plain text; the board has no source pill, as on Today in R3b). With no
 * score, the time asleep leads, as in v10.
 */
@Composable
internal fun RidgeRestHero(score: Double?, word: String?, asleep: String?, source: String) {
    TrendCard(
        eyebrow = stringResource(R.string.sleep_ridge_rest_eyebrow),
        title = word ?: asleep?.let { stringResource(R.string.sleep_ridge_asleep, it) } ?: stringResource(R.string.trends_ridge_not_tracked),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Ridge.space5),
        ) {
            if (score != null) {
                LiquidOrb(
                    fraction = score / 100.0,
                    display = score.roundToInt().toString(),
                    liquid = RidgeLiquid.REST,
                    diameter = 120.dp,
                    glass = true,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(Ridge.space1)) {
                if (asleep != null && word != null) Text(stringResource(R.string.sleep_ridge_asleep, asleep), style = TRN_SUB, color = Ridge.inkMuted)
                Text(source, style = TRN_LEGEND, color = Ridge.inkSubtle)
            }
        }
    }
}

/**
 * A debt bar as the board draws it (B2-4a-2): a pill from the baseline up to [v], filled with a vertical gradient from
 * [bottom] (deep) to [top] (bright). The worst night takes the burnt-orange pair.
 */
private fun DrawScope.debtBar(g: PlotGeometry, i: Int, v: Double, top: Color, bottom: Color) {
    val bw = g.barWidth
    val y1 = g.y(v)
    val y0 = g.y(g.axis.lo)
    val h = (y0 - y1).coerceAtLeast(bw) // never thinner than a dot, so a small debt still reads
    val left = g.x(i) - bw / 2
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(top, bottom), startY = y0 - h, endY = y0),
        topLeft = Offset(left, y0 - h), size = Size(bw, h), cornerRadius = CornerRadius(bw / 2),
    )
}

/**
 * F-02 and B2-4a-2: the board's sleep-debt card. The latest night's debt as the headline over "last night", a
 * "N of 14 tracked" pill, a gradient pill bar per night (green; the worst night burnt orange; an untracked night a
 * full-height dashed outline), the day of the month under each with the last in bold, then Average · Worst · Last
 * night. The scale is still `max(120 min, worst)` (05 §11).
 */
@Composable
internal fun RidgeSleepDebtCard(c: DebtChart) {
    val fmt = { m: Double? -> m?.let { durationText(it) } ?: "—" }
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ridge.space2)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Ridge.space1)) {
                    RidgeEyebrow(stringResource(R.string.sleep_ridge_debt_eyebrow, DEBT_NIGHTS))
                    Text(
                        c.lastNight?.let(fmt) ?: stringResource(R.string.trends_ridge_not_tracked),
                        style = RidgeType.numeralXl.copy(fontSize = 44.sp, lineHeight = 48.sp), color = Ridge.ink,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (c.lastNight != null) Text(stringResource(R.string.sleep_ridge_debt_caption), style = TRN_SUB, color = Ridge.inkMuted)
                }
                Row(
                    Modifier
                        .align(Alignment.Top)
                        .background(Ridge.glassFill, RoundedCornerShape(Ridge.radiusPill))
                        .border(1.dp, Ridge.glassStroke, RoundedCornerShape(Ridge.radiusPill))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(8.dp).background(Ridge.brand, CircleShape))
                    Text(stringResource(R.string.sleep_ridge_debt_tracked, c.trackedNights, DEBT_NIGHTS), style = TRN_LEGEND, color = Ridge.ink, maxLines = 1)
                }
            }
            if (c.trackedNights < 1) {
                NeedsData(stringResource(R.string.trends_ridge_needs_days, 0), 120.dp)
                return@Column
            }
            // No ticks are drawn, so the tallest bar reaches the top of the plot and no empty band sits above it.
            val hi = c.scaleMax.toDouble()
            val axis = Axis(0.0, hi, listOf(0.0, hi))
            val notTracked = stringResource(R.string.trends_ridge_not_tracked)
            val debtFmt = stringResource(R.string.sleep_ridge_debt_tip)
            val worstIndex = c.worstIndex
            RidgePlot(
                n = c.days.size,
                axis = axis,
                height = 130.dp,
                bars = true,
                yLabel = { "" },
                yLabels = false,
                gridlines = false,
                baseline = true,
                xLabels = c.days.indices.map { it to c.days[it].dayOfMonth.toString() },
                xLabelBoldLast = true,
                contentDescription = stringResource(R.string.sleep_ridge_debt_a11y, DEBT_NIGHTS, fmt(c.lastNight), fmt(c.average)),
                accent = Ridge.brand,
                scrubY = { c.debtMin[it] },
                tip = { i -> ScrubTip(c.debtMin[i]?.let { debtFmt.format(fmt(it)) } ?: notTracked, dayLabelWithWeekday(c.days[i])) },
            ) { g ->
                c.debtMin.forEachIndexed { i, m ->
                    when {
                        m == null -> ridgeGapBar(g, i, hi) // the whole column, as the board's dashed outline
                        i == worstIndex -> debtBar(g, i, m, top = Ridge.stateLow, bottom = BURNT_ORANGE)
                        else -> debtBar(g, i, m, top = Ridge.brand, bottom = DEEP_GREEN)
                    }
                }
            }
            Stats(
                listOf(
                    Triple(stringResource(R.string.sleep_ridge_debt_avg), fmt(c.average), Ridge.ink),
                    Triple(stringResource(R.string.sleep_ridge_debt_worst), fmt(c.worst), Ridge.stateLow),
                    Triple(stringResource(R.string.sleep_ridge_debt_last), fmt(c.lastNight), Ridge.brand),
                ),
            )
        }
    }
}

/** The debt bars' deep ends: the green and the orange the board fades to at the foot of a bar, from the Ridge tokens. */
private val DEEP_GREEN = lerp(Ridge.brand, Ridge.bg000, 0.62f)
private val BURNT_ORANGE = lerp(Ridge.stateLow, Ridge.bg000, 0.5f)

/** Last night's asleep hours against the one need (B2-4a-3): the numbers the board's Hours vs Needed card reads. */
internal data class HoursVsNeeded(val sleptH: Double, val neededH: Double) {
    /** The true share, uncapped (104% when you slept past your need, #691). */
    val percent: Int get() = (sleptH / neededH * 100.0).coerceAtLeast(0.0).roundToInt()
}

/**
 * The newest night's asleep total over the full history (never an in-bed window), against the newest need, the same two
 * series the classic card reads. [asleepMinFallback] stands in when no trend rows exist; the need falls back to 8 h.
 */
internal fun hoursVsNeeded(trendHours: List<Double>, trendNeedHours: List<Double>, asleepMinFallback: Double): HoursVsNeeded =
    HoursVsNeeded(
        sleptH = trendHours.lastOrNull() ?: (asleepMinFallback / 60.0),
        neededH = trendNeedHours.lastOrNull()?.takeIf { it > 0.0 } ?: 8.0,
    )

/**
 * RS-1-2 item 5 (`Sleep.dc.html`, Hours vs Needed): last night's hours against tonight's Sleep needed, with the Rest score
 * as a chip (the orb is gone), an Hours of sleep bar, the Sleep needed bar in its three parts and their table. The need
 * is [split]'s total; with both V2 parts off that is the one Base need, so the numbers read as before.
 */
@Composable
internal fun RidgeHoursVsNeededCard(
    sleptMin: Double,
    split: SleepNeedSplit,
    baseIsManual: Boolean? = null,
) {
    val hoursFmt = stringResource(R.string.sleep_ridge_hvn_hours)
    val one = { x: Double -> hoursFmt.format(String.format(java.util.Locale.getDefault(), "%.1f", x)) }
    val needMin = split.totalMin
    val percent = if (needMin > 0.0) (sleptMin / needMin * 100.0).coerceAtLeast(0.0).roundToInt() else 0
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(Ridge.space2)) {
            Text(stringResource(R.string.sleep_ridge_hvn_title), style = TRN_H2, color = Ridge.ink, modifier = Modifier.semantics { heading() })
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Ridge.space1)) {
                    // Board: "of X needed" sits beside the hours, on their baseline.
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(one(sleptMin / 60.0), style = RidgeType.numeralLg.copy(lineHeight = 40.sp), color = Ridge.ink)
                        Text(
                            stringResource(R.string.sleep_ridge_hvn_needed, one(needMin / 60.0)),
                            style = TRN_SUB.copy(fontSize = 15.sp), color = Ridge.inkMuted, maxLines = 1,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                    Text(stringResource(R.string.sleep_ridge_hvn_slept, percent), style = TRN_SUB, color = Ridge.inkMuted)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HvnBarHeader(stringResource(R.string.sleep_ridge_hos_title), hoursMinutesPadded(sleptMin))
                HoursOfSleepBar(hoursOfSleepFill(sleptMin, needMin), needBarFraction(sleptMin, needMin), stringResource(R.string.sleep_ridge_hos_a11y, hoursMinutesPadded(sleptMin), percent, hoursMinutesPadded(needMin)))
                HvnBarHeader(stringResource(R.string.sleep_ridge_need_title), hoursMinutesPadded(needMin))
                SleepNeededBar(split, needBarFraction(sleptMin, needMin))
            }
            Spacer(Modifier.height(Ridge.space2))
            RidgeNeedTiles(
                split, if (baseIsManual == true) R.string.vital_ridge_sleep_need_base_manual else R.string.tonight_plan_base,
            )
        }
    }
}

/** An eyebrow on the left and its figure in the serif on the right. */
@Composable
private fun HvnBarHeader(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        RidgeEyebrow(label, Modifier.weight(1f))
        Text(value, style = RidgeType.numeralMd.copy(fontSize = 20.sp, lineHeight = 24.sp), color = Ridge.ink)
    }
}

/** The board's Hours of sleep bar: a faint track and a mint gradient fill with a soft glow, [fill] 0 to 1. */
@Composable
private fun HoursOfSleepBar(fill: Float, needAt: Float, a11y: String) {
    val track = RoundedCornerShape(8.dp)
    Box(
        Modifier.fillMaxWidth().height(16.dp)
            .semantics { contentDescription = a11y }
            .background(Ridge.glassStroke.copy(alpha = 0.10f), track)
            .border(1.dp, Ridge.glassStroke, track),
    ) {
        if (fill > 0f) {
            Box(
                Modifier.fillMaxWidth(fill).fillMaxHeight()
                    .ridgeSoftGlow(Ridge.brand, 8.dp)
                    .background(Brush.horizontalGradient(0f to Ridge.brandDeep, 0.7f to Ridge.brand, 1f to lerp(Ridge.brand, Ridge.ink, 0.35f)), track),
            )
        }
        // Past the need: a thin mark where the need falls, so the extra reads as extra.
        if (needAt < 0.995f) {
            Row(Modifier.fillMaxSize()) {
                Spacer(Modifier.weight(needAt))
                Box(Modifier.size(width = 2.dp, height = 16.dp).background(Ridge.ink.copy(alpha = 0.8f)))
                Spacer(Modifier.weight(1f - needAt))
            }
        }
    }
}

/** The three-part Sleep needed bar: Base (grey), Recent Effort (blue), Sleep debt (orange); parts of 0 are left out. */
@Composable
private fun SleepNeededBar(split: SleepNeedSplit, widthFraction: Float = 1f) {
    val parts = listOf(
        split.baseMin to Ridge.glassStroke.copy(alpha = 0.4f),
        (split.effortMin ?: 0).toDouble() to Ridge.effort,
        split.debtMin.toDouble() to Ridge.stateLow,
    ).filter { it.first > 0.0 }
    val a11y = stringResource(
        R.string.sleep_ridge_need_a11y, hoursMinutesPadded(split.totalMin), hoursMinutesPadded(split.baseMin),
        hoursMinutesPadded((split.effortMin ?: 0).toDouble()), hoursMinutesPadded(split.debtMin.toDouble()),
    )
    Row(Modifier.fillMaxWidth(widthFraction.coerceIn(0.05f, 1f)).height(16.dp).semantics { contentDescription = a11y }, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        parts.forEachIndexed { i, (min, color) ->
            val first = i == 0
            val last = i == parts.lastIndex
            val shape = RoundedCornerShape(
                topStart = if (first) 8.dp else 3.dp, bottomStart = if (first) 8.dp else 3.dp,
                topEnd = if (last) 8.dp else 3.dp, bottomEnd = if (last) 8.dp else 3.dp,
            )
            Box(Modifier.weight(min.toFloat()).fillMaxHeight().background(color, shape))
        }
    }
}

/** Tonight's smart-wake window as minutes since local midnight (B2-4a-4); the end may wrap past midnight. */
internal data class TonightWake(val startMin: Int, val endMin: Int)

/**
 * The window tonight's phone alarm may wake you in: from the next scheduled window's earliest edge to the hard
 * deadline [windowMin] later. Null when the alarm is off, so the card never promises a wake it will not make.
 */
internal fun tonightWake(enabled: Boolean, nextStartMin: Int, windowMin: Int): TonightWake? =
    if (!enabled) null else TonightWake(nextStartMin, (nextStartMin + windowMin) % (24 * 60))

/** A minutes-since-midnight clock time in the reader's chosen 12 or 24-hour form ([ClockFormat]). */
internal fun clockOfMinutes(minutes: Int, uses24Hour: Boolean, locale: java.util.Locale = java.util.Locale.getDefault()): String =
    java.time.LocalTime.of((minutes / 60) % 24, minutes % 60)
        .format(java.time.format.DateTimeFormatter.ofPattern(com.noop.analytics.ClockFormat.hourMinutePattern(uses24Hour), locale))


private const val SLEEP_ART_RATIO = 1719f / 780f
private val SLEEP_ART_TRAVEL = 560.dp
private const val SLEEP_ART_LAG = 230f / 560f

/**
 * Sleep 2.0: the page's mountain night. It leaves with the scroll at a slower rate for the first 560 dp (the board's
 * parallax), then one to one. Still under reduced motion only in the sense that it has no animation of its own.
 */
@Composable
internal fun RidgeSleepBackdrop() {
    val height = LocalConfiguration.current.screenWidthDp.dp * SLEEP_ART_RATIO
    val scrollPx = LocalPageScrollPx.current
    // While the art is the page's backdrop, the frosted cards draw a blurred copy of it (ridgeSleepFrost).
    DisposableEffect(Unit) {
        SleepFrost.on = true
        onDispose { SleepFrost.on = false }
    }
    Box(
        Modifier.fillMaxWidth().height(height)
            .onGloballyPositioned { SleepFrost.backdropTop = it.positionInRoot().y }
            .graphicsLayer {
                val s = scrollPx()
                translationY = -(s - minOf(s, SLEEP_ART_TRAVEL.toPx()) * SLEEP_ART_LAG)
            }
            .clearAndSetSemantics {},
    ) {
        Image(
            painterResource(R.drawable.ridge_sleep_bg), contentDescription = null,
            contentScale = ContentScale.FillWidth, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier.fillMaxWidth().height(180.dp).background(
                Brush.verticalGradient(
                    0f to Ridge.bg000.copy(alpha = 0.22f), 0.55f to Ridge.bg000.copy(alpha = 0.06f), 1f to Color.Transparent,
                ),
            ),
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.69f to Color.Transparent, 1f to Ridge.bg100)))
    }
}

/** Where the Sleep art sits, shared with the frosted cards drawn over it. */
internal object SleepFrost {
    var on by mutableStateOf(false)
    var backdropTop by mutableFloatStateOf(0f)
    val photo = BlurredPagePhoto(R.drawable.ridge_sleep_bg, SLEEP_ART_W)
}

private const val SLEEP_ART_W = 780f

/**
 * The Today hero's frost for a Sleep card: a lightly blurred copy of the page's mountain night, lined up with the real
 * art (its parallax included) and faded like it, clipped to the card's [radius]. Nothing is drawn when the art is not
 * the backdrop or the copy is not ready, so the card keeps its own glass.
 */
internal fun Modifier.ridgeSleepFrost(radius: Dp): Modifier = composed {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scrollPx = LocalPageScrollPx.current
    val on = SleepFrost.on
    if (on) {
        val widthPx = context.resources.displayMetrics.widthPixels
        val sigmaPx = with(density) { HERO_PANEL_BLUR.toPx() }
        LaunchedEffect(widthPx, sigmaPx) { SleepFrost.photo.prewarm(context, widthPx, sigmaPx) }
    }
    val blurred = if (on) SleepFrost.photo.bitmap else null
    var at by remember { mutableStateOf(Offset.Zero) }
    var rootWidth by remember { mutableFloatStateOf(0f) }
    this
        .onGloballyPositioned {
            at = it.positionInRoot()
            rootWidth = it.findRootCoordinates().size.width.toFloat()
        }
        .clip(RoundedCornerShape(radius))
        .drawBehind {
            if (blurred == null || rootWidth <= 0f) return@drawBehind
            val s = scrollPx()
            val top = SleepFrost.backdropTop - (s - minOf(s, SLEEP_ART_TRAVEL.toPx()) * SLEEP_ART_LAG)
            val h = rootWidth * SLEEP_ART_RATIO
            translate(left = -at.x, top = top - at.y) {
                drawImage(blurred, dstSize = IntSize(rootWidth.roundToInt(), h.roundToInt()), filterQuality = FilterQuality.High)
                // The art's own top shade and its fade into the page, as RidgeSleepBackdrop draws them.
                drawRect(
                    Brush.verticalGradient(
                        0f to Ridge.bg000.copy(alpha = 0.22f), 0.55f to Ridge.bg000.copy(alpha = 0.06f), 1f to Color.Transparent,
                        endY = 180.dp.toPx(),
                    ),
                    size = Size(rootWidth, 180.dp.toPx()),
                )
                drawRect(
                    Brush.verticalGradient(0.69f to Color.Transparent, 1f to Ridge.bg100, startY = 0f, endY = h),
                    size = Size(rootWidth, h),
                )
                // Past the art's foot, the page colour, as behind the real art.
                drawRect(Ridge.bg100, topLeft = Offset(0f, h - 1f), size = Size(rootWidth, 100_000f))
            }
        }
}
