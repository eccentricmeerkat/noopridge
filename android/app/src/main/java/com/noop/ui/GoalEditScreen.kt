package com.noop.ui

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.noop.ui.haptic.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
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
import com.noop.analytics.HydrationStore
import com.noop.data.GoalEventRow
import com.noop.data.GoalPeriodRow
import com.noop.data.GoalPrefs
import com.noop.data.GoalRow
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.GlassTone
import com.noop.ui.ridge.RidgeBackButton
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import com.noop.ui.ridge.RidgeSegmentedPills
import com.noop.ui.ridge.RidgeToggle
import com.noop.widget.GoalsWidgetSnapshotStore
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlin.math.max

/** Pure UI state for [GoalEditScreenContent], enabling deterministic Roborazzi visual snapshots. */
internal data class GoalEditUiState(
    val goalId: String = "",
    val title: String = "Nights of enough sleep",
    val description: String? = null,
    val metricKey: String = GoalEngine.METRIC_SLEEP_NIGHTS_7H,
    val kind: String = GoalRow.KIND_WEEKLY,
    val targetSi: Double = 5.0,
    val unit: String = "nights",
    val paused: Boolean = false,
    val showInTodayWidget: Boolean = true,
    val progress: GoalEngine.GoalProgress? = null,
    val history: List<GoalPeriodRow> = emptyList(),
    val validationError: String? = null,
    val canSave: Boolean = true,
    val bodyUnitSystem: UnitSystem = UnitSystem.METRIC,
    val distanceUnitSystem: UnitSystem = UnitSystem.METRIC,
    val notFound: Boolean = false,
    val saving: Boolean = false,
    /** RS-11c (D4): title of the long-term goal that generated this weekly goal; its target is then locked. */
    val lockedByGoalTitle: String? = null,
    val explainer: String? = null,
)

/**
 * Edit an existing Weekly or Monthly goal (`GoalEdit.dc.html`, `R2-S11-01`, `R2-S11-02`).
 *
 * Allows editing target, cadence (Weekly / Monthly), paused state, Today widget visibility,
 * archiving, and deleting with confirmation. Pushes live updates to [com.noop.widget.GoalsGlanceWidget].
 */
@Composable
fun GoalEditScreen(
    vm: AppViewModel,
    goalId: String,
    onBack: (() -> Unit)? = null,
    onSaved: () -> Unit = {},
    onDeleted: () -> Unit = {},
) {
    val context = LocalContext.current
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val handleBack: () -> Unit = {
        if (onBack != null) onBack() else backDispatcher?.onBackPressed()
    }
    val scope = rememberCoroutineScope()

    val allGoals by vm.repo.goalsAllFlow().collectAsStateWithLifecycle(initialValue = emptyList())
    val allPeriods by vm.repo.goalPeriodsAllFlow().collectAsStateWithLifecycle(initialValue = emptyList())
    val recentDays by vm.recentDays.collectAsStateWithLifecycle()
    val mindSessions by vm.repo.mindSessionsAllFlow().collectAsStateWithLifecycle(initialValue = emptyList())

    val existingGoal = remember(allGoals, goalId) { allGoals.firstOrNull { it.id == goalId } }
    val bodyUnit = remember { UnitPrefs.system(context) }
    val distanceUnit = remember { UnitPrefs.distanceSystem(context) }
    val weekStart = remember { GoalPrefs.weekStart(context) }
    val globalPaused = remember { GoalPrefs.paused(context) }
    val today = remember { LocalDate.now() }
    val zoneId = remember { ZoneId.systemDefault() }

    var initializedForId by remember { mutableStateOf<String?>(null) }
    var targetSi by remember { mutableDoubleStateOf(5.0) }
    var kind by remember { mutableStateOf(GoalRow.KIND_WEEKLY) }
    var paused by remember { mutableStateOf(false) }
    var showInWidget by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var dataSources by remember { mutableStateOf(GoalEngine.GoalDataSources()) }

    LaunchedEffect(existingGoal?.id) {
        val g = existingGoal ?: return@LaunchedEffect
        if (initializedForId != g.id) {
            initializedForId = g.id
            targetSi = g.target
            kind = if (g.kind == GoalRow.KIND_MONTHLY) GoalRow.KIND_MONTHLY else GoalRow.KIND_WEEKLY
            paused = g.status == GoalRow.STATUS_PAUSED
            val layout = TodayWidgetLayoutPrefs.load(context)
            val widgetType = if (kind == GoalRow.KIND_MONTHLY) TodayWidgetType.MONTHLY_GOALS else TodayWidgetType.WEEKLY_GOALS
            showInWidget = layout.widgets.any { it.type == widgetType }
        }
    }

    LaunchedEffect(recentDays, mindSessions, today) {
        val fromDate = today.minusDays(90)
        val fromIso = fromDate.toString()
        val toIso = today.toString()
        val fromSec = fromDate.atStartOfDay(zoneId).toEpochSecond()
        val toSec = today.plusDays(1).atStartOfDay(zoneId).toEpochSecond()
        val workouts = runCatching { vm.repo.workouts("my-whoop", fromSec, toSec, 1000) }.getOrDefault(emptyList())
        val liftSessions = runCatching { vm.repo.liftSessionsSince(fromSec) }.getOrDefault(emptyList())
        val sleepSessions = runCatching { vm.repo.sleepSessionsUnion("my-whoop", fromSec, toSec, 400) }.getOrDefault(emptyList())
        val appleDaily = runCatching { vm.repo.appleDaily("health-connect", fromIso, toIso) }.getOrDefault(emptyList())
        val hydrationRows = runCatching {
            vm.repo.metricSeries(HydrationStore.SOURCE_ID, HydrationStore.KEY, fromIso, toIso) +
                vm.repo.metricSeries(HydrationStore.SOURCE_ID, HydrationStore.KEY_IMPORTED, fromIso, toIso)
        }.getOrDefault(emptyList())
        val foodDays = runCatching { vm.repo.foodDaysInRange(fromIso, toIso) }.getOrDefault(emptyList())
        dataSources = GoalEngine.GoalDataSources(
            calorieRange = CalorieGoalProfile.rangeOrNull(context),
            dailyMetrics = recentDays,
            sleepSessions = sleepSessions,
            workouts = workouts,
            liftSessions = liftSessions,
            mindSessions = mindSessions,
            appleDaily = appleDaily,
            foodDays = foodDays,
            hydrationMlByDay = HydrationStore.sumByDay(hydrationRows),
        )
    }

    val draftGoal = remember(existingGoal, targetSi, kind, paused) {
        existingGoal?.copy(
            kind = kind,
            cadence = if (kind == GoalRow.KIND_MONTHLY) GoalRow.CADENCE_MONTHLY else GoalRow.CADENCE_WEEKLY,
            target = targetSi,
            status = if (paused) GoalRow.STATUS_PAUSED else GoalRow.STATUS_ACTIVE,
        )
    }

    val progress = remember(draftGoal, dataSources, allPeriods, today, weekStart, globalPaused) {
        val g = draftGoal ?: return@remember null
        GoalEngine.evaluateGoal(
            goal = g,
            sources = dataSources,
            today = today,
            weekStart = weekStart,
            zoneId = zoneId,
            persistedPeriods = allPeriods.filter { it.goalId == g.id },
            historyPeriods = 8,
            globalPaused = globalPaused,
        )
    }

    val validation = remember(existingGoal, kind, targetSi, allGoals) {
        val g = existingGoal ?: return@remember GoalValidation.ValidationResult()
        GoalValidation.validateEditedGoal(
            goalId = g.id,
            metricKey = g.metricKey,
            kind = kind,
            target = targetSi,
            unit = g.unit,
            title = g.title,
            existingGoals = allGoals,
        )
    }

    val step = remember(existingGoal) {
        existingGoal?.let { GoalValidation.stepFor(it.metricKey, it.unit) } ?: 1.0
    }

    suspend fun pushWidgetRefresh() {
        val freshGoals = vm.repo.goalsAll().filter { it.status != GoalRow.STATUS_ARCHIVED }
        val freshPeriods = vm.repo.goalPeriodsAll().groupBy { it.goalId }
        val eval = freshGoals.map { g ->
            GoalEngine.evaluateGoal(
                goal = g,
                sources = dataSources,
                today = today,
                weekStart = weekStart,
                zoneId = zoneId,
                persistedPeriods = freshPeriods[g.id].orEmpty(),
                globalPaused = globalPaused,
            )
        }
        val snap = GoalsWidgetSnapshotStore.fromProgress(
            progressList = eval,
            paused = globalPaused,
            bodyUnit = bodyUnit,
            distanceUnit = distanceUnit,
        )
        GoalsWidgetSnapshotStore.push(context, snap, force = true)
    }

    val state = if (existingGoal == null) {
        GoalEditUiState(goalId = goalId, notFound = true, canSave = false)
    } else {
        GoalEditUiState(
            goalId = existingGoal.id,
            title = existingGoal.title,
            description = GoalPrefs.resolveGoalDescription(context, existingGoal.id, existingGoal.metricKey),
            metricKey = existingGoal.metricKey,
            kind = kind,
            targetSi = targetSi,
            unit = existingGoal.unit,
            paused = paused,
            showInTodayWidget = showInWidget,
            progress = progress,
            history = progress?.history.orEmpty(),
            validationError = validation.firstMessage,
            canSave = validation.isValid && !saving,
            bodyUnitSystem = bodyUnit,
            distanceUnitSystem = distanceUnit,
            notFound = false,
            saving = saving,
            lockedByGoalTitle = existingGoal.parentGoalId?.let { pid -> allGoals.firstOrNull { it.id == pid }?.title },
            explainer = GoalEngine.metricExplainer(existingGoal.metricKey),
        )
    }

    GoalEditScreenContent(
        state = state,
        onBack = handleBack,
        onDecrementTarget = {
            val g = existingGoal ?: return@GoalEditScreenContent
            if (state.lockedByGoalTitle != null) return@GoalEditScreenContent
            targetSi = GoalValidation.clampTarget(targetSi - step, g.metricKey, kind, g.unit)
        },
        onIncrementTarget = {
            val g = existingGoal ?: return@GoalEditScreenContent
            if (state.lockedByGoalTitle != null) return@GoalEditScreenContent
            targetSi = GoalValidation.clampTarget(targetSi + step, g.metricKey, kind, g.unit)
        },
        onSelectCadence = { nextKind ->
            val g = existingGoal ?: return@GoalEditScreenContent
            if (state.lockedByGoalTitle != null) return@GoalEditScreenContent
            if (nextKind != kind) {
                kind = nextKind
                val spec = GoalValidation.specFor(g.metricKey)
                targetSi = spec?.defaultTarget(nextKind)
                    ?: GoalValidation.clampTarget(targetSi, g.metricKey, nextKind, g.unit)
            }
        },
        onDetach = {
            val g = existingGoal ?: return@GoalEditScreenContent
            scope.launch {
                val nowSec = System.currentTimeMillis() / 1000L
                runCatching {
                    vm.repo.upsertGoal(g.copy(parentGoalId = null, updatedAt = nowSec))
                    vm.repo.upsertGoalEvent(
                        GoalEventRow(
                            id = "gevt-${UUID.randomUUID().toString().take(8)}",
                            goalId = g.id,
                            type = GoalEventRow.TYPE_EDITED,
                            at = nowSec,
                            metaJson = """{"detachedFrom":"${g.parentGoalId}"}""",
                        ),
                    )
                }
            }
        },
        onToggleShowInWidget = { showInWidget = it },
        onTogglePaused = { paused = it },
        onSave = {
            val g = existingGoal ?: return@GoalEditScreenContent
            if (!validation.isValid || saving) return@GoalEditScreenContent
            saving = true
            scope.launch {
                val nowSec = System.currentTimeMillis() / 1000L
                val updated = g.copy(
                    kind = kind,
                    cadence = if (kind == GoalRow.KIND_MONTHLY) GoalRow.CADENCE_MONTHLY else GoalRow.CADENCE_WEEKLY,
                    target = targetSi,
                    status = if (paused) GoalRow.STATUS_PAUSED else GoalRow.STATUS_ACTIVE,
                    updatedAt = nowSec,
                )
                runCatching {
                    vm.repo.upsertGoal(updated)
                    vm.repo.upsertGoalEvent(
                        GoalEventRow(
                            id = "gevt-${UUID.randomUUID().toString().take(8)}",
                            goalId = g.id,
                            type = GoalEventRow.TYPE_EDITED,
                            at = nowSec,
                            metaJson = """{"prevTarget":${g.target},"newTarget":$targetSi,"status":"${updated.status}"}""",
                        ),
                    )
                    if (showInWidget) {
                        ensureGoalWidgetPlaced(context, kind)
                    }
                    pushWidgetRefresh()
                }
                saving = false
                onSaved()
            }
        },
        onArchive = {
            val g = existingGoal ?: return@GoalEditScreenContent
            if (saving) return@GoalEditScreenContent
            saving = true
            scope.launch {
                val nowSec = System.currentTimeMillis() / 1000L
                runCatching {
                    vm.repo.upsertGoal(g.copy(status = GoalRow.STATUS_ARCHIVED, updatedAt = nowSec))
                    pushWidgetRefresh()
                }
                saving = false
                onDeleted()
            }
        },
        onDelete = {
            val g = existingGoal ?: return@GoalEditScreenContent
            if (saving) return@GoalEditScreenContent
            saving = true
            scope.launch {
                runCatching {
                    vm.repo.deleteGoalPeriodsForGoal(g.id)
                    vm.repo.deleteGoalEventsForGoal(g.id)
                    vm.repo.deleteGoal(g.id)
                    pushWidgetRefresh()
                }
                saving = false
                onDeleted()
            }
        },
    )
}

/** Pure stateless UI for [GoalEditScreen], matching `GoalEdit.dc.html`. */
@Composable
internal fun GoalEditScreenContent(
    state: GoalEditUiState,
    onBack: () -> Unit = {},
    onDecrementTarget: () -> Unit = {},
    onIncrementTarget: () -> Unit = {},
    onSelectCadence: (String) -> Unit = {},
    onToggleShowInWidget: (Boolean) -> Unit = {},
    onTogglePaused: (Boolean) -> Unit = {},
    onDetach: () -> Unit = {},
    onSave: () -> Unit = {},
    onArchive: () -> Unit = {},
    onDelete: () -> Unit = {},
) {
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmArchive by remember { mutableStateOf(false) }

    val accent = metricAccentColor(state.metricKey)
    val imperialDist = state.distanceUnitSystem == UnitSystem.IMPERIAL
    val imperialBody = state.bodyUnitSystem == UnitSystem.IMPERIAL
    val displayTarget = GoalValidation.displayTarget(
        valueSi = state.targetSi,
        metricKey = state.metricKey,
        unit = state.unit,
        imperialDistance = imperialDist,
        imperialBody = imperialBody,
    )
    val displayUnit = GoalValidation.displayUnitLabel(
        metricKey = state.metricKey,
        unit = state.unit,
        imperialDistance = imperialDist,
        imperialBody = imperialBody,
    )
    val cadenceSubtitle = buildString {
        append(if (state.kind == GoalRow.KIND_MONTHLY) "Monthly goal" else "Weekly goal")
        if (state.paused) append(" · paused")
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Ridge.bg100),
    ) {
        // Snowy mountain hero backdrop (`GoalEdit.dc.html:28-29`)
        Box(modifier = Modifier.fillMaxWidth().height(340.dp)) {
            Image(
                painter = painterResource(id = R.drawable.ridge_goals_hero),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.30f,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(RidgeShade.c0B1921_a66, Ridge.bg100),
                        ),
                    ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 48.dp + BottomBarStyleStore.barHeightForContent()),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Header (`GoalEdit.dc.html:32-36`)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                RidgeBackButton(onClick = onBack, description = "Back to Goals")
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (state.notFound) "Goal not found" else state.title,
                        style = RidgeType.titleSm.copy(fontSize = 24.sp, lineHeight = 28.sp),
                        color = Ridge.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (!state.notFound) {
                        Text(
                            text = cadenceSubtitle,
                            style = RidgeType.bodySm,
                            color = Ridge.inkMuted,
                        )
                        if (state.explainer != null) {
                            Text(
                                text = state.explainer,
                                style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal),
                                color = Ridge.inkMuted,
                            )
                        }
                        if (!state.description.isNullOrBlank()) {
                            Text(
                                text = state.description,
                                style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal),
                                color = Ridge.inkSubtle,
                            )
                        }
                    }
                }
            }

            if (state.notFound) {
                GlassCard(modifier = Modifier.fillMaxWidth(), tone = GlassTone.Neutral) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "This goal may have been removed.",
                            style = RidgeType.body,
                            color = Ridge.inkMuted,
                        )
                        RidgeButton(
                            text = "Back to Goals",
                            onClick = onBack,
                            kind = RidgeButtonKind.Secondary,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            } else {
                // Current period summary card (`GoalEdit.dc.html:38-44`)
                state.progress?.let { prog ->
                    GoalEditCurrentPeriodCard(
                        progress = prog,
                        accent = accent,
                        bodyUnit = state.bodyUnitSystem,
                        distanceUnit = state.distanceUnitSystem,
                    )
                }

                // RS-11c (D4): a weekly goal made by a long-term goal keeps the target that goal needs.
                if (state.lockedByGoalTitle != null) {
                    GlassCard(modifier = Modifier.fillMaxWidth(), tone = GlassTone.Neutral) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(R.string.goal_edit_set_by, state.lockedByGoalTitle),
                                style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                                color = Ridge.ink,
                            )
                            Text(
                                text = stringResource(R.string.goal_edit_locked_body),
                                style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 17.sp),
                                color = Ridge.inkMuted,
                            )
                            RidgeButton(
                                text = stringResource(R.string.goal_edit_detach),
                                onClick = onDetach,
                                kind = RidgeButtonKind.Secondary,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                // Target & Cadence card (`GoalEdit.dc.html:46-57`)
                GlassCard(
                    modifier = Modifier.fillMaxWidth().then(if (state.lockedByGoalTitle != null) Modifier.alpha(0.45f) else Modifier),
                    tone = GlassTone.Neutral,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (state.kind == GoalRow.KIND_MONTHLY) "Monthly target" else "Weekly target",
                                    style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                                    color = Ridge.ink,
                                )
                                Text(
                                    text = "In $displayUnit",
                                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                                    color = Ridge.inkMuted,
                                )
                            }
                            GoalStepperCircleButton(
                                symbol = "−",
                                contentDescription = "Lower target",
                                onClick = onDecrementTarget,
                                sizeDp = 40,
                            )
                            Text(
                                text = GoalValidation.formatTargetDisplay(displayTarget),
                                style = RidgeType.numeralMd.copy(fontSize = 22.sp, lineHeight = 26.sp),
                                color = Ridge.ink,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.widthIn(min = 48.dp),
                            )
                            GoalStepperCircleButton(
                                symbol = "+",
                                contentDescription = "Raise target",
                                onClick = onIncrementTarget,
                                sizeDp = 40,
                            )
                        }

                        if (state.validationError != null) {
                            Text(
                                text = state.validationError,
                                style = RidgeType.bodySm.copy(fontSize = 12.sp),
                                color = Ridge.stateDepleted,
                            )
                        }

                        HorizontalDivider(color = Ridge.glassStroke, thickness = 1.dp)

                        Text(
                            text = "Cadence",
                            style = RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 22.sp),
                            color = Ridge.ink,
                        )
                        RidgeSegmentedPills(
                            items = listOf(GoalRow.KIND_WEEKLY, GoalRow.KIND_MONTHLY),
                            selected = state.kind,
                            onSelect = onSelectCadence,
                            label = { if (it == GoalRow.KIND_MONTHLY) "Monthly" else "Weekly" },
                            fill = true,
                        )
                    }
                }

                // Last 8 periods history bar chart (`GoalEdit.dc.html:59-66`)
                GoalEditHistoryCard(
                    history = state.history,
                    currentProgress = state.progress,
                    targetSi = state.targetSi,
                    accent = accent,
                    kind = state.kind,
                )

                // Toggles card (`GoalEdit.dc.html:68-70`)
                GlassCard(modifier = Modifier.fillMaxWidth(), tone = GlassTone.Neutral) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Show in the Today widget",
                                    style = RidgeType.body.copy(fontWeight = FontWeight.Medium),
                                    color = Ridge.ink,
                                )
                                Text(
                                    text = "Displays progress inside your Today Goals tile",
                                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                                    color = Ridge.inkMuted,
                                )
                            }
                            RidgeToggle(
                                checked = state.showInTodayWidget,
                                onCheckedChange = onToggleShowInWidget,
                                contentDescription = "Show in the Today widget",
                            )
                        }
                        HorizontalDivider(
                            color = Ridge.glassStroke,
                            thickness = 1.dp,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Pause this goal",
                                    style = RidgeType.body.copy(fontWeight = FontWeight.Medium),
                                    color = Ridge.ink,
                                )
                                Text(
                                    text = "Keeps history while you rest or recover",
                                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                                    color = Ridge.inkMuted,
                                )
                            }
                            RidgeToggle(
                                checked = state.paused,
                                onCheckedChange = onTogglePaused,
                                contentDescription = "Pause this goal",
                            )
                        }
                    }
                }

                // Primary Save CTA (`GoalEdit.dc.html:72`)
                RidgeButton(
                    text = if (state.saving) "Saving…" else "Done",
                    onClick = onSave,
                    kind = RidgeButtonKind.Primary,
                    enabled = state.canSave,
                    modifier = Modifier.fillMaxWidth(),
                )

                // Archive & Delete links (`GoalEdit.dc.html:73`)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Archive goal",
                        style = RidgeType.body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                        color = Ridge.inkMuted,
                        modifier = Modifier
                            .clickable(role = Role.Button) { confirmArchive = true }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                    )
                    Text(
                        text = "Delete goal",
                        style = RidgeType.body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                        color = Ridge.stateDepleted,
                        modifier = Modifier
                            .clickable(role = Role.Button) { confirmDelete = true }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                    )
                }

                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (confirmArchive) {
        AlertDialog(
            onDismissRequest = { confirmArchive = false },
            containerColor = Ridge.bg200,
            titleContentColor = Ridge.ink,
            textContentColor = Ridge.inkMuted,
            title = { Text("Archive this goal?", style = RidgeType.titleSm) },
            text = {
                Text(
                    "Archiving removes ${state.title} from active tracking and your Home Screen widget, while keeping past history.",
                    style = RidgeType.body,
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmArchive = false; onArchive() }) {
                    Text("Archive", color = Ridge.brand)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmArchive = false }) {
                    Text("Cancel", color = Ridge.inkMuted)
                }
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = Ridge.bg200,
            titleContentColor = Ridge.ink,
            textContentColor = Ridge.inkMuted,
            title = { Text("Delete this goal?", style = RidgeType.titleSm) },
            text = {
                Text(
                    "Permanently delete ${state.title} and its period history? This cannot be undone.",
                    style = RidgeType.body,
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text("Delete", color = Ridge.stateDepleted)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Cancel", color = Ridge.inkMuted)
                }
            },
        )
    }
}

@Composable
private fun GoalEditCurrentPeriodCard(
    progress: GoalEngine.GoalProgress,
    accent: Color,
    bodyUnit: UnitSystem,
    distanceUnit: UnitSystem,
) {
    val badgeColor = when (progress.status) {
        GoalEngine.PaceStatus.REACHED, GoalEngine.PaceStatus.ON_TRACK -> Ridge.brand
        GoalEngine.PaceStatus.CLOSE -> Ridge.charge
        GoalEngine.PaceStatus.BEHIND -> Ridge.stateDepleted
        GoalEngine.PaceStatus.PAUSED -> Ridge.inkMuted
        GoalEngine.PaceStatus.NO_DATA -> Ridge.inkSubtle
    }
    GlassCard(modifier = Modifier.fillMaxWidth(), tone = GlassTone.Neutral) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formatGoalCount(progress, bodyUnit, distanceUnit),
                    style = RidgeType.numeralMd.copy(fontSize = 24.sp, lineHeight = 28.sp),
                    color = Ridge.ink,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(Ridge.radiusPill))
                        .background(badgeColor.copy(alpha = 0.12f))
                        .border(1.dp, badgeColor.copy(alpha = 0.40f), RoundedCornerShape(Ridge.radiusPill))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = progress.status.label,
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = badgeColor,
                    )
                }
            }

            // Progress bar with white pace tick
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(190, 220, 235).copy(alpha = 0.14f)),
            ) {
                if (progress.progressFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.progressFraction.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(4.dp))
                            .background(accent),
                    )
                }
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val x = size.width * progress.paceFraction.coerceIn(0.02f, 0.98f)
                    drawLine(
                        color = RidgeShade.cF5EFE4,
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 2.dp.toPx(),
                    )
                }
            }

            val daysNote = when {
                progress.daysLeft == 0 -> "Last day of this period"
                progress.daysLeft == 1 -> "1 day left in this period"
                else -> "${progress.daysLeft} days left in this period"
            }
            Text(
                text = if (progress.currentStreak > 0) {
                    "$daysNote · ${progress.currentStreak}-period streak"
                } else {
                    daysNote
                },
                style = RidgeType.bodySm.copy(fontSize = 12.sp),
                color = Ridge.inkMuted,
            )
        }
    }
}

@Composable
private fun GoalEditHistoryCard(
    history: List<GoalPeriodRow>,
    currentProgress: GoalEngine.GoalProgress?,
    targetSi: Double,
    accent: Color,
    kind: String,
) {
    val label = if (kind == GoalRow.KIND_MONTHLY) "Last 8 months" else "Last 8 weeks"
    val recent = history.takeLast(7)
    val hitCount = recent.count { it.met }
    // RS-11c (C14): with no completed period yet, show what the chart looks like once there is data, clearly marked.
    val isSample = recent.isEmpty()
    val sampleValues: List<Pair<Double?, Boolean>> = listOf(0.55, 0.8, 1.0, 0.7, 1.05, 0.9, 1.0).map { f ->
        (targetSi * f) to (f >= 1.0)
    }
    val values: List<Pair<Double?, Boolean>> = (if (isSample) sampleValues else recent.map { it.value to it.met }) +
        listOf((currentProgress?.value) to (currentProgress?.met == true))
    val maxVal = max(
        targetSi * 1.15,
        values.mapNotNull { it.first }.maxOrNull() ?: targetSi,
    ).coerceAtLeast(1.0)

    GlassCard(modifier = Modifier.fillMaxWidth(), tone = GlassTone.Neutral) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = label,
                    style = RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 22.sp),
                    color = Ridge.ink,
                )
                Text(
                    text = if (isSample) stringResource(R.string.goal_edit_sample_hint) else "$hitCount of ${recent.size} hit",
                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                    color = Ridge.inkMuted,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(88.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().then(if (isSample) Modifier.alpha(0.5f) else Modifier),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    values.forEachIndexed { idx, (v, met) ->
                        val isCurrent = idx == values.lastIndex
                        val frac = if (v != null && v > 0.0) (v / maxVal).toFloat().coerceIn(0.06f, 1f) else 0.06f
                        val barColor = when {
                            isCurrent -> accent.copy(alpha = 0.45f)
                            v == null -> Color(190, 220, 235).copy(alpha = 0.10f)
                            met -> accent
                            else -> Color(190, 220, 235).copy(alpha = 0.22f)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(frac)
                                .clip(RoundedCornerShape(4.dp))
                                .background(barColor)
                                .then(
                                    if (isCurrent) {
                                        Modifier.border(1.5.dp, accent, RoundedCornerShape(4.dp))
                                    } else {
                                        Modifier
                                    },
                                ),
                        )
                    }
                }
                // Dashed target line
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val y = size.height * (1f - (targetSi / maxVal).toFloat().coerceIn(0.05f, 0.95f))
                    drawLine(
                        color = RidgeShade.cF5EFE4_a99,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("earlier", style = RidgeType.tab, color = Ridge.inkSubtle)
                Text("dashed line = target", style = RidgeType.tab, color = Ridge.inkSubtle)
                Text(
                    if (kind == GoalRow.KIND_MONTHLY) "this month" else "this week",
                    style = RidgeType.tab,
                    color = Ridge.inkSubtle,
                )
            }
        }
    }
}
