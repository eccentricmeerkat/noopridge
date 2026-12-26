package com.noop.ui

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.Layout
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.key
import com.noop.ui.ridge.AchievementBadge
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import com.noop.R
import java.time.ZoneId
import java.time.LocalDate
import com.noop.ui.ridge.RidgeIcons
import com.noop.analytics.WidgetLimit
import com.noop.analytics.FoodAnalytics
import com.noop.analytics.DetoxKind
import com.noop.analytics.CalorieGoal
import com.noop.analytics.CaffeineIntake
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.noop.analytics.AchievementCatalog
import com.noop.analytics.GoalEngine
import com.noop.data.AchievementRow
import com.noop.data.GoalRow
import com.noop.ui.ridge.AchievementBadgeState
import com.noop.ui.ridge.AchievementBadgeTier
import com.noop.ui.ridge.AchievementTierHexagon
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import com.noop.ui.ridge.RidgeEyebrow
import com.noop.ui.ridge.RidgeSheet
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

// MARK: - Today 2.0 In-App Widget Grid (R2-S2-03, R2-S2-07, D2-04, D2-19, TodayWidgets.dc.html)

/** Live data snapshot supplied by [TodayScreen] to the widget grid (no fabricated numbers). */
internal data class TodayWidgetsData(
    val hydrationMl: Double = 0.0,
    val hydrationGoalMl: Int = 2500,
    val stepsToday: Int? = null,
    val caloriesBurned: Double? = null,
    /** Food energy logged on the selected day (from Health Connect meals), null when nothing is logged. */
    val kcalEaten: Double? = null,
    /** RS-11b: whole minutes of mind sessions (Ridge and imported) on the selected day. */
    val mindfulMinToday: Int = 0,
    /** RS-11f: today's Effort, stored 0-100, and the display scale. */
    val effort: Double? = null,
    /** Today's Charge: the Effort target is derived from it, the same way as the Effort sheet's "Today's target". */
    val charge: Double? = null,
    /** RS-11f: minutes in heart-rate zone 2, and in zones 4 plus 5, across the day's workouts. */
    val zone2Min: Double = 0.0,
    val zone45Min: Double = 0.0,
    val caffeineMgToday: Int = 0,
    val caffeineActiveMg: Int = 0,
    val sleepAsleepMin: Double? = null,
    val sleepNeedMin: Double? = null,
    val sleepAwakeMin: Double? = null,
    val sleepRemMin: Double? = null,
    val sleepLightMin: Double? = null,
    val sleepDeepMin: Double? = null,
    val sleepWindowLabel: String? = null,
    val weightKg: Double? = null,
    val bodyAge: Double? = null,
    val strapBatteryPct: Int? = null,
    /** R2-S11-03: Live evaluated goals from Room Flow + GoalEngine. */
    val goalProgress: List<GoalEngine.GoalProgress> = emptyList(),
    val goalsPaused: Boolean = false,
    val achievements: List<AchievementRow> = emptyList(),
    val pinnedAchievementId: String? = null,
    val bodyUnitSystem: UnitSystem = UnitSystem.METRIC,
    val distanceUnitSystem: UnitSystem = UnitSystem.METRIC,
    /** RS-12a: the logical day on screen, the moment the figures are for, and the waking day the curves run across. */
    val today: LocalDate = LocalDate.now(),
    val nowTs: Long = System.currentTimeMillis() / 1000L,
    val wakeTs: Long = today.atTime(7, 0).atZone(ZoneId.systemDefault()).toEpochSecond(),
    val bedTs: Long = today.atTime(23, 0).atZone(ZoneId.systemDefault()).toEpochSecond(),
    /** The planned bedtime as a minute of day, null until there is a plan; the countdown shows a dash without one. */
    val bedMin: Int? = null,
    val extras: TodayWidgetsExtras = TodayWidgetsExtras(),
    val targets: WidgetTargets = WidgetTargets(),
    val limits: Map<WidgetLimit, Double> = emptyMap(),
    val caloriePlan: CalorieGoal.Plan? = null,
    val caffeineIntakes: List<CaffeineIntake> = emptyList(),
    /** Extra water a hard day adds to the target, in millilitres. */
    val extraWaterMl: Int = 0,
    val bodyAgeDrivers: List<Driver> = emptyList(),
) {
    val eatenKcal: Double? get() = extras.food?.energyKcal ?: kcalEaten
    val caffeineLoggedToday: Boolean
        get() = caffeineIntakes.any { caffeineJournalDayKey(it.atEpochSec) == today.toString() }

    /** Protein's share of the energy burned at rest and in a light day, as Food splits it; the day's own burn without a profile. */
    val proteinTargetG: Double? get() = (caloriePlan?.maintenance ?: caloriesBurned)?.let { FoodAnalytics.proteinTargetG(it) }
    val bodyAgeGoal: GoalEngine.GoalProgress?
        get() = goalProgress.firstOrNull { it.goal.kind == GoalRow.KIND_LONG && it.goal.metricKey == GoalEngine.METRIC_BODY_AGE }
}

/** Where widget taps go. In edit mode none of these is called. */
internal data class TodayWidgetActions(
    val onAddWater250ml: () -> Unit = {},
    val onAddCoffee: () -> Unit = {},
    val onOpenHydration: () -> Unit = {},
    val onOpenSleep: () -> Unit = {},
    val onOpenTrends: () -> Unit = {},
    val onOpenJournal: (focus: String?) -> Unit = {},
    val onOpenProfile: () -> Unit = {},
    val onOpenDevices: () -> Unit = {},
    val onOpenBaseline: () -> Unit = {},
    val onOpenFood: () -> Unit = {},
    val onOpenMind: () -> Unit = {},
    val onOpenGoals: () -> Unit = {},
    val onOpenGoalDetail: (goalId: String) -> Unit = {},
    val onOpenAchievements: () -> Unit = {},
    val onOpenWorkouts: () -> Unit = {},
    val onOpenMuscleMap: () -> Unit = {},
    /** A [MetricCatalog] key, opened on its own page. */
    val onOpenMetric: (key: String) -> Unit = {},
    val onPinAchievement: ((placementId: String, badgeId: String) -> Unit)? = null,
    val onSetLimit: (WidgetLimit, Double) -> Unit = { _, _ -> },
    /** The library is open: its previews need readings the placed widgets may not. */
    val onLibraryOpened: () -> Unit = {},
)

private val GRID_COL_GAP: Dp = 10.dp
private val GRID_ROW_GAP: Dp = 12.dp

@Composable
internal fun TodayWidgetGridSection(
    layout: TodayWidgetLayoutV2,
    data: TodayWidgetsData,
    listState: LazyListState,
    actions: TodayWidgetActions,
    onLayoutChange: (TodayWidgetLayoutV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Edit mode is the jiggle mode entered by holding a widget; the library is its own sheet.
    var editMode by remember { mutableStateOf(false) }
    var libraryOpen by remember { mutableStateOf(false) }
    var dragPhase by remember { mutableStateOf<WidgetDragPhase>(WidgetDragPhase.Idle) }
    var configuringId by remember { mutableStateOf<String?>(null) }
    // False from the moment a hold counts until the finger lifts, so letting go of a held widget doesn't also tap it.
    var tapsCount by remember { mutableStateOf(true) }
    var pickingAchievementPlacementId by remember { mutableStateOf<String?>(null) }
    val tileBounds = remember { mutableStateMapOf<String, WidgetBounds>() }
    val haptics = LocalHapticFeedback.current
    val reduceMotion = rememberReduceMotion()
    val scope = rememberCoroutineScope()

    val placed = layout.widgets
    val placedIds = remember(placed) { placed.map { it.id } }
    val draggedKey = (dragPhase as? WidgetDragPhase.Dragging)?.key

    // Auto-scroll frame loop while dragging near viewport top/bottom
    LaunchedEffect(draggedKey) {
        if (draggedKey == null) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            val nowNanos = withFrameNanos { it }
            val dtSec = if (lastNanos == 0L) 0f else ((nowNanos - lastNanos) / 1_000_000_000f).coerceAtMost(0.05f)
            lastNanos = nowNanos
            val cur = dragPhase as? WidgetDragPhase.Dragging ?: break
            if (cur.autoScrollPxPerSec != 0f && dtSec > 0f) {
                listState.scrollBy(cur.autoScrollPxPerSec * dtSec)
            }
        }
    }

    fun applyReorderedIds(newIds: List<String>) {
        val byId = placed.associateBy { it.id }
        val reordered = newIds.mapNotNull { byId[it] }
        if (reordered.size == placed.size && reordered != placed) {
            onLayoutChange(layout.copy(widgets = reordered))
        }
    }

    // Widgets added just now: each pushes in once it can be seen, that is when the library has closed.
    val fresh = remember { mutableStateListOf<String>() }

    fun addWidget(type: TodayWidgetType, size: TodayWidgetSize = type.defaultSize) {
        if (type.idPrefix == null && placed.any { it.type == type }) return
        val id = layout.nextId(type)
        fresh.add(id)
        onLayoutChange(layout.copy(widgets = placed + newPlacement(id, type, size, placed, data)))
    }

    fun removeWidget(id: String) {
        if (placed.size <= 1) editMode = false
        onLayoutChange(layout.copy(widgets = placed.filterNot { it.id == id }))
    }

    BackHandler(enabled = editMode) { editMode = false }

    fun configure(item: TodayWidgetPlacement) {
        if (item.type == TodayWidgetType.ACHIEVEMENT_TARGET) pickingAchievementPlacementId = item.id else configuringId = item.id
    }

    LaunchedEffect(libraryOpen, configuringId) { if (libraryOpen || configuringId != null) actions.onLibraryOpened() }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Section header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = if (editMode) Alignment.Top else Alignment.Bottom,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Widgets",
                    style = RidgeType.titleLg,
                    color = Ridge.ink,
                )
                if (editMode) {
                    Text(
                        text = stringResource(R.string.widgets_jiggle_hint),
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 17.sp),
                        color = Ridge.inkMuted,
                    )
                }
            }
            Row(
                modifier = Modifier
                    .clickable(role = Role.Button) {
                        dragPhase = WidgetDragPhase.Idle
                        if (editMode) editMode = false else libraryOpen = true
                    }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = if (editMode) Icons.Filled.Check else Icons.Filled.Edit,
                    contentDescription = null,
                    tint = Ridge.brand,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = if (editMode) "Done" else "Edit",
                    style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
                    color = Ridge.brand,
                )
            }
        }

        // Empty state when no widgets added & not editing
        if (!editMode && placed.isEmpty()) {
            EmptyWidgetsCard(onAdd = { libraryOpen = true })
        }

        // Placed widgets grid
        if (placed.isNotEmpty()) {
            // Composed in a fixed order and only positioned in the user's, so a widget keeps its gesture while a
            // drag moves it from one place to another.
            val stable = remember(placed) { placed.sortedBy { it.id } }
            val geometry = remember { WidgetGridGeometry() }
            fun placedAt(key: String, x: Float, y: Float) =
                orderNearest(placedIds, key, x - geometry.originX, y - geometry.originY, geometry)
            Layout(
                content = {
                    stable.forEach { item ->
                        key(item.id) {
                            val pop = remember { Animatable(if (item.id in fresh) PUSH_FROM else 1f) }
                            LaunchedEffect(item.id in fresh, libraryOpen) {
                                if (item.id in fresh && !libraryOpen) {
                                    if (reduceMotion) pop.snapTo(1f) else pop.animateTo(1f, PUSH_SPRING)
                                    fresh.remove(item.id)
                                }
                            }
                            WidgetSlotWrapper(
                                pushScale = { pop.value },
                                placement = item,
                                editMode = editMode,
                                placedIds = placedIds,
                                dragPhase = dragPhase,
                                reduceMotion = reduceMotion,
                                onBounds = { tileBounds[item.id] = it },
                                onDragStart = { x, y ->
                                    val now = System.currentTimeMillis()
                                    dragPhase = TodayWidgetReorderMachine.onPointerDown(item.id, x, y, now, editMode = false).phase
                                },
                                onHoldElapsed = {
                                    tapsCount = false
                                    val step = TodayWidgetReorderMachine.onHoldElapsed(dragPhase, System.currentTimeMillis())
                                    dragPhase = step.phase
                                    if (step.triggerHaptic) {
                                        editMode = true
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                },
                                onDragMove = { x, y ->
                                    val vpH = listState.layoutInfo.viewportSize.height.toFloat().coerceAtLeast(600f)
                                    val step = TodayWidgetReorderMachine.onPointerMove(
                                        phase = dragPhase,
                                        x = x,
                                        y = y,
                                        nowMs = System.currentTimeMillis(),
                                        order = placedIds,
                                        tileBounds = tileBounds,
                                        viewportTop = 0f,
                                        viewportBottom = vpH,
                                        reorder = ::placedAt,
                                    )
                                    dragPhase = step.phase
                                    step.reorderedKeys?.let { applyReorderedIds(it) }
                                    if (step.triggerHaptic) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                },
                                onDragEnd = {
                                    tapsCount = true
                                    // The last move may have fallen inside the swap cooldown: settle where it was let go.
                                    (dragPhase as? WidgetDragPhase.Dragging)?.let {
                                        applyReorderedIds(placedAt(it.key, it.currentX, it.currentY))
                                    }
                                    dragPhase = TodayWidgetReorderMachine.onPointerEnd(dragPhase).phase
                                },
                                onMoveUp = { applyReorderedIds(TodayWidgetReorderMachine.moveWidgetUp(placedIds, item.id)) },
                                onMoveDown = { applyReorderedIds(TodayWidgetReorderMachine.moveWidgetDown(placedIds, item.id)) },
                                onRemove = { removeWidget(item.id) },
                                modifier = Modifier.layoutId(item.id),
                            ) {
                                WidgetCardContent(
                                    item,
                                    data,
                                    actions,
                                    onConfigure = if (tapsCount) ({ configure(item) }) else null,
                                    editMode = editMode,
                                )
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().onGloballyPositioned {
                    geometry.originX = it.positionInRoot().x
                    geometry.originY = it.positionInRoot().y
                },
            ) { measurables, constraints ->
                val width = constraints.maxWidth
                val columnGap = GRID_COL_GAP.roundToPx()
                val half = (width - columnGap) / 2
                val byId = measurables.associateBy { it.layoutId }
                val shown = placed.filter { byId.containsKey(it.id) }
                val placeables = shown.map { item ->
                    val itemWidth = if (item.size.isWide) width else half
                    byId.getValue(item.id).measure(Constraints.fixedWidth(itemWidth))
                }
                geometry.width = width
                geometry.columnGap = columnGap
                geometry.rowGap = GRID_ROW_GAP.roundToPx()
                shown.forEachIndexed { i, item ->
                    geometry.heights[item.id] = placeables[i].height
                    geometry.wide[item.id] = item.size.isWide
                }
                val packing = packWidgets(shown.map { it.size.isWide }, placeables.map { it.height }, GRID_ROW_GAP.roundToPx())
                layout(width, packing.height) {
                    packing.spots.forEachIndexed { i, spot ->
                        placeables[i].placeRelative(if (spot.column == 0) 0 else half + columnGap, spot.y)
                    }
                }
            }
        }
    }

    if (libraryOpen) {
        WidgetLibrarySheet(
            placed = placed,
            data = data,
            onAdd = ::addWidget,
            onRemove = ::removeWidget,
            onDismiss = { libraryOpen = false },
        )
    }

    // In-place Achievement widget badge picker sheet
    pickingAchievementPlacementId?.let { targetPlacementId ->
        val currentPlacement = placed.firstOrNull { it.id == targetPlacementId }
        val currentSelectedId = currentPlacement?.badgeId
            ?: data.pinnedAchievementId
            ?: resolveAchievementTarget(null, data.achievements).first.id
        AchievementWidgetPickerSheet(
            achievements = data.achievements,
            selectedBadgeId = currentSelectedId,
            onSelectBadge = { badgeId ->
                val updatedWidgets = placed.map { w ->
                    if (w.id == targetPlacementId) w.copy(badgeId = badgeId) else w
                }
                onLayoutChange(layout.copy(widgets = updatedWidgets))
                actions.onPinAchievement?.invoke(targetPlacementId, badgeId)
                pickingAchievementPlacementId = null
            },
            onOpenAllAchievements = { badgeId ->
                pickingAchievementPlacementId = null
                AchievementsOpenRequest.badgeId = badgeId ?: currentSelectedId
                editMode = false
                actions.onOpenAchievements()
            },
            onDismiss = { pickingAchievementPlacementId = null },
        )
    }

    placed.firstOrNull { it.id == configuringId }?.let { item ->
        WidgetConfigSheet(
            placement = item,
            data = data,
            onChange = { next -> onLayoutChange(layout.copy(widgets = placed.map { if (it.id == next.id) next else it })) },
            onSetLimit = actions.onSetLimit,
            onDismiss = { configuringId = null },
        )
    }
}

/** A widget as it is first added: a pick-your-own one starts on something not already on Today. */
internal fun newPlacement(
    id: String,
    type: TodayWidgetType,
    size: TodayWidgetSize,
    placed: List<TodayWidgetPlacement>,
    data: TodayWidgetsData,
): TodayWidgetPlacement {
    val same = placed.filter { it.type == type }
    fun unused(key: String, choices: List<String>): Map<String, String> {
        val taken = same.map { it.config[key] ?: choices.first() }.toSet()
        return mapOf(key to (choices.firstOrNull { it !in taken } ?: choices.first()))
    }
    val config = when (type) {
        TodayWidgetType.ANY_METRIC -> unused(TodayWidgetPlacement.CONFIG_METRIC, WidgetMetric.forAnyMetric.map { it.key })
        TodayWidgetType.WEEK -> unused(TodayWidgetPlacement.CONFIG_METRIC, WidgetMetric.forWeek.map { it.key })
        TodayWidgetType.BURN_UP -> unused(TodayWidgetPlacement.CONFIG_METRIC, BurnMetric.entries.map { it.key })
        TodayWidgetType.LIMIT -> unused(TodayWidgetPlacement.CONFIG_LIMIT, WidgetLimit.entries.map { it.key })
        TodayWidgetType.DETOX -> unused(TodayWidgetPlacement.CONFIG_KIND, DetoxKind.entries.map { it.key }) + mapOf(
            TodayWidgetPlacement.CONFIG_LENGTH to DetoxKind.DEFAULT_LENGTH.toString(),
            TodayWidgetPlacement.CONFIG_START_DAY to data.today.toString(),
        )
        else -> emptyMap()
    }
    // The closest badge not already shown; tapping it in edit mode picks another.
    val badge = if (type == TodayWidgetType.ACHIEVEMENT_TARGET) {
        val shown = same.mapNotNull { it.badgeId }.toSet()
        resolveAchievementTarget(null, data.achievements.filterNot { it.id in shown }).first.id
    } else null
    return TodayWidgetPlacement(id = id, type = type, size = size, badgeId = badge, config = config)
}

// MARK: - Slot wrapper (450 ms long-press drag + accessible move up/down + edit chrome)

@Composable
private fun WidgetSlotWrapper(
    placement: TodayWidgetPlacement,
    editMode: Boolean,
    placedIds: List<String>,
    dragPhase: WidgetDragPhase,
    reduceMotion: Boolean,
    onBounds: (WidgetBounds) -> Unit,
    onDragStart: (Float, Float) -> Unit,
    onHoldElapsed: () -> Unit,
    onDragMove: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    pushScale: () -> Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val title = stringResource(placement.type.titleRes)
    val isDragged = (dragPhase as? WidgetDragPhase.Dragging)?.key == placement.id
    val isAnyDragging = dragPhase is WidgetDragPhase.Dragging
    val dragDx = if (isDragged) (dragPhase as WidgetDragPhase.Dragging).dx else 0f
    val dragDy = if (isDragged) (dragPhase as WidgetDragPhase.Dragging).dy else 0f
    val scope = rememberCoroutineScope()
    val canUp = TodayWidgetReorderMachine.canMoveUp(placedIds, placement.id)
    val canDown = TodayWidgetReorderMachine.canMoveDown(placedIds, placement.id)
    var pointerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentDragPhase by rememberUpdatedState(dragPhase)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnHoldElapsed by rememberUpdatedState(onHoldElapsed)
    val currentOnDragMove by rememberUpdatedState(onDragMove)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    // The jiggle: a small rocking turn, smaller on wide cards, neighbours out of step with each other.
    // Held still under reduced motion and battery saver alike.
    val poseStill = rememberPoseStill()
    val jiggle = if (editMode && !isDragged && !reduceMotion && !poseStill) {
        val order = placedIds.indexOf(placement.id)
        val degrees = if (placement.size.isWide) 0.45f else 1.2f
        rememberInfiniteTransition().animateFloat(
            initialValue = if (order % 2 == 0) -degrees else degrees,
            targetValue = if (order % 2 == 0) degrees else -degrees,
            animationSpec = infiniteRepeatable(tween(150 + (order % 3) * 15, easing = LinearEasing), RepeatMode.Reverse),
        )
    } else {
        null
    }

    // Where the tile's place was when it was picked up: the drag offset counts from there, however it moves.
    var slot by remember { mutableStateOf(Offset.Zero) }
    val pickedUpAt = remember(isDragged) { if (isDragged) Snapshot.withoutReadObservation { slot } else null }

    Column(
        modifier = modifier
            .zIndex(if (isDragged) 30f else 0f)
            .onGloballyPositioned { coords ->
                slot = coords.positionInRoot()
                val b = coords.boundsInRoot()
                onBounds(WidgetBounds(b.left, b.top, b.right, b.bottom))
            }
            .graphicsLayer {
                translationX = dragDx - (pickedUpAt?.let { slot.x - it.x } ?: 0f)
                translationY = dragDy - (pickedUpAt?.let { slot.y - it.y } ?: 0f)
                rotationZ = jiggle?.value ?: 0f
                val sc = TodayWidgetReorderMachine.liftedScale(isDragged, reduceMotion) * pushScale()
                scaleX = sc
                scaleY = sc
                alpha = TodayWidgetReorderMachine.siblingAlpha(isAnyDragging, isDragged)
                shadowElevation = if (isDragged && !reduceMotion) 14.dp.toPx() else 0f
            }
            .onGloballyPositioned { coords ->
                pointerCoords = coords
            }
            .semantics {
                val actions = buildList {
                    if (canUp) add(CustomAccessibilityAction("Move $title up") { onMoveUp(); true })
                    if (canDown) add(CustomAccessibilityAction("Move $title down") { onMoveDown(); true })
                }
                if (actions.isNotEmpty()) customActions = actions
            }
            .pointerInput(placement.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startRoot = pointerCoords?.localToRoot(down.position) ?: down.position
                    currentOnDragStart(startRoot.x, startRoot.y)
                    val holdJob = scope.launch {
                        delay(TodayWidgetReorderMachine.HOLD_DURATION_MS)
                        currentOnHoldElapsed()
                    }
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                break
                            }
                            val rootPos = pointerCoords?.localToRoot(change.position) ?: change.position
                            currentOnDragMove(rootPos.x, rootPos.y)
                            if ((currentDragPhase as? WidgetDragPhase.Dragging)?.key == placement.id) {
                                change.consume()
                            }
                        }
                    } finally {
                        holdJob.cancel()
                        currentOnDragEnd()
                    }
                }
            },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            content()
            if (editMode) {
                val removeLabel = stringResource(R.string.widgets_remove_from_today, title)
                // Red × remove badge top-right
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 6.dp, y = (-6).dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Ridge.stateDepleted)
                        .border(2.dp, Ridge.bg000, CircleShape)
                        .clickable(role = Role.Button, onClick = onRemove)
                        .semantics { contentDescription = removeLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = null,
                        tint = Ridge.inkOnLiquid,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}

/** A newly added widget starts this small and springs to size; a tapped preview dips this far. */
private const val PUSH_FROM = 0.7f
private const val PUSH_TO = 0.92f
private const val PUSH_DOWN_MS = 90
private val PUSH_SPRING = spring<Float>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)

/** Every widget on one sheet, with a preview of each; the achievement widget shows its three sizes. */
@Composable
private fun WidgetLibrarySheet(
    placed: List<TodayWidgetPlacement>,
    data: TodayWidgetsData,
    onAdd: (TodayWidgetType, TodayWidgetSize) -> Unit,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    RidgeSheet(onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.widgets_library_title), style = RidgeType.titleLg, color = Ridge.ink)
                Text(
                    stringResource(R.string.widgets_library_hint),
                    style = RidgeType.bodySm,
                    color = Ridge.inkMuted,
                )
            }
            WidgetLibrarySections(placed, data, onAdd, onRemove)
        }
    }
}

/** The library's previews under their size headings. [only] draws one section, for its snapshot. */
@Composable
internal fun WidgetLibrarySections(
    placed: List<TodayWidgetPlacement>,
    data: TodayWidgetsData,
    onAdd: (TodayWidgetType, TodayWidgetSize) -> Unit,
    onRemove: (String) -> Unit,
    only: TodayWidgetSection? = null,
) {
    val sections = remember(placed, data) {
        TodayWidgetType.library.map { (section, items) ->
            section to rowsOf(items.map { (type, size) -> newPlacement("preview_${type.raw}_${size.raw}", type, size, emptyList(), data) })
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        sections.filter { only == null || it.first == only }.forEach { (section, rows) ->
            Text(
                stringResource(section.titleRes), style = RidgeType.titleSm.copy(fontSize = 20.sp, lineHeight = 24.sp), color = Ridge.ink,
                modifier = Modifier.padding(top = 6.dp).semantics { heading() },
            )
            rows.forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GRID_COL_GAP)) {
                    row.forEach { entry ->
                        val multi = entry.type.idPrefix != null
                        val sized = entry.type.sizes.size > 1
                        val count = placed.count { it.type == entry.type && (!sized || it.size == entry.size) }
                        val title = stringResource(libraryTitle(entry))
                        val added = !multi && count > 0
                        LibraryAddTile(
                            placement = entry,
                            data = data,
                            title = title,
                            caption = if (multi && count > 0) "$title ×$count" else title,
                            added = added,
                            onClick = { if (added) onRemove(entry.type.raw) else onAdd(entry.type, entry.size) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (row.size == 1 && !row[0].size.isWide) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

private fun libraryTitle(entry: TodayWidgetPlacement): Int = when {
    entry.type != TodayWidgetType.ACHIEVEMENT_TARGET -> entry.type.titleRes
    entry.size == TodayWidgetSize.WIDE_2X1 -> R.string.widget_achievement_bar
    entry.size == TodayWidgetSize.DETAIL_2X2 -> R.string.widget_achievement_detail
    else -> R.string.widget_achievement_ring
}

/** Two narrow previews to a row; a wide one takes the row to itself. */
private fun rowsOf(entries: List<TodayWidgetPlacement>): List<List<TodayWidgetPlacement>> {
    val rows = ArrayList<List<TodayWidgetPlacement>>()
    var single: TodayWidgetPlacement? = null
    for (entry in entries) {
        val waiting = single
        if (entry.size.isWide) {
            rows.add(listOf(entry))
        } else if (waiting == null) {
            single = entry
        } else {
            rows.add(listOf(waiting, entry))
            single = null
        }
    }
    single?.let { rows.add(listOf(it)) }
    return rows
}

@Composable
private fun LibraryAddTile(
    placement: TodayWidgetPlacement,
    data: TodayWidgetsData,
    title: String,
    caption: String,
    added: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val action = stringResource(if (added) R.string.widgets_remove_from_today else R.string.widgets_add_to_today, title)
    // A push and settle on each tap, so adding is felt as well as ticked.
    val press = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val reduceMotion = rememberReduceMotion()
    val push = {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (!reduceMotion) {
            scope.launch {
                press.animateTo(PUSH_TO, tween(PUSH_DOWN_MS))
                press.animateTo(1f, PUSH_SPRING)
            }
        }
        onClick()
    }
    Column(
        modifier = modifier.graphicsLayer {
            scaleX = press.value
            scaleY = press.value
        },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            WidgetCardContent(
                placement = placement,
                data = data,
                actions = TodayWidgetActions(),
                onConfigure = null,
                editMode = true,
            )
            // Covers the preview, so a tap anywhere on it adds rather than using the widget.
            Box(
                Modifier
                    .matchParentSize()
                    .clickable(role = Role.Button, onClick = { push() }),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 6.dp, y = (-6).dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (added) Ridge.bg000 else Ridge.brand)
                    .border(2.dp, if (added) Ridge.brand else Ridge.bg000, CircleShape)
                    .clickable(role = Role.Button, onClick = { push() })
                    .semantics { contentDescription = action },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (added) Icons.Filled.Check else Icons.Filled.Add,
                    contentDescription = null,
                    tint = if (added) Ridge.brand else Ridge.inkOnLiquid,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        Text(
            text = caption,
            style = RidgeType.tab,
            color = if (added) Ridge.brand else Ridge.inkSubtle,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// MARK: - Empty state card

@Composable
private fun EmptyWidgetsCard(onAdd: () -> Unit) {
    val dashColor = Ridge.brand.copy(alpha = 0.35f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Ridge.radiusLg))
            .background(Ridge.glassFill)
            .drawBehind {
                drawRoundRect(
                    color = dashColor,
                    cornerRadius = CornerRadius(Ridge.radiusLg.toPx(), Ridge.radiusLg.toPx()),
                    style = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
                    ),
                )
            }
            .padding(horizontal = 18.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Ridge.brand.copy(alpha = 0.12f))
                .border(1.dp, Ridge.brand.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.GridView, contentDescription = null, tint = Ridge.brand, modifier = Modifier.size(20.dp))
        }
        Text("Make Today yours", style = RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 22.sp), color = Ridge.ink)
        Text(
            "Hydration, food, goals, achievements and more. Every widget is off until you add it.",
            style = RidgeType.bodySm,
            color = Ridge.inkMuted,
            textAlign = TextAlign.Center,
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(Ridge.radiusPill))
                .background(Ridge.brand)
                .clickable(role = Role.Button, onClick = onAdd)
                .padding(horizontal = 18.dp, vertical = 10.dp),
        ) {
            Text(
                "Add widgets",
                style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
                color = Ridge.inkOnLiquid,
            )
        }
    }
}

// MARK: - What each placed widget draws

/** [onConfigure] null: a library preview, which neither navigates nor changes anything. */
@Composable
internal fun WidgetCardContent(
    placement: TodayWidgetPlacement,
    data: TodayWidgetsData,
    actions: TodayWidgetActions,
    onConfigure: (() -> Unit)?,
    editMode: Boolean,
) {
    // In edit mode a tap never leaves Today: it opens the picker of a widget that has one, and does nothing on the rest.
    fun tap(go: () -> Unit): (() -> Unit)? = if (!editMode) go else onConfigure?.takeIf { placement.type.hasPicker }
    fun live(act: () -> Unit): (() -> Unit)? = act.takeIf { !editMode }
    val metricKey = placement.config[TodayWidgetPlacement.CONFIG_METRIC]
    val exact = { v: Double -> widgetNumber(v) }
    when (placement.type) {
        // Small
        TodayWidgetType.WATER -> MiniWidgetCard(
            accent = Ridge.dataHydration,
            icon = RidgeIcons.droplet,
            progress = (data.hydrationMl / data.hydrationGoalMl.coerceAtLeast(1)).toFloat(),
            value = widgetLitres(data.hydrationMl),
            label = stringResource(R.string.ws_litres),
            onAdd = live(actions.onAddWater250ml),
            addDescription = stringResource(R.string.ws_add_water),
            onClick = tap(actions.onOpenHydration),
        )
        TodayWidgetType.STEPS_PILL -> MiniWidgetCard(
            accent = Ridge.stateGood,
            icon = RidgeIcons.runner,
            progress = ((data.stepsToday ?: 0) / data.targets.steps).toFloat(),
            value = data.stepsToday?.let { widgetNumber(it.toDouble()) } ?: "—",
            label = stringResource(R.string.ws_steps),
            onClick = tap(actions.onOpenTrends),
        )
        TodayWidgetType.BURNED -> MiniWidgetCard(
            accent = Ridge.dataEnergy,
            icon = RidgeIcons.flame,
            value = data.caloriesBurned?.let(exact) ?: "—",
            label = stringResource(R.string.ws_kcal),
            onClick = tap(actions.onOpenFood),
        )
        TodayWidgetType.ENERGY -> {
            val eaten = data.eatenKcal
            val burned = data.caloriesBurned
            MiniWidgetCard(
                accent = Ridge.dataEnergy,
                icon = RidgeIcons.forkKnife,
                progress = if (eaten != null && burned != null && burned > 0) (eaten / burned).toFloat() else 0f,
                value = netKcal(eaten, burned) ?: "—",
                label = stringResource(R.string.ws_kcal_net),
                onClick = tap(actions.onOpenFood),
            )
        }
        TodayWidgetType.CAFFEINE_PILL -> {
            val max = data.limitMax(WidgetLimit.CAFFEINE)
            val mg = data.caffeineMgToday
            MiniWidgetCard(
                accent = limitColor(WidgetLimit.state(mg.toDouble(), max), Ridge.charge),
                icon = RidgeIcons.coffee,
                progress = (mg / max).toFloat(),
                value = mg.toString(),
                label = stringResource(R.string.ws_mg),
                onClick = tap { actions.onOpenJournal("caffeine") },
            )
        }
        TodayWidgetType.CAFFEINE_ACTIVE -> MiniWidgetCard(
            accent = Ridge.charge,
            icon = RidgeIcons.coffee,
            value = data.caffeineActiveMg.toString(),
            label = stringResource(R.string.ws_mg_active),
            onClick = tap { actions.onOpenJournal("caffeine") },
        )
        TodayWidgetType.MIND_PILL -> MiniWidgetCard(
            accent = Ridge.dataMindfulness,
            icon = RidgeIcons.mind,
            progress = (data.mindfulMinToday / data.targets.mindfulMin).toFloat(),
            value = data.mindfulMinToday.toString(),
            label = stringResource(R.string.ws_min),
            onClick = tap(actions.onOpenMind),
        )
        TodayWidgetType.KG_LIFTED -> {
            val weeks = data.extras.kgWeeks
            MiniWidgetCard(
                accent = Ridge.effort,
                icon = RidgeIcons.dumbbell,
                value = weeks?.lastOrNull()?.let(exact) ?: "—",
                label = stringResource(R.string.ws_per_week, "kg"),
                onClick = tap(actions.onOpenWorkouts),
            )
        }
        TodayWidgetType.BEDTIME_COUNTDOWN -> {
            val left = if (data.bedMin == null) null else ((data.bedTs - data.nowTs) / 60L).toInt()
            val day = ((data.bedTs - data.wakeTs) / 60f).coerceAtLeast(1f)
            MiniWidgetCard(
                accent = when {
                    left == null || left > 60 -> Ridge.rest
                    left > 0 -> Ridge.stateLow
                    else -> Ridge.stateDepleted
                },
                icon = RidgeIcons.moon,
                progress = left?.let { 1f - it.coerceAtLeast(0) / day } ?: 0f,
                value = when {
                    left == null -> "—"
                    left <= 0 -> stringResource(R.string.ws_now)
                    else -> formatMinutesShort(left.toDouble())
                },
                label = stringResource(if (left != null && left <= 0) R.string.ws_bedtime else R.string.ws_to_bed),
                onClick = tap(actions.onOpenSleep),
            )
        }
        TodayWidgetType.BEDTIME -> MiniWidgetCard(
            accent = Ridge.rest,
            icon = RidgeIcons.moon,
            value = if (data.bedMin == null) "—" else widgetClock(data.bedTs),
            label = stringResource(R.string.ws_bedtime),
            onClick = tap(actions.onOpenSleep),
        )
        TodayWidgetType.SUPPLEMENTS -> {
            val taken = data.extras.supplements
            MiniWidgetCard(
                accent = Ridge.stateLow,
                icon = RidgeIcons.journal,
                progress = taken?.let { (yes, asked) -> yes / asked.toFloat() } ?: 0f,
                value = taken?.let { (yes, asked) -> "$yes / $asked" } ?: "—",
                label = stringResource(R.string.ws_supplements),
                onClick = tap { actions.onOpenJournal(null) },
            )
        }
        TodayWidgetType.WEIGHT -> {
            val weekAgo = data.extras.series[WidgetMetric.WEIGHT.key].orEmpty()
                .filter { it.day <= data.today.minusDays(7).toString() }.maxByOrNull { it.day }?.value
            MiniWidgetCard(
                accent = Ridge.dataEnergy,
                icon = RidgeIcons.scale,
                value = data.weightKg?.let { widgetNumber(it, 1) } ?: "—",
                label = "kg",
                delta = data.weightKg?.let { changeArrow(it, weekAgo) { d -> widgetNumber(d, 1) } },
                onClick = tap { actions.onOpenMetric("weight") },
            )
        }
        TodayWidgetType.BODY_AGE -> MiniWidgetCard(
            accent = Ridge.brand,
            icon = RidgeIcons.peak,
            value = data.bodyAge?.let { widgetNumber(it, 1) } ?: "—",
            label = stringResource(R.string.ws_body_age),
            onClick = tap(actions.onOpenBaseline),
        )
        TodayWidgetType.STRAP_BATTERY -> MiniWidgetCard(
            accent = Ridge.rest,
            icon = RidgeIcons.strap,
            progress = (data.strapBatteryPct ?: 0) / 100f,
            value = data.strapBatteryPct?.let { "$it%" } ?: "—",
            label = stringResource(R.string.ws_strap),
            onClick = tap(actions.onOpenDevices),
        )
        TodayWidgetType.HEAT_DAY -> MiniWidgetCard(
            accent = Ridge.dataHydration,
            icon = RidgeIcons.sun,
            value = if (data.extraWaterMl > 0) "+${widgetLitres(data.extraWaterMl.toDouble())} L" else "—",
            label = stringResource(R.string.ws_heat_day),
            onClick = tap(actions.onOpenHydration),
        )
        TodayWidgetType.ANY_METRIC -> WidgetMetric.fromKey(metricKey, WidgetMetric.forAnyMetric).let { m ->
            AnyMetricCard(m, data, onClick = tap { actions.onOpenMetric(m.key) })
        }

        // Tall
        TodayWidgetType.WATER_GLASS -> WaterGlassCard(data, tap(actions.onOpenHydration), live(actions.onAddWater250ml))
        TodayWidgetType.WEEK -> WidgetMetric.fromKey(metricKey, WidgetMetric.forWeek).let { m ->
            WeekWidgetCard(m, data, tap { if (m == WidgetMetric.KG_LIFTED) actions.onOpenWorkouts() else actions.onOpenMetric(m.key) })
        }
        TodayWidgetType.MUSCLE_LOAD -> MuscleLoadCard(data, tap(actions.onOpenMuscleMap))
        TodayWidgetType.CAFFEINE_CURVE -> CaffeineCurveCard(data, tap { actions.onOpenJournal("caffeine") })
        TodayWidgetType.ENERGY_BARS -> EnergyBarsCard(data, tap(actions.onOpenFood))
        // The detox has no page of its own, so its sheet is where a tap goes in either mode.
        TodayWidgetType.DETOX -> DetoxWidgetCard(placement, data, onConfigure)

        // Wide
        TodayWidgetType.BURN_UP -> BurnMetric.fromKey(metricKey).let { m ->
            BurnUpWidgetCard(
                m, data.burnModel(m),
                onClick = tap {
                    when {
                        m == BurnMetric.WATER -> actions.onOpenHydration()
                        m == BurnMetric.ZONE_2 -> actions.onOpenWorkouts()
                        else -> actions.onOpenMetric(m.metricKey ?: m.key)
                    }
                },
            )
        }
        TodayWidgetType.EFFORT_TARGET -> {
            // Same target and 0-100 axis as the Effort sheet's "Today's target" card (not the 0-21 display scale).
            val e = data.effort?.roundToInt()?.coerceIn(0, 100)
            val band = effortTargetBandForCharge(data.charge)
            BandWidgetCard(
                icon = RidgeIcons.bolt,
                title = stringResource(R.string.widget_effort),
                accent = Ridge.effort,
                value = e?.toString() ?: "—",
                fill = (e ?: 0) / 100f,
                band = band?.let { it.low / 100f..it.high / 100f },
                onClick = tap { actions.onOpenMetric(WidgetMetric.EFFORT.key) },
            )
        }
        TodayWidgetType.CALORIES -> {
            val range = data.caloriePlan?.range
            val eaten = data.eatenKcal
            val axis = maxOf((range?.endInclusive ?: WidgetLimit.CALORIES.defaultMax) * 1.2, eaten ?: 0.0)
            BandWidgetCard(
                icon = RidgeIcons.forkKnife,
                title = stringResource(R.string.ws_eaten),
                accent = Ridge.dataEnergy,
                value = eaten?.let(exact) ?: "—",
                suffix = "kcal",
                fill = ((eaten ?: 0.0) / axis).toFloat(),
                band = range?.let { (it.start / axis).toFloat()..(it.endInclusive / axis).toFloat() },
                onClick = tap(actions.onOpenFood),
            )
        }
        TodayWidgetType.BURNED_TARGET -> {
            // The day's burn at this profile's usual activity: the same maintenance figure the calorie goal is worked out from.
            val target = data.caloriePlan?.maintenance
            val burned = data.caloriesBurned
            val axis = maxOf((target ?: burned ?: 1.0) * 1.23, burned ?: 0.0)
            BandWidgetCard(
                icon = RidgeIcons.flame,
                title = stringResource(R.string.ws_burned),
                accent = Ridge.dataEnergy,
                value = burned?.let(exact) ?: "—",
                suffix = "kcal",
                fill = ((burned ?: 0.0) / axis).toFloat(),
                band = target?.let { (it / axis).toFloat()..1f },
                onClick = tap(actions.onOpenFood),
            )
        }
        TodayWidgetType.STEPS_TARGET -> {
            val steps = data.stepsToday?.toDouble()
            val axis = maxOf(data.targets.steps * 1.25, steps ?: 0.0)
            BandWidgetCard(
                icon = RidgeIcons.runner,
                title = stringResource(R.string.widget_steps),
                accent = Ridge.stateGood,
                value = steps?.let(exact) ?: "—",
                fill = ((steps ?: 0.0) / axis).toFloat(),
                band = (data.targets.steps / axis).toFloat()..1f,
                onClick = tap(actions.onOpenTrends),
            )
        }
        TodayWidgetType.LIMIT -> WidgetLimit.fromKey(placement.config[TodayWidgetPlacement.CONFIG_LIMIT]).let { l ->
            LimitWidgetCard(l, data, tap { if (l == WidgetLimit.CAFFEINE) actions.onOpenJournal("caffeine") else actions.onOpenFood() })
        }
        TodayWidgetType.SLEEP -> SleepWideWidgetCard(data = data, onClick = tap(actions.onOpenSleep))
        TodayWidgetType.GOALS -> LiveGoalsOverviewWidgetCard(data = data, onClick = tap(actions.onOpenGoals))

        // Large
        TodayWidgetType.TARGETS -> TargetsWidgetCard(
            chosen = WidgetTarget.chosen(placement.targetKeys),
            data = data,
            onClick = tap(actions.onOpenGoals),
            onChoose = onConfigure,
            onAddWater = live(actions.onAddWater250ml),
            onAddCoffee = live(actions.onAddCoffee),
        )
        TodayWidgetType.WEEKLY_GOALS -> LiveGoalListWidgetCard(
            eyebrow = stringResource(R.string.widget_weekly_goals),
            accent = Ridge.effort,
            goals = data.goalProgress.filter { it.goal.kind == GoalRow.KIND_WEEKLY },
            paused = data.goalsPaused,
            bodyUnit = data.bodyUnitSystem,
            distanceUnit = data.distanceUnitSystem,
            emptyHeadline = "No weekly goals yet",
            emptySubtitle = "Tap to add weekly sleep, workout, or step targets.",
            onClick = tap(actions.onOpenGoals),
        )
        TodayWidgetType.MONTHLY_GOALS -> LiveGoalListWidgetCard(
            eyebrow = stringResource(R.string.widget_monthly_goals),
            accent = Ridge.charge,
            goals = data.goalProgress.filter { it.goal.kind == GoalRow.KIND_MONTHLY },
            paused = data.goalsPaused,
            bodyUnit = data.bodyUnitSystem,
            distanceUnit = data.distanceUnitSystem,
            emptyHeadline = "No monthly goals yet",
            emptySubtitle = "Tap to set monthly distance, strength, or Zone 2 targets.",
            onClick = tap(actions.onOpenGoals),
        )
        TodayWidgetType.GET_YOUNGER -> GetYoungerCard(
            data, tap { data.bodyAgeGoal?.let { actions.onOpenGoalDetail(it.goal.id) } ?: actions.onOpenGoals() },
        )
        TodayWidgetType.ACHIEVEMENT_TARGET -> {
            val (def, row) = resolveAchievementTarget(placement.badgeId ?: data.pinnedAchievementId, data.achievements)
            // A tap picks the badge to show, in edit mode and out of it; the picker's button leads to Achievements.
            AchievementTargetWidgetCard(size = placement.size, def = def, row = row, onClick = onConfigure)
        }

        // Placed before RS-12b and no longer in the library; they go on working.
        TodayWidgetType.ENERGY_RINGS -> EnergyRingsWidgetCard(data.eatenKcal, data.caloriesBurned, tap(actions.onOpenFood))
        TodayWidgetType.ZONE2_TARGET -> TargetWidgetCard(
            eyebrow = "Zone 2 · today",
            accent = Ridge.stateGood,
            headline = "${data.zone2Min.roundToInt()} of ${TodayTargets.ZONE2_MIN.roundToInt()} min",
            progress = (data.zone2Min / TodayTargets.ZONE2_MIN).toFloat().coerceIn(0f, 1f),
            onClick = tap(actions.onOpenTrends),
        )
        TodayWidgetType.ZONE45_TARGET -> TargetWidgetCard(
            eyebrow = "Zones 4 & 5 · today",
            accent = Ridge.effort,
            headline = "${data.zone45Min.roundToInt()} of ${TodayTargets.ZONE45_MIN.roundToInt()} min",
            progress = (data.zone45Min / TodayTargets.ZONE45_MIN).toFloat().coerceIn(0f, 1f),
            onClick = tap(actions.onOpenTrends),
        )
    }
}

/** Eaten and burned kcal for the day as two concentric rings (outer Burned, inner Eaten) on the Food page's shared scale. */
@Composable
private fun EnergyRingsWidgetCard(eaten: Double?, burned: Double?, onClick: (() -> Unit)?) {
    val scale = (maxOf(eaten ?: 0.0, burned ?: 0.0, 2400.0) * 1.15).toFloat()
    val shape = RoundedCornerShape(Ridge.radiusLg)
    val outerFrac = if (burned == null) 0f else (burned.toFloat() / scale).coerceIn(0f, 1f)
    val innerFrac = if (eaten == null) 0f else (eaten.toFloat() / scale).coerceIn(0f, 1f)
    val outerColor = Ridge.effort
    val innerColor = Ridge.dataEnergy
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .ridgeGlass(radius = Ridge.radiusLg, tint = Ridge.dataEnergy, tintWash = 0.06f, tintBorder = 0.38f)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RidgeEyebrow("Energy · today", color = Ridge.inkSubtle)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Canvas(Modifier.size(150.dp)) {
                val stroke = 20.dp.toPx()
                val gap = 5.dp.toPx()
                val track = Color(190, 220, 235).copy(alpha = 0.14f)
                fun ring(inset: Float, frac: Float, color: Color) {
                    val arc = Size(size.width - inset * 2 - stroke, size.height - inset * 2 - stroke)
                    val tl = Offset(inset + stroke / 2f, inset + stroke / 2f)
                    drawArc(track, 0f, 360f, useCenter = false, topLeft = tl, size = arc, style = Stroke(stroke))
                    if (frac > 0f) drawArc(color, -90f, 360f * frac, useCenter = false, topLeft = tl, size = arc, style = Stroke(stroke, cap = StrokeCap.Round))
                }
                ring(0f, outerFrac, outerColor)
                ring(stroke + gap, innerFrac, innerColor)
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                EnergyRingLegend("Eaten", eaten, innerColor)
                EnergyRingLegend("Burned", burned, outerColor)
                val gapKcal = if (eaten != null && burned != null) (eaten - burned).roundToInt() else null
                Text(
                    text = when {
                        gapKcal == null && burned == null -> stringResource(R.string.widget_energy_needs_hc)
                        gapKcal == null -> stringResource(R.string.widget_energy_log_meal)
                        gapKcal < 0 -> stringResource(R.string.widget_energy_under_burn, -gapKcal)
                        gapKcal > 0 -> stringResource(R.string.widget_energy_over_burn, gapKcal)
                        else -> stringResource(R.string.widget_energy_level)
                    },
                    style = RidgeType.tab,
                    color = Ridge.inkMuted,
                )
            }
        }
    }
}

@Composable
private fun EnergyRingLegend(label: String, value: Double?, accent: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(label, style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold), color = accent)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = value?.let { String.format(Locale.getDefault(), "%,d", it.roundToInt()) } ?: "—",
                style = RidgeType.titleSm,
                color = Ridge.ink,
                maxLines = 1,
            )
            Text("kcal", style = RidgeType.tab, color = Ridge.inkMuted, modifier = Modifier.padding(bottom = 3.dp))
        }
    }
}

/** RS-11f: a wide widget with a value against a daily target and a thin progress bar. */
@Composable
private fun TargetWidgetCard(
    eyebrow: String,
    accent: Color,
    headline: String,
    progress: Float?,
    onClick: (() -> Unit)?,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Ridge.radiusLg))
            .ridgeGlass(radius = Ridge.radiusLg, tint = accent, tintWash = 0.06f, tintBorder = 0.30f)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        RidgeEyebrow(eyebrow, color = accent)
        Text(headline, style = RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 22.sp), color = Ridge.ink)
        Box(
            Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Ridge.glassFill),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(progress ?: 0f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(accent.copy(alpha = 0.78f)),
            )
        }
    }
}

/** RS-11f: the fixed daily targets for the target widgets (not yet user-editable). Effort is on the stored 0-100 axis. */
internal object TodayTargets {
    const val EFFORT = 50.0
    const val ZONE2_MIN = 30.0
    const val ZONE45_MIN = 10.0
}

/**
 * Wide Sleep widget using D2-19 board stage colours (`TodayWidgets.dc.html:83`):
 * Awake `#f39a5b`, REM `#b8a3ff`, Light `#58d7c9`, Deep `#3f6fe0`.
 */
@Composable
private fun SleepWideWidgetCard(
    data: TodayWidgetsData,
    onClick: (() -> Unit)?,
) {
    val asleep = data.sleepAsleepMin
    val need = data.sleepNeedMin
    val deltaMin = if (asleep != null && need != null) (asleep - need).roundToInt() else null
    val chipText = when {
        deltaMin == null -> null
        else -> (if (deltaMin >= 0) "+" else "−") + formatMinutesShort(kotlin.math.abs(deltaMin).toDouble())
    }
    val awake = (data.sleepAwakeMin ?: 0.0).coerceAtLeast(0.0)
    val rem = (data.sleepRemMin ?: 0.0).coerceAtLeast(0.0)
    val light = (data.sleepLightMin ?: 0.0).coerceAtLeast(0.0)
    val deep = (data.sleepDeepMin ?: 0.0).coerceAtLeast(0.0)
    val hasSleepStages = (rem + light + deep) > 0.0
    val stageSum = if (hasSleepStages) awake + rem + light + deep else 0.0

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Ridge.radiusLg))
            .ridgeGlass(radius = Ridge.radiusLg, tint = Ridge.rest, tintWash = 0.06f, tintBorder = 0.30f)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.Bedtime, contentDescription = null, tint = Ridge.rest, modifier = Modifier.size(15.dp))
                RidgeEyebrow(stringResource(R.string.widget_last_night), color = Ridge.rest)
            }
            Text(
                text = data.sleepWindowLabel.orEmpty(),
                style = RidgeType.bodySm,
                color = Ridge.inkMuted,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = asleep?.let { formatMinutesShort(it) } ?: "—",
                    style = RidgeType.titleLg.copy(fontSize = 34.sp, lineHeight = 38.sp),
                    color = Ridge.ink,
                )
            }
            if (chipText != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(Ridge.radiusPill))
                        .background(Ridge.rest.copy(alpha = 0.12f))
                        .border(1.dp, Ridge.rest.copy(alpha = 0.40f), RoundedCornerShape(Ridge.radiusPill))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        chipText,
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = Ridge.rest,
                    )
                }
            }
        }
        // D2-19: Board sleep stage bar
        if (stageSum > 0.0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp)),
                horizontalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                listOf(
                    awake to Ridge.widgetSleepAwake,
                    rem to Ridge.widgetSleepRem,
                    light to Ridge.widgetSleepLight,
                    deep to Ridge.widgetSleepDeep,
                ).forEach { (mins, col) ->
                    if (mins > 0.0) {
                        Box(Modifier.weight(mins.toFloat()).fillMaxHeight().background(col))
                    }
                }
            }
        } else {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(190, 220, 235).copy(alpha = 0.12f)),
            )
        }
        // 4-column board stage legend (D2-19 colours)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(
                "Awake" to Ridge.widgetSleepAwake,
                "REM" to Ridge.widgetSleepRem,
                "Light" to Ridge.widgetSleepLight,
                "Deep" to Ridge.widgetSleepDeep,
            ).forEach { (label, col) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(col))
                    Text(label, style = RidgeType.tab, color = Ridge.inkMuted)
                }
            }
        }
    }
}

/** R2-S11-03: Live "Goals · overall" tile with up to 4 progress rings (`TodayWidgets.dc.html:147-162`). */
@Composable
private fun LiveGoalsOverviewWidgetCard(
    data: TodayWidgetsData,
    onClick: (() -> Unit)?,
) {
    val active = data.goalProgress.filter { it.goal.status != GoalRow.STATUS_ARCHIVED }
    val onTrack = active.count {
        it.status == GoalEngine.PaceStatus.REACHED || it.status == GoalEngine.PaceStatus.ON_TRACK
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Ridge.radiusLg))
            .ridgeGlass(radius = Ridge.radiusLg, tint = Ridge.brand, tintWash = 0.06f, tintBorder = 0.30f)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                RidgeEyebrow(stringResource(R.string.widget_goals), color = Ridge.brand)
                Text(
                    text = when {
                        data.goalsPaused -> "Goals paused"
                        active.isEmpty() -> "No active goals"
                        onTrack == active.size -> "All on track"
                        else -> "In progress"
                    },
                    style = RidgeType.titleSm.copy(fontSize = 19.sp, lineHeight = 24.sp),
                    color = Ridge.ink,
                )
            }
            if (active.isNotEmpty()) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "$onTrack of ${active.size}",
                        style = RidgeType.titleSm.copy(fontSize = 20.sp, lineHeight = 24.sp),
                        color = Ridge.brand,
                    )
                    Text("on track", style = RidgeType.tab, color = Ridge.inkSubtle)
                }
            }
        }

        if (active.isEmpty()) {
            Text(
                text = "Tap to create weekly or monthly goals and track live progress here.",
                style = RidgeType.bodySm,
                color = Ridge.inkMuted,
            )
        } else {
            val topFour = active.take(4)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                topFour.forEach { prog ->
                    val col = metricAccentColor(prog.goal.metricKey)
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                            Canvas(Modifier.size(40.dp)) {
                                val stroke = 4.dp.toPx()
                                val pad = stroke / 2f
                                val arcSize = Size(size.width - stroke, size.height - stroke)
                                drawArc(
                                    color = Color(190, 220, 235).copy(alpha = 0.14f),
                                    startAngle = 0f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    topLeft = Offset(pad, pad),
                                    size = arcSize,
                                    style = Stroke(width = stroke),
                                )
                                if (prog.progressFraction > 0f) {
                                    drawArc(
                                        color = col,
                                        startAngle = -90f,
                                        sweepAngle = 360f * prog.progressFraction.coerceIn(0f, 1f),
                                        useCenter = false,
                                        topLeft = Offset(pad, pad),
                                        size = arcSize,
                                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                                    )
                                }
                            }
                            Text(
                                text = "${(prog.progressFraction * 100f).roundToInt()}%",
                                style = RidgeType.tab.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                                color = Ridge.ink,
                            )
                        }
                        Text(
                            text = prog.goal.title,
                            style = RidgeType.tab.copy(textDecoration = prog.doneDecoration()),
                            color = Ridge.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            val overflow = active.size - topFour.size
            if (overflow > 0) {
                Text(
                    text = "+$overflow more active goals in Goals ›",
                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                    color = Ridge.inkSubtle,
                )
            }
        }
    }
}

/** R2-S11-03: Live Weekly / Monthly goals list tile with pace tick (`TodayWidgets.dc.html:164-198`). */
@Composable
private fun LiveGoalListWidgetCard(
    eyebrow: String,
    accent: Color,
    goals: List<GoalEngine.GoalProgress>,
    paused: Boolean,
    bodyUnit: UnitSystem,
    distanceUnit: UnitSystem,
    emptyHeadline: String,
    emptySubtitle: String,
    onClick: (() -> Unit)?,
) {
    val onTrack = goals.count {
        it.status == GoalEngine.PaceStatus.REACHED || it.status == GoalEngine.PaceStatus.ON_TRACK
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Ridge.radiusLg))
            .ridgeGlass(radius = Ridge.radiusLg, tint = accent, tintWash = 0.06f, tintBorder = 0.30f)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                RidgeEyebrow(eyebrow, color = accent)
                val daysLeft = goals.firstOrNull()?.daysLeft
                if (daysLeft != null) {
                    Text(
                        text = if (paused) "Paused" else if (daysLeft == 0) "Final day" else "$daysLeft days left",
                        style = RidgeType.bodySm.copy(fontSize = 12.sp),
                        color = Ridge.inkMuted,
                    )
                }
            }
            if (goals.isNotEmpty()) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "$onTrack/${goals.size}",
                        style = RidgeType.titleSm.copy(fontSize = 20.sp, lineHeight = 24.sp),
                        color = Ridge.ink,
                    )
                    Text("on track", style = RidgeType.tab, color = Ridge.inkSubtle)
                }
            }
        }

        if (goals.isEmpty()) {
            Text(emptyHeadline, style = RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 22.sp), color = Ridge.ink)
            Text(emptySubtitle, style = RidgeType.bodySm, color = Ridge.inkMuted)
        } else {
            goals.take(6).forEach { prog ->
                val col = metricAccentColor(prog.goal.metricKey)
                val statusColor = when (prog.status) {
                    GoalEngine.PaceStatus.REACHED, GoalEngine.PaceStatus.ON_TRACK -> Ridge.brand
                    GoalEngine.PaceStatus.CLOSE -> Ridge.charge
                    GoalEngine.PaceStatus.BEHIND -> Ridge.stateDepleted
                    else -> Ridge.inkSubtle
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = prog.goal.title,
                            style = RidgeType.bodySm.copy(fontWeight = FontWeight.Medium, textDecoration = prog.doneDecoration()),
                            color = if (prog.met) Ridge.inkMuted else Ridge.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = formatGoalCount(prog, bodyUnit, distanceUnit),
                            style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                            color = Ridge.ink,
                            maxLines = 1,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(190, 220, 235).copy(alpha = 0.14f)),
                        ) {
                            if (prog.progressFraction > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(prog.progressFraction.coerceIn(0f, 1f))
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(col),
                                )
                            }
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val x = size.width * prog.paceFraction.coerceIn(0.02f, 0.98f)
                                drawLine(
                                    color = RidgeShade.cF5EFE4,
                                    start = Offset(x, 0f),
                                    end = Offset(x, size.height),
                                    strokeWidth = 1.5.dp.toPx(),
                                )
                            }
                        }
                        Text(
                            text = prog.status.label,
                            style = RidgeType.tab.copy(fontWeight = FontWeight.SemiBold),
                            color = statusColor,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** A finished goal is struck out. */
private fun GoalEngine.GoalProgress.doneDecoration(): TextDecoration? = if (met) TextDecoration.LineThrough else null

/** Resolve the achievement to render on the Today widget: pinned -> nearest in-progress -> first catalog item. */
private fun resolveAchievementTarget(
    preferredId: String?,
    rows: List<AchievementRow>,
): Pair<AchievementCatalog.Definition, AchievementRow?> {
    val rowById = rows.associateBy { it.id }
    val pinned = preferredId?.let { AchievementCatalog.byId(it) }
    if (pinned != null) return pinned to rowById[pinned.id]
    val nearest = AchievementCatalog.ALL
        .map { def -> def to rowById[def.id] }
        .filter { (_, row) -> row?.unlockedAt == null }
        .maxByOrNull { (_, row) -> row?.progress ?: 0.0 }
    if (nearest != null) return nearest
    val first = AchievementCatalog.ALL.first()
    return first to rowById[first.id]
}

/** The three achievement widgets of `TodayWidgets.dc.html`: a ring pill, a bar card and a detail card. */
@Composable
private fun AchievementTargetWidgetCard(
    size: TodayWidgetSize,
    def: AchievementCatalog.Definition,
    row: AchievementRow?,
    onClick: (() -> Unit)?,
) {
    val tier = AchievementBadgeTier.fromCatalog(def.tier)
    val unlocked = row?.unlockedAt != null
    val progress = if (unlocked) 1f else (row?.progress ?: 0.0).toFloat().coerceIn(0f, 1f)
    val percent = "${(progress * 100f).toInt()}%"
    val card = Modifier
        .fillMaxWidth()
        .heightIn(min = WIDGET_PILL_HEIGHT)
        .clip(RoundedCornerShape(Ridge.radiusLg))
        .ridgeGlass(radius = Ridge.radiusLg, tint = tier.accent, tintWash = 0.08f, tintBorder = 0.32f)
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)

    when (size) {
        TodayWidgetSize.WIDE_2X1 -> Column(card.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AchievementTierHexagon(tier, size = 36.dp)
                AchievementTitleColumn(def, Modifier.weight(1f))
                Text(percent, style = RidgeType.titleLg, color = tier.accent)
            }
            AchievementProgressBar(progress, tier.accent)
        }
        TodayWidgetSize.DETAIL_2X2 -> Column(card.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AchievementBadge(
                    tier = tier,
                    state = when {
                        unlocked -> AchievementBadgeState.UNLOCKED
                        progress > 0f -> AchievementBadgeState.IN_PROGRESS
                        else -> AchievementBadgeState.LOCKED
                    },
                    bigValue = def.bigValue,
                    label = def.badgeLabel,
                    size = 88.dp,
                    iconKey = def.iconKey,
                    progress = progress,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AchievementTitleColumn(def, Modifier.fillMaxWidth())
                    Text(percent, style = RidgeType.titleLg, color = tier.accent)
                }
            }
            AchievementProgressBar(progress, tier.accent)
            Text(def.description, style = RidgeType.bodySm, color = Ridge.inkMuted)
        }
        else -> Row(
            card.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val track = Ridge.glassStroke
            Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.matchParentSize().padding(3.dp)) {
                    val stroke = Stroke(4.5.dp.toPx(), cap = StrokeCap.Round)
                    drawArc(track, 0f, 360f, useCenter = false, style = stroke)
                    drawArc(tier.accent, -90f, 360f * progress, useCenter = false, style = stroke)
                }
                AchievementTierHexagon(tier)
            }
            Column(Modifier.weight(1f)) {
                Text(percent, style = RidgeType.titleSm, color = Ridge.ink, maxLines = 1)
                Text(def.title, style = RidgeType.tab, color = Ridge.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun AchievementTitleColumn(def: AchievementCatalog.Definition, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        RidgeEyebrow(def.category.title, color = Ridge.inkSubtle)
        Text(
            def.title,
            style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
            color = Ridge.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AchievementProgressBar(progress: Float, color: Color) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(Ridge.glassStroke),
    ) {
        if (progress > 0f) {
            Box(Modifier.fillMaxWidth(progress.coerceAtLeast(0.06f)).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(color))
        }
    }
}

@Composable
private fun AchievementWidgetPickerSheet(
    achievements: List<AchievementRow>,
    selectedBadgeId: String?,
    onSelectBadge: (String) -> Unit,
    /** Opens Achievements on the badge that is picked now (null: none picked). */
    onOpenAllAchievements: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val rowById = remember(achievements) { achievements.associateBy { it.id } }
    var filterTab by remember { mutableStateOf(0) } // 0 = Closest next, 1 = Earned, 2 = All
    val candidates = remember(rowById, filterTab) {
        val all = AchievementCatalog.ALL.map { def ->
            val r = rowById[def.id]
            val unlocked = r?.unlockedAt != null
            val prog = if (unlocked) 1f else (r?.progress ?: 0.0).toFloat().coerceIn(0f, 1f)
            Triple(def, unlocked, prog)
        }
        when (filterTab) {
            0 -> all.filter { !it.second }.sortedByDescending { it.third }.take(40)
            1 -> all.filter { it.second }.sortedByDescending { rowById[it.first.id]?.unlockedAt ?: 0L }
            else -> emptyList()
        }
    }

    RidgeSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                RidgeEyebrow("Achievement widget")
                Text("Pick a badge for Today", style = RidgeType.titleLg, color = Ridge.ink)
                Text(
                    "Track your closest badge or pin any favourite straight to Today.",
                    style = RidgeType.bodySm,
                    color = Ridge.inkMuted,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("Closest next", "Earned", "All (${AchievementCatalog.ALL.size})").forEachIndexed { idx, label ->
                    val active = filterTab == idx
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(Ridge.radiusPill))
                            .background(if (active) Ridge.brand else Ridge.glassFillStrong)
                            .clickable(role = Role.Button) { filterTab = idx }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = label,
                            style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                            color = if (active) Ridge.inkOnLiquid else Ridge.ink,
                        )
                    }
                }
            }

            var openCategories by remember { mutableStateOf(emptySet<String>()) }
            val categories = remember(achievements, openCategories) {
                AchievementsUiState.fromData(
                    rows = achievements,
                    personalRecords = emptyList(),
                    streaks = emptyList(),
                    notableStats = emptyList(),
                    expandedCategoryIds = openCategories,
                    notableStatsExpanded = false,
                    selectedTierFilter = null,
                    selectedBadgeId = null,
                    badgesEnabled = true,
                ).categories
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = if (filterTab == 2) 420.dp else 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (filterTab == 2) {
                    // Every badge, folded into the same categories as the Achievements page.
                    CategoriesSection(
                        categories = categories,
                        expandedIds = openCategories,
                        selectedTierFilter = null,
                        onClearFilter = {},
                        onToggleCategory = { id ->
                            openCategories = if (id in openCategories) openCategories - id else openCategories + id
                        },
                        onToggleAll = {
                            openCategories = if (categories.all { it.id in openCategories }) {
                                emptySet()
                            } else {
                                categories.mapTo(HashSet()) { it.id }
                            }
                        },
                        onSelectBadge = { onSelectBadge(it.id) },
                    )
                } else if (candidates.isEmpty()) {
                    Text(
                        text = if (filterTab == 1) "No badges earned yet — switch to Closest next to pin a target." else "No badges found.",
                        style = RidgeType.bodySm,
                        color = Ridge.inkMuted,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                } else {
                    candidates.forEach { (def, unlocked, progress) ->
                        val tier = AchievementBadgeTier.fromCatalog(def.tier)
                        val isSelected = def.id == selectedBadgeId
                        val state = when {
                            unlocked -> AchievementBadgeState.UNLOCKED
                            progress > 0f -> AchievementBadgeState.IN_PROGRESS
                            else -> AchievementBadgeState.LOCKED
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (isSelected) tier.accent.copy(alpha = 0.14f) else Ridge.glassFill)
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) tier.accent.copy(alpha = 0.65f) else Ridge.glassStroke,
                                    shape = RoundedCornerShape(16.dp),
                                )
                                .clickable(role = Role.Button) { onSelectBadge(def.id) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AchievementTierHexagon(tier)
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = def.title,
                                    style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                                    color = Ridge.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${def.category.title} · ${if (unlocked) "Earned" else "${(progress * 100f).roundToInt()}%"}",
                                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                                    color = Ridge.inkMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "Pinned",
                                    tint = Ridge.brand,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }

            RidgeButton(
                text = stringResource(R.string.achievement_widget_view),
                onClick = { onOpenAllAchievements(selectedBadgeId) },
                kind = RidgeButtonKind.Secondary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

