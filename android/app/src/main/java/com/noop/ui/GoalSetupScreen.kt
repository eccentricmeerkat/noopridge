package com.noop.ui

import androidx.compose.ui.res.stringResource
import com.noop.analytics.VitalityEngine
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.material3.VerticalDivider
import kotlin.math.floor
import kotlin.math.ceil
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.material3.Icon
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.analytics.GoalDecompositionEngine
import com.noop.analytics.GoalDecompositionEngine.BodyAgeBaseline
import com.noop.analytics.GoalDecompositionEngine.BodyAgeDriverId
import com.noop.analytics.GoalDecompositionEngine.GetYoungerPlanResult
import com.noop.analytics.GoalDecompositionEngine.PushMode
import com.noop.analytics.GoalDecompositionEngine.SideGoalId
import com.noop.analytics.GoalEngine
import com.noop.data.GoalPrefs
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.GlassTone
import com.noop.ui.ridge.RidgeBackButton
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import com.noop.ui.ridge.RidgeToggle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Pure UI state for [GoalSetupScreenContent], enabling deterministic Roborazzi visual snapshots. */
internal data class GoalSetupUiState(
    val step: Int = 1,
    val baseline: BodyAgeBaseline = BodyAgeBaseline(),
    val mode: PushMode = PushMode.STEADY,
    val selectedDrivers: Set<BodyAgeDriverId> = GoalDecompositionEngine.defaultDriversFor(PushMode.STEADY),
    val customTargetAge: Double = 32.0,
    val enabledTemplateIds: Set<String> = GoalDecompositionEngine.DRIVER_TEMPLATES.values
        .flatten()
        .map { it.id }
        .toSet(),
    val reviewDay: DayOfWeek = DayOfWeek.SUNDAY,
    val dailyNudge: Boolean = true,
    val autoTickFromData: Boolean = true,
    val pauseWhenIllOrTravelling: Boolean = true,
    val selectedSideGoals: Set<SideGoalId> = emptySet(),
    val saving: Boolean = false,
    val bodyUnitSystem: UnitSystem = UnitSystem.METRIC,
    val distanceUnitSystem: UnitSystem = UnitSystem.METRIC,
) {
    val plan: GetYoungerPlanResult
        get() = GoalDecompositionEngine.evaluateGetYoungerPlan(
            baseline = baseline,
            mode = mode,
            selectedDrivers = selectedDrivers,
            customTargetAge = if (mode == PushMode.CUSTOM) customTargetAge else null,
        )

    /** The plan's one target age: the middle of the engine's range, which is what the saved goal holds. */
    val targetBodyAge: Double?
        get() = plan.takeIf { selectedDrivers.isNotEmpty() }?.projectedAgeRange?.let { (it.lowAge + it.highAge) / 2.0 }

    val canAdvanceFromStep: Boolean
        get() = when (step) {
            1 -> baseline.hasBodyAge
            3 -> selectedDrivers.isNotEmpty()
            else -> true
        }
}

private val STEP_TITLES = listOf(
    "Your primary goal",
    "Target and time",
    "Your activities",
    "Your weekly habits",
    "Check-ins and extras",
    "Your plan",
)

private val DAY_LETTERS = listOf("M", "T", "W", "T", "F", "S", "S")
private val ORDERED_DAYS = listOf(
    DayOfWeek.MONDAY,
    DayOfWeek.TUESDAY,
    DayOfWeek.WEDNESDAY,
    DayOfWeek.THURSDAY,
    DayOfWeek.FRIDAY,
    DayOfWeek.SATURDAY,
    DayOfWeek.SUNDAY,
)

/**
 * 6-step "Get younger" setup wizard (`GoalSetup.dc.html`, Ridge-S10).
 *
 * Loads the user's real on-device body age and driver baselines from Room/ProfileStore (never
 * fabricating numbers when missing), computes achievable-gain ranges with diminishing-returns
 * overlap (D2-16), surfaces fixed deterministic weekly sub-activities (D2-17), and persists the
 * parent `KIND_LONG` + child `KIND_WEEKLY` [com.noop.data.GoalRow]s directly to S8's v45 `goal`
 * table via [com.noop.data.WhoopRepository.upsertGoals].
 */
@Composable
fun GoalSetupScreen(
    vm: AppViewModel,
    onBack: (() -> Unit)? = null,
    onOpenGoalNew: () -> Unit = {},
    onSaved: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val handleBack: () -> Unit = {
        if (onBack != null) onBack() else backDispatcher?.onBackPressed()
    }

    val recentDays by vm.recentDays.collectAsStateWithLifecycle()
    val bodyUnit = remember { UnitPrefs.system(context) }
    val distanceUnit = remember { UnitPrefs.distanceSystem(context) }
    val profile = remember { ProfileStore.from(context) }
    val today = remember { LocalDate.now() }
    val zoneId = remember { ZoneId.systemDefault() }

    var baseline by remember { mutableStateOf(BodyAgeBaseline(calendarAge = profile.knownAge)) }
    var step by remember { mutableIntStateOf(1) }
    var mode by remember { mutableStateOf(PushMode.STEADY) }
    var selectedDrivers by remember {
        mutableStateOf(GoalDecompositionEngine.defaultDriversFor(PushMode.STEADY))
    }
    var customTargetAge by remember { mutableStateOf(32.0) }
    var customTargetInitialized by remember { mutableStateOf(false) }
    var enabledTemplates by remember {
        mutableStateOf(
            GoalDecompositionEngine.DRIVER_TEMPLATES.values.flatten().map { it.id }.toSet(),
        )
    }
    var reviewDay by remember { mutableStateOf(DayOfWeek.SUNDAY) }
    var dailyNudge by remember { mutableStateOf(true) }
    var autoTick by remember { mutableStateOf(true) }
    var pauseIll by remember { mutableStateOf(true) }
    var sideGoals by remember { mutableStateOf(emptySet<SideGoalId>()) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(recentDays, today) {
        val fromIso = today.minusDays(185).toString()
        val toIso = today.toString()
        val fromSec = today.minusDays(28).atStartOfDay(zoneId).toEpochSecond()
        val toSec = today.plusDays(1).atStartOfDay(zoneId).toEpochSecond()

        val bodyAgeSeries = runCatching {
            vm.repo.metricSeriesComputedUnion(vm.activeStrapId, "body_age", fromIso, toIso)
        }.getOrDefault(emptyList())
        val vo2Series = runCatching {
            (vm.repo.metricSeries("my-whoop", "vo2max_est", fromIso, toIso) +
                vm.repo.metricSeriesComputedUnion(vm.activeStrapId, "vo2max_est", fromIso, toIso))
        }.getOrDefault(emptyList())
        val sleepSessions = runCatching {
            vm.repo.sleepSessionsUnion("my-whoop", fromSec, toSec, 90)
        }.getOrDefault(emptyList())
        val workouts = runCatching {
            vm.repo.workouts("my-whoop", fromSec, toSec, 200)
        }.getOrDefault(emptyList())

        val latestBodyAge = bodyAgeSeries.maxByOrNull { it.day }?.value
        val sixMonthBodyAge = bodyAgeSeries
            .filter { it.day <= today.minusDays(150).toString() }
            .minByOrNull { it.day }
            ?.value
        val latestVo2 = vo2Series.maxByOrNull { it.day }?.value

        val last7Days = recentDays.filter { d ->
            GoalEngine.parseLocalDate(d.day)?.let { !it.isBefore(today.minusDays(6)) } == true
        }
        val last60Days = recentDays.filter { d ->
            GoalEngine.parseLocalDate(d.day)?.let { !it.isBefore(today.minusDays(59)) } == true
        }
        val rhr60 = last60Days.mapNotNull { it.restingHr?.takeIf { hr -> hr > 0 }?.toDouble() }
            .takeIf { it.isNotEmpty() }?.average()
        val hrv30 = recentDays.takeLast(30).mapNotNull { it.avgHrv?.takeIf { h -> h > 0 } }
            .takeIf { it.isNotEmpty() }?.average()
        val weeklyHours = workouts.takeIf { it.isNotEmpty() }?.let { list ->
            val totalHours = list.sumOf { ((it.durationS ?: (it.endTs - it.startTs).toDouble()) / 3600.0).coerceAtLeast(0.0) }
            totalHours / 4.0
        }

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

        // Without a known age there is no body age, as on Baseline.
        val resolvedBodyAge = latestBodyAge.takeIf { profile.knownAge != null }

        baseline = BodyAgeBaseline(
            currentBodyAge = resolvedBodyAge,
            calendarAge = profile.knownAge,
            sixMonthAgoBodyAge = sixMonthBodyAge,
            currentVo2Max = latestVo2,
            currentWeeklyActivityHours = weeklyHours,
            currentRestingHr = rhr60,
            currentSleepRegularityPct = sleepReg,
            currentHrvMs = hrv30,
        )
        if (!customTargetInitialized && resolvedBodyAge != null) {
            customTargetAge = (resolvedBodyAge - 2.0).roundToInt().toDouble()
                .coerceAtLeast(GoalDecompositionEngine.MIN_BODY_AGE_TARGET)
            customTargetInitialized = true
        }
    }

    val uiState = GoalSetupUiState(
        step = step,
        baseline = baseline,
        mode = mode,
        selectedDrivers = selectedDrivers,
        customTargetAge = customTargetAge,
        enabledTemplateIds = enabledTemplates,
        reviewDay = reviewDay,
        dailyNudge = dailyNudge,
        autoTickFromData = autoTick,
        pauseWhenIllOrTravelling = pauseIll,
        selectedSideGoals = sideGoals,
        saving = saving,
        bodyUnitSystem = bodyUnit,
        distanceUnitSystem = distanceUnit,
    )

    GoalSetupScreenContent(
        state = uiState,
        onBack = {
            if (step > 1) step -= 1 else handleBack()
        },
        onNext = {
            if (step < 6) step += 1
        },
        onOpenGoalNew = onOpenGoalNew,
        onToggleDriver = { driver ->
            selectedDrivers = if (driver in selectedDrivers) {
                selectedDrivers - driver
            } else {
                selectedDrivers + driver
            }
        },
        onSelectMode = { chosen ->
            mode = chosen
            if (chosen != PushMode.CUSTOM) {
                selectedDrivers = GoalDecompositionEngine.defaultDriversFor(chosen)
            }
        },
        onAdjustCustomTarget = { delta ->
            val maxAge = (baseline.currentBodyAge?.minus(1.0) ?: 79.0)
                .coerceAtLeast(GoalDecompositionEngine.MIN_BODY_AGE_TARGET)
            customTargetAge = (customTargetAge + delta)
                .coerceIn(GoalDecompositionEngine.MIN_BODY_AGE_TARGET, maxAge)
        },
        onToggleTemplate = { id ->
            enabledTemplates = if (id in enabledTemplates) enabledTemplates - id else enabledTemplates + id
        },
        onSelectReviewDay = { reviewDay = it },
        onToggleDailyNudge = { dailyNudge = it },
        onToggleAutoTick = { autoTick = it },
        onTogglePauseIll = { pauseIll = it },
        onToggleSideGoal = { sg ->
            sideGoals = if (sg in sideGoals) sideGoals - sg else sideGoals + sg
        },
        onSavePlan = {
            if (saving) return@GoalSetupScreenContent
            saving = true
            val bundle = GoalDecompositionEngine.buildGetYoungerGoalRows(
                plan = uiState.plan,
                enabledTemplateIds = enabledTemplates,
                selectedSideGoals = sideGoals,
                reviewDay = reviewDay,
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
                            GoalPrefs.setGoalDescription(context, child.id, desc)
                        }
                    }
                    GoalPrefs.setNotifLongMilestone(context, true)
                }
                saving = false
                onSaved()
            }
        },
    )
}

@Composable
internal fun GoalSetupScreenContent(
    state: GoalSetupUiState,
    onBack: () -> Unit = {},
    onNext: () -> Unit = {},
    onOpenGoalNew: () -> Unit = {},
    onToggleDriver: (BodyAgeDriverId) -> Unit = {},
    onSelectMode: (PushMode) -> Unit = {},
    onAdjustCustomTarget: (Double) -> Unit = {},
    onToggleTemplate: (String) -> Unit = {},
    onSelectReviewDay: (DayOfWeek) -> Unit = {},
    onToggleDailyNudge: (Boolean) -> Unit = {},
    onToggleAutoTick: (Boolean) -> Unit = {},
    onTogglePauseIll: (Boolean) -> Unit = {},
    onToggleSideGoal: (SideGoalId) -> Unit = {},
    onSavePlan: () -> Unit = {},
) {
    val scroll = rememberScrollState()
    val clampedStep = state.step.coerceIn(1, 6)
    LaunchedEffect(clampedStep) { scroll.scrollTo(0) }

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
            // Header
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
                        text = "STEP $clampedStep OF 6",
                        style = RidgeType.eyebrow,
                        color = Ridge.inkMuted,
                    )
                    Text(
                        text = STEP_TITLES[clampedStep - 1],
                        style = RidgeType.titleLg.copy(fontSize = 26.sp, lineHeight = 30.sp),
                        color = Ridge.ink,
                        modifier = Modifier.semantics { heading() },
                    )
                }
            }

            // 6-step progress bar
            WizardProgressBars(current = clampedStep, total = 6)

            when (clampedStep) {
                1 -> Step1Overview(state = state, onOpenGoalNew = onOpenGoalNew)
                2 -> Step2TargetAndTime(
                    state = state,
                    onSelectMode = onSelectMode,
                    onAdjustCustomTarget = onAdjustCustomTarget,
                )
                3 -> Step3Activities(state = state, scrollPx = { scroll.value }, onToggleDriver = onToggleDriver)
                4 -> Step4WeeklyHabits(state = state, onToggleTemplate = onToggleTemplate)
                5 -> Step5CheckInsAndExtras(
                    state = state,
                    onSelectReviewDay = onSelectReviewDay,
                    onToggleDailyNudge = onToggleDailyNudge,
                    onToggleAutoTick = onToggleAutoTick,
                    onTogglePauseIll = onTogglePauseIll,
                    onToggleSideGoal = onToggleSideGoal,
                )
                6 -> Step6ReviewAndSave(state = state)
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
                if (clampedStep < 6) {
                    val nextLabel = when (clampedStep) {
                        1 -> "Set up Get younger"
                        5 -> "Review plan"
                        else -> "Next"
                    }
                    RidgeButton(
                        text = nextLabel,
                        onClick = onNext,
                        kind = RidgeButtonKind.Primary,
                        enabled = state.canAdvanceFromStep,
                        modifier = Modifier.weight(1.6f),
                    )
                } else {
                    RidgeButton(
                        text = if (state.saving) "Saving…" else "Start plan",
                        onClick = onSavePlan,
                        kind = RidgeButtonKind.Primary,
                        enabled = !state.saving && !state.plan.missingBaseline,
                        modifier = Modifier.weight(1.6f),
                    )
                }
            }
        }
    }
}

@Composable
internal fun WizardProgressBars(current: Int, total: Int) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        for (i in 1..total) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (i <= current) Ridge.brand else Ridge.glassStroke),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Step1Overview(
    state: GoalSetupUiState,
    onOpenGoalNew: () -> Unit,
) {
    val baseline = state.baseline
    val plan = state.plan

    if (!baseline.hasBodyAge) {
        GlassCard(
            tone = GlassTone.Alert,
            contentPadding = PaddingValues(18.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("BODY AGE NOT READY YET", style = RidgeType.eyebrow, color = Ridge.stateLow)
                Text(
                    text = "We need a few more readings before setting a Get younger plan",
                    style = RidgeType.titleSm,
                    color = Ridge.ink,
                )
                Text(
                    text = stringResource(
                        if (baseline.calendarAge == null) R.string.baseline_age_needed_body else R.string.baseline_body_pending,
                    ),
                    style = RidgeType.body,
                    color = Ridge.inkMuted,
                )
                Text(
                    text = GoalDecompositionEngine.CAVEAT_NOT_MEDICAL_ADVICE,
                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                    color = Ridge.inkSubtle,
                )
            }
        }
        Text(
            text = "Set a different goal instead",
            style = RidgeType.button,
            color = Ridge.brand,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onOpenGoalNew)
                .padding(vertical = 8.dp),
            textAlign = TextAlign.Center,
        )
        return
    }

    val currentAge = baseline.currentBodyAge!!
    val calAge = baseline.calendarAge ?: currentAge.roundToInt()
    val tenths = Math.round((calAge - currentAge) * 10).toInt()
    val bandYears = VitalityEngine.bandYears.roundToInt().toString()

    BodyAgeBackdropCard {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 20.dp),
        ) {
            Text("YOUR PRIMARY GOAL", style = RidgeType.eyebrow, color = RidgeShade.c8FF3C6)
            Text(
                text = "Get younger",
                style = RidgeType.titleLg.copy(fontSize = 34.sp, lineHeight = 38.sp),
                color = Ridge.ink,
            )
            BodyAgeHero(
                bodyAge = currentAge,
                label = stringResource(R.string.baseline_body_label),
                detail = when {
                    tenths > 0 -> stringResource(R.string.baseline_body_younger, tenths / 10.0)
                    tenths < 0 -> stringResource(R.string.baseline_body_older, abs(tenths) / 10.0)
                    else -> stringResource(R.string.baseline_body_same, bandYears, calAge)
                },
                a11y = stringResource(R.string.baseline_body_a11y, currentAge.roundToInt().toString(), bandYears, calAge),
            )
            val bandLow = (currentAge - 2.0).coerceAtLeast(GoalDecompositionEngine.MIN_BODY_AGE_TARGET).roundToInt()
            val bandHigh = (currentAge + 2.0).roundToInt()
            val sixMo = baseline.sixMonthAgoBodyAge?.let {
                String.format(Locale.US, ", from %.1f six months ago", it)
            }.orEmpty()
            Text(
                text = "Likely $bandLow–$bandHigh$sixMo. Ridge turns the five drivers of your body age into a weekly plan and ticks it off from your data.",
                style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = Ridge.inkMuted,
                textAlign = TextAlign.Center,
            )
        }
    }

    // Realistic range card (D2-16)
    val projRange = plan.projectedAgeRange
    if (projRange != null) {
        GlassCard(
            tone = GlassTone.Rest,
            contentPadding = PaddingValues(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("A REALISTIC RANGE", style = RidgeType.eyebrow, color = RidgeShade.c8FF3C6)
                    Text(
                        text = "about ${plan.weeksRange.formatted}",
                        style = RidgeType.bodySm.copy(fontSize = 12.sp),
                        color = Ridge.inkMuted,
                    )
                }
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = projRange.formatted,
                        style = RidgeType.titleLg.copy(fontSize = 36.sp, lineHeight = 40.sp),
                        color = Ridge.brand,
                    )
                    Text(
                        text = String.format(Locale.US, "body age, from %.1f today", currentAge),
                        style = RidgeType.bodySm,
                        color = Ridge.inkMuted,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
                BodyAgeRangeBar(low = projRange.lowAge, high = projRange.highAge, now = currentAge)
                Text(
                    text = "${plan.gainRange.formattedDrop} · ${GoalDecompositionEngine.CAVEAT_TYPICAL_PACE}",
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                    color = Ridge.inkSubtle,
                )
            }
        }
    }

    // Driver chips card
    GlassCard(
        contentPadding = PaddingValues(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("What goes into body age", style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold), color = Ridge.ink)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (d in BodyAgeDriverId.entries) {
                    val accent = Color(d.colorHex)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(Ridge.radiusPill))
                            .background(accent.copy(alpha = 0.12f))
                            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(Ridge.radiusPill))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(d.title, style = RidgeType.bodySm.copy(fontSize = 12.sp), color = accent)
                    }
                }
            }
        }
    }

    Text(
        text = "Set a different goal instead",
        style = RidgeType.button,
        color = Ridge.brand,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpenGoalNew)
            .padding(vertical = 6.dp),
        textAlign = TextAlign.Center,
    )
}

/** Where the likely range sits against today's body age, on a scale of whole years. */
@Composable
private fun BodyAgeRangeBar(low: Double, high: Double, now: Double) {
    val from = floor(low).toInt() - 1
    val to = maxOf(ceil(now).toInt() + 2, from + 4)
    fun fraction(age: Double) = ((age - from) / (to - from)).toFloat().coerceIn(0f, 1f)
    val ticks = (from..to step maxOf(1, (to - from) / 6)).toList()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(modifier = Modifier.fillMaxWidth().height(16.dp)) {
            val bar = 8.dp.toPx()
            val top = (size.height - bar) / 2f
            val corner = CornerRadius(bar / 2f)
            drawRoundRect(Ridge.glassStroke, Offset(0f, top), Size(size.width, bar), corner)
            val start = size.width * fraction(low)
            drawRoundRect(Ridge.brand, Offset(start, top), Size(size.width * fraction(high) - start, bar), corner)
            val dot = Offset(size.width * fraction(now), size.height / 2f)
            drawCircle(Ridge.ink, size.height / 2f, dot)
            drawCircle(Ridge.bg100, size.height / 2f - 3.dp.toPx(), dot)
            drawCircle(Ridge.ink, 3.dp.toPx(), dot)
        }
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            ticks.forEach { age ->
                Text(age.toString(), style = RidgeType.bodySm.copy(fontSize = 10.sp), color = Ridge.inkSubtle)
            }
        }
    }
}

/** A 24-unit line icon from the board's path data; [Icon] tints it. */
private fun boardIcon(path: String): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(
            pathData = addPathNodes(path),
            stroke = SolidColor(Ridge.ink),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        .build()

private fun modeIcon(mode: PushMode): ImageVector = boardIcon(
    when (mode) {
        PushMode.EASY -> "M5 19c8 0 13-5 14-14-9 1-14 6-14 14zM5 19l7-7"
        PushMode.STEADY -> "M13 4a1.6 1.6 0 1 0 0 .1M11 21l1.5-6-2.5-2 1-5 4 2.5 2.5 1M7 12l2-3.5 2.5-.5"
        PushMode.HARD -> "M12 3c1 4 5 5 5 10a5 5 0 0 1-10 0c0-2 1-3 2-4 0 2 1 3 2 3 0-3-1-5 1-9z"
        PushMode.CUSTOM ->
            "M12 12m-8 0a8 8 0 1 0 16 0a8 8 0 1 0-16 0M12 12m-4 0a4 4 0 1 0 8 0a4 4 0 1 0-8 0M12 12h.01"
    },
)

private fun driverIcon(driver: BodyAgeDriverId): ImageVector = boardIcon(
    when (driver) {
        BodyAgeDriverId.CARDIO_FITNESS -> "M13 4a1.6 1.6 0 1 0 0 .1M11 21l1.5-6-2.5-2 1-5 4 2.5 2.5 1M7 12l2-3.5 2.5-.5"
        BodyAgeDriverId.WEEKLY_ACTIVITY -> "M3 12h4l3-8 4 16 3-8h4"
        BodyAgeDriverId.RESTING_HR -> "M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z"
        BodyAgeDriverId.SLEEP_REGULARITY -> "M12 7v5l3 2M20 12a8 8 0 1 1-8-8"
        BodyAgeDriverId.HRV_FOR_AGE -> "M3 12h4l2-5 4 10 2-5h6"
    },
)

/** Step 2 of `GoalSetup.dc.html`: how hard and how long, and what that buys. */
@Composable
private fun Step2TargetAndTime(
    state: GoalSetupUiState,
    onSelectMode: (PushMode) -> Unit,
    onAdjustCustomTarget: (Double) -> Unit,
) {
    Text(
        text = stringResource(R.string.gy_step2_intro),
        style = RidgeType.body,
        color = Ridge.inkMuted,
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in PushMode.entries.chunked(2)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                for (m in row) ModeCard(m, on = state.mode == m, onClick = { onSelectMode(m) }, modifier = Modifier.weight(1f))
            }
        }
    }

    if (state.mode == PushMode.CUSTOM) {
        GlassCard(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("YOUR BODY AGE GOAL", style = RidgeType.eyebrow, color = Ridge.inkMuted)
                    Text(
                        text = "Ridge works out the weeks and changes",
                        style = RidgeType.bodySm.copy(fontSize = 12.sp),
                        color = Ridge.inkMuted,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StepperCircleButton(label = "−", desc = "Lower goal") { onAdjustCustomTarget(-1.0) }
                    Text(
                        text = String.format(Locale.US, "%.0f", state.customTargetAge),
                        style = RidgeType.titleLg.copy(fontSize = 30.sp),
                        color = Ridge.brand,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.width(42.dp),
                    )
                    StepperCircleButton(label = "+", desc = "Raise goal") { onAdjustCustomTarget(1.0) }
                }
            }
        }
    }

    PlanOutcomeCard(state)
}

@Composable
private fun ModeCard(mode: PushMode, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    if (on) listOf(Ridge.brand.copy(alpha = 0.18f), Ridge.brand.copy(alpha = 0.06f))
                    else listOf(Ridge.glassFill, Ridge.glassFill),
                ),
            )
            .border(1.dp, if (on) Ridge.brand else Ridge.glassStroke, shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(14.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(if (on) Ridge.brand else Ridge.brand.copy(alpha = 0.12f)),
        ) {
            Icon(
                imageVector = remember(mode) { modeIcon(mode) },
                contentDescription = null,
                tint = if (on) Ridge.inkOnLiquid else Ridge.brand,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(mode.title, style = RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 22.sp), color = Ridge.ink)
        Text(mode.subtitle, style = RidgeType.bodySm.copy(fontSize = 12.sp), color = Ridge.inkMuted)
    }
}

@Composable
private fun PlanOutcomeCard(state: GoalSetupUiState) {
    val plan = state.plan
    val now = state.baseline.currentBodyAge
    val target = state.targetBodyAge
    val shape = RoundedCornerShape(Ridge.radiusLg)
    val chipColor = if (plan.realism.isFlagged) Ridge.stateLow else Ridge.brand
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Ridge.glassFill)
            .border(1.dp, Ridge.glassStroke, shape)
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.gy_plan_outcome), style = RidgeType.eyebrow, color = Ridge.inkMuted, modifier = Modifier.weight(1f))
            Text(
                text = plan.realism.chipLabel,
                style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                color = chipColor,
                modifier = Modifier
                    .clip(RoundedCornerShape(Ridge.radiusPill))
                    .background(chipColor.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
        val calendarAge = state.baseline.calendarAge
        val years = if (now != null && target != null) now - target else null
        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            OutcomeColumn(
                label = stringResource(R.string.gy_weeks),
                value = if (target != null) plan.weeks.toString() else "–",
                sub = if (target != null) {
                    stringResource(R.string.gy_at_pace, state.mode.paceLabel.lowercase(Locale.US))
                } else {
                    stringResource(R.string.gy_tick_a_change)
                },
                modifier = Modifier.weight(1f),
            )
            VerticalDivider(color = Ridge.glassStroke)
            OutcomeColumn(
                label = stringResource(R.string.gy_target),
                value = target?.let { String.format(Locale.US, "%.1f", it) } ?: "–",
                sub = now?.let { stringResource(R.string.gy_body_age_from, it) }.orEmpty(),
                valueColor = Ridge.brand,
                modifier = Modifier.weight(1f),
            )
            VerticalDivider(color = Ridge.glassStroke)
            OutcomeColumn(
                label = stringResource(R.string.gy_outcome),
                value = years?.let { String.format(Locale.US, "%.1f", it) } ?: "–",
                unit = if (years != null) stringResource(R.string.gy_years_unit) else "",
                sub = when {
                    target == null -> stringResource(R.string.gy_to_see_outcome)
                    calendarAge == null || target >= calendarAge -> stringResource(R.string.gy_younger_than_now)
                    else -> stringResource(R.string.gy_younger_under_age, calendarAge - target, calendarAge)
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun OutcomeColumn(
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier,
    unit: String = "",
    valueColor: Color = Ridge.ink,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier.padding(horizontal = 6.dp),
    ) {
        Text(label, style = RidgeType.eyebrow.copy(fontSize = 10.sp), color = Ridge.inkSubtle)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = RidgeType.titleLg.copy(fontSize = 30.sp, lineHeight = 34.sp), color = valueColor, maxLines = 1)
            if (unit.isNotEmpty()) {
                Text(unit, style = RidgeType.bodySm.copy(fontSize = 12.sp), color = Ridge.inkMuted, modifier = Modifier.padding(start = 3.dp, bottom = 4.dp))
            }
        }
        Text(
            text = sub,
            style = RidgeType.bodySm.copy(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Normal),
            color = Ridge.inkMuted,
            textAlign = TextAlign.Center,
        )
    }
}

/** Step 3 of `GoalSetup.dc.html`: the changes to tick, under a target that stays in view. */
@Composable
private fun Step3Activities(
    state: GoalSetupUiState,
    scrollPx: () -> Int,
    onToggleDriver: (BodyAgeDriverId) -> Unit,
) {
    TargetBodyAgeCard(state, scrollPx)

    Text(
        text = stringResource(R.string.gy_step3_intro),
        style = RidgeType.body,
        color = Ridge.inkMuted,
    )

    Text("YOUR CHANGES", style = RidgeType.eyebrow, color = Ridge.inkMuted, modifier = Modifier.padding(start = 4.dp))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (proj in state.plan.driverProjections) ChangeCard(proj, onClick = { onToggleDriver(proj.driver) })
    }

    Text(
        text = listOf(stringResource(R.string.gy_step3_footnote), GoalDecompositionEngine.CAVEAT_NOT_MEDICAL_ADVICE)
            .joinToString(" "),
        style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
        color = Ridge.inkSubtle,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

/** The plan's target, which holds 8 dp under the top of the page once the list scrolls past it. */
@Composable
private fun TargetBodyAgeCard(state: GoalSetupUiState, scrollPx: () -> Int) {
    var top by remember { mutableFloatStateOf(0f) }
    val now = state.baseline.currentBodyAge
    val target = state.targetBodyAge
    val shape = RoundedCornerShape(Ridge.radiusLg)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .onPlaced { top = it.positionInParent().y }
            .zIndex(1f)
            // The page's 16 dp top padding, less the 8 dp the card keeps above itself.
            .graphicsLayer { translationY = (scrollPx() - top - 8.dp.toPx()).coerceAtLeast(0f) }
            .clip(shape)
            .background(Ridge.bg200)
            .border(1.dp, Ridge.glassStroke, shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.gy_target_body_age), style = RidgeType.eyebrow, color = Ridge.inkMuted)
            Text(
                text = if (now != null && target != null) {
                    stringResource(R.string.gy_target_sub, state.plan.weeks, now - target)
                } else {
                    stringResource(R.string.gy_tick_for_target)
                },
                style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                color = Ridge.inkMuted,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = now?.let { String.format(Locale.US, "%.1f", it) } ?: "–",
                style = RidgeType.titleSm.copy(fontSize = 20.sp, fontWeight = FontWeight.Normal),
                color = Ridge.inkMuted,
            )
            Text("→", style = RidgeType.bodySm.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), color = Ridge.brand)
            Text(
                text = target?.let { String.format(Locale.US, "%.1f", it) } ?: "–",
                style = RidgeType.titleLg.copy(fontSize = 34.sp, lineHeight = 38.sp),
                color = Ridge.brand,
            )
        }
    }
}

@Composable
private fun ChangeCard(proj: GoalDecompositionEngine.DriverProjection, onClick: () -> Unit) {
    val d = proj.driver
    val on = proj.selected
    val shape = RoundedCornerShape(20.dp)
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(shape)
            .background(if (on) Ridge.brand.copy(alpha = 0.10f) else Ridge.glassFill)
            .border(1.dp, if (on) Ridge.brand else Ridge.glassStroke, shape)
            .clickable(role = Role.Checkbox, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(38.dp).clip(CircleShape).background(Ridge.brand.copy(alpha = 0.12f)),
        ) {
            Icon(
                imageVector = remember(d) { driverIcon(d) },
                contentDescription = null,
                tint = Ridge.brand,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.weight(1f)) {
            Text(d.shortTitle, style = RidgeType.body.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), color = Ridge.ink)
            val fromTo = if (proj.currentValue != null && proj.projectedValue != null) {
                val f = formatDriverValue(d, proj.currentValue)
                val t = formatDriverValue(d, proj.projectedValue)
                val suffix = if (d.unit == "%") "%" else " ${d.unit}"
                "$f → $t$suffix"
            } else {
                "Tracks automatically once baseline data arrives"
            }
            Text(fromTo, style = RidgeType.bodySm.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), color = if (on) Ridge.brand else Ridge.inkMuted)
            Text(d.rateDescription, style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal), color = Ridge.inkMuted)
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.fillMaxHeight()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(if (on) Ridge.brand else Color.Transparent)
                    .border(1.5.dp, if (on) Color.Transparent else Ridge.inkSubtle, CircleShape),
            ) {
                if (on) Text("✓", style = RidgeType.bodySm.copy(fontWeight = FontWeight.Bold), color = Ridge.inkOnLiquid)
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = stringResource(R.string.gy_driver_years, proj.individualGainRange.pointYears),
                style = RidgeType.titleSm.copy(fontSize = 16.sp),
                color = Ridge.brand,
            )
        }
    }
}

@Composable
private fun Step4WeeklyHabits(
    state: GoalSetupUiState,
    onToggleTemplate: (String) -> Unit,
) {
    Text(
        text = "Weekly habits for each driver you picked. Most tick themselves from your data.",
        style = RidgeType.body,
        color = Ridge.inkMuted,
    )

    for (driver in state.selectedDrivers) {
        val templates = GoalDecompositionEngine.templatesForDriver(driver)
        GlassCard(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                ) {
                    Text(driver.title, style = RidgeType.titleSm.copy(fontSize = 17.sp), color = Ridge.ink)
                    Text(driver.rateDescription, style = RidgeType.bodySm.copy(fontSize = 11.sp), color = Ridge.inkMuted)
                }
                for (tmpl in templates) {
                    HorizontalDivider(color = Ridge.glassStroke)
                    val checked = tmpl.id in state.enabledTemplateIds
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(tmpl.title, style = RidgeType.body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), color = Ridge.ink)
                            Text(tmpl.sourceLabel, style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal), color = Ridge.inkMuted)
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
    }

    Text(
        text = GoalDecompositionEngine.CAVEAT_NOT_MEDICAL_ADVICE,
        style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
        color = Ridge.inkSubtle,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Step5CheckInsAndExtras(
    state: GoalSetupUiState,
    onSelectReviewDay: (DayOfWeek) -> Unit,
    onToggleDailyNudge: (Boolean) -> Unit,
    onToggleAutoTick: (Boolean) -> Unit,
    onTogglePauseIll: (Boolean) -> Unit,
    onToggleSideGoal: (SideGoalId) -> Unit,
) {
    GlassCard(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Weekly review day", style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold), color = Ridge.ink)
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                ORDERED_DAYS.forEachIndexed { idx, day ->
                    val on = state.reviewDay == day
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (on) Ridge.brand else Color.Transparent)
                            .border(
                                width = 1.dp,
                                color = if (on) Ridge.brand else Ridge.glassStroke,
                                shape = RoundedCornerShape(12.dp),
                            )
                            .clickable(role = Role.RadioButton) { onSelectReviewDay(day) },
                    ) {
                        Text(
                            text = DAY_LETTERS[idx],
                            style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                            color = if (on) Ridge.inkOnLiquid else Ridge.inkMuted,
                        )
                    }
                }
            }

            OptionSwitchRow(
                title = "Daily nudge at 08:00",
                subtitle = "One line on today's habits",
                checked = state.dailyNudge,
                onCheckedChange = onToggleDailyNudge,
            )
            OptionSwitchRow(
                title = "Tick habits from my data",
                subtitle = "Sleep, workouts, lifts, Mindfulness",
                checked = state.autoTickFromData,
                onCheckedChange = onToggleAutoTick,
            )
            OptionSwitchRow(
                title = "Pause when I'm ill or travelling",
                subtitle = "Detected from your signals; you confirm",
                checked = state.pauseWhenIllOrTravelling,
                onCheckedChange = onTogglePauseIll,
            )
        }
    }

    Text(
        text = "ADD SIDE GOALS (OPTIONAL)",
        style = RidgeType.eyebrow,
        color = Ridge.inkMuted,
        modifier = Modifier.padding(start = 4.dp),
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (sg in SideGoalId.entries) {
            val on = sg in state.selectedSideGoals
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(Ridge.radiusPill))
                    .background(if (on) Ridge.brand.copy(alpha = 0.14f) else Color.Transparent)
                    .border(
                        width = 1.dp,
                        color = if (on) Ridge.brand else Ridge.glassStroke,
                        shape = RoundedCornerShape(Ridge.radiusPill),
                    )
                    .clickable(role = Role.Checkbox) { onToggleSideGoal(sg) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            ) {
                Text(
                    text = (if (on) "✓ " else "+ ") + sg.label,
                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                    color = if (on) Ridge.brand else Ridge.inkMuted,
                )
            }
        }
    }
}

@Composable
private fun OptionSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    HorizontalDivider(color = Ridge.glassStroke)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = RidgeType.body, color = Ridge.ink)
            Text(subtitle, style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal), color = Ridge.inkMuted)
        }
        RidgeToggle(checked = checked, onCheckedChange = onCheckedChange, contentDescription = title)
    }
}

@Composable
private fun Step6ReviewAndSave(state: GoalSetupUiState) {
    val plan = state.plan
    val currentAge = state.baseline.currentBodyAge
    val target = state.targetBodyAge
    val dayName = state.reviewDay.getDisplayName(TextStyle.FULL, Locale.getDefault())

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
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
        Text("GET YOUNGER", style = RidgeType.eyebrow, color = RidgeShade.c8FF3C6)
        val headline = if (currentAge != null && target != null) {
            String.format(Locale.US, "Body age %.1f → %.1f", currentAge, target)
        } else {
            "Get younger plan"
        }
        Text(headline, style = RidgeType.titleLg.copy(fontSize = 26.sp, lineHeight = 30.sp), color = Ridge.ink)
        Text(
            text = stringResource(R.string.gy_review_pace, state.mode.paceLabel, plan.weeks),
            style = RidgeType.bodySm,
            color = Ridge.inkMuted,
        )

        GoalWaypointSparkline(modifier = Modifier.fillMaxWidth().height(60.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (driver in state.selectedDrivers) {
                val enabled = GoalDecompositionEngine.templatesForDriver(driver)
                    .filter { it.id in state.enabledTemplateIds }
                val habitLine = enabled.joinToString(" · ") { it.title }.ifEmpty { "No habits switched on" }
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Ridge.bg000.copy(alpha = 0.45f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(driver.title, style = RidgeType.body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), color = Ridge.ink)
                    Text(habitLine, style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal), color = Ridge.inkMuted)
                }
            }
        }

        Text(
            text = "Review on ${dayName}s. Shows on Today's goals card and the Goals page in Hub.",
            style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
            color = Ridge.inkMuted,
        )
        Text(
            text = "${GoalDecompositionEngine.CAVEAT_TYPICAL_PACE} ${GoalDecompositionEngine.CAVEAT_NOT_MEDICAL_ADVICE}",
            style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
            color = Ridge.inkSubtle,
        )
    }
}

@Composable
internal fun GoalWaypointSparkline(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val pts = listOf(
            0.0f to 0.90f,
            0.10f to 0.68f,
            0.18f to 0.78f,
            0.28f to 0.48f,
            0.36f to 0.60f,
            0.46f to 0.40f,
            0.55f to 0.50f,
            0.66f to 0.28f,
            0.74f to 0.40f,
            0.85f to 0.22f,
            0.97f to 0.18f,
        )
        val path = Path().apply {
            pts.forEachIndexed { idx, (fx, fy) ->
                val x = fx * w
                val y = fy * h
                if (idx == 0) moveTo(x, y) else lineTo(x, y)
            }
        }
        drawPath(
            path = path,
            color = Ridge.inkMuted.copy(alpha = 0.6f),
            style = Stroke(
                width = 2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 10f)),
            ),
        )
        drawCircle(color = Ridge.brand, radius = 5.dp.toPx(), center = Offset(pts.first().first * w + 6f, pts.first().second * h))
        listOf(3, 6, 9).forEach { i ->
            val (fx, fy) = pts[i]
            drawCircle(color = Ridge.inkMuted, radius = 3.5.dp.toPx(), center = Offset(fx * w, fy * h))
        }
        val endX = pts.last().first * w
        val endY = pts.last().second * h
        drawLine(color = Ridge.ink, start = Offset(endX, endY), end = Offset(endX, endY - 12.dp.toPx()), strokeWidth = 1.6.dp.toPx())
    }
}

@Composable
internal fun StepperCircleButton(
    label: String,
    desc: String,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Ridge.glassFillStrong)
            .border(1.dp, Ridge.glassStroke, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = desc },
    ) {
        Text(
            text = label,
            style = RidgeType.titleSm.copy(fontWeight = FontWeight.Medium),
            color = Ridge.ink,
        )
    }
}

private fun formatDriverValue(driver: BodyAgeDriverId, value: Double): String =
    if (driver.decimalPlaces > 0) String.format(Locale.US, "%.${driver.decimalPlaces}f", value)
    else value.roundToInt().toString()
