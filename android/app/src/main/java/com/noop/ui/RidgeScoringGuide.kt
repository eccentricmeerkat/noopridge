package com.noop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.R
import androidx.compose.ui.res.stringResource
import com.noop.metrics.DayKey
import com.noop.metrics.MetricId
import com.noop.metrics.V10MetricRegistry
import com.noop.ui.ridge.RidgeEyebrow
import kotlin.math.roundToInt

// BS-x2-4 item 22, redrawn in RS-3g to ScoringGuide.dc.html. A row of category pills, a row of the category's pages (as
// Ridge Metrics files them), and for the chosen score: the orb with today's value, an intro, what it measures, how it's
// captured, what it means with its bands, what goes in and the confidence note. The words are in RidgeScoringGuideText.kt,
// the cards in RidgeScoringGuideCards.kt.
//
// Where the board and the app disagree the APP wins: the bands come from the code's own thresholds (see ScoringGuideBands),
// and the board's personal example numbers are not copied.

/** One band of a score: its word, its range, what it means for the day and the colour of its swatch. */
internal data class GuideBand(val name: String, val range: String, val note: String, val color: Color)

/** The scores, in the board's order. Original 14 tabbed scores plus 27 RS-12h Ridge Metrics guide pages. */
internal enum class GuideScore {
    READINESS, CHARGE, EFFORT, REST, SLEEP_SCORE, STRESS, DEBT, SLEEP_NEED, VO2, VITALITY, BODY_AGE, FIT_AGE, BASELINES, WHAT_MOVES_YOU,
    // RS-12h: remaining Ridge Metrics registry entries
    TIME_ASLEEP, SLEEP_STAGES, SLEEP_EFFICIENCY, SLEEP_CONSISTENCY, SLEEPING_HR,
    HRV, RESTING_HR, HEART_RATE, BREATHING_RATE, SKIN_TEMP, BLOOD_OXYGEN,
    EFFORT_TARGET, HR_ZONES, MAX_HR, TRAINING_LOAD, ACTIVE_ENERGY, STEPS, HRR, TRAINING_VOLUME, MUSCLE_LOAD,
    WEIGHT, CALORIES_EATEN, ENERGY_BALANCE, FOOD_MACRO_RANGES, HYDRATION, ACTIVE_CAFFEINE, MINDFUL_MINUTES, MOOD,
}

/** The Ridge Metrics category a score is filed under. Three pages have no list entry of their own. */
internal fun GuideScore.group(): RidgeMetricGroup = when (this) {
    GuideScore.VITALITY -> RidgeMetricGroup.BODY
    GuideScore.WHAT_MOVES_YOU -> RidgeMetricGroup.CORE
    GuideScore.FOOD_MACRO_RANGES -> RidgeMetricGroup.FUEL
    else -> RidgeMetricsRegistry.entries.first { it.guideScore == this }.group
}

/** The score a deep link from Today's (i) lands on. */
internal fun ScoreSection.guideScore(): GuideScore = when (this) {
    ScoreSection.CHARGE -> GuideScore.CHARGE
    ScoreSection.EFFORT -> GuideScore.EFFORT
    ScoreSection.REST -> GuideScore.REST
}

/**
 * The bands the app itself uses, so the page never states a threshold the code does not apply. Charge: [synthesisWord];
 * Effort: [effortBand]; Rest: [sleepScoreWordRes]; Stress: [StressBand.forScore].
 */
internal object ScoringGuideBands {
    fun charge() = listOf(
        GuideBand("Depleted", "0–24", "Prioritise rest and easy movement", Ridge.stateDepleted),
        GuideBand("Low", "25–49", "Light activity only", Ridge.stateLow),
        GuideBand("Steady", "50–69", "Train, but keep it moderate", Ridge.stateModerate),
        GuideBand("Strong", "70–87", "Ready for a hard session", Ridge.brand),
        GuideBand("Peak", "88–100", "A day to go for it", Ridge.effort),
    )

    /** RS-3b: Readiness's categories (Synthesis's five), judged on the rounded score. */
    fun readiness() = charge()

    /** RS-3b: with Readiness on, Charge is a number with no categories. */
    fun chargeShown(): List<GuideBand> = if (readinessOn()) emptyList() else charge()

    fun effort() = listOf(
        GuideBand("Rest / light", "0–47", "Active recovery, daily movement", Ridge.dataBreath),
        GuideBand("Moderate", "48–66", "Steady training stimulus", Ridge.effort),
        GuideBand("High", "67–85", "Hard session, builds fitness", Ridge.stateModerate),
        GuideBand("All out", "86–100", "Needs a strong Charge to absorb", Ridge.stateDepleted),
    )

    fun rest() = listOf(
        GuideBand("Poor", "0–49", "Large shortfall, expect low Charge", Ridge.stateLow),
        GuideBand("Fair", "50–69", "Short of what you needed", Ridge.stateModerate),
        GuideBand("Good", "70–84", "Close to your need", Ridge.stateGood),
        GuideBand("Optimal", "85–100", "Fully met your need", Ridge.brand),
    )

    fun stress() = listOf(
        GuideBand("Settled", "0–0.9", "Close to your usual resting state", Ridge.brand),
        GuideBand("Raised", "1.0–1.9", "Busier than usual; a short breathing session helps", Ridge.stateModerate),
        GuideBand("High", "2.0–3.0", "Sustained load; worth easing off if it lasts", Ridge.stateLow),
    )
}

private fun readinessOn() = com.noop.metrics.MetricsV2.on(com.noop.metrics.V2Change.READINESS_SCORE)

/** The second row of pills: every page in [group], in Ridge Metrics' order. Pages for switched-off metrics are left out. */
internal fun guideScoresIn(
    group: RidgeMetricGroup,
    readiness: Boolean = readinessOn(),
    sleepScore: Boolean = sleepScoreOn(),
    sleepNeed: Boolean = com.noop.metrics.MetricsV2.on(com.noop.metrics.V2Change.ONE_SLEEP_NEED),
): List<GuideScore> =
    (RidgeMetricsRegistry.entries.filter { it.group == group }.map { it.guideScore } +
        listOf(GuideScore.VITALITY, GuideScore.WHAT_MOVES_YOU, GuideScore.FOOD_MACRO_RANGES)
            .filter { extra -> RidgeMetricsRegistry.entries.none { it.guideScore == extra } }
            .filter { it.group() == group })
        .filter {
            (it != GuideScore.READINESS || readiness) &&
                (it != GuideScore.SLEEP_SCORE || sleepScore) &&
                (it != GuideScore.SLEEP_NEED || sleepNeed)
        }

private fun sleepScoreOn() = com.noop.metrics.MetricsV2.on(com.noop.metrics.V2Change.SLEEP_SCORE)

/** A one-shot "open the guide on this page" request, for a "How this works" link; read and cleared when the guide opens. */
internal object ScoringGuideLink {
    var pending: GuideScore? = null

    fun take(): GuideScore? = pending.also { pending = null }
}

/** Today's values for the orb and the Baselines ranges; null where the app has no value yet. */
internal class GuideToday(val values: Map<MetricId, Double?>, val normal: Map<MetricId, ClosedFloatingPointRange<Double>?> = emptyMap()) {
    fun of(id: MetricId): Double? = values[id]
}

private fun fractionOf(score: GuideScore, v: Double?): Double = when {
    v == null -> 0.0
    score == GuideScore.STRESS -> v / 3.0
    score == GuideScore.DEBT -> v / 180.0
    score == GuideScore.SLEEP_NEED || score == GuideScore.TIME_ASLEEP -> v / 12.0
    score == GuideScore.VO2 -> v / 70.0
    score == GuideScore.BODY_AGE || score == GuideScore.FIT_AGE -> v / 100.0
    score == GuideScore.HRV -> v / 120.0
    score == GuideScore.RESTING_HR || score == GuideScore.SLEEPING_HR || score == GuideScore.HEART_RATE -> (v / 120.0)
    score == GuideScore.BREATHING_RATE -> v / 25.0
    score == GuideScore.SKIN_TEMP -> (v + 2.0) / 4.0
    score == GuideScore.MAX_HR -> v / 220.0
    score == GuideScore.TRAINING_LOAD -> v / 2.0
    score == GuideScore.ACTIVE_ENERGY -> v / 3500.0
    score == GuideScore.STEPS -> v / 12000.0
    else -> v / 100.0
}.coerceIn(0.0, 1.0)

private fun displayOf(score: GuideScore, v: Double?): String = when {
    v == null -> "–"
    score == GuideScore.STRESS -> String.format(java.util.Locale.US, "%.1f", v)
    score == GuideScore.DEBT -> durationText(v)
    score == GuideScore.SLEEP_NEED || score == GuideScore.TIME_ASLEEP -> durationText(v * 60.0)
    score == GuideScore.VO2 || score == GuideScore.BREATHING_RATE -> String.format(java.util.Locale.US, "%.1f", v)
    score == GuideScore.SKIN_TEMP -> String.format(java.util.Locale.US, "%+.1f°", v)
    score == GuideScore.TRAINING_LOAD -> String.format(java.util.Locale.US, "%.2f", v)
    score == GuideScore.REST || score == GuideScore.SLEEP_EFFICIENCY || score == GuideScore.BLOOD_OXYGEN -> "${v.roundToInt()}%"
    else -> "${v.roundToInt()}"
}

private fun metricOf(score: GuideScore): MetricId? = when (score) {
    GuideScore.READINESS -> null
    GuideScore.CHARGE -> MetricId.CHARGE
    GuideScore.EFFORT -> MetricId.EFFORT
    GuideScore.REST -> MetricId.REST
    GuideScore.SLEEP_SCORE -> MetricId.SLEEP_SCORE
    GuideScore.STRESS -> MetricId.STRESS
    GuideScore.DEBT -> MetricId.SLEEP_DEBT
    GuideScore.SLEEP_NEED -> MetricId.SLEEP_NEED
    GuideScore.VO2 -> MetricId.VO2_MAX
    GuideScore.VITALITY -> MetricId.VITALITY
    GuideScore.BODY_AGE -> MetricId.BODY_AGE
    GuideScore.FIT_AGE -> MetricId.FITNESS_AGE
    GuideScore.TIME_ASLEEP -> MetricId.SLEEP_DURATION
    GuideScore.HRV -> MetricId.HRV
    GuideScore.RESTING_HR -> MetricId.RESTING_HR
    GuideScore.BREATHING_RATE -> MetricId.RESP_RATE
    GuideScore.SKIN_TEMP -> MetricId.SKIN_TEMP_DEV
    GuideScore.BLOOD_OXYGEN -> MetricId.SPO2
    GuideScore.MAX_HR -> MetricId.MAX_HR
    GuideScore.TRAINING_LOAD -> MetricId.ACWR
    GuideScore.ACTIVE_ENERGY -> MetricId.ACTIVE_KCAL
    GuideScore.STEPS -> MetricId.STEPS
    else -> null
}

/** The metrics whose today-values the orbs read. */
internal val GUIDE_METRICS: List<MetricId> = listOf(
    MetricId.CHARGE, MetricId.EFFORT, MetricId.REST, MetricId.STRESS, MetricId.SLEEP_DEBT, MetricId.SLEEP_NEED, MetricId.VO2_MAX,
    MetricId.VITALITY, MetricId.BODY_AGE, MetricId.FITNESS_AGE, MetricId.SLEEP_SCORE,
    MetricId.SLEEP_DURATION, MetricId.HRV, MetricId.RESTING_HR, MetricId.RESP_RATE,
    MetricId.SKIN_TEMP_DEV, MetricId.SPO2, MetricId.MAX_HR, MetricId.ACWR, MetricId.ACTIVE_KCAL, MetricId.STEPS,
)

/** The overnight signals the Baselines tab shows a normal band for. */
internal val BASELINE_METRICS: List<MetricId> = listOf(MetricId.HRV, MetricId.RESTING_HR, MetricId.RESP_RATE, MetricId.SKIN_TEMP_DEV)

/** Reads today's value for each guide metric from the registry, on a background thread. */
@Composable
private fun rememberGuideToday(vm: AppViewModel?): GuideToday? {
    var today by remember { mutableStateOf<GuideToday?>(null) }
    LaunchedEffect(vm) {
        if (vm == null) return@LaunchedEffect
        today = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            runCatching {
                val inputs = registryInputsFor(vm)
                val registry = V10MetricRegistry(inputs)
                val day = DayKey(inputs.today)
                GuideToday(
                    GUIDE_METRICS.associateWith { id -> runCatching { registry.value(id, day).value }.getOrNull() },
                    BASELINE_METRICS.associateWith { id -> runCatching { registry.normalRange(id, day)?.let { it.low..it.high } }.getOrNull() },
                )
            }.getOrNull()
        }
    }
    return today
}

/**
 * The Ridge page's content. [initial] opens the tab a Today (i) deep link points at; [vm] supplies today's values
 * (without it the orb shows a dash and the ranges read Calibrating).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RidgeScoringGuideContent(initial: ScoreSection?, vm: AppViewModel?) {
    // RS-3b: with no deep link the page opens on the first core score (Readiness while it is on).
    val start = remember { initial?.guideScore() ?: ScoringGuideLink.take() ?: guideScoresIn(RidgeMetricGroup.CORE).first() }
    var chosen by rememberSaveable { mutableStateOf(start.name) }
    val today = rememberGuideToday(vm)
    val score = GuideScore.valueOf(chosen)
    val group = score.group()
    val c = guideContent(score)

    // The categories, then the pages of the chosen category.
    val groups = RidgeMetricGroup.entries
    Pills(groups.map { stringResource(it.titleRes) to (it == group) }) { i -> chosen = guideScoresIn(groups[i]).first().name }
    val pages = guideScoresIn(group)
    Pills(pages.map { guideContent(it).title to (it == score) }, small = true) { i -> chosen = pages[i].name }

    val value = metricOf(score)?.let { today?.of(it) }
    val glow = glowOf(score)
    Row(
        // A soft light in the score's colour behind its name.
        Modifier.fillMaxWidth().drawBehind {
            val reach = size.width * 0.75f
            val centre = Offset(size.width / 2f, size.height / 2f)
            drawCircle(
                Brush.radialGradient(0f to glow.copy(alpha = 0.16f), 1f to glow.copy(alpha = 0f), center = centre, radius = reach),
                radius = reach, center = centre,
            )
        },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Readiness has no orb: Today shows its word alone. The baselines orb holds no number.
        if (score != GuideScore.READINESS) {
            LiquidOrb(
                fraction = if (score == GuideScore.BASELINES || score == GuideScore.WHAT_MOVES_YOU) 0.5 else fractionOf(score, value),
                display = if (score == GuideScore.BASELINES || score == GuideScore.WHAT_MOVES_YOU) "" else displayOf(score, value),
                // The night blue takes the glass orb's white numeral; the dark one would be lost on it.
                liquid = c.liquid, diameter = 108.dp, glass = c.liquid == RidgeLiquid.NIGHT,
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(c.title, style = RidgeType.titleXl.copy(fontSize = 32.sp, lineHeight = 36.sp), color = Ridge.ink, modifier = Modifier.semantics { heading() })
            Text(c.scale, style = RidgeType.bodySm.copy(fontWeight = FontWeight.Medium), color = Ridge.inkMuted)
            // The same "where this comes from" pill the Ridge Metrics list shows beside the name.
            RidgeMetricsRegistry.entries.firstOrNull { it.guideScore == score }?.let { MetricDataTagPill(tag = it.tag) }
        }
    }
    Text(c.intro, style = RidgeType.body.copy(fontSize = 16.sp, lineHeight = 25.sp), color = Ridge.ink)

    GuideTextCard(GuideIcons.MEASURES, "What it measures", c.measures)
    GuideTextCard(GuideIcons.CAPTURED, "How it’s captured", c.captured)
    val rows: (@Composable () -> Unit)? = when {
        score == GuideScore.BASELINES -> { -> BaselineRows(today) }
        c.bands.isNotEmpty() -> { -> c.bands.forEachIndexed { i, b -> GuideRow(i == 0, b.color, b.name, b.note, b.range) } }
        else -> null
    }
    GuideMeansCard(c.means, c.note, if (score == GuideScore.BASELINES) "Your normal" else "Bands", rows)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        RidgeEyebrow("What goes in", Modifier.padding(horizontal = 4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            c.inputs.forEach { i ->
                Text(
                    i, style = RidgeType.bodySm.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium), color = Ridge.ink,
                    modifier = Modifier
                        .background(Ridge.glassFill, RoundedCornerShape(Ridge.radiusPill))
                        .border(1.dp, Ridge.glassStroke, RoundedCornerShape(Ridge.radiusPill))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                )
            }
        }
    }

    GuideTextCard(GuideIcons.CONFIDENCE, "Confidence", GUIDE_CONFIDENCE, textColor = Ridge.inkMuted)
}

private fun glowOf(score: GuideScore): Color = when (score) {
    GuideScore.READINESS, GuideScore.CHARGE, GuideScore.ACTIVE_CAFFEINE -> Ridge.charge
    GuideScore.EFFORT, GuideScore.EFFORT_TARGET, GuideScore.TRAINING_LOAD, GuideScore.TRAINING_VOLUME, GuideScore.BLOOD_OXYGEN -> Ridge.effort
    GuideScore.SLEEP_SCORE -> RidgeNightSky.orbGlow
    GuideScore.STRESS, GuideScore.HR_ZONES -> Ridge.stateModerate
    GuideScore.BASELINES, GuideScore.HRV, GuideScore.SLEEP_STAGES -> Ridge.dataHrv
    GuideScore.RESTING_HR, GuideScore.SLEEPING_HR, GuideScore.HEART_RATE, GuideScore.MAX_HR, GuideScore.HRR -> Ridge.dataHeart
    GuideScore.SKIN_TEMP, GuideScore.ACTIVE_ENERGY, GuideScore.WEIGHT, GuideScore.CALORIES_EATEN, GuideScore.ENERGY_BALANCE -> Ridge.dataEnergy
    GuideScore.BREATHING_RATE, GuideScore.SLEEP_EFFICIENCY, GuideScore.SLEEP_CONSISTENCY -> Ridge.dataBreath
    GuideScore.MUSCLE_LOAD -> Ridge.stateLow
    else -> Ridge.brand
}

/** The board's pill row: scrolls sideways, the chosen pill filled in the brand green. [small] is the second row under Core Metrics. */
@Composable
private fun Pills(items: List<Pair<String, Boolean>>, small: Boolean = false, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEachIndexed { i, (label, on) ->
            val shape = RoundedCornerShape(Ridge.radiusPill)
            Text(
                label,
                style = RidgeType.bodySm.copy(fontSize = if (small) 12.sp else 13.sp, fontWeight = FontWeight.SemiBold),
                color = if (on) Ridge.inkOnLiquid else Ridge.inkMuted,
                maxLines = 1,
                modifier = Modifier
                    .heightIn(min = if (small) 32.dp else 36.dp)
                    .background(if (on) Ridge.brand else Ridge.glassFill, shape)
                    .border(1.dp, if (on) Ridge.brand else Ridge.glassStroke, shape)
                    .clickable { onPick(i) }
                    .semantics { role = Role.Tab; selected = on }
                    .padding(horizontal = 14.dp, vertical = if (small) 7.dp else 9.dp),
            )
        }
    }
}

/** The Baselines tab's four rows: each overnight signal's own normal band from the last 60 nights, read live. */
@Composable
private fun BaselineRows(today: GuideToday?) {
    val rows = listOf(
        Triple("HRV", "Overnight rMSSD; higher is usually better", MetricId.HRV),
        Triple("Resting heart rate", "Lowest steady overnight rate", MetricId.RESTING_HR),
        Triple("Breathing rate", "Very stable; a jump is worth noticing", MetricId.RESP_RATE),
        Triple("Skin temperature", "Relative to your own average", MetricId.SKIN_TEMP_DEV),
    )
    val colors = listOf(Ridge.dataHrv, Ridge.dataHeart, Ridge.dataBreath, Ridge.dataEnergy)
    val units = listOf(" ms", " bpm", " rpm", " °C")
    rows.forEachIndexed { i, (name, note, id) ->
        val band = today?.normal?.get(id)
        val shown = band?.let { "${fmtBand(it.start)}–${fmtBand(it.endInclusive)}${units[i]}" } ?: "Calibrating"
        GuideRow(i == 0, colors[i], name, note, shown)
    }
}

private fun fmtBand(v: Double): String = if (kotlin.math.abs(v) >= 10.0) v.roundToInt().toString() else String.format(java.util.Locale.US, "%.1f", v)
