package com.noop.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.R
import com.noop.analytics.BurnUp
import com.noop.analytics.CaffeineActiveEstimate
import com.noop.analytics.CaffeineIntake
import com.noop.analytics.DetoxKind
import com.noop.analytics.DetoxProgress
import com.noop.analytics.MuscleLoadEngine
import com.noop.analytics.WidgetLimit
import com.noop.ui.ridge.BodySex
import com.noop.ui.ridge.BodySide
import com.noop.ui.ridge.MuscleFigure
import com.noop.ui.ridge.RidgeEyebrow
import com.noop.ui.ridge.RidgeIcons
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// RS-12b: the Today widgets of `TodayWidgets.dc.html`. Card rules: one number and one short label; a ring when there is a
// target, a disc when there is not; nothing written under a bar.

internal val WIDGET_PILL_HEIGHT: Dp = 64.dp

// Two pills and the grid's gap, so a tall card lines up beside them.
internal val WIDGET_TALL_HEIGHT: Dp = 140.dp

private val TRACK = Color(190, 220, 235)
private const val DASH = "—"

// MARK: - Numbers

internal fun widgetNumber(v: Double, decimals: Int = 0): String =
    if (decimals == 0) String.format(Locale.getDefault(), "%,d", v.roundToInt())
    else String.format(Locale.getDefault(), "%,.${decimals}f", v)

/** Litres without needless zeros: 1.5, 1.75, 2. */
internal fun widgetLitres(ml: Double): String {
    val hundredths = (ml / 10.0).roundToInt()
    val decimals = when { hundredths % 100 == 0 -> 0; hundredths % 10 == 0 -> 1; else -> 2 }
    return String.format(Locale.getDefault(), "%.${decimals}f", hundredths / 100.0)
}

internal fun WidgetMetric.format(v: Double): String = when (this) {
    WidgetMetric.SLEEP -> formatMinutesShort(v * 60.0)
    WidgetMetric.SKIN_TEMP -> (if (v < 0) "−" else "+") + widgetNumber(abs(v), 1)
    else -> widgetNumber(v, decimals)
}

/** Its number with the unit, for the picker rows. */
internal fun WidgetMetric.formatWithUnit(v: Double): String = when {
    this == WidgetMetric.SLEEP || unit.isEmpty() -> format(v)
    unit == "%" -> "${format(v)}%"
    else -> "${format(v)} $unit"
}

/** A reading and the one before it. A reading more than two weeks old is not "today against before", so it is left out. */
internal fun latestPair(series: List<SeriesPoint>, today: LocalDate): Pair<Double, Double?>? {
    val sorted = series.sortedBy { it.day }
    val last = sorted.lastOrNull() ?: return null
    if (last.day < today.minusDays(14).toString()) return null
    return last.value to sorted.getOrNull(sorted.size - 2)?.value
}

/** The seven days ending today, null where there is no reading. */
internal fun lastSevenDays(series: List<SeriesPoint>, today: LocalDate): List<Double?> {
    val byDay = series.associate { it.day to it.value }
    return (6 downTo 0).map { byDay[today.minusDays(it.toLong()).toString()] }
}

@Composable
internal fun widgetClock(ts: Long): String {
    val context = LocalContext.current
    val cal = Calendar.getInstance().apply { timeInMillis = ts * 1000L }
    return android.text.format.DateFormat.getTimeFormat(context).format(cal.time)
}

// MARK: - What each widget shows

internal data class BurnReading(val now: Double?, val target: Double?)

/** The figure and goal a burn-up shows: the same ones as that metric's own card. */
internal fun TodayWidgetsData.burnReading(m: BurnMetric): BurnReading = when (m) {
    BurnMetric.STEPS -> BurnReading(stepsToday?.toDouble(), targets.steps)
    BurnMetric.WATER -> BurnReading(hydrationMl / 1000.0, hydrationGoalMl / 1000.0)
    BurnMetric.PROTEIN -> BurnReading(extras.food?.proteinG, proteinTargetG)
    BurnMetric.ACTIVE_ENERGY -> activeKcalToday().let { now -> BurnReading(now, usualActiveKcal()) }
    BurnMetric.EFFORT -> BurnReading(effort, effortTargetBandForCharge(charge)?.target?.toDouble())
    BurnMetric.ZONE_2 -> BurnReading(zone2Min, targets.zone2Min)
    BurnMetric.MINDFUL -> BurnReading(mindfulMinToday.toDouble(), targets.mindfulMin)
}

private fun TodayWidgetsData.activeKcalToday(): Double? =
    extras.series[WidgetMetric.ACTIVE_ENERGY.key]?.firstOrNull { it.day == today.toString() }?.value

/** There is no active-energy goal in the app, so the target is the user's own average over the last 30 days. */
private fun TodayWidgetsData.usualActiveKcal(): Double? = extras.series[WidgetMetric.ACTIVE_ENERGY.key].orEmpty()
    .filter { it.day < today.toString() && it.day >= today.minusDays(30).toString() && it.value > 0 }
    .takeIf { it.size >= 3 }?.map { it.value }?.average()

/** Meals, drinks and sessions have real times, so a curve is only drawn when those add up to the figure shown. */
private val EVENT_METRICS = setOf(BurnMetric.WATER, BurnMetric.PROTEIN, BurnMetric.MINDFUL, BurnMetric.ZONE_2)

internal fun TodayWidgetsData.burnModel(m: BurnMetric): BurnUp.Model {
    val r = burnReading(m)
    val raw = extras.burn[m].orEmpty()
    val now = r.now
    val sum = raw.lastOrNull()?.value?.let { if (m == BurnMetric.WATER) it / 1000.0 else it }
    val whole = m !in EVENT_METRICS || (sum != null && now != null && abs(sum - now) <= maxOf(0.02 * now, 0.02))
    return BurnUp.model(if (whole) BurnUp.fitTo(raw, now) else emptyList(), now, r.target, wakeTs, bedTs, nowTs)
}

internal fun BurnMetric.format(v: Double): String = if (this == BurnMetric.WATER) widgetLitres(v * 1000.0) else widgetNumber(v)

internal fun BurnMetric.formatWithUnit(v: Double): String = if (unit.isEmpty()) format(v) else "${format(v)} $unit"

@get:StringRes
internal val WidgetLimit.titleRes: Int
    get() = when (this) {
        WidgetLimit.CAFFEINE -> R.string.widget_caffeine
        WidgetLimit.CALORIES -> R.string.wl_kcal
        WidgetLimit.SUGAR -> R.string.wl_sugar
        WidgetLimit.SODIUM -> R.string.wl_sodium
        WidgetLimit.SATURATED_FAT -> R.string.wl_satfat
    }

internal val WidgetLimit.unit: String
    get() = when (this) {
        WidgetLimit.CAFFEINE, WidgetLimit.SODIUM -> "mg"
        WidgetLimit.CALORIES -> "kcal"
        WidgetLimit.SUGAR, WidgetLimit.SATURATED_FAT -> "g"
    }

internal val WidgetLimit.accent: Color
    get() = when (this) {
        WidgetLimit.CAFFEINE -> Ridge.charge
        WidgetLimit.CALORIES -> Ridge.dataEnergy
        WidgetLimit.SUGAR -> Ridge.dataHeart
        WidgetLimit.SODIUM -> Ridge.dataHydration
        WidgetLimit.SATURATED_FAT -> Ridge.dataHrv
    }

internal val WidgetLimit.icon: ImageVector
    get() = when (this) {
        WidgetLimit.CAFFEINE -> RidgeIcons.coffee
        WidgetLimit.CALORIES, WidgetLimit.SODIUM -> RidgeIcons.forkKnife
        WidgetLimit.SUGAR -> RidgeIcons.sodaCan
        WidgetLimit.SATURATED_FAT -> RidgeIcons.droplet
    }

/** The user's own maximum, else the top of their calorie range, else the general one. */
internal fun TodayWidgetsData.limitMax(l: WidgetLimit): Double =
    limits[l] ?: (if (l == WidgetLimit.CALORIES) caloriePlan?.range?.endInclusive else null) ?: l.defaultMax

internal fun TodayWidgetsData.limitNow(l: WidgetLimit): Double? = when (l) {
    WidgetLimit.CAFFEINE -> caffeineMgToday.toDouble()
    WidgetLimit.CALORIES -> eatenKcal
    WidgetLimit.SUGAR -> extras.food?.sugarG
    WidgetLimit.SODIUM -> extras.food?.sodiumMg
    WidgetLimit.SATURATED_FAT -> extras.saturatedFatG
}

internal fun limitColor(state: WidgetLimit.State, accent: Color): Color = when (state) {
    WidgetLimit.State.UNDER -> accent
    WidgetLimit.State.NEAR -> Ridge.stateLow
    WidgetLimit.State.OVER -> Ridge.stateDepleted
}

@get:StringRes
internal val DetoxKind.titleRes: Int
    get() = when (this) {
        DetoxKind.CAFFEINE -> R.string.wd_caffeine
        DetoxKind.ALCOHOL -> R.string.wd_alcohol
        DetoxKind.SUGAR -> R.string.wd_sugar
        DetoxKind.NICOTINE -> R.string.wd_nicotine
        DetoxKind.SOCIAL_MEDIA -> R.string.wd_social
        DetoxKind.TAKEAWAYS -> R.string.wd_takeaway
    }

internal val DetoxKind.accent: Color
    get() = when (this) {
        DetoxKind.CAFFEINE -> Ridge.charge
        DetoxKind.ALCOHOL -> Ridge.dataHrv
        DetoxKind.SUGAR -> Ridge.dataHeart
        DetoxKind.NICOTINE -> Ridge.stateLow
        DetoxKind.SOCIAL_MEDIA -> Ridge.effort
        DetoxKind.TAKEAWAYS -> Ridge.dataEnergy
    }

internal val DetoxKind.icon: ImageVector
    get() = when (this) {
        DetoxKind.CAFFEINE -> RidgeIcons.coffee
        DetoxKind.ALCOHOL -> RidgeIcons.flask
        DetoxKind.SUGAR -> RidgeIcons.sodaCan
        DetoxKind.NICOTINE -> RidgeIcons.wind
        DetoxKind.SOCIAL_MEDIA -> RidgeIcons.peers
        DetoxKind.TAKEAWAYS -> RidgeIcons.food
    }

internal fun TodayWidgetPlacement.detoxKind(): DetoxKind = DetoxKind.fromKey(config[TodayWidgetPlacement.CONFIG_KIND])

internal fun TodayWidgetsData.detoxProgress(p: TodayWidgetPlacement): DetoxProgress {
    val start = p.config[TodayWidgetPlacement.CONFIG_START_DAY]?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today
    val length = p.config[TodayWidgetPlacement.CONFIG_LENGTH]?.toIntOrNull() ?: DetoxKind.DEFAULT_LENGTH
    // A coffee logged a moment ago is in the caffeine log before the journal has been read again.
    val lastBreak = when (p.detoxKind()) {
        DetoxKind.CAFFEINE -> listOfNotNull(extras.lastCaffeineDay, today.takeIf { caffeineLoggedToday }).maxOrNull()
        DetoxKind.ALCOHOL -> extras.lastAlcoholDay
        else -> null
    }
    return DetoxProgress.of(start, length, today, lastBreak)
}

// MARK: - Shared parts

@Composable
private fun Modifier.widgetCard(accent: Color, onClick: (() -> Unit)?): Modifier = this
    .fillMaxWidth()
    .clip(RoundedCornerShape(Ridge.radiusLg))
    .ridgeGlass(radius = Ridge.radiusLg, tint = accent, tintWash = 0.06f, tintBorder = 0.32f)
    .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)

internal fun DrawScope.widgetRing(progress: Float, color: Color, strokeWidth: Dp) {
    val stroke = strokeWidth.toPx()
    val topLeft = Offset(stroke / 2f, stroke / 2f)
    val arc = Size(size.width - stroke, size.height - stroke)
    drawArc(TRACK.copy(alpha = 0.14f), 0f, 360f, false, topLeft, arc, style = Stroke(stroke))
    if (progress > 0f) {
        drawArc(color, -90f, 360f * progress.coerceIn(0f, 1f), false, topLeft, arc, style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

@Composable
private fun WidgetDisc(icon: ImageVector, accent: Color, size: Dp, iconSize: Dp) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.40f), CircleShape),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(iconSize)) }
}

/** A round + on a card. 28 dp drawn, 48 dp to touch. */
@Composable
private fun QuickAdd(accent: Color, description: String, onClick: (() -> Unit)?, drawn: Dp = 28.dp) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { WidgetDisc(RidgeIcons.plus, accent, drawn, drawn * 0.5f) }
}

@Composable
private fun WideHeader(icon: ImageVector, title: String, accent: Color, trailing: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
        Text(title.uppercase(), style = RidgeType.eyebrow, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
private fun RowScope.BigNumber(value: String, suffix: String, color: Color = Ridge.ink) {
    Text(value, style = RidgeType.titleLg.copy(fontSize = 26.sp, lineHeight = 28.sp), color = color, maxLines = 1, modifier = Modifier.alignByBaseline())
    if (suffix.isNotEmpty()) {
        Text(suffix, style = RidgeType.bodySm, color = Ridge.inkMuted, maxLines = 1, modifier = Modifier.alignByBaseline())
    }
}

// MARK: - Small cards

/** The 1×1 card: a ring ([progress] set) or a disc, one number and one short label. */
@Composable
internal fun MiniWidgetCard(
    accent: Color,
    icon: ImageVector,
    value: String,
    label: String,
    progress: Float? = null,
    unit: String = "",
    delta: String? = null,
    deltaColor: Color = Ridge.ink,
    onClick: (() -> Unit)?,
    onAdd: (() -> Unit)? = null,
    addDescription: String? = null,
) {
    Row(
        Modifier.widgetCard(accent, onClick).heightIn(min = WIDGET_PILL_HEIGHT).padding(start = 8.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(46.dp)
                // Not clipped to the circle: the + sits on its edge.
                .then(if (onAdd != null) Modifier.clickable(role = Role.Button, onClick = onAdd) else Modifier)
                .then(if (addDescription != null) Modifier.semantics { contentDescription = addDescription } else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            if (progress != null) {
                Canvas(Modifier.fillMaxSize()) { widgetRing(progress, accent, 4.5.dp) }
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            } else {
                WidgetDisc(icon, accent, 46.dp, 18.dp)
            }
            if (addDescription != null) {
                Box(
                    Modifier.align(Alignment.BottomEnd).size(18.dp).clip(CircleShape).background(Ridge.bg000).border(1.5.dp, accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(RidgeIcons.plus, contentDescription = null, tint = accent, modifier = Modifier.size(10.dp)) }
            }
        }
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                FitText(value, RidgeType.titleSm.copy(fontSize = 22.sp, lineHeight = 26.sp), Ridge.ink, Modifier.alignByBaseline().weight(1f, fill = false))
                if (unit.isNotEmpty()) {
                    Text(unit, style = RidgeType.bodySm.copy(fontSize = 12.sp), color = Ridge.inkMuted, maxLines = 1, modifier = Modifier.alignByBaseline())
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    label, style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp), color = Ridge.inkMuted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                if (delta != null) {
                    Text(
                        delta, style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
                        color = deltaColor, maxLines = 1,
                    )
                }
            }
        }
    }
}

/** One line that steps down in size until it fits, so a figure is never cut short on a narrow screen or at a large font. */
@Composable
private fun FitText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    var scale by remember(text, style) { mutableFloatStateOf(1f) }
    Text(
        text, style = style.copy(fontSize = style.fontSize * scale), color = color, maxLines = 1, softWrap = false, modifier = modifier,
        onTextLayout = { if (it.hasVisualOverflow && scale > 0.6f) scale *= 0.92f },
    )
}

/** ▲ or ▼ with the change, or null when it did not move at the precision shown. */
internal fun changeArrow(now: Double, before: Double?, text: (Double) -> String): String? {
    val d = now - (before ?: return null)
    val size = text(abs(d))
    if (size.none { it in '1'..'9' }) return null
    return (if (d > 0) "▲ " else "▼ ") + size
}

@Composable
internal fun AnyMetricCard(metric: WidgetMetric, data: TodayWidgetsData, onClick: (() -> Unit)?) {
    val pair = data.extras.series[metric.key]?.let { latestPair(it, data.today) }
    val label = stringResource(metric.shortRes)
    MiniWidgetCard(
        accent = metric.accent,
        icon = metric.icon,
        value = if (pair == null) DASH else metric.format(pair.first) + if (metric.unit == "%") "%" else "",
        unit = if (pair == null || metric.unit == "%" || metric == WidgetMetric.SLEEP) "" else metric.unit,
        label = label,
        delta = pair?.let { (now, before) ->
            changeArrow(now, before) { d -> if (metric == WidgetMetric.SLEEP) formatMinutesShort(d * 60) else widgetNumber(d, metric.decimals) }
        },
        deltaColor = pair?.second?.let { before ->
            if ((pair.first > before) == metric.higherIsBetter) Ridge.brand else Ridge.stateDepleted
        } ?: Ridge.ink,
        onClick = onClick,
    )
}

// MARK: - Bars

/** The wide bar card: a figure over one bar. [band] is the goal's place on the bar and [over] marks everything past a limit. */
@Composable
internal fun BandWidgetCard(
    icon: ImageVector,
    title: String,
    accent: Color,
    value: String,
    suffix: String = "",
    fill: Float,
    band: ClosedFloatingPointRange<Float>? = null,
    over: Float? = null,
    barColor: Color = accent,
    valueColor: Color = Ridge.ink,
    onClick: (() -> Unit)?,
) {
    Column(
        Modifier.widgetCard(accent, onClick).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        WideHeader(icon, title, accent) { BigNumber(value, suffix, valueColor) }
        Canvas(Modifier.fillMaxWidth().height(18.dp)) {
            val inset = 3.dp.toPx()
            val h = size.height - inset * 2
            val r = CornerRadius(h / 2f, h / 2f)
            drawRoundRect(TRACK.copy(alpha = 0.12f), Offset(0f, inset), Size(size.width, h), r)
            if (over != null) {
                val x = size.width * over.coerceIn(0f, 1f)
                drawRoundRect(Ridge.stateDepleted.copy(alpha = 0.22f), Offset(x, 0f), Size(size.width - x, size.height), CornerRadius(4.dp.toPx()))
            }
            if (fill > 0f) {
                val w = (size.width * fill.coerceIn(0f, 1f)).coerceAtLeast(h)
                drawRoundRect(Brush.horizontalGradient(listOf(barColor.copy(alpha = 0.55f), barColor), 0f, w), Offset(0f, inset), Size(w, h), r)
            }
            if (over != null) {
                val x = size.width * over.coerceIn(0f, 1f)
                drawLine(Ridge.stateDepleted, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
            }
            if (band != null) {
                val x0 = size.width * band.start.coerceIn(0f, 1f)
                val w = (size.width * band.endInclusive.coerceIn(0f, 1f) - x0).coerceAtLeast(6.dp.toPx())
                val s = 1.5.dp.toPx()
                val corner = CornerRadius(4.dp.toPx())
                drawRoundRect(Ridge.brand.copy(alpha = 0.24f), Offset(x0, 0f), Size(w, size.height), corner)
                drawRoundRect(Ridge.brand, Offset(x0 + s / 2, s / 2), Size(w - s, size.height - s), corner, style = Stroke(s))
            }
        }
    }
}

@Composable
internal fun LimitWidgetCard(limit: WidgetLimit, data: TodayWidgetsData, onClick: (() -> Unit)?) {
    val now = data.limitNow(limit)
    val max = data.limitMax(limit)
    val state = now?.let { WidgetLimit.state(it, max) } ?: WidgetLimit.State.UNDER
    val color = limitColor(state, limit.accent)
    BandWidgetCard(
        icon = limit.icon,
        title = stringResource(R.string.wl_title, stringResource(limit.titleRes)),
        accent = limit.accent,
        value = now?.let { widgetNumber(it) } ?: DASH,
        suffix = "/ ${widgetNumber(max)} ${limit.unit}",
        fill = ((now ?: 0.0) / (max * LIMIT_AXIS)).toFloat(),
        over = (1.0 / LIMIT_AXIS).toFloat(),
        barColor = color,
        valueColor = if (state == WidgetLimit.State.UNDER) Ridge.ink else color,
        onClick = onClick,
    )
}

/** The limit's bar runs a fifth past the limit, so going over it can be seen. */
private const val LIMIT_AXIS = 1.2

@Composable
internal fun TargetsWidgetCard(
    chosen: List<WidgetTarget>,
    data: TodayWidgetsData,
    onClick: (() -> Unit)?,
    onChoose: (() -> Unit)?,
    onAddWater: (() -> Unit)?,
    onAddCoffee: (() -> Unit)?,
) {
    Column(Modifier.widgetCard(Ridge.effort, onClick).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RidgeEyebrow(stringResource(R.string.widget_targets), color = Ridge.effort)
            Spacer(Modifier.weight(1f))
            val change = stringResource(R.string.wp_choose_targets)
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .then(if (onChoose != null) Modifier.clickable(role = Role.Button, onClick = onChoose) else Modifier)
                    .semantics { contentDescription = change },
                contentAlignment = Alignment.CenterEnd,
            ) { Icon(RidgeIcons.sliders, contentDescription = null, tint = Ridge.inkMuted, modifier = Modifier.size(18.dp)) }
        }
        chosen.forEach { t ->
            val (now, goal) = data.targetReading(t)
            val limit = t == WidgetTarget.CAFFEINE
            val state = if (limit && now != null && goal != null) WidgetLimit.state(now, goal) else WidgetLimit.State.UNDER
            val color = if (limit) limitColor(state, t.accent) else t.accent
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(t.titleRes), style = RidgeType.body, color = Ridge.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    when (t) {
                        WidgetTarget.WATER -> QuickAdd(t.accent, stringResource(R.string.ws_add_water), onAddWater)
                        WidgetTarget.CAFFEINE -> QuickAdd(t.accent, stringResource(R.string.ws_add_coffee), onAddCoffee)
                        else -> Unit
                    }
                }
                val shown = { v: Double -> if (t == WidgetTarget.WATER) widgetLitres(v * 1000) else widgetNumber(v) }
                val met = !limit && now != null && goal != null && now >= goal
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        now?.let(shown) ?: DASH, style = RidgeType.titleSm.copy(fontSize = 20.sp, lineHeight = 24.sp),
                        color = if (limit || met) color else Ridge.ink, maxLines = 1, modifier = Modifier.alignByBaseline(),
                    )
                    if (goal != null) {
                        val amount = listOf(shown(goal), t.unit).filter { it.isNotEmpty() }.joinToString(" ")
                        Text(
                            "/ " + if (limit) stringResource(R.string.ws_limit_suffix, amount) else amount,
                            style = RidgeType.bodySm, color = Ridge.inkMuted, maxLines = 1, modifier = Modifier.alignByBaseline(),
                        )
                    }
                }
            }
            val share = if (now != null && goal != null && goal > 0) (now / goal).toFloat() else 0f
            Canvas(Modifier.fillMaxWidth().height(14.dp)) {
                val inset = 2.dp.toPx()
                val h = size.height - inset * 2
                val r = CornerRadius(h / 2f, h / 2f)
                // A limit's bar ends past the limit, a goal's bar ends at the goal.
                val end = if (limit) 0.85f else 1f
                drawRoundRect(TRACK.copy(alpha = 0.12f), Offset(0f, inset), Size(size.width, h), r)
                if (share > 0f) drawRoundRect(color, Offset(0f, inset), Size((size.width * (share * end).coerceAtMost(1f)).coerceAtLeast(h), h), r)
                if (limit) {
                    val x = size.width * end
                    drawLine(Ridge.stateDepleted, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())))
                }
            }
        }
    }
}

/** What a Targets bar compares: today's figure (the week's, for active minutes) and its goal or limit. */
internal fun TodayWidgetsData.targetReading(t: WidgetTarget): Pair<Double?, Double?> = when (t) {
    WidgetTarget.ACTIVE -> extras.activeMinWeek to targets.activeMinWeek
    WidgetTarget.WATER -> burnReading(BurnMetric.WATER).let { it.now to it.target }
    WidgetTarget.CAFFEINE -> caffeineMgToday.toDouble() to limitMax(WidgetLimit.CAFFEINE)
    WidgetTarget.STEPS -> burnReading(BurnMetric.STEPS).let { it.now to it.target }
    WidgetTarget.PROTEIN -> burnReading(BurnMetric.PROTEIN).let { it.now to it.target }
    WidgetTarget.MINDFUL -> burnReading(BurnMetric.MINDFUL).let { it.now to it.target }
}

// MARK: - Burn-up

private fun paceColor(p: BurnUp.Pace): Color = when (p) {
    BurnUp.Pace.ON_PACE -> Ridge.brand
    BurnUp.Pace.CLOSE -> Ridge.stateModerate
    BurnUp.Pace.BEHIND -> Ridge.stateDepleted
}

@Composable
internal fun BurnUpWidgetCard(metric: BurnMetric, model: BurnUp.Model, onClick: (() -> Unit)?) {
    val now = model.now
    val target = model.target
    val title = stringResource(metric.titleRes)
    val a11y = stringResource(
        R.string.ws_burn_a11y, title, now?.let(metric::formatWithUnit) ?: DASH, target?.let(metric::formatWithUnit) ?: DASH,
    )
    Row(
        Modifier.widgetCard(metric.accent, onClick).semantics(mergeDescendants = true) { contentDescription = a11y }
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.widthIn(min = 88.dp, max = 124.dp).clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Icon(metric.icon, contentDescription = null, tint = metric.accent, modifier = Modifier.size(15.dp))
                Text(title.uppercase(), style = RidgeType.eyebrow, color = metric.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { BigNumber(now?.let(metric::format) ?: DASH, metric.unit) }
            val gap = model.gap
            val pace = model.pace
            if (gap != null && pace != null) {
                val amount = when {
                    target!! >= 5000 -> widgetNumber(Math.round(abs(gap) / 100.0) * 100.0)
                    else -> metric.format(abs(gap))
                }
                Text(
                    if (amount.none { it in '1'..'9' }) stringResource(R.string.ws_on_pace) else (if (gap > 0) "▲ " else "▼ ") + amount,
                    style = RidgeType.bodySm.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), color = paceColor(pace), maxLines = 1,
                )
            }
        }
        Column(Modifier.weight(1f).clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.fillMaxWidth()) {
                Canvas(Modifier.fillMaxWidth().height(72.dp)) { drawBurnUp(model) }
                if (target != null) {
                    Text(
                        metric.format(target), style = RidgeType.tab.copy(fontWeight = FontWeight.SemiBold), color = Ridge.inkMuted,
                        modifier = Modifier.align(Alignment.TopEnd).padding(top = 22.dp),
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(widgetClock(model.wakeTs), style = RidgeType.tab, color = Ridge.inkSubtle)
                Text(widgetClock(model.bedTs), style = RidgeType.tab, color = Ridge.inkSubtle)
            }
        }
    }
}

private fun DrawScope.drawBurnUp(m: BurnUp.Model) {
    val top = maxOf(m.target ?: 0.0, m.now ?: 0.0) * 1.04
    val pad = 6.dp.toPx()
    val h = size.height - pad * 2
    fun x(f: Float) = size.width * f
    fun y(v: Double) = if (top <= 0.0) pad + h else (pad + h * (1.0 - v / top)).toFloat()
    drawLine(TRACK.copy(alpha = 0.20f), Offset(0f, y(0.0)), Offset(size.width, y(0.0)), 1.dp.toPx())
    m.target?.let { t ->
        drawLine(
            Ridge.ink.copy(alpha = 0.55f), Offset(0f, y(0.0)), Offset(size.width, y(t)), 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
        )
    }
    val now = m.now ?: return
    val even = { f: Float -> (m.target ?: 0.0) * f }
    for (i in 1 until m.points.size) {
        val (f0, v0) = m.points[i - 1]
        val (f1, v1) = m.points[i]
        val c = paceColor(m.paceAt((f0 + f1) / 2f, (v0 + v1) / 2.0))
        if (m.target != null && f1 > f0) {
            drawPath(
                Path().apply {
                    moveTo(x(f0), y(v0)); lineTo(x(f1), y(v1)); lineTo(x(f1), y(even(f1))); lineTo(x(f0), y(even(f0))); close()
                },
                c.copy(alpha = 0.22f),
            )
        }
        drawLine(c, Offset(x(f0), y(v0)), Offset(x(f1), y(v1)), 3.dp.toPx(), StrokeCap.Round)
    }
    val c = paceColor(m.pace ?: BurnUp.Pace.ON_PACE)
    val at = Offset(x(m.nowFraction).coerceIn(pad, size.width - pad), y(now))
    drawCircle(c.copy(alpha = 0.25f), 9.dp.toPx(), at)
    drawCircle(Ridge.bg200, 6.dp.toPx(), at)
    drawCircle(c, 4.dp.toPx(), at)
}

// MARK: - Tall cards

/** The 1×2 frame: a number and label top left, a drawing, and an optional mark in the top right corner. */
@Composable
private fun TallWidgetCard(
    accent: Color,
    value: String,
    label: String,
    onClick: (() -> Unit)?,
    valueColor: Color = Ridge.ink,
    description: String? = null,
    corner: ImageVector? = null,
    drawing: @Composable BoxScope.() -> Unit,
) {
    Box(
        Modifier.widgetCard(accent, onClick).height(WIDGET_TALL_HEIGHT)
            .then(if (description != null) Modifier.semantics(mergeDescendants = true) { contentDescription = description } else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        drawing()
        Column(if (description != null) Modifier.clearAndSetSemantics { } else Modifier) {
            Text(value, style = RidgeType.titleSm.copy(fontSize = 24.sp, lineHeight = 27.sp), color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(label, style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp), color = Ridge.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (corner != null) Icon(corner, contentDescription = null, tint = accent, modifier = Modifier.align(Alignment.TopEnd).size(17.dp))
    }
}

@Composable
internal fun WaterGlassCard(data: TodayWidgetsData, onClick: (() -> Unit)?, onAdd: (() -> Unit)?) {
    val share = (data.hydrationMl / data.hydrationGoalMl.coerceAtLeast(1)).toFloat().coerceIn(0f, 1f)
    TallWidgetCard(Ridge.dataHydration, widgetLitres(data.hydrationMl), stringResource(R.string.ws_litres), onClick) {
        Canvas(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(56.dp)) {
            val taper = size.width * 0.12f
            val glass = Path().apply {
                moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width - taper, size.height); lineTo(taper, size.height); close()
            }
            clipPath(glass) {
                drawRect(TRACK.copy(alpha = 0.08f))
                val top = size.height * (1f - share)
                drawRect(Brush.verticalGradient(listOf(Ridge.dataHydration, Ridge.dataHydration.copy(alpha = 0.55f)), top, size.height), Offset(0f, top))
            }
            drawPath(glass, TRACK.copy(alpha = 0.45f), style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
        }
        Box(Modifier.align(Alignment.BottomStart)) {
            QuickAdd(Ridge.dataHydration, stringResource(R.string.ws_add_water), onAdd, drawn = 42.dp)
        }
    }
}

@Composable
internal fun WeekWidgetCard(metric: WidgetMetric, data: TodayWidgetsData, onClick: (() -> Unit)?) {
    val values: List<Double?> = if (metric == WidgetMetric.KG_LIFTED) {
        data.extras.kgWeeks.orEmpty()
    } else {
        lastSevenDays(data.extras.series[metric.key].orEmpty(), data.today)
    }
    val present = values.filterNotNull()
    val bars = metric in WidgetMetric.dailyTotals
    val number = when {
        present.isEmpty() -> null
        metric == WidgetMetric.KG_LIFTED -> present.last()
        // Today is still filling in, so it is drawn but left out of the average.
        metric == WidgetMetric.STEPS || metric == WidgetMetric.ACTIVE_ENERGY ->
            values.dropLast(1).filterNotNull().ifEmpty { present }.average()
        bars -> present.average()
        else -> present.last()
    }
    TallWidgetCard(
        accent = metric.accent,
        value = number?.let { metric.format(it) } ?: DASH,
        label = when (metric) {
            WidgetMetric.STEPS -> stringResource(R.string.ws_avg_steps)
            WidgetMetric.SLEEP -> stringResource(R.string.ws_avg_sleep)
            WidgetMetric.ACTIVE_ENERGY -> stringResource(R.string.ws_avg_active)
            WidgetMetric.KG_LIFTED -> stringResource(R.string.ws_kg_lifted_label, stringResource(R.string.wm_kg_short))
            WidgetMetric.WEIGHT -> "kg"
            else -> listOf(stringResource(metric.shortRes), metric.unit).filter { it.isNotEmpty() }.joinToString(" · ")
        },
        corner = metric.icon,
        onClick = onClick,
    ) {
        Canvas(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(58.dp)) {
            if (present.isEmpty()) return@Canvas
            if (bars) {
                val hi = present.max().takeIf { it > 0 } ?: return@Canvas
                val gap = 5.dp.toPx()
                val w = (size.width - gap * (values.size - 1)) / values.size
                values.forEachIndexed { i, v ->
                    val bh = (size.height * ((v ?: 0.0) / hi).toFloat()).coerceAtLeast(3.dp.toPx())
                    val c = if (v == null || v <= 0.0) TRACK.copy(alpha = 0.14f) else metric.accent.copy(alpha = if (i == values.lastIndex) 1f else 0.40f)
                    drawRoundRect(c, Offset(i * (w + gap), size.height - bh), Size(w, bh), CornerRadius(4.dp.toPx()))
                }
            } else {
                val lo = present.min()
                val range = (present.max() - lo).takeIf { it > 0 } ?: 1.0
                val pad = 6.dp.toPx()
                val pts = values.mapIndexedNotNull { i, v ->
                    v?.let {
                        Offset(pad + (size.width - pad * 2) * i / (values.size - 1), (pad + (size.height - pad * 2) * (1 - (it - lo) / range)).toFloat())
                    }
                }
                drawTrend(pts, metric.accent)
            }
        }
    }
}

private fun DrawScope.drawTrend(pts: List<Offset>, color: Color) {
    if (pts.size > 1) {
        val line = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
        val area = Path().apply { addPath(line); lineTo(pts.last().x, size.height); lineTo(pts[0].x, size.height); close() }
        drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.35f), color.copy(alpha = 0.08f))))
        drawPath(line, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    drawCircle(Ridge.bg200, 6.dp.toPx(), pts.last())
    drawCircle(color, 4.dp.toPx(), pts.last())
}

@Composable
internal fun MuscleLoadCard(data: TodayWidgetsData, onClick: (() -> Unit)?) {
    val snap = data.extras.muscle
    val top = snap?.mostWorked?.firstOrNull()
    val context = LocalContext.current
    val sex = remember { BodySex.fromProfileSex(ProfileStore.from(context).sex) }
    // Until there are four weeks to compare with, "1.9×" of usual has no usual behind it; the name alone is honest.
    val ratio = top?.takeIf { snap?.isLearningRange == false && it.ratioVsUsual > 0 }?.ratioVsUsual
    val high = top?.band == MuscleLoadEngine.MuscleBand.entries.last()
    TallWidgetCard(
        accent = Ridge.effort,
        value = ratio?.let { String.format(Locale.getDefault(), "%.1f×", it) } ?: top?.displayName ?: DASH,
        label = if (top == null) stringResource(R.string.ws_no_load) else if (ratio != null) top.displayName else stringResource(R.string.widget_muscle_load),
        valueColor = if (high && ratio != null) Ridge.stateDepleted else Ridge.ink,
        onClick = onClick,
    ) {
        BoxWithConstraints(Modifier.matchParentSize()) {
            // The figures' arms may overlap a little; the name on the left may not be covered.
            val each = ((maxWidth - 52.dp) / 2 + 9.dp).coerceIn(36.dp, 68.dp)
            Row(Modifier.align(Alignment.BottomEnd).fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy((-18).dp)) {
                for (side in BodySide.entries) {
                    MuscleFigure(sex, side, snap?.muscles.orEmpty(), onSelectMuscle = {}, modifier = Modifier.fillMaxHeight().width(each))
                }
            }
        }
        // The figure picks out a muscle on its own page; here a tap anywhere opens that page.
        if (onClick != null) Box(Modifier.matchParentSize().clickable(onClick = onClick).clearAndSetSemantics { })
    }
}

/** Caffeine still active at [ts], by the same decay the Caffeine card uses. */
internal fun caffeineActiveAt(intakes: List<CaffeineIntake>, ts: Long): Double =
    CaffeineActiveEstimate.compute(intakes, ts, activeThreshold = 0.0).totalRemainingMg ?: 0.0

@Composable
internal fun CaffeineCurveCard(data: TodayWidgetsData, onClick: (() -> Unit)?) {
    val steps = 60
    val from = data.wakeTs
    val span = (data.bedTs - from).coerceAtLeast(3600L)
    val curve = remember(data.caffeineIntakes, from, span) {
        (0..steps).map { i -> caffeineActiveAt(data.caffeineIntakes, from + span * i / steps) }
    }
    val atBed = curve.last().roundToInt()
    TallWidgetCard(
        accent = Ridge.charge,
        value = data.caffeineActiveMg.toString(),
        label = stringResource(R.string.ws_mg_active),
        description = stringResource(R.string.ws_curve_a11y, data.caffeineActiveMg, atBed),
        corner = RidgeIcons.coffee,
        onClick = onClick,
    ) {
        val nowF = ((data.nowTs - from).toFloat() / span).coerceIn(0f, 1f)
        val nowMg = caffeineActiveAt(data.caffeineIntakes, data.nowTs)
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Canvas(Modifier.weight(1f).height(62.dp)) {
                val pad = 6.dp.toPx()
                val top = maxOf(curve.max(), nowMg, 1.0) * 1.05
                fun p(f: Float, v: Double) = Offset(size.width * f, (pad + (size.height - pad) * (1 - v / top)).toFloat())
                val pts = curve.mapIndexed { i, v -> p(i / steps.toFloat(), v) }
                val area = Path().apply { moveTo(0f, size.height); pts.forEach { lineTo(it.x, it.y) }; lineTo(size.width, size.height); close() }
                drawPath(area, Ridge.charge.copy(alpha = 0.18f))
                val here = p(nowF, nowMg)
                val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                fun line(l: List<Offset>, effect: PathEffect?, alpha: Float) {
                    if (l.size < 2) return
                    drawPath(
                        Path().apply { moveTo(l[0].x, l[0].y); l.drop(1).forEach { lineTo(it.x, it.y) } },
                        Ridge.charge.copy(alpha = alpha), style = Stroke(2.5.dp.toPx(), join = StrokeJoin.Round, pathEffect = effect),
                    )
                }
                line(pts.filter { it.x < here.x } + here, null, 1f)
                line(listOf(here) + pts.filter { it.x > here.x }, dash, 0.75f)
                val dot = Offset(here.x.coerceIn(pad, size.width - pad), here.y)
                drawCircle(Ridge.bg200, 6.dp.toPx(), dot)
                drawCircle(Ridge.charge, 4.dp.toPx(), dot)
            }
            Icon(RidgeIcons.moon, contentDescription = null, tint = Ridge.rest, modifier = Modifier.size(14.dp))
        }
    }
}

/** Eaten minus burned, with a real minus sign. */
internal fun netKcal(eaten: Double?, burned: Double?): String? {
    if (eaten == null || burned == null) return null
    val net = Math.round((eaten - burned) / 10.0) * 10.0
    return (if (net < 0) "−" else if (net > 0) "+" else "") + widgetNumber(abs(net))
}

@Composable
internal fun EnergyBarsCard(data: TodayWidgetsData, onClick: (() -> Unit)?) {
    val eaten = data.eatenKcal
    val burned = data.caloriesBurned
    val description = listOf(R.string.ws_eaten to eaten, R.string.ws_burned to burned)
        .map { (label, v) -> stringResource(label) + " " + (v?.let { widgetNumber(it) } ?: DASH) }.joinToString(", ")
    TallWidgetCard(
        accent = Ridge.dataEnergy,
        value = netKcal(eaten, burned) ?: DASH,
        label = stringResource(R.string.ws_kcal_net),
        description = description,
        onClick = onClick,
    ) {
        Row(Modifier.align(Alignment.BottomEnd).fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val top = maxOf(eaten ?: 0.0, burned ?: 0.0).takeIf { it > 0 } ?: 1.0
            listOf(Triple(eaten, RidgeIcons.forkKnife, 0.45f), Triple(burned, RidgeIcons.flame, 1f)).forEach { (v, icon, alpha) ->
                Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Canvas(Modifier.weight(1f).width(18.dp)) {
                        val bh = (size.height * ((v ?: 0.0) / top).toFloat()).coerceAtLeast(4.dp.toPx())
                        drawRoundRect(Ridge.dataEnergy.copy(alpha = if (v == null) 0.15f else alpha), Offset(0f, size.height - bh), Size(size.width, bh), CornerRadius(5.dp.toPx()))
                    }
                    Icon(icon, contentDescription = null, tint = if (alpha == 1f) Ridge.dataEnergy else Ridge.inkMuted, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

// MARK: - Detox

private fun DrawScope.detoxTicks(p: DetoxProgress, color: Color, strokeWidth: Dp) {
    val stroke = strokeWidth.toPx()
    val each = 360f / p.length
    val on = each - (each * 0.28f).coerceIn(1.4f, 5f)
    val arc = Size(size.width - stroke, size.height - stroke)
    for (i in 0 until p.length) {
        drawArc(
            if (i < p.done) color else TRACK.copy(alpha = 0.16f), -90f + i * each, on, false, Offset(stroke / 2, stroke / 2), arc,
            style = Stroke(stroke),
        )
    }
}

@Composable
private fun detoxUnit(p: DetoxProgress): String = stringResource(
    when (p.left) { 0 -> R.string.wd_done; 1 -> R.string.wd_day_left; else -> R.string.wd_days_left },
)

@Composable
internal fun DetoxWidgetCard(placement: TodayWidgetPlacement, data: TodayWidgetsData, onClick: (() -> Unit)?) {
    val kind = placement.detoxKind()
    val p = data.detoxProgress(placement)
    val number = if (p.complete) "✓" else p.left.toString()
    val title = stringResource(kind.titleRes)
    if (placement.size == TodayWidgetSize.TALL_1X2) {
        Column(
            Modifier.widgetCard(kind.accent, onClick).height(WIDGET_TALL_HEIGHT).padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) { detoxTicks(p, kind.accent, 9.dp) }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(number, style = RidgeType.titleLg.copy(fontSize = 26.sp, lineHeight = 28.sp), color = Ridge.ink, maxLines = 1)
                    Text(detoxUnit(p), style = RidgeType.tab.copy(fontSize = 10.sp, lineHeight = 12.sp), color = Ridge.inkMuted, maxLines = 1)
                }
            }
            Text(title, style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold), color = Ridge.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        return
    }
    Row(
        Modifier.widgetCard(kind.accent, onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Box(Modifier.size(146.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) { detoxTicks(p, kind.accent, 12.dp) }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(number, style = RidgeType.titleLg.copy(fontSize = 50.sp, lineHeight = 54.sp), color = Ridge.ink, maxLines = 1)
                Text(detoxUnit(p), style = RidgeType.bodySm, color = Ridge.inkMuted, maxLines = 1)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WidgetDisc(kind.icon, kind.accent, 48.dp, 22.dp)
            Text(title, style = RidgeType.titleSm, color = Ridge.ink)
            val detoxEndLabel = p.end.format(detoxEndDateFormatter())
            Text(
                if (p.complete) stringResource(R.string.wd_length_done, p.length)
                else stringResource(R.string.wd_ends, detoxEndLabel),
                style = RidgeType.bodySm, color = Ridge.inkMuted,
            )
        }
    }
}

// MARK: - Get younger

/** The body-age goal: the figure now, how far along it is, and what is moving it most. */
@Composable
internal fun GetYoungerCard(data: TodayWidgetsData, onClick: (() -> Unit)?) {
    val goal = data.bodyAgeGoal
    val age = goal?.value ?: data.bodyAge
    Column(Modifier.widgetCard(Ridge.brand, onClick).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        WideHeader(RidgeIcons.leaf, stringResource(R.string.widget_get_younger), Ridge.brand) {
            if (goal != null) {
                Text(stringResource(R.string.ws_weeks_left, (goal.daysLeft + 6) / 7), style = RidgeType.bodySm, color = Ridge.inkMuted, maxLines = 1)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(age?.let { widgetNumber(it, 1) } ?: DASH, style = RidgeType.titleLg.copy(fontSize = 34.sp, lineHeight = 38.sp), color = Ridge.ink, modifier = Modifier.alignByBaseline())
            Text(stringResource(R.string.ws_body_age), style = RidgeType.bodySm, color = Ridge.inkMuted, modifier = Modifier.alignByBaseline().weight(1f))
            if (goal != null) Text(goal.status.label, style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold), color = Ridge.brand, modifier = Modifier.alignByBaseline())
        }
        if (goal == null) {
            Text(stringResource(R.string.ws_no_body_age_goal), style = RidgeType.bodySm, color = Ridge.inkMuted)
        } else {
            Canvas(Modifier.fillMaxWidth().height(14.dp)) {
                val inset = 2.dp.toPx()
                val h = size.height - inset * 2
                val r = CornerRadius(h / 2, h / 2)
                drawRoundRect(TRACK.copy(alpha = 0.12f), Offset(0f, inset), Size(size.width, h), r)
                if (goal.progressFraction > 0f) {
                    val w = (size.width * goal.progressFraction.coerceAtMost(1f)).coerceAtLeast(h)
                    drawRoundRect(Brush.horizontalGradient(listOf(Ridge.brand.copy(alpha = 0.5f), Ridge.brand), 0f, w), Offset(0f, inset), Size(w, h), r)
                }
                val x = size.width * goal.paceFraction.coerceIn(0.01f, 0.99f)
                drawLine(Ridge.ink.copy(alpha = 0.75f), Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
            }
        }
        data.bodyAgeDrivers.take(3).forEach { d ->
            val good = d.years < 0
            val c = if (good) Ridge.brand else Ridge.stateLow
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(driverLabel(d.key), style = RidgeType.bodySm, color = Ridge.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(110.dp))
                Canvas(Modifier.weight(1f).height(6.dp)) {
                    val r = CornerRadius(size.height / 2)
                    drawRoundRect(TRACK.copy(alpha = 0.12f), cornerRadius = r)
                    val w = size.width / 2 * (abs(d.years) / 3.0).toFloat().coerceIn(0.03f, 1f)
                    drawRoundRect(c, Offset(if (good) size.width / 2 - w else size.width / 2, 0f), Size(w, size.height), r)
                }
                Text(
                    (if (good) "−" else "+") + widgetNumber(abs(d.years), 1), style = RidgeType.bodySm.copy(fontWeight = FontWeight.Bold), color = c,
                    maxLines = 1,
                )
            }
        }
    }
}

/** When the waking day runs from and to, for the burn-up and the caffeine curve. */
internal fun wakingWindow(today: LocalDate, wokeTs: Long?, bedMin: Int?, fallbackBedMin: Int, zone: ZoneId): Pair<Long, Long> {
    val dayStart = today.atStartOfDay(zone)
    val wake = wokeTs?.takeIf { Instant.ofEpochSecond(it).atZone(zone).toLocalDate() == today } ?: dayStart.withHour(7).toEpochSecond()
    val bed = bedMin ?: fallbackBedMin
    // A bedtime in the small hours belongs to the night after today.
    val bedDay = if (bed < 12 * 60) today.plusDays(1) else today
    val bedTs = bedDay.atTime(bed / 60 % 24, bed % 60).atZone(zone).toEpochSecond()
    return wake to if (bedTs > wake + 3600) bedTs else wake + 16 * 3600L
}

private fun detoxEndDateFormatter(): DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
