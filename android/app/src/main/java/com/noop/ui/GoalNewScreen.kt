package com.noop.ui

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import com.noop.ui.ridge.RidgeIcons
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.analytics.GoalDecompositionEngine
import com.noop.analytics.GoalDecompositionEngine.LongTermOutcomeEvaluation
import com.noop.analytics.GoalDecompositionEngine.LongTermOutcomeId
import com.noop.analytics.GoalDecompositionEngine.OutcomePace
import com.noop.analytics.GoalEngine
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeBackButton
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import com.noop.ui.ridge.RidgeToggle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/** Pure UI state for [GoalNewScreenContent], enabling deterministic Roborazzi visual snapshots. */
internal data class GoalNewUiState(
    val step: Int = 1,
    val selectedOutcome: LongTermOutcomeId = LongTermOutcomeId.BODY_AGE,
    val currentValues: Map<LongTermOutcomeId, Double> = emptyMap(),
    val targetOverride: Double? = null,
    val pace: OutcomePace = OutcomePace.STEADY,
    val enabledTemplateIds: Set<String> = GoalDecompositionEngine.OUTCOME_TEMPLATES.values
        .flatten()
        .map { it.id }
        .toSet(),
    val saving: Boolean = false,
    val bodyUnitSystem: UnitSystem = UnitSystem.METRIC,
) {
    val currentValue: Double?
        get() = currentValues[selectedOutcome]

    val resolvedTarget: Double
        get() {
            targetOverride?.let { return it }
            val cur = currentValue
            val raw = if (cur != null && cur.isFinite()) {
                cur + selectedOutcome.defaultStepDelta
            } else {
                fallbackNominalTarget(selectedOutcome)
            }
            return raw.coerceIn(selectedOutcome.minAllowedTarget, selectedOutcome.maxAllowedTarget)
        }

    val evaluation: LongTermOutcomeEvaluation
        get() = GoalDecompositionEngine.evaluateLongTermOutcome(
            outcome = selectedOutcome,
            currentValue = currentValue,
            targetValue = resolvedTarget,
            pace = pace,
        )

    companion object {
        private fun fallbackNominalTarget(outcome: LongTermOutcomeId): Double = when (outcome) {
            LongTermOutcomeId.BODY_AGE -> 32.0
            LongTermOutcomeId.RESTING_HR -> 52.0
            LongTermOutcomeId.VO2_MAX -> 50.0
            LongTermOutcomeId.WEIGHT -> 75.0
            LongTermOutcomeId.SLEEP_RHYTHM -> 80.0
            LongTermOutcomeId.STRESS -> 1.2
        }
    }
}

private val GOAL_NEW_STEP_TITLES = listOf(
    "What do you want to change?",
    "Set the target and pace",
    "The habits that drive it",
    "Your plan",
)

/**
 * 4-step "Other long-term goal" setup wizard (`GoalNew.dc.html`, Ridge-S10).
 *
 * Supports the 6 long-term categories (`Body age`, `Resting HR`, `VO₂ max`, `Weight`,
 * `Sleep rhythm`, `Stress`), formats measurements via [UnitFormatter] (D2-02), shows likely week
 * ranges with `"Typical pace; people differ"` (D2-16), generates fixed deterministic weekly
 * sub-activities with `"Guidance, not medical advice"` (D2-17), and persists parent + child
 * [com.noop.data.GoalRow]s directly into S8's v45 `goal` table.
 */
@Composable
fun GoalNewScreen(
    vm: AppViewModel,
    onBack: (() -> Unit)? = null,
    onOpenCustomHabit: () -> Unit = {},
    onSaved: () -> Unit = {},
    /** Body Age has its own wizard, Get younger, which choosing it opens. */
    onOpenGetYounger: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val handleBack: () -> Unit = {
        if (onBack != null) onBack() else backDispatcher?.onBackPressed()
    }

    val recentDays by vm.recentDays.collectAsStateWithLifecycle()
    val bodyUnit = remember { UnitPrefs.system(context) }
    val today = remember { LocalDate.now() }
    val zoneId = remember { ZoneId.systemDefault() }

    var step by remember { mutableIntStateOf(1) }
    var selectedOutcome by remember { mutableStateOf(LongTermOutcomeId.BODY_AGE) }
    var targetOverride by remember { mutableStateOf<Double?>(null) }
    var pace by remember { mutableStateOf(OutcomePace.STEADY) }
    var enabledTemplates by remember {
        mutableStateOf(
            GoalDecompositionEngine.OUTCOME_TEMPLATES.values.flatten().map { it.id }.toSet(),
        )
    }
    var currentValues by remember { mutableStateOf<Map<LongTermOutcomeId, Double>>(emptyMap()) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(recentDays, today) {
        val fromIso = today.minusDays(60).toString()
        val toIso = today.toString()
        val fromSec = today.minusDays(14).atStartOfDay(zoneId).toEpochSecond()
        val toSec = today.plusDays(1).atStartOfDay(zoneId).toEpochSecond()

        val bodyAge = runCatching {
            vm.repo.metricSeriesComputedUnion(vm.activeStrapId, "body_age", fromIso, toIso).maxByOrNull { it.day }?.value
        }.getOrNull()
        val vo2 = runCatching {
            (vm.repo.metricSeries("my-whoop", "vo2max_est", fromIso, toIso) +
                vm.repo.metricSeriesComputedUnion(vm.activeStrapId, "vo2max_est", fromIso, toIso)).maxByOrNull { it.day }?.value
        }.getOrNull()
        val weight = runCatching {
            vm.repo.metricSeries("my-whoop", "weight", fromIso, toIso).maxByOrNull { it.day }?.value
                ?: vm.repo.appleDaily("health-connect", fromIso, toIso).lastOrNull { (it.weightKg ?: 0.0) > 0.0 }?.weightKg
        }.getOrNull()
        val stressSeries = runCatching {
            vm.repo.metricSeries("my-whoop", "stress", today.minusDays(14).toString(), toIso)
        }.getOrDefault(emptyList())
        val stressAvg = stressSeries.takeIf { it.isNotEmpty() }?.map { it.value }?.average()
        val rhr30 = recentDays.takeLast(30)
            .mapNotNull { it.restingHr?.takeIf { hr -> hr > 0 }?.toDouble() }
            .takeIf { it.isNotEmpty() }?.average()
        val sleepSessions = runCatching {
            vm.repo.sleepSessionsUnion("my-whoop", fromSec, toSec, 40)
        }.getOrDefault(emptyList())
        val sleepReg = GoalEngine.measure(
            goal = com.noop.data.GoalRow(
                id = "tmp",
                kind = com.noop.data.GoalRow.KIND_WEEKLY,
                title = "",
                metricKey = GoalEngine.METRIC_SLEEP_REGULARITY,
                target = 75.0,
                unit = "%",
                cadence = com.noop.data.GoalRow.CADENCE_WEEKLY,
                startDate = today.minusDays(14).toString(),
                createdAt = 0L,
                updatedAt = 0L,
            ),
            period = GoalEngine.PeriodBounds(today.minusDays(14), today),
            sources = GoalEngine.GoalDataSources(sleepSessions = sleepSessions),
            zoneId = zoneId,
        ).value

        val map = LinkedHashMap<LongTermOutcomeId, Double>()
        bodyAge?.takeIf { it > 0.0 }?.let { map[LongTermOutcomeId.BODY_AGE] = it }
        rhr30?.takeIf { it > 0.0 }?.let { map[LongTermOutcomeId.RESTING_HR] = it }
        vo2?.takeIf { it > 0.0 }?.let { map[LongTermOutcomeId.VO2_MAX] = it }
        weight?.takeIf { it > 0.0 }?.let { map[LongTermOutcomeId.WEIGHT] = it }
        sleepReg?.takeIf { it > 0.0 }?.let { map[LongTermOutcomeId.SLEEP_RHYTHM] = it }
        stressAvg?.takeIf { it > 0.0 }?.let { map[LongTermOutcomeId.STRESS] = it }
        currentValues = map
    }

    val uiState = GoalNewUiState(
        step = step,
        selectedOutcome = selectedOutcome,
        currentValues = currentValues,
        targetOverride = targetOverride,
        pace = pace,
        enabledTemplateIds = enabledTemplates,
        saving = saving,
        bodyUnitSystem = bodyUnit,
    )

    GoalNewScreenContent(
        state = uiState,
        onBack = {
            if (step > 1) step -= 1 else handleBack()
        },
        onNext = {
            if (step == 1 && selectedOutcome == LongTermOutcomeId.BODY_AGE) onOpenGetYounger()
            else if (step < 4) step += 1
        },
        onSelectOutcome = { outcome ->
            selectedOutcome = outcome
            targetOverride = null
            if (outcome == LongTermOutcomeId.BODY_AGE) onOpenGetYounger()
        },
        onAdjustTarget = { direction ->
            val next = (uiState.resolvedTarget + direction * selectedOutcome.step)
                .coerceIn(selectedOutcome.minAllowedTarget, selectedOutcome.maxAllowedTarget)
            targetOverride = next
        },
        onSelectPace = { pace = it },
        onToggleTemplate = { id ->
            enabledTemplates = if (id in enabledTemplates) enabledTemplates - id else enabledTemplates + id
        },
        onOpenCustomHabit = onOpenCustomHabit,
        onSaveGoal = {
            if (saving) return@GoalNewScreenContent
            saving = true
            val bundle = GoalDecompositionEngine.buildLongTermGoalRows(
                evaluation = uiState.evaluation,
                enabledTemplateIds = enabledTemplates,
                today = today,
            )
            scope.launch {
                runCatching {
                    // Only one long-term goal at a time: the new one retires any other.
                    val replaced = GoalDecompositionEngine.supersededBy(vm.repo.goalsAllFlow().first(), bundle.allRows)
                    vm.repo.upsertGoals(replaced + bundle.allRows)
                    bundle.children.forEach { child ->
                        val tmplId = child.id.substringAfter("-sub-", "")
                        val desc = GoalDecompositionEngine.templateById(tmplId)?.why
                            ?: GoalDecompositionEngine.defaultDescriptionForMetric(child.metricKey)
                        if (!desc.isNullOrBlank()) {
                            com.noop.data.GoalPrefs.setGoalDescription(context, child.id, desc)
                        }
                    }
                }
                saving = false
                onSaved()
            }
        },
    )
}

@Composable
internal fun GoalNewScreenContent(
    state: GoalNewUiState,
    onBack: () -> Unit = {},
    onNext: () -> Unit = {},
    onSelectOutcome: (LongTermOutcomeId) -> Unit = {},
    onAdjustTarget: (Int) -> Unit = {},
    onSelectPace: (OutcomePace) -> Unit = {},
    onToggleTemplate: (String) -> Unit = {},
    onOpenCustomHabit: () -> Unit = {},
    onSaveGoal: () -> Unit = {},
) {
    val scroll = rememberScrollState()
    val clampedStep = state.step.coerceIn(1, 4)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Ridge.bg100),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .pageStatusBarPadding()
                .verticalScroll(scroll)
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                RidgeBackButton(onClick = onBack, description = "Back")
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "STEP $clampedStep OF 4",
                        style = RidgeType.eyebrow,
                        color = Ridge.inkMuted,
                    )
                    Text(
                        text = GOAL_NEW_STEP_TITLES[clampedStep - 1],
                        style = RidgeType.titleLg.copy(fontSize = 26.sp, lineHeight = 30.sp),
                        color = Ridge.ink,
                        modifier = Modifier.semantics { heading() },
                    )
                }
            }

            WizardProgressBars(current = clampedStep, total = 4)

            when (clampedStep) {
                1 -> GoalNewStep1Category(
                    state = state,
                    onSelectOutcome = onSelectOutcome,
                    onOpenCustomHabit = onOpenCustomHabit,
                )
                2 -> GoalNewStep2TargetAndPace(
                    state = state,
                    onAdjustTarget = onAdjustTarget,
                    onSelectPace = onSelectPace,
                )
                3 -> GoalNewStep3Habits(
                    state = state,
                    onToggleTemplate = onToggleTemplate,
                )
                4 -> GoalNewStep4Review(state = state)
            }
        }

        // Sticky bottom CTA bar
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Ridge.bg100.copy(alpha = 0f),
                            0.30f to Ridge.bg100,
                            1.0f to Ridge.bg100,
                        ),
                    ),
                )
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (clampedStep > 1) {
                    RidgeButton(
                        text = "Back",
                        onClick = onBack,
                        kind = RidgeButtonKind.Secondary,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (clampedStep < 4) {
                    RidgeButton(
                        text = if (clampedStep == 3) "Review plan" else "Next",
                        onClick = onNext,
                        kind = RidgeButtonKind.Primary,
                        modifier = Modifier.weight(1.6f),
                    )
                } else {
                    RidgeButton(
                        text = if (state.saving) "Saving…" else "Start goal",
                        onClick = onSaveGoal,
                        kind = RidgeButtonKind.Primary,
                        enabled = !state.saving,
                        modifier = Modifier.weight(1.6f),
                    )
                }
            }
        }
    }
}

private fun outcomeIcon(outcome: LongTermOutcomeId): androidx.compose.ui.graphics.vector.ImageVector = when (outcome) {
    LongTermOutcomeId.BODY_AGE -> RidgeIcons.leaf
    LongTermOutcomeId.RESTING_HR -> RidgeIcons.heart
    LongTermOutcomeId.VO2_MAX -> RidgeIcons.peak
    LongTermOutcomeId.WEIGHT -> RidgeIcons.scale
    LongTermOutcomeId.SLEEP_RHYTHM -> RidgeIcons.moon
    LongTermOutcomeId.STRESS -> RidgeIcons.wind
}

@Composable
private fun GoalNewStep1Category(
    state: GoalNewUiState,
    onSelectOutcome: (LongTermOutcomeId) -> Unit,
    onOpenCustomHabit: () -> Unit,
) {
    Text(
        text = "Pick the outcome you want. Ridge then suggests the habits that usually move it, and ticks them off from your data.",
        style = RidgeType.body,
        color = Ridge.inkMuted,
    )

    val rows = LongTermOutcomeId.entries.chunked(2)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (pair in rows) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                for (outcome in pair) {
                    val on = state.selectedOutcome == outcome
                    val accent = Color(outcome.colorHex)
                    val nowText = formatOutcomeNow(outcome, state.currentValues[outcome], state.bodyUnitSystem)
                    // RS-11c (B3): as the board draws it: 112 dp tall, 12% wash and a soft glow when picked.
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 112.dp)
                            .then(
                                if (on) Modifier.shadow(16.dp, RoundedCornerShape(18.dp), ambientColor = accent.copy(alpha = 0.25f), spotColor = accent.copy(alpha = 0.25f)) else Modifier,
                            )
                            .clip(RoundedCornerShape(18.dp))
                            // RS-11h (H2): a solid base under the tint, or the glow's shadow shows through as a dark box behind the text.
                            .background(Ridge.bg100)
                            .background(if (on) accent.copy(alpha = 0.16f) else Ridge.glassFill)
                            .border(
                                width = 1.dp,
                                color = if (on) accent else Ridge.glassStroke,
                                shape = RoundedCornerShape(18.dp),
                            )
                            .clickable(role = Role.RadioButton) { onSelectOutcome(outcome) }
                            .padding(14.dp),
                    ) {
                        // The latest board draws the outcome as a line icon in a tinted circle, not a dot.
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.16f))
                                .border(1.dp, accent.copy(alpha = 0.42f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = outcomeIcon(outcome),
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Text(
                            text = outcome.title,
                            style = RidgeType.titleSm.copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold),
                            color = Ridge.ink,
                        )
                        Text(
                            text = nowText,
                            style = RidgeType.bodySm.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
                            color = Ridge.inkMuted,
                        )
                    }
                }
                // An odd last outcome keeps a half-width tile instead of stretching across the row.
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }

    GlassCard(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpenCustomHabit),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("+", style = RidgeType.titleSm, color = Ridge.inkMuted)
            Text(
                text = "A habit of your own",
                style = RidgeType.body.copy(fontWeight = FontWeight.Medium),
                color = Ridge.ink,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "ticked by hand",
                style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                color = Ridge.inkSubtle,
            )
        }
    }
}

@Composable
private fun GoalNewStep2TargetAndPace(
    state: GoalNewUiState,
    onAdjustTarget: (Int) -> Unit,
    onSelectPace: (OutcomePace) -> Unit,
) {
    val outcome = state.selectedOutcome
    val eval = state.evaluation
    val accent = Color(outcome.colorHex)
    val nowLabel = state.currentValue?.let { formatOutcomeValue(outcome, it, state.bodyUnitSystem) } ?: "no baseline yet"
    val targetNum = formatOutcomeTargetNumber(outcome, state.resolvedTarget, state.bodyUnitSystem)
    val targetUnit = outcomeDisplayUnit(outcome, state.bodyUnitSystem)

    GlassCard(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "${outcome.title.uppercase()} · NOW $nowLabel",
                style = RidgeType.eyebrow,
                color = Ridge.inkMuted,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                StepperCircleButton(label = "−", desc = "Lower target") { onAdjustTarget(-1) }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = targetNum,
                        style = RidgeType.numeralXl.copy(fontSize = 52.sp, lineHeight = 56.sp),
                        color = accent,
                    )
                    Text(
                        text = "$targetUnit target",
                        style = RidgeType.bodySm,
                        color = Ridge.inkMuted,
                    )
                }
                StepperCircleButton(label = "+", desc = "Raise target") { onAdjustTarget(1) }
            }
            val chipColor = if (eval.realism.isFlagged) Ridge.stateLow else Ridge.brand
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(Ridge.radiusPill))
                    .background(chipColor.copy(alpha = 0.15f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = eval.realism.chipLabel,
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = chipColor,
                )
            }
        }
    }

    Text("PACE", style = RidgeType.eyebrow, color = Ridge.inkMuted, modifier = Modifier.padding(start = 4.dp))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (p in OutcomePace.entries) {
            val on = state.pace == p
            val pEval = GoalDecompositionEngine.evaluateLongTermOutcome(
                outcome = outcome,
                currentValue = state.currentValue,
                targetValue = state.resolvedTarget,
                pace = p,
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (on) Ridge.brand.copy(alpha = 0.12f) else Ridge.glassFill)
                    .border(
                        width = 1.dp,
                        color = if (on) Ridge.brand else Ridge.glassStroke,
                        shape = RoundedCornerShape(18.dp),
                    )
                    .clickable(role = Role.RadioButton) { onSelectPace(p) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(p.title, style = RidgeType.titleSm.copy(fontSize = 18.sp), color = Ridge.ink)
                    Text(
                        text = uiString(R.string.goal_pace_about_weeks, pEval.weeksRange.nominalWeeks),
                        style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                        color = Ridge.ink,
                    )
                }
                Text(p.description, style = RidgeType.bodySm.copy(fontWeight = FontWeight.Normal), color = Ridge.inkMuted)
            }
        }
    }

    Text(
        text = "Dates are a likely range from people who changed the same habits. ${GoalDecompositionEngine.CAVEAT_TYPICAL_PACE}",
        style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
        color = Ridge.inkSubtle,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun GoalNewStep3Habits(
    state: GoalNewUiState,
    onToggleTemplate: (String) -> Unit,
) {
    val outcome = state.selectedOutcome
    val templates = GoalDecompositionEngine.templatesForPlan(outcome, state.currentValue, state.resolvedTarget)

    Text(
        text = "These usually move ${outcome.lowerName}. They pick up from your data, so most tick themselves. Turn off any you don't want.",
        style = RidgeType.body,
        color = Ridge.inkMuted,
    )

    GlassCard(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            templates.forEachIndexed { idx, tmpl ->
                if (idx > 0) HorizontalDivider(color = Ridge.glassStroke)
                val checked = tmpl.id in state.enabledTemplateIds
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Color(tmpl.colorHex)),
                    )
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(tmpl.title, style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold), color = Ridge.ink)
                        Text(tmpl.why, style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal), color = Ridge.inkMuted)
                        Text(tmpl.sourceLabel, style = RidgeType.bodySm.copy(fontSize = 11.sp), color = Ridge.inkSubtle)
                    }
                    RidgeToggle(
                        checked = checked,
                        onCheckedChange = { onToggleTemplate(tmpl.id) },
                        contentDescription = tmpl.title,
                    )
                }
            }
        }
    }

    Text(
        text = "${GoalDecompositionEngine.WEIGHT_SAFETY_NOTE} ${GoalDecompositionEngine.CAVEAT_NOT_MEDICAL_ADVICE}",
        style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
        color = Ridge.inkSubtle,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun GoalNewStep4Review(state: GoalNewUiState) {
    val outcome = state.selectedOutcome
    val eval = state.evaluation
    val nowText = state.currentValue?.let { formatOutcomeValue(outcome, it, state.bodyUnitSystem) } ?: "now"
    val targetText = formatOutcomeValue(outcome, state.resolvedTarget, state.bodyUnitSystem)
    val chosen = GoalDecompositionEngine.templatesForPlan(outcome, state.currentValue, state.resolvedTarget)
        .filter { it.id in state.enabledTemplateIds }

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Ridge.radiusLg))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        RidgeShade.c1E4840.copy(alpha = 0.55f),
                        RidgeShade.c10242A.copy(alpha = 0.78f),
                    ),
                ),
            )
            .border(1.dp, Ridge.brand.copy(alpha = 0.35f), RoundedCornerShape(Ridge.radiusLg))
            .padding(horizontal = 16.dp, vertical = 18.dp),
    ) {
        Text(
            text = "${outcome.title} $nowText → $targetText",
            style = RidgeType.titleLg.copy(fontSize = 24.sp, lineHeight = 28.sp),
            color = Ridge.ink,
        )
        Text(
            text = uiString(R.string.goal_pace_summary_weeks, state.pace.title, eval.weeksRange.nominalWeeks),
            style = RidgeType.bodySm,
            color = Ridge.inkMuted,
        )
        GoalWaypointSparkline(modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (tmpl in chosen) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(tmpl.colorHex)),
                    )
                    Text(tmpl.title, style = RidgeType.body.copy(fontSize = 14.sp), color = Ridge.ink)
                }
            }
        }
        Text(
            text = "Weekly check-in on Sundays. Waypoints every 4 weeks. Pause any time.",
            style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
            color = Ridge.inkMuted,
        )
        Text(
            text = "${GoalDecompositionEngine.CAVEAT_TYPICAL_PACE} ${GoalDecompositionEngine.CAVEAT_NOT_MEDICAL_ADVICE}",
            style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
            color = Ridge.inkSubtle,
        )
    }

    GlassCard(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Where it shows", style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold), color = Ridge.ink)
            Text(
                text = "Today's goals card on Today, the Goals page in Hub, and a line in Sunday's weekly review.",
                style = RidgeType.bodySm.copy(fontWeight = FontWeight.Normal),
                color = Ridge.inkMuted,
            )
        }
    }
}

private fun outcomeDisplayUnit(outcome: LongTermOutcomeId, unitSystem: UnitSystem): String =
    if (outcome == LongTermOutcomeId.WEIGHT) UnitFormatter.massUnit(unitSystem)
    else outcome.canonicalUnit

private fun formatOutcomeTargetNumber(
    outcome: LongTermOutcomeId,
    value: Double,
    unitSystem: UnitSystem,
): String = when (outcome) {
    LongTermOutcomeId.WEIGHT -> when (unitSystem) {
        UnitSystem.METRIC -> String.format(Locale.US, "%.0f", value)
        UnitSystem.IMPERIAL -> String.format(Locale.US, "%.0f", UnitFormatter.kgToPounds(value))
    }
    else -> value.roundToInt().toString()
}

private fun formatOutcomeValue(
    outcome: LongTermOutcomeId,
    value: Double,
    unitSystem: UnitSystem,
): String = when (outcome) {
    LongTermOutcomeId.WEIGHT -> UnitFormatter.massFromKilograms(value, unitSystem)
    LongTermOutcomeId.SLEEP_RHYTHM -> "${value.roundToInt()}%"
    LongTermOutcomeId.BODY_AGE -> String.format(Locale.US, "%.1f", value)
    // Stress runs 0 to 3, so whole numbers would hide the change.
    LongTermOutcomeId.STRESS -> String.format(Locale.US, "%.1f %s", value, outcome.canonicalUnit)
    else -> "${value.roundToInt()} ${outcome.canonicalUnit}"
}

private fun formatOutcomeNow(
    outcome: LongTermOutcomeId,
    value: Double?,
    unitSystem: UnitSystem,
): String {
    if (value == null || !value.isFinite()) return "No readings yet"
    return when (outcome) {
        LongTermOutcomeId.BODY_AGE -> {
            val lo = (value - 2.0).coerceAtLeast(GoalDecompositionEngine.MIN_BODY_AGE_TARGET).roundToInt()
            val hi = (value + 2.0).roundToInt()
            "${value.roundToInt()} · likely $lo–$hi"
        }
        LongTermOutcomeId.RESTING_HR -> "${value.roundToInt()} bpm · 30-day"
        LongTermOutcomeId.VO2_MAX -> "${value.roundToInt()} ml/kg/min"
        LongTermOutcomeId.WEIGHT -> UnitFormatter.massFromKilograms(value, unitSystem)
        LongTermOutcomeId.SLEEP_RHYTHM -> "${value.roundToInt()}% regular · 14 nights"
        LongTermOutcomeId.STRESS -> "${value.roundToInt()} avg · last 14 days"
    }
}
