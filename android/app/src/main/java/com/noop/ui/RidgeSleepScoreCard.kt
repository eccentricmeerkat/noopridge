package com.noop.ui

import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeEyebrow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.draw.rotate
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.noop.R
import com.noop.metrics.DayKey
import com.noop.metrics.MetricsV2
import com.noop.metrics.V10MetricRegistry
import com.noop.metrics.V2Change
import java.util.Locale
import kotlin.math.roundToInt

// RS-3c + RS-8-02: the Sleep page's top card (Sleep score orb + 'Why last night' breakdown).

/** The score of one night as the card has it: not read yet, or read ([value] null when the night can't be scored). */
internal data class SleepScoreReading(
    val value: Double?,
    val parts: SleepScore.Parts? = null,
    val rhrEnabled: Boolean = false,
)

/** Reads [dayKey]'s Sleep score and its breakdown parts from the registry, the same figure Insights and Key Metrics chart. */
@Composable
internal fun RidgeSleepScoreCardHost(vm: AppViewModel, dayKey: String?, loadKey: Any?, onHow: () -> Unit) {
    var reading by remember(dayKey) { mutableStateOf<SleepScoreReading?>(null) }
    LaunchedEffect(dayKey, loadKey) {
        reading = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val day = dayKey?.let { runCatching { DayKey.of(it) }.getOrNull() } ?: return@withContext SleepScoreReading(null)
            runCatching {
                val inputs = registryInputsFor(vm)
                val registry = V10MetricRegistry(inputs)
                val parts = registry.sleepScoreParts(day.date)
                val scoreEnabled = MetricsV2.isOn(V2Change.SLEEP_SCORE, inputs.v2)
                SleepScoreReading(
                    value = if (scoreEnabled) parts?.score else null,
                    parts = parts,
                    rhrEnabled = MetricsV2.isOn(V2Change.SLEEP_SCORE_RHR, inputs.v2),
                )
            }.getOrDefault(SleepScoreReading(null))
        }
    }
    RidgeSleepScoreCard(reading) {
        ScoringGuideLink.pending = GuideScore.SLEEP_SCORE
        onHow()
    }
}

private val SLEEP_SCORE_ORB = 156.dp

/**
 * The Sleep 2.0 board's score card, clear glass over the page's mountains, and under it "What shaped your score".
 * The "i" beside the title opens the guide on the Sleep score.
 */
@Composable
internal fun RidgeSleepScoreCard(reading: SleepScoreReading?, onHow: () -> Unit) {
    val score = reading?.value?.roundToInt()
    val shown = score?.toString() ?: "—"
    val title = stringResource(R.string.sleep_score_title)
    val a11y = stringResource(R.string.sleep_score_a11y, shown)
    val info = stringResource(R.string.sleep_score_info_a11y)
    val shape = RoundedCornerShape(28.dp)
    Column(Modifier.fillMaxWidth()) {
        // The board sets the card well down the sky, under the header.
        Column(
            Modifier.fillMaxWidth().padding(top = 32.dp)
                .ridgeSleepFrost(28.dp)
                .background(Brush.verticalGradient(listOf(RidgeNightSky.clearTop, RidgeNightSky.clearBottom)), shape)
                .border(1.dp, RidgeNightSky.clearStroke, shape)
                .padding(start = 14.dp, top = 12.dp, end = 14.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    title.uppercase(Locale.getDefault()),
                    style = RidgeType.eyebrow.copy(letterSpacing = 0.26.em), color = Ridge.ink.copy(alpha = 0.9f),
                )
                // A 20 dp mark; Compose widens its touch target to the 48 dp minimum.
                Box(
                    Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onHow)
                        .border(1.5.dp, RidgeNightSky.label.copy(alpha = 0.8f), CircleShape)
                        .semantics { contentDescription = info },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "i",
                        style = RidgeType.titleLg.copy(fontSize = 12.sp, lineHeight = 12.sp),
                        color = RidgeNightSky.label,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }
            Box(Modifier.size(width = 206.dp, height = 176.dp).drawBehind { drawOrbHalo(88.dp.toPx()) }, contentAlignment = Alignment.Center) {
                LiquidOrb(
                    fraction = (reading?.value ?: 0.0) / 100.0, display = shown, liquid = RidgeLiquid.NIGHT, diameter = SLEEP_SCORE_ORB,
                    glass = true, modifier = Modifier.clearAndSetSemantics { contentDescription = a11y },
                )
            }
            if (reading != null && score == null) {
                Text(stringResource(R.string.sleep_score_needs), style = RidgeType.bodySm, color = RidgeNightSky.label, textAlign = TextAlign.Center)
            }
        }
        val breakdown = reading?.parts
        if (breakdown != null && reading.rhrEnabled) LastNightOverview(breakdown)
    }
}

/** "Last night overview": its own glass card, low enough to leave the mountains between it and the score. */
@Composable
private fun LastNightOverview(parts: SleepScore.Parts) {
    var open by rememberSaveable { mutableStateOf(false) }
    GlassCard(Modifier.fillMaxWidth().padding(top = 77.dp).ridgeSleepFrost(Ridge.radiusLg), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { open = !open },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    RidgeEyebrow(stringResource(R.string.sleep_overview_title))
                    Text(
                        stringResource(R.string.sleep_overview_shaped),
                        style = RidgeType.titleSm.copy(fontSize = 22.sp, lineHeight = 26.sp), color = Ridge.ink,
                    )
                }
                androidx.compose.material3.Icon(
                    com.noop.ui.ridge.RidgeIcons.chevronRight, contentDescription = null, tint = Ridge.ink,
                    modifier = Modifier.size(22.dp).rotate(if (open) -90f else 90f),
                )
            }
            if (open) SleepWhyLastNightSection(parts)
        }
    }
}

/** RS-8-02: 'Why last night' breakdown card showing Sleep score components including Sleeping heart rate. */
@Composable
private fun SleepWhyLastNightSection(parts: SleepScore.Parts) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, top = 2.dp, end = 14.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            stringResource(R.string.sleep_overview_intro),
            style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
            color = RidgeNightSky.star,
        )
        SleepWhyRow(
            label = stringResource(R.string.vital_ridge_sleep_why_hours),
            detail = stringResource(R.string.sleep_overview_hours_detail, durationText(parts.asleepMin), durationText(parts.needMin)),
            value = stringResource(R.string.sleep_ridge_stage_percent, parts.hours.roundToInt()),
        )
        SleepWhyRow(
            label = stringResource(R.string.vital_ridge_sleep_why_consistency),
            detail = stringResource(R.string.sleep_overview_consistency_detail),
            value = stringResource(R.string.sleep_ridge_stage_percent, parts.consistency.roundToInt()),
        )
        SleepWhyRow(
            label = stringResource(R.string.vital_ridge_sleep_why_efficiency),
            detail = stringResource(R.string.sleep_overview_efficiency_detail),
            value = stringResource(R.string.sleep_ridge_stage_percent, parts.efficiency.roundToInt()),
        )
        parts.sleepingHr?.let { hr ->
            Box(Modifier.fillMaxWidth().height(1.dp).background(RidgeNightSky.stroke))
            SleepingHrRow(hr)
        }
    }
}

private val rowLabel get() = RidgeType.bodySm.copy(fontSize = 14.sp, lineHeight = 19.sp)

@Composable
private fun SleepWhyRow(label: String, detail: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.widthIn(max = 180.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = rowLabel, color = Ridge.ink)
            Text(
                detail, style = RidgeType.tab.copy(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Normal),
                color = Ridge.inkMuted,
            )
        }
        Text(value, style = RidgeType.titleSm.copy(fontSize = 24.sp, lineHeight = 30.sp), color = Ridge.ink)
    }
}

@Composable
private fun SleepingHrRow(hr: SleepScore.SleepingHrDetail) {
    val statusLabel = rhrStatusLabel(hr.status)
    val statusColor = when (hr.status) {
        SleepScore.RhrStatus.BELOW -> RidgeNightSky.below
        SleepScore.RhrStatus.ABOVE -> Ridge.dataHeart
        else -> Ridge.ink
    }
    val valueText = hr.valueBpm?.let { stringResource(R.string.vital_ridge_sleep_why_rhr_value, it) }
        ?: stringResource(R.string.vital_ridge_sleep_why_rhr_dash)
    val baselineText = when {
        hr.status == SleepScore.RhrStatus.LEARNING_RANGE ->
            stringResource(R.string.vital_ridge_sleep_why_rhr_learning, hr.baselineNights, SleepScore.RHR_BASELINE_MIN_NIGHTS)
        hr.baselineBpm != null ->
            stringResource(R.string.vital_ridge_sleep_why_rhr_baseline, hr.baselineBpm.roundToInt())
        else ->
            stringResource(R.string.vital_ridge_sleep_why_rhr_no_baseline)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.vital_ridge_sleep_why_rhr), style = rowLabel, color = Ridge.ink)
            Text(baselineText, style = RidgeType.tab.copy(fontSize = 12.sp, lineHeight = 16.sp), color = RidgeNightSky.below)
        }
        // The figure with its word under it: blue below the baseline, red above, white otherwise.
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(valueText, style = RidgeType.titleSm.copy(fontSize = 16.sp, lineHeight = 21.sp), color = Ridge.ink)
            Text(statusLabel, style = RidgeType.tab.copy(fontSize = 12.sp, lineHeight = 16.sp), color = statusColor)
        }
    }
}

@Composable
private fun rhrStatusLabel(status: SleepScore.RhrStatus): String = when (status) {
    SleepScore.RhrStatus.NORMAL -> stringResource(R.string.vital_ridge_sleep_why_rhr_status_normal)
    SleepScore.RhrStatus.ABOVE -> stringResource(R.string.vital_ridge_sleep_why_rhr_status_above)
    SleepScore.RhrStatus.BELOW -> stringResource(R.string.vital_ridge_sleep_why_rhr_status_below)
    SleepScore.RhrStatus.LEARNING_RANGE -> stringResource(R.string.vital_ridge_sleep_why_rhr_status_learning)
    SleepScore.RhrStatus.NOT_ON_STRAP -> stringResource(R.string.vital_ridge_sleep_why_rhr_status_not_on_strap)
    SleepScore.RhrStatus.NEEDS_HEALTH_CONNECT -> stringResource(R.string.vital_ridge_sleep_why_rhr_status_needs_hc)
    SleepScore.RhrStatus.MISSING_OR_POOR -> stringResource(R.string.vital_ridge_sleep_why_rhr_status_missing)
}
