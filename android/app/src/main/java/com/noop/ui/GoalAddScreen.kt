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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.NightlightRound
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.analytics.GoalEngine
import com.noop.analytics.GoalValidation
import com.noop.data.GoalEventRow
import com.noop.data.GoalPrefs
import com.noop.data.GoalRow
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.GlassTone
import com.noop.ui.ridge.RidgeBackButton
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import com.noop.ui.ridge.RidgeEyebrow
import com.noop.ui.ridge.RidgeSegmentedPills
import com.noop.ui.ridge.RidgeToggle
import com.noop.widget.GoalsWidgetSnapshotStore
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID

/** Pure UI state for [GoalAddScreenContent], enabling deterministic Roborazzi visual snapshots. */
internal data class GoalAddUiState(
    val kind: String = GoalRow.KIND_WEEKLY,
    val selectedMetricKey: String = GoalEngine.METRIC_WORKOUTS_COUNT,
    /** Target in canonical SI/storage units. */
    val targetSi: Double = 3.0,
    val showInTodayWidget: Boolean = true,
    /** Metric keys already active for [kind] (shown with an "Active" pill and blocked from duplicate creation). */
    val activeMetricKeysForKind: Set<String> = emptySet(),
    val validationError: String? = null,
    val canCreate: Boolean = true,
    val bodyUnitSystem: UnitSystem = UnitSystem.METRIC,
    val distanceUnitSystem: UnitSystem = UnitSystem.METRIC,
    val saving: Boolean = false,
)

/**
 * Create a new Weekly or Monthly goal (`GoalAdd.dc.html`, `R2-S11-01`, `R2-S11-02`).
 *
 * Saves directly into Room (`WhoopRepository.upsertGoal`), optionally ensures the matching
 * Today widget tile is placed, and refreshes [com.noop.widget.GoalsGlanceWidget].
 */
@Composable
fun GoalAddScreen(
    vm: AppViewModel,
    initialKind: String = GoalRow.KIND_WEEKLY,
    onBack: (() -> Unit)? = null,
    onSaved: (goalId: String) -> Unit = {},
) {
    val context = LocalContext.current
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val handleBack: () -> Unit = {
        if (onBack != null) onBack() else backDispatcher?.onBackPressed()
    }
    val scope = rememberCoroutineScope()

    val existingGoals by vm.repo.goalsAllFlow().collectAsStateWithLifecycle(initialValue = emptyList())
    val bodyUnit = remember { UnitPrefs.system(context) }
    val distanceUnit = remember { UnitPrefs.distanceSystem(context) }

    val normalizedInitKind = if (initialKind == GoalRow.KIND_MONTHLY) GoalRow.KIND_MONTHLY else GoalRow.KIND_WEEKLY
    var kind by remember { mutableStateOf(normalizedInitKind) }
    var selectedMetricKey by remember { mutableStateOf(GoalValidation.WEEKLY_MONTHLY_CATALOG.first().metricKey) }
    var targetSi by remember {
        mutableDoubleStateOf(
            GoalValidation.specFor(selectedMetricKey)?.defaultTarget(normalizedInitKind) ?: 3.0,
        )
    }
    var showInWidget by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }

    val spec = remember(selectedMetricKey) {
        GoalValidation.specFor(selectedMetricKey) ?: GoalValidation.WEEKLY_MONTHLY_CATALOG.first()
    }
    val activeKeysForKind = remember(existingGoals, kind) {
        existingGoals
            .filter { it.status != GoalRow.STATUS_ARCHIVED && it.kind.equals(kind, ignoreCase = true) }
            .map { it.metricKey }
            .toSet()
    }
    val validation = remember(selectedMetricKey, kind, targetSi, spec, existingGoals) {
        GoalValidation.validateNewGoal(
            metricKey = spec.metricKey,
            kind = kind,
            target = targetSi,
            unit = spec.unit,
            title = spec.title,
            existingGoals = existingGoals,
        )
    }

    val state = GoalAddUiState(
        kind = kind,
        selectedMetricKey = spec.metricKey,
        targetSi = targetSi,
        showInTodayWidget = showInWidget,
        activeMetricKeysForKind = activeKeysForKind,
        validationError = validation.firstMessage,
        canCreate = validation.isValid && !saving,
        bodyUnitSystem = bodyUnit,
        distanceUnitSystem = distanceUnit,
        saving = saving,
    )

    GoalAddScreenContent(
        state = state,
        onBack = handleBack,
        onSelectKind = { nextKind ->
            if (nextKind != kind) {
                kind = nextKind
                targetSi = spec.defaultTarget(nextKind)
            }
        },
        onSelectMetric = { nextKey ->
            val nextSpec = GoalValidation.specFor(nextKey) ?: return@GoalAddScreenContent
            selectedMetricKey = nextSpec.metricKey
            targetSi = nextSpec.defaultTarget(kind)
        },
        onDecrementTarget = {
            targetSi = GoalValidation.clampTarget(
                target = targetSi - spec.step,
                metricKey = spec.metricKey,
                kind = kind,
                unit = spec.unit,
            )
        },
        onIncrementTarget = {
            targetSi = GoalValidation.clampTarget(
                target = targetSi + spec.step,
                metricKey = spec.metricKey,
                kind = kind,
                unit = spec.unit,
            )
        },
        onToggleShowInWidget = { showInWidget = it },
        onCreate = {
            if (!validation.isValid || saving) return@GoalAddScreenContent
            saving = true
            scope.launch {
                val nowSec = System.currentTimeMillis() / 1000L
                val id = "goal-${UUID.randomUUID().toString().take(8)}"
                val cadence = if (kind == GoalRow.KIND_MONTHLY) GoalRow.CADENCE_MONTHLY else GoalRow.CADENCE_WEEKLY
                val nextSort = (existingGoals.filter { it.kind == kind }.maxOfOrNull { it.sortOrder } ?: -1) + 1
                val row = GoalRow(
                    id = id,
                    kind = kind,
                    parentGoalId = null,
                    title = spec.title,
                    metricKey = spec.metricKey,
                    comparator = spec.comparator,
                    target = targetSi,
                    unit = spec.unit,
                    cadence = cadence,
                    mode = null,
                    startDate = LocalDate.now().toString(),
                    endDate = null,
                    status = GoalRow.STATUS_ACTIVE,
                    sortOrder = nextSort,
                    createdAt = nowSec,
                    updatedAt = nowSec,
                )
                runCatching {
                    vm.repo.upsertGoal(row)
                    vm.repo.upsertGoalEvent(
                        GoalEventRow(
                            id = "gevt-${UUID.randomUUID().toString().take(8)}",
                            goalId = id,
                            type = GoalEventRow.TYPE_EDITED,
                            at = nowSec,
                            metaJson = """{"action":"created","target":$targetSi,"kind":"$kind"}""",
                        ),
                    )
                    if (showInWidget) {
                        ensureGoalWidgetPlaced(context, kind)
                    }
                    // Immediately push updated snapshot to Home Screen Glance widget.
                    val allAfter = vm.repo.goalsAll()
                    val today = LocalDate.now()
                    val weekStart = GoalPrefs.weekStart(context)
                    val paused = GoalPrefs.paused(context)
                    val evaluated = allAfter
                        .filter { it.status != GoalRow.STATUS_ARCHIVED }
                        .map { g ->
                            GoalEngine.evaluateGoal(
                                goal = g,
                                sources = GoalEngine.GoalDataSources(),
                                today = today,
                                weekStart = weekStart,
                                globalPaused = paused,
                            )
                        }
                    val snap = GoalsWidgetSnapshotStore.fromProgress(
                        progressList = evaluated,
                        paused = paused,
                        bodyUnit = bodyUnit,
                        distanceUnit = distanceUnit,
                    )
                    GoalsWidgetSnapshotStore.push(context, snap, force = true)
                }
                saving = false
                onSaved(id)
            }
        },
    )
}

/** Pure stateless UI for [GoalAddScreen], matching `GoalAdd.dc.html`. */
@Composable
internal fun GoalAddScreenContent(
    state: GoalAddUiState,
    onBack: () -> Unit = {},
    onSelectKind: (String) -> Unit = {},
    onSelectMetric: (String) -> Unit = {},
    onDecrementTarget: () -> Unit = {},
    onIncrementTarget: () -> Unit = {},
    onToggleShowInWidget: (Boolean) -> Unit = {},
    onCreate: () -> Unit = {},
) {
    val spec = GoalValidation.specFor(state.selectedMetricKey) ?: GoalValidation.WEEKLY_MONTHLY_CATALOG.first()
    val imperialDist = state.distanceUnitSystem == UnitSystem.IMPERIAL
    val imperialBody = state.bodyUnitSystem == UnitSystem.IMPERIAL
    val displayTarget = GoalValidation.displayTarget(
        valueSi = state.targetSi,
        metricKey = spec.metricKey,
        unit = spec.unit,
        imperialDistance = imperialDist,
        imperialBody = imperialBody,
    )
    val displayUnit = GoalValidation.displayUnitLabel(
        metricKey = spec.metricKey,
        unit = spec.unit,
        imperialDistance = imperialDist,
        imperialBody = imperialBody,
    )
    val periodLabel = if (state.kind == GoalRow.KIND_MONTHLY) "a month" else "a week"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Ridge.bg100),
    ) {
        // Snowy mountain hero backdrop (`GoalAdd.dc.html:28-29`)
        Box(modifier = Modifier.fillMaxWidth().height(340.dp)) {
            Image(
                painter = painterResource(id = R.drawable.ridge_goals_hero),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.35f,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                RidgeShade.c0B1921_a66,
                                Ridge.bg100,
                            ),
                        ),
                    ),
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // Scrollable picker region
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RidgeBackButton(onClick = onBack, description = "Back to Goals")
                    Text(
                        text = "Add a goal",
                        style = RidgeType.titleLg,
                        color = Ridge.ink,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                }

                // Weekly / Monthly period pill switcher
                RidgeSegmentedPills(
                    items = listOf(GoalRow.KIND_WEEKLY, GoalRow.KIND_MONTHLY),
                    selected = state.kind,
                    onSelect = onSelectKind,
                    label = { if (it == GoalRow.KIND_MONTHLY) "Monthly" else "Weekly" },
                    fill = true,
                )

                RidgeEyebrow("What to track", modifier = Modifier.padding(horizontal = 4.dp))

                // Metric catalog glass card
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    tone = GlassTone.Neutral,
                    radius = Ridge.radiusLg,
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
                        GoalValidation.WEEKLY_MONTHLY_CATALOG.forEachIndexed { index, item ->
                            if (index > 0) {
                                HorizontalDivider(color = Ridge.glassStroke, thickness = 1.dp)
                            }
                            val selected = item.metricKey == spec.metricKey
                            val alreadyActive = item.metricKey in state.activeMetricKeysForKind
                            GoalCatalogRow(
                                spec = item,
                                selected = selected,
                                alreadyActive = alreadyActive,
                                onClick = { onSelectMetric(item.metricKey) },
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
            }

            // Docked bottom target bar (`GoalAdd.dc.html:52-63`)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(RidgeShade.c1A2C35, RidgeShade.c111C22),
                        ),
                    )
                    .border(
                        width = 1.dp,
                        color = Ridge.glassStroke,
                        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                    )
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + BottomBarStyleStore.barHeightForContent()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        RidgeEyebrow("${spec.title} · $periodLabel")
                        if (spec.hint.isNotEmpty()) {
                            Text(
                                text = spec.hint,
                                style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp),
                                color = Ridge.inkMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GoalStepperCircleButton(
                            symbol = "−",
                            contentDescription = "Lower target",
                            onClick = onDecrementTarget,
                        )
                        Column(
                            modifier = Modifier.widthIn(min = 68.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = GoalValidation.formatTargetDisplay(displayTarget),
                                style = RidgeType.numeralMd.copy(fontSize = 24.sp, lineHeight = 28.sp),
                                color = Ridge.ink,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                            )
                            Text(
                                text = displayUnit,
                                style = RidgeType.tab,
                                color = Ridge.inkMuted,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                            )
                        }
                        GoalStepperCircleButton(
                            symbol = "+",
                            contentDescription = "Raise target",
                            onClick = onIncrementTarget,
                        )
                    }
                }

                if (state.validationError != null) {
                    Text(
                        text = state.validationError,
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp),
                        color = Ridge.stateDepleted,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Show in the Today widget",
                        style = RidgeType.body.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                        color = Ridge.ink,
                        modifier = Modifier.weight(1f),
                    )
                    RidgeToggle(
                        checked = state.showInTodayWidget,
                        onCheckedChange = onToggleShowInWidget,
                        contentDescription = "Show in the Today widget",
                    )
                }

                RidgeButton(
                    text = if (state.saving) "Creating…" else "Create goal",
                    onClick = onCreate,
                    kind = RidgeButtonKind.Primary,
                    enabled = state.canCreate,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun GoalCatalogRow(
    spec: GoalValidation.MetricSpec,
    selected: Boolean,
    alreadyActive: Boolean,
    onClick: () -> Unit,
) {
    val accent = metricAccentColor(spec.metricKey)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (alreadyActive) 0.55f else 1f)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = goalMetricIcon(spec.metricKey),
                contentDescription = null,
                tint = Ridge.inkOnLiquid,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = spec.title,
                    style = RidgeType.body.copy(
                        fontSize = 16.sp,
                        lineHeight = 21.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = Ridge.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (alreadyActive) {
                    Text(
                        text = "Active",
                        style = RidgeType.eyebrow.copy(fontSize = 10.sp),
                        color = Ridge.brand,
                    )
                }
            }
            Text(
                text = spec.subtitle,
                style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = Ridge.inkMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .then(
                    if (selected) {
                        Modifier.background(Ridge.brand)
                    } else {
                        Modifier.border(1.5.dp, Ridge.glassStroke, CircleShape)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = "Selected",
                    tint = Ridge.inkOnLiquid,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
internal fun GoalStepperCircleButton(
    symbol: String,
    contentDescription: String,
    onClick: () -> Unit,
    sizeDp: Int = 44,
) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(Ridge.glassFillStrong)
            .border(1.dp, Ridge.glassStroke, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol,
            style = RidgeType.body.copy(fontSize = 22.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
            color = Ridge.ink,
        )
    }
}

internal fun goalMetricIcon(metricKey: String): ImageVector = when (metricKey) {
    GoalEngine.METRIC_WORKOUTS_COUNT -> Icons.Filled.DirectionsRun
    GoalEngine.METRIC_ACTIVE_MINUTES -> Icons.Filled.Timer
    GoalEngine.METRIC_DISTANCE_KM -> Icons.Filled.Route
    GoalEngine.METRIC_STEPS_DAILY, GoalEngine.METRIC_STEPS_AVERAGE -> Icons.Filled.DirectionsWalk
    GoalEngine.METRIC_SLEEP_NIGHTS_7H -> Icons.Filled.NightlightRound
    GoalEngine.METRIC_SLEEP_REGULARITY -> Icons.Filled.Schedule
    GoalEngine.METRIC_ZONE2_MINUTES, GoalEngine.METRIC_RESTING_HR, GoalEngine.METRIC_VO2_MAX -> Icons.Filled.Favorite
    GoalEngine.METRIC_STRENGTH_SESSIONS -> Icons.Filled.FitnessCenter
    GoalEngine.METRIC_REST_DAYS -> Icons.Filled.Spa
    GoalEngine.METRIC_HYDRATION_ML -> Icons.Filled.WaterDrop
    GoalEngine.METRIC_MINDFUL_MINUTES, GoalEngine.METRIC_STRESS_AVG -> Icons.Filled.SelfImprovement
    GoalEngine.METRIC_EFFORT_TARGET_DAYS -> Icons.Filled.LocalFireDepartment
    else -> Icons.Filled.DirectionsRun
}

/** Ensure the Weekly or Monthly Goals tile is present on the Today 2.0 widget grid when opted in. */
internal fun ensureGoalWidgetPlaced(context: android.content.Context, kind: String) {
    val targetType = if (kind == GoalRow.KIND_MONTHLY) {
        TodayWidgetType.MONTHLY_GOALS
    } else {
        TodayWidgetType.WEEKLY_GOALS
    }
    val current = TodayWidgetLayoutPrefs.load(context)
    if (current.widgets.none { it.type == targetType }) {
        val updated = current.copy(
            widgets = current.widgets + TodayWidgetPlacement(
                id = targetType.raw,
                type = targetType,
                size = targetType.defaultSize,
            ),
        )
        TodayWidgetLayoutPrefs.save(context, updated)
    }
}
