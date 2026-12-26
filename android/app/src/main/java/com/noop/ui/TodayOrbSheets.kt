package com.noop.ui

import com.noop.R
import androidx.compose.ui.res.stringResource
import com.noop.analytics.SleepDebtCharge
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.noop.metrics.MetricId
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import com.noop.ui.haptic.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.analytics.StrainScorer
import com.noop.data.DailyMetric
import com.noop.data.WorkoutRow
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import com.noop.ui.ridge.RidgeEyebrow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// MARK: - Today 2.0 Orb Slide-Up Bottom Sheets (R2-S2-04, R2-S2-05, D2-03, Today2.dc.html)

internal enum class TodayOrbSheetKind { CHARGE, EFFORT, REST }

/** Target Effort band on the 0–100 axis: center target plus a ±3-point band (clamped 0..100). */
internal data class EffortTargetBand(
    val target: Int,
    val low: Int,
    val high: Int,
)

/**
 * Derive today's Effort target band from Charge using the existing v10 [ReadinessScore.effortTarget]
 * (no formula changes; returns null when Charge is absent).
 */
internal fun effortTargetBandForCharge(charge: Double?): EffortTargetBand? {
    val c = charge ?: return null
    val center = ReadinessScore.effortTarget(c)?.coerceIn(0, 100) ?: return null
    val lo = (center - 3).coerceAtLeast(0)
    val hi = (center + 3).coerceAtMost(100)
    return EffortTargetBand(target = center, low = lo, high = hi)
}

/** Standard 5-zone HR bpm range labels from max HR (50–60%, 60–70%, 70–80%, 80–90%, 90%+). */
internal fun hrZoneRangeLabels(maxHr: Double): List<String> {
    val z1Lo = (maxHr * 0.50).roundToInt()
    val z1Hi = (maxHr * 0.60).roundToInt() - 1
    val z2Lo = z1Hi + 1
    val z2Hi = (maxHr * 0.70).roundToInt() - 1
    val z3Lo = z2Hi + 1
    val z3Hi = (maxHr * 0.80).roundToInt() - 1
    val z4Lo = z3Hi + 1
    val z4Hi = (maxHr * 0.90).roundToInt() - 1
    val z5Lo = z4Hi + 1
    return listOf(
        "$z1Lo–$z1Hi bpm",
        "$z2Lo–$z2Hi bpm",
        "$z3Lo–$z3Hi bpm",
        "$z4Lo–$z4Hi bpm",
        "$z5Lo+ bpm",
    )
}

internal fun formatMinutesShort(minutes: Double): String {
    val m = minutes.roundToInt().coerceAtLeast(0)
    return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
}

private data class OrbSummaryTile(
    val label: String,
    val value: String,
    val unit: String,
    val sub: String,
    val subColor: Color,
)

private data class OrbTrendRow(
    val title: String,
    val value: String,
    val unit: String,
    val status: String,
    val statusColor: Color,
    val accent: Color,
    val points: List<Double>,
    val bands: List<ClosedFloatingPointRange<Double>?>,
    val onClick: () -> Unit,
)

// MARK: - Reusable Orb Bottom Sheet container (D2-03: 28 dp top corners, 88% max height, drag handle)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RidgeOrbBottomSheet(
    eyebrow: String?,
    title: String?,
    topTint: Color,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = shape,
        containerColor = Color.Transparent,
        scrimColor = Ridge.sheetScrim,
        dragHandle = null,
        tonalElevation = 0.dp,
        windowInsets = WindowInsets(0, 0, 0, 0),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .orbMaxHeightFraction(0.88f)
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        0f to topTint,
                        0.42f to Ridge.sheetBottom,
                        1f to Ridge.sheetBottom,
                    ),
                )
                .border(1.dp, Color(235, 245, 252).copy(alpha = 0.20f), shape)
                .navigationBarsPadding(),
        ) {
            // Only the drag handle stays put. The title scrolls with the content: a fixed title put the scrolling
            // area's clip just under it, which cut the top off the hero orb's glow.
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 40.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Ridge.sheetHandle),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Both null for a sheet whose content brings its own header.
                if (eyebrow != null && title != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        RidgeEyebrow(eyebrow)
                        Text(title, style = RidgeType.titleLg, color = Ridge.ink)
                    }
                }
                content()
            }
        }
    }
}

private fun Modifier.orbMaxHeightFraction(fraction: Float): Modifier = layout { measurable, constraints ->
    val cap = if (constraints.hasBoundedHeight) (constraints.maxHeight * fraction).toInt() else constraints.maxHeight
    val placeable = measurable.measure(constraints.copy(maxHeight = cap.coerceAtLeast(constraints.minHeight)))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

// MARK: - Top-level router for Charge / Effort / Rest orb sheets

@Composable
internal fun TodayOrbSheetHost(
    kind: TodayOrbSheetKind,
    dateEyebrow: String,
    displayMetric: DailyMetric?,
    carriedDay: DailyMetric?,
    days: List<DailyMetric>,
    effortForDay: Double?,
    effortScale: EffortScale,
    restScore: Double?,
    sleepNeedMin: Double?,
    todayZoneMinutes: List<Double>,
    todayWorkouts: List<WorkoutRow>,
    maxHrBpm: Double,
    onDismiss: () -> Unit,
    onOpenScoringGuide: (ScoreSection) -> Unit,
    onOpenMetric: (String) -> Unit,
    onOpenSleep: () -> Unit,
    onOpenWorkouts: () -> Unit,
    onOpenVitals: () -> Unit,
) {
    when (kind) {
        TodayOrbSheetKind.CHARGE -> ChargeOrbSheet(
            dateEyebrow = dateEyebrow,
            displayMetric = displayMetric,
            carriedDay = carriedDay,
            days = days,
            restScore = restScore,
            onDismiss = onDismiss,
            onOpenScoringGuide = { onDismiss(); onOpenScoringGuide(ScoreSection.CHARGE) },
            onOpenInsights = { onDismiss(); onOpenMetric(HERO_CHARGE_METRIC_KEY) },
            onOpenVitals = { onDismiss(); onOpenVitals() },
        )
        TodayOrbSheetKind.EFFORT -> EffortOrbSheet(
            dateEyebrow = dateEyebrow,
            charge = displayMetric?.recovery ?: carriedDay?.recovery,
            effortForDay = effortForDay,
            effortScale = effortScale,
            days = days,
            zoneMinutes = todayZoneMinutes,
            workouts = todayWorkouts,
            maxHrBpm = maxHrBpm,
            onDismiss = onDismiss,
            onOpenScoringGuide = { onDismiss(); onOpenScoringGuide(ScoreSection.EFFORT) },
            onOpenInsights = { onDismiss(); onOpenMetric(HERO_EFFORT_METRIC_KEY) },
            onOpenWorkouts = { onDismiss(); onOpenWorkouts() },
        )
        TodayOrbSheetKind.REST -> RestOrbSheet(
            dateEyebrow = dateEyebrow,
            displayMetric = displayMetric,
            carriedDay = carriedDay,
            days = days,
            restScore = restScore,
            sleepNeedMin = sleepNeedMin,
            onDismiss = onDismiss,
            onOpenScoringGuide = { onDismiss(); onOpenScoringGuide(ScoreSection.REST) },
            onOpenSleep = { onDismiss(); onOpenSleep() },
        )
    }
}

// MARK: - Charge orb sheet

@Composable
private fun ChargeOrbSheet(
    dateEyebrow: String,
    displayMetric: DailyMetric?,
    carriedDay: DailyMetric?,
    days: List<DailyMetric>,
    restScore: Double?,
    onDismiss: () -> Unit,
    onOpenScoringGuide: () -> Unit,
    onOpenInsights: () -> Unit,
    onOpenVitals: () -> Unit,
) {
    val row = displayMetric?.takeIf { it.recovery != null } ?: carriedDay ?: displayMetric
    val charge = row?.recovery
    val chargeInt = charge?.roundToInt()
    val bandLabel = when {
        chargeInt == null -> "No data"
        chargeInt < 20 -> "Depleted"
        chargeInt < 40 -> "Low"
        chargeInt < 60 -> "Steady"
        chargeInt < 80 -> "Strong"
        else -> "Peak"
    }
    val lead = when {
        chargeInt == null -> "Wear your strap overnight to build your Charge score."
        chargeInt < 40 -> "Lower recovery today. Keep Effort light and focus on rest."
        chargeInt < 60 -> "Steady recovery. Moderate effort fits well today."
        else -> "Well recovered and ready to take on load today."
    }

    val last30 = days.takeLast(30)
    val hrvRows = last30.filter { it.avgHrv != null }
    val rhrRows = last30.filter { it.restingHr != null }
    val respRows = last30.filter { it.respRateBpm != null }
    val tempRows = last30.filter { it.skinTempDevC != null }
    val hrvSeries = hrvRows.mapNotNull { it.avgHrv }
    val rhrSeries = rhrRows.mapNotNull { it.restingHr?.toDouble() }
    val respSeries = respRows.mapNotNull { it.respRateBpm }
    val tempSeries = tempRows.mapNotNull { it.skinTempDevC }

    // Each night's own range, the Insights charts' rule; the words and figures read the latest.
    val hrvBands = remember(days) { rollingNormalRanges(days, MetricId.HRV, hrvRows) }
    val rhrBands = remember(days) { rollingNormalRanges(days, MetricId.RESTING_HR, rhrRows) }
    val respBands = remember(days) { rollingNormalRanges(days, MetricId.RESP_RATE, respRows) }
    val tempBands = remember(days) { rollingNormalRanges(days, MetricId.SKIN_TEMP_DEV, tempRows) }
    val hrvRange = hrvBands.lastOrNull()?.let { it.start to it.endInclusive }
    val rhrRange = rhrBands.lastOrNull()?.let { it.start to it.endInclusive }
    val respRange = respBands.lastOrNull()?.let { it.start to it.endInclusive }
    val tempRange = tempBands.lastOrNull()?.let { it.start to it.endInclusive }

    val hrvNow = row?.avgHrv
    val rhrNow = row?.restingHr
    val respNow = row?.respRateBpm
    val tempNow = row?.skinTempDevC

    // HRV and resting HR have their own trend rows below, so these two read the sleep side of Charge (owner).
    val context = LocalContext.current
    val sleepCharge by produceState<SleepDebtCharge.Parts?>(null, days, row?.day) {
        value = row?.day?.let { loadSleepCharge(context, it) }
    }
    val tiles = listOf(
        OrbSummaryTile(
            label = stringResource(R.string.charge_tile_sleep_quality),
            value = restScore?.roundToInt()?.toString() ?: "—",
            unit = if (restScore != null) "%" else "",
            sub = row?.totalSleepMin?.let { stringResource(R.string.charge_tile_asleep, formatMinutesShort(it)) } ?: stringResource(R.string.charge_tile_no_sleep),
            subColor = Ridge.inkMuted,
        ),
        OrbSummaryTile(
            label = stringResource(R.string.charge_tile_sleep_debt),
            value = sleepCharge?.let { formatMinutesShort(it.debtMin) } ?: "—",
            unit = "",
            sub = sleepCharge?.let { stringResource(R.string.charge_tile_of_need, it.sleepPct.roundToInt()) } ?: stringResource(R.string.charge_tile_not_scored),
            subColor = if ((sleepCharge?.debtMin ?: 0.0) >= 60.0) Ridge.stateLow else Ridge.inkMuted,
        ),
    )

    val trends = buildList {
        add(
            OrbTrendRow(
                title = "HRV",
                value = hrvNow?.roundToInt()?.toString() ?: "—",
                unit = if (hrvNow != null) "ms" else "",
                status = rangeStatusLabel(hrvNow, hrvRange),
                statusColor = statusColorFor(hrvNow, hrvRange, higherBetter = true),
                accent = Ridge.dataHrv,
                points = hrvSeries,
                bands = hrvBands,
                onClick = onOpenVitals,
            ),
        )
        add(
            OrbTrendRow(
                title = "Resting heart rate",
                value = rhrNow?.toString() ?: "—",
                unit = if (rhrNow != null) "bpm" else "",
                status = rangeStatusLabel(rhrNow?.toDouble(), rhrRange),
                statusColor = statusColorFor(rhrNow?.toDouble(), rhrRange, higherBetter = false),
                accent = Ridge.dataHeart,
                points = rhrSeries,
                bands = rhrBands,
                onClick = onOpenVitals,
            ),
        )
        add(
            OrbTrendRow(
                title = "Breathing rate",
                value = respNow?.let { String.format(Locale.getDefault(), "%.1f", it) } ?: "—",
                unit = if (respNow != null) "rpm" else "",
                status = rangeStatusLabel(respNow, respRange),
                statusColor = statusColorFor(respNow, respRange, higherBetter = false),
                accent = Ridge.dataBreath,
                points = respSeries,
                bands = respBands,
                onClick = onOpenVitals,
            ),
        )
        add(
            OrbTrendRow(
                title = "Skin temperature",
                value = tempNow?.let { String.format(Locale.getDefault(), "%+.1f", it) } ?: "—",
                unit = if (tempNow != null) "°C" else "",
                status = rangeStatusLabel(tempNow, tempRange),
                statusColor = statusColorFor(tempNow, tempRange, higherBetter = false),
                accent = Ridge.dataEnergy,
                points = tempSeries,
                bands = tempBands,
                onClick = onOpenVitals,
            ),
        )
    }

    RidgeOrbBottomSheet(
        eyebrow = dateEyebrow,
        title = "Charge",
        topTint = RidgeShade.c3A3017,
        onDismiss = onDismiss,
    ) {
        OrbHeroSummaryRow(
            liquid = RidgeLiquid.CHARGE,
            fraction = (charge ?: 0.0) / 100.0,
            display = chargeInt?.toString().orEmpty(),
            chipLabel = bandLabel,
            chipColor = Ridge.charge,
            lead = lead,
        )
        OrbSummaryTilesRow(tiles)
        OrbTrendsSection(trends)
        OrbAboutSection(
            eyebrow = "About Charge",
            body = "How ready your body is for effort today, from last night's HRV, resting heart rate, breathing, skin temperature and sleep, each against your own 30-day normal.",
            onOpenGuide = onOpenScoringGuide,
        )
        OrbSheetFooter(
            primaryLabel = "Insights",
            onDismiss = onDismiss,
            onPrimary = onOpenInsights,
        )
    }
}

// MARK: - Effort orb sheet (R2-S2-04 & R2-S2-05)

@Composable
private fun EffortOrbSheet(
    dateEyebrow: String,
    charge: Double?,
    effortForDay: Double?,
    effortScale: EffortScale,
    days: List<DailyMetric>,
    zoneMinutes: List<Double>,
    workouts: List<WorkoutRow>,
    maxHrBpm: Double,
    onDismiss: () -> Unit,
    onOpenScoringGuide: () -> Unit,
    onOpenInsights: () -> Unit,
    onOpenWorkouts: () -> Unit,
) {
    val effort100 = effortForDay?.coerceIn(0.0, 100.0)
    val effortInt = effort100?.roundToInt()
    val effortDisplay = effort100?.let {
        if (effortScale == EffortScale.WHOOP) {
            String.format(Locale.getDefault(), "%.1f", UnitFormatter.effortValue(it, effortScale))
        } else {
            it.roundToInt().toString()
        }
    }.orEmpty()
    val targetBand = effortTargetBandForCharge(charge)
    val chipLabel = when {
        effortInt == null -> "No data"
        effortInt < 30 -> "Light day"
        effortInt < 60 -> "Moderate day"
        else -> "High load"
    }
    val lead = when {
        effortInt == null -> "Effort builds as your strap records heart rate through the day."
        targetBand != null && effortInt < targetBand.low ->
            "Inside today's target. ${targetBand.target - effortInt} points under your target of ${targetBand.target}."
        targetBand != null && effortInt <= targetBand.high ->
            "Right in today's target range (${targetBand.low}–${targetBand.high})."
        targetBand != null ->
            "${effortInt - targetBand.target} points above today's target of ${targetBand.target}."
        else -> "Effort tracks the cardiovascular load your heart carried today."
    }

    val last7Avg = days.takeLast(7).mapNotNull { it.strain }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
    val zones5 = List(5) { idx -> zoneMinutes.getOrElse(idx) { 0.0 }.coerceAtLeast(0.0) }
    val z45Min = (zones5[3] + zones5[4]).roundToInt()
    val totalZoneMin = zones5.sum().roundToInt()

    val tiles = listOf(
        OrbSummaryTile(
            label = "Effort now",
            value = effortInt?.toString() ?: "—",
            unit = if (effortInt != null) "/ 100" else "",
            sub = last7Avg?.let { "7-day avg $it" } ?: "No 7-day average yet",
            subColor = Ridge.inkMuted,
        ),
        OrbSummaryTile(
            label = "Zones 4–5",
            value = "${z45Min}m",
            unit = "today",
            sub = if (z45Min == 0 && (charge ?: 50.0) < 40.0) "None needed today" else "High-intensity time",
            subColor = if (z45Min == 0 && (charge ?: 50.0) < 40.0) Ridge.brand else Ridge.inkMuted,
        ),
    )

    RidgeOrbBottomSheet(
        eyebrow = dateEyebrow,
        title = "Effort",
        topTint = RidgeShade.c16284A,
        onDismiss = onDismiss,
    ) {
        OrbHeroSummaryRow(
            liquid = RidgeLiquid.EFFORT,
            fraction = (effort100 ?: 0.0) / 100.0,
            display = effortDisplay,
            chipLabel = chipLabel,
            chipColor = Ridge.effort,
            lead = lead,
        )
        OrbSummaryTilesRow(tiles)

        // R2-S2-05: Today's target bar (uniform 0–25–50–75–100 with target band & thin current marker)
        EffortTargetBarCard(
            currentEffort = effortInt ?: 0,
            hasEffort = effortInt != null,
            band = targetBand,
        )

        // R2-S2-05: Heart-rate zones today (Z1–Z5 bar + rows in Ridge.hrZone(1..5) + Z4+Z5 summary)
        EffortHrZonesCard(
            zoneMinutes = zones5,
            totalMinutes = totalZoneMin,
            z45Minutes = z45Min,
            maxHrBpm = maxHrBpm,
        )

        // Workouts logged card linking to Workouts
        EffortWorkoutsCard(
            workouts = workouts,
            onOpenWorkouts = onOpenWorkouts,
        )

        OrbAboutSection(
            eyebrow = "What Effort is",
            body = "Effort is the load your heart carried today, on a 0–100 scale. Time in higher heart-rate zones counts for more, so twenty minutes in Zone 4 adds more than an hour's easy walk. Your target moves with Charge.",
            onOpenGuide = onOpenScoringGuide,
        )
        OrbSheetFooter(
            primaryLabel = "Insights",
            onDismiss = onDismiss,
            onPrimary = onOpenInsights,
        )
    }
}

/** R2-S2-05: Uniform 0–25–50–75–100 Effort target bar with light-blue target band and thin current marker. */
@Composable
internal fun EffortTargetBarCard(
    currentEffort: Int,
    hasEffort: Boolean,
    band: EffortTargetBand?,
) {
    val clampedNow = currentEffort.coerceIn(0, 100)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Ridge.bg000.copy(alpha = 0.50f))
            .border(1.dp, Ridge.effort.copy(alpha = 0.30f), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            RidgeEyebrow("Today's target")
            Text(
                text = band?.let { "${it.target} · range ${it.low}–${it.high}" } ?: "Needs Charge",
                style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                color = RidgeShade.c9CC4DE,
            )
        }

        // Uniform 0–100 bar
        val barDesc = buildString {
            append("Effort $clampedNow of 100")
            if (band != null) append(", target range ${band.low} to ${band.high}")
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .semantics { contentDescription = barDesc },
        ) {
            val h = size.height
            val w = size.width
            val r = CornerRadius(h / 2f, h / 2f)
            // Track
            drawRoundRect(
                color = Color(190, 220, 235).copy(alpha = 0.12f),
                cornerRadius = r,
            )
            // Current Effort fill (opacity 0.78 per board / spec)
            if (hasEffort && clampedNow > 0) {
                val fillW = (w * (clampedNow / 100f)).coerceAtLeast(h)
                drawRoundRect(
                    color = Ridge.effort.copy(alpha = 0.78f),
                    size = Size(fillW, h),
                    cornerRadius = r,
                )
            }
            // Light-blue target range band
            if (band != null) {
                val x0 = w * (band.low / 100f)
                val x1 = w * (band.high / 100f)
                val bw = (x1 - x0).coerceAtLeast(4.dp.toPx())
                val br = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                drawRoundRect(
                    color = Ridge.dataHydration.copy(alpha = 0.26f),
                    topLeft = Offset(x0, 0f),
                    size = Size(bw, h),
                    cornerRadius = br,
                )
                drawRoundRect(
                    color = Ridge.dataHydration.copy(alpha = 0.55f),
                    topLeft = Offset(x0, 0f),
                    size = Size(bw, h),
                    cornerRadius = br,
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            // Thin current marker (2 dp)
            if (hasEffort) {
                val mx = (w * (clampedNow / 100f)).coerceIn(1.dp.toPx(), w - 1.dp.toPx())
                val markerW = 2.dp.toPx()
                drawRoundRect(
                    color = Ridge.ink.copy(alpha = 0.80f),
                    topLeft = Offset(mx - markerW / 2f, 0f),
                    size = Size(markerW, h),
                    cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                )
            }
        }

        // Uniform 0 – 25 – 50 – 75 – 100 ticks
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            listOf("0", "25", "50", "75", "100").forEach { tick ->
                Text(tick, style = RidgeType.tab, color = Ridge.inkSubtle)
            }
        }

        // Legend
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    Modifier
                        .size(width = 2.dp, height = 12.dp)
                        .background(Ridge.ink.copy(alpha = 0.80f), RoundedCornerShape(1.dp)),
                )
                Text(
                    text = if (hasEffort) "Now $clampedNow" else "Now —",
                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                    color = Ridge.inkMuted,
                )
            }
            if (band != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        Modifier
                            .size(width = 12.dp, height = 10.dp)
                            .background(Ridge.dataHydration.copy(alpha = 0.26f), RoundedCornerShape(3.dp))
                            .border(1.dp, Ridge.dataHydration.copy(alpha = 0.55f), RoundedCornerShape(3.dp)),
                    )
                    Text(
                        text = "Target range ${band.low}–${band.high}",
                        style = RidgeType.bodySm.copy(fontSize = 12.sp),
                        color = Ridge.inkMuted,
                    )
                }
            }
        }

        if (band != null && hasEffort) {
            val guidance = when {
                clampedNow < band.low ->
                    "${band.target - clampedNow} points under today's target of ${band.target}. An easy walk or mobility keeps you near it."
                clampedNow <= band.high ->
                    "Right inside today's target range of ${band.low}–${band.high}."
                else ->
                    "${clampedNow - band.target} points above today's target of ${band.target}. Extra recovery tonight will help."
            }
            Text(guidance, style = RidgeType.bodySm, color = Ridge.inkMuted)
        }
    }
}

/** R2-S2-05: Heart-rate zones Z1–Z5 stacked bar + per-zone rows in [Ridge.hrZone] + Z4+Z5 summary. */
@Composable
internal fun EffortHrZonesCard(
    zoneMinutes: List<Double>,
    totalMinutes: Int,
    z45Minutes: Int,
    maxHrBpm: Double,
) {
    val ranges = hrZoneRangeLabels(maxHrBpm)
    val totalPos = zoneMinutes.sum().coerceAtLeast(0.0)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Ridge.bg000.copy(alpha = 0.50f))
            .border(1.dp, Ridge.glassStroke, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            RidgeEyebrow("Heart-rate zones today")
            Text(
                text = "${totalMinutes}m in zones",
                style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                color = Ridge.ink,
            )
        }

        // Stacked Z1–Z5 bar (opacity 0.78 per board)
        if (totalPos > 0.0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(RoundedCornerShape(6.dp)),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                zoneMinutes.forEachIndexed { idx, mins ->
                    if (mins > 0.0) {
                        Box(
                            modifier = Modifier
                                .weight(mins.toFloat())
                                .fillMaxHeight()
                                .background(Ridge.hrZone(idx + 1).copy(alpha = 0.78f)),
                        )
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(190, 220, 235).copy(alpha = 0.12f)),
            )
        }

        // Zone 1 .. Zone 5 rows
        for (i in 0 until 5) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Ridge.hrZone(i + 1).copy(alpha = 0.78f)),
                )
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        "Zone ${i + 1}",
                        style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
                        color = Ridge.ink,
                    )
                    Text(
                        ranges[i],
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp),
                        color = Ridge.inkMuted,
                    )
                }
                Text(
                    formatMinutesShort(zoneMinutes.getOrElse(i) { 0.0 }),
                    style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
                    color = Ridge.ink,
                )
            }
        }

        // Zones 4 and 5 summary row
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Ridge.glassStroke),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Zones 4 and 5",
                style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
                color = Ridge.ink,
            )
            Text(
                "${z45Minutes}m",
                style = RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 22.sp),
                color = Ridge.stateLow,
            )
        }
    }
}

@Composable
private fun EffortWorkoutsCard(
    workouts: List<WorkoutRow>,
    onOpenWorkouts: () -> Unit,
) {
    val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Ridge.bg000.copy(alpha = 0.50f))
            .border(1.dp, Ridge.glassStroke, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RidgeEyebrow("Workouts logged · ${workouts.size}")
            Text(
                text = "All workouts",
                style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                color = Ridge.brand,
                modifier = Modifier
                    .clickable(role = Role.Button, onClick = onOpenWorkouts)
                    .padding(vertical = 4.dp, horizontal = 2.dp),
            )
        }
        if (workouts.isEmpty()) {
            Text(
                "No workouts logged yet today.",
                style = RidgeType.bodySm,
                color = Ridge.inkMuted,
                modifier = Modifier.padding(vertical = 10.dp),
            )
        } else {
            workouts.forEach { w ->
                Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
                val startStr = Instant.ofEpochSecond(w.startTs)
                    .atZone(ZoneId.systemDefault())
                    .format(timeFmt)
                val durMin = ((w.endTs - w.startTs) / 60L).coerceAtLeast(1L)
                val meta = buildList {
                    add(startStr)
                    add("${durMin}m")
                    w.avgHr?.let { add("avg $it bpm") }
                }.joinToString(" · ")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClick = onOpenWorkouts)
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Ridge.effort.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.DirectionsRun,
                            contentDescription = null,
                            tint = Ridge.effort,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            w.sport.ifBlank { "Workout" },
                            style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
                            color = Ridge.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            meta,
                            style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp),
                            color = Ridge.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    w.strain?.let { st ->
                        Text(
                            st.roundToInt().toString(),
                            style = RidgeType.titleSm.copy(fontSize = 16.sp, lineHeight = 20.sp),
                            color = Ridge.effort,
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = Ridge.inkSubtle,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

// MARK: - Rest orb sheet

/**
 * The night the Rest sheet reports: the day on show once it has sleep, else the night Charge carries over, so that
 * before today's sleep is scored the two sheets give the same figures.
 */
internal fun restSheetNight(displayMetric: DailyMetric?, carriedDay: DailyMetric?): DailyMetric? =
    displayMetric?.takeIf { it.totalSleepMin != null } ?: carriedDay ?: displayMetric

@Composable
private fun RestOrbSheet(
    dateEyebrow: String,
    displayMetric: DailyMetric?,
    carriedDay: DailyMetric?,
    days: List<DailyMetric>,
    restScore: Double?,
    sleepNeedMin: Double?,
    onDismiss: () -> Unit,
    onOpenScoringGuide: () -> Unit,
    onOpenSleep: () -> Unit,
) {
    val restInt = restScore?.roundToInt()
    val row = restSheetNight(displayMetric, carriedDay)
    val asleepMin = row?.totalSleepMin
    val needMin = sleepNeedMin
    // The debt Charge was scored with (the running debt, as on the Charge sheet and the Sleep page), so the two sheets
    // agree; one night's shortfall only for a day scored before that figure was stored, or imported.
    val context = LocalContext.current
    val sleepCharge by produceState<SleepDebtCharge.Parts?>(null, days, row?.day) {
        value = row?.day?.let { loadSleepCharge(context, it) }
    }
    val debtMin = sleepCharge?.debtMin
        ?: if (asleepMin != null && needMin != null) (needMin - asleepMin).coerceAtLeast(0.0) else null

    val chipLabel = when {
        restInt == null -> "No data"
        restInt >= 85 -> "Well rested"
        restInt >= 70 -> "Solid night"
        else -> "Short night"
    }
    val lead = when {
        asleepMin != null && needMin != null -> {
            val asleepH = String.format(Locale.getDefault(), "%.1fh", asleepMin / 60.0)
            val needH = String.format(Locale.getDefault(), "%.1fh", needMin / 60.0)
            if (debtMin != null && debtMin > 5.0) {
                "$asleepH of the $needH you needed, with ${formatMinutesShort(debtMin)} of sleep debt carried into tonight."
            } else {
                "$asleepH of the $needH you needed last night."
            }
        }
        restInt != null -> "Rest score $restInt% based on last night's tracked sleep."
        else -> "Wear your strap overnight to score Rest and sleep stages."
    }

    val tiles = listOf(
        OrbSummaryTile(
            label = "Asleep",
            value = asleepMin?.let { formatMinutesShort(it) } ?: "—",
            unit = "",
            sub = needMin?.let { "Need ${formatMinutesShort(it)}" } ?: "No sleep need yet",
            subColor = Ridge.inkMuted,
        ),
        OrbSummaryTile(
            label = "Sleep debt",
            value = debtMin?.let { formatMinutesShort(it) } ?: "—",
            unit = "",
            sub = when {
                debtMin == null -> "Learning your range"
                debtMin <= 15.0 -> "Caught up"
                else -> "Carried into tonight"
            },
            subColor = if (debtMin != null && debtMin <= 15.0) Ridge.brand else Ridge.inkMuted,
        ),
    )

    val last30 = days.takeLast(30)
    val asleepRows = last30.filter { it.totalSleepMin != null }
    val deepRows = last30.filter { it.deepMin != null }
    val remRows = last30.filter { it.remMin != null }
    val asleepSeries = asleepRows.mapNotNull { it.totalSleepMin?.div(60.0) }
    val deepSeries = deepRows.mapNotNull { it.deepMin }
    val remSeries = remRows.mapNotNull { it.remMin }
    val asleepBands = remember(days) { rollingBandsOf(days, asleepRows) { it.totalSleepMin?.div(60.0) } }
    val deepBands = remember(days) { rollingBandsOf(days, deepRows) { it.deepMin } }
    val remBands = remember(days) { rollingBandsOf(days, remRows) { it.remMin } }
    val asleepRange = asleepBands.lastOrNull()?.let { it.start to it.endInclusive }
    val deepRange = deepBands.lastOrNull()?.let { it.start to it.endInclusive }
    val remRange = remBands.lastOrNull()?.let { it.start to it.endInclusive }

    val trends = listOf(
        OrbTrendRow(
            title = "Time asleep",
            value = asleepMin?.let { formatMinutesShort(it) } ?: "—",
            unit = "",
            status = rangeStatusLabel(asleepMin?.div(60.0), asleepRange),
            statusColor = statusColorFor(asleepMin?.div(60.0), asleepRange, higherBetter = true),
            accent = Ridge.widgetSleepLight,
            points = asleepSeries,
            bands = asleepBands,
            onClick = onOpenSleep,
        ),
        OrbTrendRow(
            title = "Deep sleep",
            value = row?.deepMin?.let { formatMinutesShort(it) } ?: "—",
            unit = "",
            status = rangeStatusLabel(row?.deepMin, deepRange),
            statusColor = statusColorFor(row?.deepMin, deepRange, higherBetter = true),
            accent = Ridge.widgetSleepDeep,
            points = deepSeries,
            bands = deepBands,
            onClick = onOpenSleep,
        ),
        OrbTrendRow(
            title = "REM sleep",
            value = row?.remMin?.let { formatMinutesShort(it) } ?: "—",
            unit = "",
            status = rangeStatusLabel(row?.remMin, remRange),
            statusColor = statusColorFor(row?.remMin, remRange, higherBetter = true),
            accent = Ridge.widgetSleepRem,
            points = remSeries,
            bands = remBands,
            onClick = onOpenSleep,
        ),
    )

    RidgeOrbBottomSheet(
        eyebrow = dateEyebrow,
        title = "Rest",
        topTint = RidgeShade.c123B2F,
        onDismiss = onDismiss,
    ) {
        OrbHeroSummaryRow(
            liquid = RidgeLiquid.REST,
            fraction = (restScore ?: 0.0) / 100.0,
            display = restInt?.toString().orEmpty(),
            chipLabel = chipLabel,
            chipColor = Ridge.rest,
            lead = lead,
        )
        OrbSummaryTilesRow(tiles)
        OrbTrendsSection(trends)
        OrbAboutSection(
            eyebrow = "About Rest",
            body = "How much of the sleep you needed you got last night. Need rises after hard days and short nights, so 90% after a heavy week is worth more than 90% after a quiet one.",
            onOpenGuide = onOpenScoringGuide,
        )
        OrbSheetFooter(
            primaryLabel = "Open Sleep",
            onDismiss = onDismiss,
            onPrimary = onOpenSleep,
        )
    }
}

// MARK: - Shared Orb Sheet building blocks (all RidgeType)

@Composable
private fun OrbHeroSummaryRow(
    liquid: RidgeLiquid,
    fraction: Double,
    display: String,
    chipLabel: String,
    chipColor: Color,
    lead: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        LiquidOrb(
            fraction = fraction,
            display = display,
            liquid = liquid,
            diameter = 92.dp,
            glass = true,
            glow = true,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(Ridge.radiusPill))
                    .background(chipColor.copy(alpha = 0.14f))
                    .border(1.dp, chipColor.copy(alpha = 0.34f), RoundedCornerShape(Ridge.radiusPill))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    chipLabel,
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
                    color = chipColor,
                )
            }
            Text(
                lead,
                style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = Ridge.ink,
            )
        }
    }
}

@Composable
private fun OrbSummaryTilesRow(tiles: List<OrbSummaryTile>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tiles.forEach { t ->
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Ridge.bg000.copy(alpha = 0.50f))
                    .border(1.dp, Ridge.glassStroke, RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(t.label, style = RidgeType.bodySm.copy(fontSize = 12.sp), color = Ridge.inkMuted)
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        t.value,
                        style = RidgeType.titleSm.copy(fontSize = 22.sp, lineHeight = 26.sp),
                        color = Ridge.ink,
                        maxLines = 1,
                    )
                    if (t.unit.isNotEmpty()) {
                        Text(
                            t.unit,
                            style = RidgeType.bodySm.copy(fontSize = 12.sp),
                            color = Ridge.inkMuted,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }
                }
                Text(
                    t.sub,
                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                    color = t.subColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun OrbTrendsSection(trends: List<OrbTrendRow>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            RidgeEyebrow("Trends · 30 days")
            Text("band = your normal", style = RidgeType.bodySm.copy(fontSize = 12.sp), color = Ridge.inkSubtle)
        }
        trends.forEach { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.linearGradient(
                            0f to row.accent.copy(alpha = 0.08f),
                            1f to Ridge.bg000.copy(alpha = 0.50f),
                        ),
                    )
                    .border(1.dp, row.accent.copy(alpha = 0.25f), RoundedCornerShape(20.dp))
                    .clickable(role = Role.Button, onClick = row.onClick)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        row.title,
                        style = RidgeType.body.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
                        color = Ridge.ink,
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            row.value,
                            style = RidgeType.titleSm.copy(fontSize = 24.sp, lineHeight = 28.sp),
                            color = Ridge.ink,
                        )
                        if (row.unit.isNotEmpty()) {
                            Text(
                                row.unit,
                                style = RidgeType.bodySm,
                                color = Ridge.inkMuted,
                                modifier = Modifier.padding(bottom = 2.dp),
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(row.statusColor))
                        Text(
                            row.status,
                            style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                            color = row.statusColor,
                        )
                    }
                }
                OrbSparklineWithBand(
                    points = row.points,
                    bands = row.bands,
                    accent = row.accent,
                    // Half the card: the line starts at its middle.
                    modifier = Modifier.weight(1f).height(48.dp),
                )
            }
        }
    }
}

@Composable
private fun OrbSparklineWithBand(
    points: List<Double>,
    bands: List<ClosedFloatingPointRange<Double>?>,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (points.size < 2) return@Canvas
        val allVals = points + bands.filterNotNull().flatMap { listOf(it.start, it.endInclusive) }
        val rawMin = allVals.min()
        val rawMax = allVals.max()
        val pad = ((rawMax - rawMin) * 0.12).takeIf { it > 0.0 } ?: 1.0
        val lo = rawMin - pad
        val hi = rawMax + pad
        fun yFor(v: Double): Float = (size.height - ((v - lo) / (hi - lo)) * size.height).toFloat()

        val step = size.width / (points.size - 1).coerceAtLeast(1)
        // The normal band, following each night's range; a gap where there was not yet one.
        var from = 0
        while (from < bands.size) {
            if (bands[from] == null) {
                from++
                continue
            }
            var to = from
            while (to + 1 < bands.size && bands[to + 1] != null) to++
            val area = Path()
            area.moveTo(from * step, yFor(bands[from]!!.endInclusive))
            for (k in from + 1..to) area.lineTo(k * step, yFor(bands[k]!!.endInclusive))
            for (k in to downTo from) area.lineTo(k * step, yFor(bands[k]!!.start))
            area.close()
            drawPath(area, accent.copy(alpha = 0.18f))
            from = to + 1
        }
        val path = Path()
        points.forEachIndexed { idx, v ->
            val x = idx * step
            val y = yFor(v)
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = accent,
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        val endPt = Offset(size.width, yFor(points.last()))
        drawCircle(color = Ridge.sheetBottom, radius = 4.5.dp.toPx(), center = endPt)
        drawCircle(
            color = Ridge.ink,
            radius = 4.5.dp.toPx(),
            center = endPt,
            style = Stroke(width = 2.dp.toPx()),
        )
    }
}

@Composable
private fun OrbAboutSection(
    eyebrow: String,
    body: String,
    onOpenGuide: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Ridge.bg000.copy(alpha = 0.38f))
            .border(1.dp, Ridge.glassStroke, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RidgeEyebrow(eyebrow)
        Text(
            body,
            style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 21.sp),
            color = Ridge.inkMuted,
        )
        Row(
            modifier = Modifier
                .clickable(role = Role.Button, onClick = onOpenGuide)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                "How your numbers work",
                style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
                color = Ridge.brand,
            )
            Icon(
                Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = Ridge.brand,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun OrbSheetFooter(
    primaryLabel: String,
    onDismiss: () -> Unit,
    onPrimary: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RidgeButton(
            text = "Done",
            onClick = onDismiss,
            kind = RidgeButtonKind.Secondary,
            modifier = Modifier.weight(1f),
        )
        RidgeButton(
            text = primaryLabel,
            onClick = onPrimary,
            kind = RidgeButtonKind.Primary,
            modifier = Modifier.weight(1.4f),
        )
    }
}

// MARK: - Normal range helpers

private fun rangeStatusLabel(value: Double?, range: Pair<Double, Double>?): String {
    if (value == null) return "No data"
    if (range == null) return "Learning your range"
    return when {
        value < range.first -> "Below"
        value > range.second -> "Above"
        else -> "Normal"
    }
}

private fun statusColorFor(value: Double?, range: Pair<Double, Double>?, higherBetter: Boolean): Color {
    if (value == null || range == null) return Ridge.inkMuted
    return when {
        value < range.first -> if (higherBetter) Ridge.stateLow else Ridge.brand
        value > range.second -> if (higherBetter) Ridge.brand else Ridge.stateLow
        else -> Ridge.brand
    }
}
