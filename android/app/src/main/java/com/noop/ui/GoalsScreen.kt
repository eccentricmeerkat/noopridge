package com.noop.ui

import androidx.compose.ui.graphics.graphicsLayer
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import com.noop.analytics.LongTermGoalPath
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.analytics.GoalEngine
import com.noop.analytics.HydrationStore
import com.noop.analytics.WeekReviewEngine
import com.noop.data.GoalPeriodRow
import com.noop.data.GoalPrefs
import com.noop.data.GoalRow
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.GlassTone
import com.noop.ui.ridge.RidgeBackButton
import com.noop.ui.ridge.RidgeToggle
import com.noop.widget.GoalsWidgetSnapshotStore
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** Notification switch identifiers on `GoalsScreen` (`Goals.dc.html`). */
enum class GoalNotifKind(val label: String) {
    WEEKLY_REACHED("A weekly goal reached"),
    FALLING_BEHIND("A goal falling behind, in the evening"),
    NEW_BADGE("A new badge"),
    LONG_MILESTONE("A long-term milestone"),
}

/** Pure UI state for [GoalsScreenContent], enabling deterministic Roborazzi visual snapshots. */
internal data class GoalsUiState(
    val longTerm: List<GoalEngine.GoalProgress> = emptyList(),
    val weekly: List<GoalEngine.GoalProgress> = emptyList(),
    val monthly: List<GoalEngine.GoalProgress> = emptyList(),
    val weekDaysLeft: Int = 4,
    val monthName: String = "December",
    val monthDaysLeft: Int = 22,
    val paused: Boolean = false,
    val notifs: Map<GoalNotifKind, Boolean> = mapOf(
        GoalNotifKind.WEEKLY_REACHED to true,
        GoalNotifKind.FALLING_BEHIND to false,
        GoalNotifKind.NEW_BADGE to true,
        GoalNotifKind.LONG_MILESTONE to true,
    ),
    val bodyUnitSystem: UnitSystem = UnitSystem.METRIC,
    val distanceUnitSystem: UnitSystem = UnitSystem.METRIC,
    val calendarAge: Int? = null,
    val today: LocalDate = LocalDate.now(),
    /** RS-13 (#2): publication date of the latest completed weekly review report shown on the calendar icon. */
    val weeklyReviewDate: LocalDate = WeekReviewEngine.latestReportDate(today.atTime(12, 0)),
    val descriptions: Map<String, String> = emptyMap(),
    /** Body-age drivers (the Baseline page's list), for the Get younger card. */
    val drivers: List<Driver> = emptyList(),
    /** The long-term goal's route: its starting value, how far along it is, and its waypoints. */
    val longTermRoute: LongTermGoalPath.Route? = null,
    /** The day the weekly review falls on: the last day of the week. */
    val checkInDay: DayOfWeek = DayOfWeek.SUNDAY,
) {
    val hasAnyGoals: Boolean get() = longTerm.isNotEmpty() || weekly.isNotEmpty() || monthly.isNotEmpty()
    val weeklyOnTrackCount: Int get() = GoalEngine.weeklyOnTrackCount(weekly)
}

/**
 * Goals home screen (`Goals.dc.html`, Ridge-S8).
 *
 * Displays the snowy mountain hero backdrop (`R.drawable.ridge_goals_hero`), Weekly Review
 * progress pill, active Long-term / Weekly / Monthly goal rings & progress bars, derived streaks,
 * period history dots, Achievements shortcut, notification switches, and Pause all goals toggle.
 */
@Composable
fun GoalsScreen(
    vm: AppViewModel,
    onBack: (() -> Unit)? = null,
    onOpenWeekReview: () -> Unit = {},
    onOpenAchievements: () -> Unit = {},
    onOpenGoalSetup: (goalId: String?) -> Unit = {},
    onOpenGoalNew: () -> Unit = {},
    onOpenGoalAdd: (kind: String) -> Unit = {},
    onOpenGoalEdit: (goalId: String) -> Unit = {},
    onOpenGoalDetail: (goalId: String) -> Unit = {},
) {
    val context = LocalContext.current
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val handleBack: () -> Unit = {
        if (onBack != null) onBack() else backDispatcher?.onBackPressed()
    }

    val goals by vm.repo.goalsAllFlow().collectAsStateWithLifecycle(initialValue = emptyList())
    val persistedPeriods by vm.repo.goalPeriodsAllFlow().collectAsStateWithLifecycle(initialValue = emptyList())

    var paused by remember { mutableStateOf(GoalPrefs.paused(context)) }
    var notifMap by remember {
        mutableStateOf(
            mapOf(
                GoalNotifKind.WEEKLY_REACHED to GoalPrefs.notifWeeklyReached(context),
                GoalNotifKind.FALLING_BEHIND to GoalPrefs.notifFallingBehind(context),
                GoalNotifKind.NEW_BADGE to GoalPrefs.notifNewBadge(context),
                GoalNotifKind.LONG_MILESTONE to GoalPrefs.notifLongMilestone(context),
            ),
        )
    }

    val weekStart = remember { GoalPrefs.weekStart(context) }
    val bodyUnit = remember { UnitPrefs.system(context) }
    val distanceUnit = remember { UnitPrefs.distanceSystem(context) }
    val profileAge = remember { ProfileStore.from(context).age.takeIf { it > 0 } }
    val today = remember { LocalDate.now() }
    val weeklyReviewDate = remember { WeekReviewEngine.latestReportDate(LocalDateTime.now()) }
    val zoneId = remember { ZoneId.systemDefault() }

    val dataSources = rememberGoalDataSources(vm, today, zoneId)
    val engineAge = remember { ProfileStore.from(context).age }

    val state = remember(goals, persistedPeriods, dataSources, paused, notifMap, today, weekStart) {
        val periodsByGoal = persistedPeriods.groupBy { it.goalId }
        val activeGoals = goals.filter { it.status != GoalRow.STATUS_ARCHIVED }
        val evaluated = activeGoals.map { g ->
            GoalEngine.evaluateGoal(
                goal = g,
                sources = dataSources,
                today = today,
                weekStart = weekStart,
                zoneId = zoneId,
                persistedPeriods = periodsByGoal[g.id].orEmpty(),
                globalPaused = paused,
            )
        }
        val wkBounds = GoalEngine.weekBounds(today, weekStart)
        val moBounds = GoalEngine.monthBounds(today)
        val calorieLine = CalorieGoalProfile.planOrNull(context)?.let { plan ->
            context.getString(
                R.string.goal_calorie_figure,
                "%,d".format(plan.goal.roundToInt()), "%,d".format(plan.range.start.roundToInt()), "%,d".format(plan.range.endInclusive.roundToInt()),
            )
        }
        val descriptions = activeGoals.mapNotNull { g ->
            val base = GoalPrefs.resolveGoalDescription(context, g.id, g.metricKey)
            // RS-11h (H5): "Hit your calorie goal" says what the goal is: the figure and the range that counts as a hit.
            val text = if (g.metricKey == GoalEngine.METRIC_CALORIE_GOAL_DAYS && calorieLine != null) {
                if (base.isNullOrBlank()) calorieLine else "$calorieLine $base"
            } else base
            text?.let { g.id to it }
        }.toMap()
        // One long-term goal at a time: the newest, should older data still hold another until it is archived.
        val longTerm = evaluated.filter { it.goal.kind == GoalRow.KIND_LONG }
            .sortedByDescending { it.goal.createdAt }
            .take(1)
        val younger = longTerm.firstOrNull()?.goal?.metricKey == GoalEngine.METRIC_BODY_AGE
        GoalsUiState(
            longTerm = longTerm,
            drivers = if (younger) buildDrivers(vitalityContributions(dataSources.dailyMetrics.sortedBy { it.day }, engineAge)) else emptyList(),
            longTermRoute = longTerm.firstOrNull()?.let { LongTermGoalPath.route(it.goal, dataSources, today, zoneId, paused) },
            checkInDay = weekStart.minus(1),
            weekly = evaluated.filter { it.goal.kind == GoalRow.KIND_WEEKLY },
            monthly = evaluated.filter { it.goal.kind == GoalRow.KIND_MONTHLY },
            weekDaysLeft = GoalEngine.daysLeft(wkBounds, today),
            monthName = today.month.getDisplayName(TextStyle.FULL, Locale.getDefault()),
            monthDaysLeft = GoalEngine.daysLeft(moBounds, today),
            paused = paused,
            notifs = notifMap,
            bodyUnitSystem = bodyUnit,
            distanceUnitSystem = distanceUnit,
            calendarAge = profileAge,
            today = today,
            weeklyReviewDate = weeklyReviewDate,
            descriptions = descriptions,
        )
    }

    // R2-S11-04: Keep Home Screen Glance Goal Widget synced whenever GoalsScreen state updates.
    LaunchedEffect(state.weekly, state.monthly, state.longTerm, state.paused) {
        val snap = GoalsWidgetSnapshotStore.fromProgress(
            progressList = state.weekly + state.monthly + state.longTerm,
            paused = state.paused,
            bodyUnit = state.bodyUnitSystem,
            distanceUnit = state.distanceUnitSystem,
        )
        GoalsWidgetSnapshotStore.push(context, snap)
    }

    GoalsScreenContent(
        state = state,
        onBack = handleBack,
        onOpenWeekReview = onOpenWeekReview,
        onOpenAchievements = onOpenAchievements,
        onOpenGoalSetup = onOpenGoalSetup,
        onOpenGoalNew = onOpenGoalNew,
        onOpenGoalAdd = onOpenGoalAdd,
        onOpenGoalEdit = onOpenGoalEdit,
        onOpenGoalDetail = onOpenGoalDetail,
        onToggleNotif = { kind, on ->
            notifMap = notifMap + (kind to on)
            when (kind) {
                GoalNotifKind.WEEKLY_REACHED -> GoalPrefs.setNotifWeeklyReached(context, on)
                GoalNotifKind.FALLING_BEHIND -> GoalPrefs.setNotifFallingBehind(context, on)
                GoalNotifKind.NEW_BADGE -> GoalPrefs.setNotifNewBadge(context, on)
                GoalNotifKind.LONG_MILESTONE -> GoalPrefs.setNotifLongMilestone(context, on)
            }
        },
        onTogglePaused = { next ->
            paused = next
            GoalPrefs.setPaused(context, next)
        },
    )

}

/**
 * The goal engine's inputs from [from] to [today], reloaded as new days arrive. Goals home and a long-term goal's own
 * page read the same sources, so they show the same numbers.
 */
@Composable
internal fun rememberGoalDataSources(
    vm: AppViewModel,
    today: LocalDate,
    zoneId: ZoneId,
    from: LocalDate = today.minusDays(120),
): GoalEngine.GoalDataSources {
    val goalsContext = LocalContext.current
    val recentDays by vm.recentDays.collectAsStateWithLifecycle()
    val mindSessions by vm.repo.mindSessionsAllFlow().collectAsStateWithLifecycle(initialValue = emptyList())
    var sources by remember { mutableStateOf(GoalEngine.GoalDataSources()) }

    LaunchedEffect(recentDays, mindSessions, today, from) {
        val fromDate = from
        val fromIso = fromDate.toString()
        val toIso = today.toString()
        val fromSec = fromDate.atStartOfDay(zoneId).toEpochSecond()
        val toSec = today.plusDays(1).atStartOfDay(zoneId).toEpochSecond()

        val workouts = runCatching {
            vm.repo.workouts("my-whoop", fromSec, toSec, 1000)
        }.getOrDefault(emptyList())
        val liftSessions = runCatching {
            vm.repo.liftSessionsSince(fromSec)
        }.getOrDefault(emptyList())
        val sleepSessions = runCatching {
            vm.repo.sleepSessionsUnion("my-whoop", fromSec, toSec, 400)
        }.getOrDefault(emptyList())
        val appleDaily = runCatching {
            vm.repo.appleDaily("health-connect", fromIso, toIso)
        }.getOrDefault(emptyList())
        val foodDays = runCatching {
            vm.repo.foodDaysInRange(fromIso, toIso)
        }.getOrDefault(emptyList())
        val hydrationRows = runCatching {
            vm.repo.metricSeries(HydrationStore.SOURCE_ID, HydrationStore.KEY, fromIso, toIso) +
                vm.repo.metricSeries(HydrationStore.SOURCE_ID, HydrationStore.KEY_IMPORTED, fromIso, toIso)
        }.getOrDefault(emptyList())
        val bodyAge = runCatching {
            vm.repo.metricSeriesComputedUnion(vm.activeStrapId, "body_age", fromIso, toIso)
        }.getOrDefault(emptyList()).associate { it.day to it.value }
        val vo2 = runCatching {
            (vm.repo.metricSeries("my-whoop", "vo2max_est", fromIso, toIso) +
                vm.repo.metricSeriesComputedUnion(vm.activeStrapId, "vo2max_est", fromIso, toIso))
        }.getOrDefault(emptyList()).associate { it.day to it.value }
        val weight = runCatching {
            vm.repo.metricSeries("my-whoop", "weight", fromIso, toIso)
        }.getOrDefault(emptyList()).associate { it.day to it.value }
        val stress = runCatching {
            vm.repo.metricSeries("my-whoop", "stress", fromIso, toIso)
        }.getOrDefault(emptyList()).associate { it.day to it.value }

        sources = GoalEngine.GoalDataSources(
            calorieRange = CalorieGoalProfile.rangeOrNull(goalsContext),
            dailyMetrics = recentDays,
            sleepSessions = sleepSessions,
            workouts = workouts,
            liftSessions = liftSessions,
            mindSessions = mindSessions,
            foodDays = foodDays,
            appleDaily = appleDaily,
            hydrationMlByDay = HydrationStore.sumByDay(hydrationRows),
            bodyAgeByDay = bodyAge,
            vo2MaxByDay = vo2,
            weightByDay = weight,
            stressByDay = stress,
        )
    }
    return sources
}

/** How opaque the dark fill under each Goals card is, so its text holds up over the mountain. */
private const val GOALS_CARD_FILL = 0.8f

private fun Modifier.goalsCardFill(): Modifier =
    clip(RoundedCornerShape(Ridge.radiusLg)).background(Ridge.bg100.copy(alpha = GOALS_CARD_FILL))

/**
 * Pure stateless UI for [GoalsScreen], exposed `internal` for Roborazzi visual snapshots.
 */
@Composable
internal fun GoalsScreenContent(
    state: GoalsUiState,
    onBack: () -> Unit = {},
    onOpenWeekReview: () -> Unit = {},
    onOpenAchievements: () -> Unit = {},
    onOpenGoalSetup: (goalId: String?) -> Unit = {},
    onOpenGoalNew: () -> Unit = {},
    onOpenGoalAdd: (kind: String) -> Unit = {},
    onOpenGoalEdit: (goalId: String) -> Unit = {},
    onOpenGoalDetail: (goalId: String) -> Unit = {},
    onToggleNotif: (GoalNotifKind, Boolean) -> Unit = { _, _ -> },
    onTogglePaused: (Boolean) -> Unit = {},
) {
    val scroll = rememberScrollState()
    val backdropGround = RidgeShade.c101B22

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Ridge.bg100),
    ) {
        // Snowy mountain hero backdrop (`R.drawable.ridge_goals_hero`, `Goals.dc.html:33-35`)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(484.dp)
                // Parallax: the mountain leaves at half the pace of the cards, as on Today and Sleep.
                .graphicsLayer { translationY = -scroll.value * 0.5f },
        ) {
            Image(
                painter = painterResource(id = R.drawable.ridge_goals_hero),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(484.dp),
            )
            // Top dark scrim
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .background(
                        Brush.verticalGradient(
                            0.0f to backdropGround.copy(alpha = 0.55f),
                            1.0f to Color.Transparent,
                        ),
                    ),
            )
            // Bottom fade into ground
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            1.0f to Ridge.bg100,
                        ),
                    ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                // Inside the scroll, so content passes under the status bar instead of stopping at it.
                .pageStatusBarPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(top = 20.dp, bottom = 48.dp + BottomBarStyleStore.barHeightForContent()),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                RidgeBackButton(onClick = onBack, description = "Back")
                Text(
                    text = "Goals",
                    style = RidgeType.titleLg,
                    color = Ridge.ink,
                    modifier = Modifier.semantics { heading() },
                )
            }

            // Hero mountain breathing room
            Spacer(Modifier.height(112.dp))

            // Weekly Review hero CTA pill
            WeeklyReviewHeroCard(
                onTrackCount = state.weeklyOnTrackCount,
                totalCount = state.weekly.size,
                daysLeft = state.weekDaysLeft,
                paused = state.paused,
                reportDate = state.weeklyReviewDate,
                onClick = onOpenWeekReview,
            )

            // Paused banner
            if (state.paused) {
                PausedGoalsBanner()
            }

            // Clean empty state when user has no goals configured yet
            if (!state.hasAnyGoals) {
                EmptyGoalsCard(
                    onAddWeekly = { onOpenGoalAdd(GoalRow.KIND_WEEKLY) },
                    onAddLongTerm = onOpenGoalNew,
                )
            }

            // Long-term section (`Goals.dc.html` 20.12): one goal at a time, and Get younger always has a card.
            LongTermSection(
                state = state,
                onOpenGoalSetup = onOpenGoalSetup,
                onOpenGoalNew = onOpenGoalNew,
                onOpenGoalDetail = onOpenGoalDetail,
            )

            // RS-11c (B6): completion ring card, one segment per weekly goal.
            if (state.weekly.isNotEmpty()) {
                WeeklyCompleteRingCard(
                    done = state.weekly.map {
                        it.status == GoalEngine.PaceStatus.ON_TRACK || it.status == GoalEngine.PaceStatus.REACHED
                    },
                )
            }

            // Weekly goals section
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val daysWord = if (state.weekDaysLeft == 1) "day" else "days"
                    Text(
                        text = "WEEKLY · ${state.weekDaysLeft} $daysWord LEFT".uppercase(),
                        style = RidgeType.eyebrow,
                        color = Ridge.inkMuted,
                    )
                    Text(
                        text = "on by default",
                        style = RidgeType.bodySm.copy(fontSize = 12.sp),
                        color = Ridge.inkSubtle,
                    )
                }

                GlassCard(
                    modifier = Modifier.goalsCardFill().fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (state.weekly.isEmpty()) {
                            Text(
                                text = "No weekly goals yet. Add one to start tracking your week.",
                                style = RidgeType.bodySm,
                                color = Ridge.inkMuted,
                                modifier = Modifier.padding(vertical = 16.dp),
                            )
                        } else {
                            state.weekly.forEachIndexed { index, progress ->
                                if (index > 0) {
                                    HorizontalDivider(color = Ridge.glassStroke)
                                }
                                GoalProgressRow(
                                    progress = progress,
                                    description = state.descriptions[progress.goal.id],
                                    bodyUnit = state.bodyUnitSystem,
                                    distanceUnit = state.distanceUnitSystem,
                                    onClick = { onOpenGoalEdit(progress.goal.id) },
                                )
                            }
                        }
                        HorizontalDivider(color = Ridge.glassStroke)
                        AddGoalActionRow(
                            label = "Add a weekly goal",
                            onClick = { onOpenGoalAdd(GoalRow.KIND_WEEKLY) },
                        )
                    }
                }
            }

            // Monthly goals section
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val daysWord = if (state.monthDaysLeft == 1) "day" else "days"
                Text(
                    text = "MONTHLY · ${state.monthName.uppercase()} · ${state.monthDaysLeft} $daysWord LEFT".uppercase(),
                    style = RidgeType.eyebrow,
                    color = Ridge.inkMuted,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )

                GlassCard(
                    modifier = Modifier.goalsCardFill().fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (state.monthly.isEmpty()) {
                            Text(
                                text = "No monthly goals yet. Add a steady monthly target.",
                                style = RidgeType.bodySm,
                                color = Ridge.inkMuted,
                                modifier = Modifier.padding(vertical = 16.dp),
                            )
                        } else {
                            state.monthly.forEachIndexed { index, progress ->
                                if (index > 0) {
                                    HorizontalDivider(color = Ridge.glassStroke)
                                }
                                GoalProgressRow(
                                    progress = progress,
                                    description = state.descriptions[progress.goal.id],
                                    bodyUnit = state.bodyUnitSystem,
                                    distanceUnit = state.distanceUnitSystem,
                                    onClick = { onOpenGoalEdit(progress.goal.id) },
                                )
                            }
                        }
                        HorizontalDivider(color = Ridge.glassStroke)
                        AddGoalActionRow(
                            label = "Add a monthly goal",
                            onClick = { onOpenGoalAdd(GoalRow.KIND_MONTHLY) },
                        )
                    }
                }
            }

            // Achievements section
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "ACHIEVEMENTS",
                    style = RidgeType.eyebrow,
                    color = Ridge.inkMuted,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                GlassCard(
                    modifier = Modifier.goalsCardFill()
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Ridge.radiusLg))
                        .clickable(role = Role.Button, onClick = onOpenAchievements),
                    tone = GlassTone.Charge,
                    contentPadding = PaddingValues(16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Milestones & badges",
                                style = RidgeType.titleSm.copy(fontSize = 20.sp, lineHeight = 24.sp),
                                color = Ridge.ink,
                            )
                            val totalStreaks = (state.weekly + state.monthly).sumOf { it.currentStreak }
                            Text(
                                text = if (totalStreaks > 0) {
                                    "$totalStreaks active streak periods across your goals"
                                } else {
                                    "Complete weekly and monthly goals to earn badges"
                                },
                                style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                                color = Ridge.inkMuted,
                            )
                        }
                        ChevronRightIcon(color = Ridge.inkSubtle)
                    }
                }

            }

            // Notifications section
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "NOTIFICATIONS",
                    style = RidgeType.eyebrow,
                    color = Ridge.inkMuted,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                GlassCard(
                    modifier = Modifier.goalsCardFill().fillMaxWidth(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 14.dp),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        GoalNotifKind.entries.forEachIndexed { idx, kind ->
                            if (idx > 0) HorizontalDivider(color = Ridge.glassStroke)
                            val on = state.notifs[kind] ?: false
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = kind.label,
                                    style = RidgeType.body.copy(fontWeight = FontWeight.Medium),
                                    color = Ridge.ink,
                                    modifier = Modifier.weight(1f),
                                )
                                RidgeToggle(
                                    checked = on,
                                    onCheckedChange = { onToggleNotif(kind, it) },
                                    contentDescription = kind.label,
                                )
                            }
                        }
                        Text(
                            text = "At most two goal notifications a day, never after 21:00 or during a workout. The pop-up always shows in the app when you open it.",
                            style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal),
                            color = Ridge.inkMuted,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }

            // Pause all goals card
            GlassCard(
                modifier = Modifier.goalsCardFill().fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Pause all goals",
                            style = RidgeType.body.copy(fontWeight = FontWeight.Medium),
                            color = Ridge.ink,
                        )
                        Text(
                            text = "Illness, travel, a new baby. Nothing counts as missed.",
                            style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                            color = Ridge.inkMuted,
                        )
                    }
                    RidgeToggle(
                        checked = state.paused,
                        onCheckedChange = onTogglePaused,
                        contentDescription = "Pause all goals",
                    )
                }
            }
        }
    }
}

/** RS-13 (#2): Weekly Review hero card with a 30% smaller calendar icon set to [reportDate]. */
@Composable
internal fun WeeklyReviewHeroCard(
    onTrackCount: Int,
    totalCount: Int,
    daysLeft: Int,
    paused: Boolean,
    reportDate: LocalDate,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    val daysWord = if (daysLeft == 1) "day" else "days"
    val subtitle = when {
        paused -> "Goals paused · nothing counts as missed"
        totalCount == 0 -> "Review your week's sleep, load & habits"
        else -> "On track · $daysLeft $daysWord left"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Ridge.bg100.copy(alpha = GOALS_CARD_FILL))
            .background(
                Brush.linearGradient(
                    listOf(
                        RidgeShade.c2A6854.copy(alpha = 0.52f),
                        RidgeShade.c10262A.copy(alpha = 0.88f),
                    ),
                ),
            )
            .border(1.5.dp, Ridge.effort.copy(alpha = 0.72f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // RS-13 (#2): calendar page shrunk 30% (48 dp -> 34 dp) and set to the latest weekly review report date.
        CalendarDateIcon(reportDate)

        // Vertical hairline divider
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(26.dp)
                .background(RidgeShade.cBEDCEB.copy(alpha = 0.22f)),
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "Weekly Review",
                style = RidgeType.titleSm.copy(fontSize = 19.sp, lineHeight = 22.sp),
                color = Ridge.ink,
            )
            Text(
                text = subtitle,
                style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                color = Ridge.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Circular chevron badge
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(Ridge.brand.copy(alpha = 0.14f))
                .border(1.dp, Ridge.brand.copy(alpha = 0.32f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            ChevronRightIcon(color = Ridge.ink)
        }
    }
}

/** A calendar page: month on a brand strip, the day number below (RS-13 #2: 30% smaller, showing report date). */
@Composable
internal fun CalendarDateIcon(date: LocalDate) {
    val shape = RoundedCornerShape(7.dp)
    val month = date.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()).uppercase()
    val reviewDateCd = stringResource(R.string.goals_weekly_review_date_cd, date.dayOfMonth, month)
    Column(
        modifier = Modifier
            .size(34.dp)
            .clip(shape)
            .background(Ridge.glassFill)
            .border(1.dp, Ridge.glassStroke, shape)
            .semantics { contentDescription = reviewDateCd },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().background(Ridge.brand.copy(alpha = 0.85f)).padding(vertical = 1.dp), contentAlignment = Alignment.Center) {
            Text(month, style = RidgeType.tab.copy(fontSize = 7.sp, lineHeight = 8.sp, fontWeight = FontWeight.Bold), color = Ridge.bg100, maxLines = 1)
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Text(date.dayOfMonth.toString(), style = RidgeType.titleSm.copy(fontSize = 14.sp, lineHeight = 16.sp), color = Ridge.ink)
        }
    }
}

/** A ring split into one arc per goal; arcs for completed goals are lit. */
@Composable
private fun SegmentedGoalRing(done: List<Boolean>, size: androidx.compose.ui.unit.Dp = 72.dp) {
    val track = Ridge.glassStroke
    val lit = Ridge.brand
    Canvas(Modifier.size(size)) {
        val n = done.size.coerceAtLeast(1)
        val stroke = 7.dp.toPx()
        val inset = stroke / 2f + 1.dp.toPx()
        val arc = Size(this.size.width - inset * 2, this.size.height - inset * 2)
        val gap = if (n == 1) 0f else 8f
        val sweep = 360f / n - gap
        done.forEachIndexed { i, ok ->
            drawArc(
                color = if (ok) lit else track,
                startAngle = -90f + i * (360f / n) + gap / 2f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arc,
                style = Stroke(width = stroke, cap = if (n == 1) StrokeCap.Butt else StrokeCap.Round),
            )
        }
    }
}

@Composable
private fun WeeklyCompleteRingCard(done: List<Boolean>) {
    val count = done.count { it }
    val ringCd = stringResource(R.string.goals_weekly_ring_cd, count, done.size)
    GlassCard(
        modifier = Modifier.goalsCardFill().fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = ringCd },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                SegmentedGoalRing(done)
                Text(
                    stringResource(R.string.goals_weekly_ring_fraction, count, done.size),
                    style = RidgeType.titleSm.copy(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
                    color = Ridge.ink,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.goals_weekly_ring_complete, count, done.size), style = RidgeType.titleSm.copy(fontSize = 19.sp, lineHeight = 22.sp), color = Ridge.ink)
                Text(stringResource(R.string.goals_weekly_ring_sub), style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal), color = Ridge.inkMuted)
            }
        }
    }
}

@Composable
private fun PausedGoalsBanner() {
    val shape = RoundedCornerShape(Ridge.radiusLg)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Ridge.stateModerate.copy(alpha = 0.10f))
            .border(1.dp, Ridge.stateModerate.copy(alpha = 0.40f), shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Canvas(modifier = Modifier.size(20.dp)) {
            val w = size.width
            val h = size.height
            val stroke = 2.dp.toPx()
            drawLine(Ridge.stateModerate, Offset(w * 0.34f, h * 0.2f), Offset(w * 0.34f, h * 0.8f), stroke, StrokeCap.Round)
            drawLine(Ridge.stateModerate, Offset(w * 0.66f, h * 0.2f), Offset(w * 0.66f, h * 0.8f), stroke, StrokeCap.Round)
        }
        Text(
            text = "Goals paused. History is kept and nothing counts as missed.",
            style = RidgeType.bodySm.copy(fontSize = 14.sp, lineHeight = 20.sp),
            color = Ridge.ink,
        )
    }
}

@Composable
private fun EmptyGoalsCard(
    onAddWeekly: () -> Unit,
    onAddLongTerm: () -> Unit,
) {
    GlassCard(
        modifier = Modifier.goalsCardFill().fillMaxWidth(),
        tone = GlassTone.Rest,
        contentPadding = PaddingValues(18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Start your expedition",
                style = RidgeType.titleSm,
                color = Ridge.ink,
            )
            Text(
                text = "Set calm weekly habits or a long-term goal. Ridge tracks your progress strictly from real strap and Health Connect data — never guessed.",
                style = RidgeType.bodySm,
                color = Ridge.inkMuted,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(Ridge.radiusPill))
                        .background(Ridge.brand)
                        .clickable(role = Role.Button, onClick = onAddWeekly)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "Add weekly goal",
                        style = RidgeType.button.copy(letterSpacing = 0.sp),
                        color = Ridge.inkOnLiquid,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(Ridge.radiusPill))
                        .border(1.dp, Ridge.glassStroke, RoundedCornerShape(Ridge.radiusPill))
                        .clickable(role = Role.Button, onClick = onAddLongTerm)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "Long-term goal",
                        style = RidgeType.button.copy(letterSpacing = 0.sp),
                        color = Ridge.ink,
                    )
                }
            }
        }
    }
}

@Composable
private fun LongTermSection(
    state: GoalsUiState,
    onOpenGoalSetup: (goalId: String?) -> Unit,
    onOpenGoalNew: () -> Unit,
    onOpenGoalDetail: (goalId: String) -> Unit,
) {
    val active = state.longTerm.firstOrNull()
    val younger = active?.takeIf { it.goal.metricKey == GoalEngine.METRIC_BODY_AGE }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "LONG-TERM",
                style = RidgeType.eyebrow,
                color = Ridge.inkMuted,
            )
            if (younger != null) {
                Text(
                    text = "Edit plan ›",
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = Ridge.brand,
                    modifier = Modifier.clickable(role = Role.Button) { onOpenGoalSetup(younger.goal.id) },
                )
            }
        }

        when {
            younger != null -> LongTermGoalCard(younger, state, onClick = { onOpenGoalDetail(younger.goal.id) })
            // Another long-term goal is running: it is the only card.
            active != null -> LongTermGoalCard(active, state, onClick = { onOpenGoalDetail(active.goal.id) })
            else -> GetYoungerOffCard(onClick = { onOpenGoalSetup(null) })
        }

        // Offered only while there is no long-term goal; a running one is changed from its own page.
        if (active == null) {
            LongTermAddRow(
                title = stringResource(R.string.goal_lt_add_choose),
                subtitle = stringResource(R.string.goal_lt_add_choose_sub),
                onClick = onOpenGoalNew,
            )
        }
    }
}

@Composable
private fun LongTermGoalCard(
    progress: GoalEngine.GoalProgress,
    state: GoalsUiState,
    onClick: () -> Unit,
) {
    val g = progress.goal
    val route = state.longTermRoute
    val weeksLeft = route?.weeksLeft ?: GoalEngine.weeksLeft(progress.period, state.today)
    val shape = RoundedCornerShape(Ridge.radiusLg)
    val subtitle = formatLongTermSubtitle(progress, state)
    val isYounger = g.metricKey == GoalEngine.METRIC_BODY_AGE
    val openLabel = stringResource(R.string.goal_lt_open, g.title)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Ridge.bg100.copy(alpha = GOALS_CARD_FILL))
            .background(
                Brush.linearGradient(
                    listOf(
                        RidgeShade.c1A4038.copy(alpha = 0.56f),
                        RidgeShade.c101E24.copy(alpha = 0.78f),
                    ),
                ),
            )
            .border(1.dp, Ridge.brand.copy(alpha = 0.34f), shape)
            .clickable(role = Role.Button, onClickLabel = openLabel, onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val modeTag = g.mode?.let { " · $it" }.orEmpty()
                Text(
                    text = "PRIMARY$modeTag".uppercase(),
                    style = RidgeType.eyebrow,
                    color = RidgeShade.c8FF3C6,
                )
                Text(
                    text = g.title,
                    style = RidgeType.titleSm.copy(fontSize = 24.sp, lineHeight = 28.sp),
                    color = Ridge.ink,
                )
                Text(
                    text = subtitle,
                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.Normal),
                    color = Ridge.inkMuted,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = weeksLeft.toString(),
                    style = RidgeType.titleLg.copy(fontSize = 30.sp, lineHeight = 32.sp),
                    color = Ridge.ink,
                )
                Text(
                    text = if (weeksLeft == 1) "week left" else "weeks left",
                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                    color = Ridge.inkMuted,
                )
                // RS-11c (C7): which day of the (Sunday-start) week it is, as the Weekly Review counts it.
                Text(
                    text = stringResource(R.string.goal_day_of_week, GoalEngine.dayInWeek(state.today)),
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = Ridge.brand,
                )
            }
        }

        // Ridge expedition trail visual (`Goals.dc.html:63-71`): how far the value has come from where it started.
        ExpeditionRidgeTrail(walkedFraction = route.walkedFraction(progress))

        if (isYounger && state.drivers.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        drawLine(Ridge.glassStroke, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
                    }
                    .padding(top = 10.dp),
            ) {
                BodyAgeDriverRows(state.drivers)
            }
        }

        if (isYounger) {
            Text(
                text = "Typical pace; people differ.",
                style = RidgeType.bodySm.copy(fontSize = 11.sp, fontWeight = FontWeight.Normal),
                color = Ridge.inkSubtle,
            )
            // Coming later route plan note
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Ridge.bg000.copy(alpha = 0.45f))
                    .border(1.dp, Ridge.glassStroke, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SparkleGlyph(color = RidgeShade.c8FF3C6)
                Text(
                    text = "Coming later: Ridge turns this into a week-by-week route plan.",
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal),
                    color = Ridge.inkMuted,
                )
            }
        } else {
            Text(
                text = stringResource(
                    R.string.goal_lt_checkin,
                    state.checkInDay.getDisplayName(TextStyle.FULL, Locale.getDefault()),
                ),
                style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal),
                color = Ridge.inkMuted,
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        drawLine(Ridge.glassStroke, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
                    }
                    .padding(top = 10.dp),
            )
        }
    }
}

/** How far along the trail to walk: the value's share of the way when it is measured, else the share of weeks gone. */
internal fun LongTermGoalPath.Route?.walkedFraction(progress: GoalEngine.GoalProgress): Float = when {
    this == null -> if (progress.hasData) progress.progressFraction.coerceIn(0.08f, 1f) else progress.paceFraction.coerceIn(0.05f, 0.95f)
    startValue != null && currentValue != null -> progressFraction.coerceIn(0.05f, 1f)
    else -> timeFraction.coerceIn(0.05f, 0.95f)
}

/** The Get younger card when no long-term goal is running (`Goals.dc.html` 20.12, `ltNone`). */
@Composable
private fun GetYoungerOffCard(onClick: () -> Unit) {
    val shape = RoundedCornerShape(Ridge.radiusLg)
    val a11y = stringResource(R.string.goal_lt_off_a11y)
    Column(
        modifier = Modifier
            .goalsCardFill()
            .fillMaxWidth()
            .dashedOutline(Ridge.brand.copy(alpha = 0.4f), Ridge.radiusLg)
            .clip(shape)
            .clickable(role = Role.Button, onClickLabel = a11y, onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.goal_lt_eyebrow_age).uppercase(), style = RidgeType.eyebrow, color = RidgeShade.c8FF3C6)
                Text(
                    stringResource(R.string.goal_lt_younger),
                    style = RidgeType.titleSm.copy(fontSize = 24.sp, lineHeight = 28.sp),
                    color = Ridge.ink,
                )
                Text(
                    stringResource(R.string.goal_lt_off_line),
                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.Normal),
                    color = Ridge.inkMuted,
                )
            }
            LongTermStatePill(stringResource(R.string.goal_lt_off))
        }
        DashedRidgeLine()
        Text(
            stringResource(R.string.goal_lt_off_body),
            style = RidgeType.bodySm.copy(fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.Normal),
            color = Ridge.inkMuted,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(Ridge.radiusPill))
                .background(Ridge.brand),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stringResource(R.string.goal_lt_setup_younger).uppercase(),
                style = RidgeType.button,
                color = Ridge.inkOnLiquid,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LongTermStatePill(text: String) {
    Box(
        modifier = Modifier
            .height(24.dp)
            .border(1.dp, RidgeShade.cBEDCEB.copy(alpha = 0.28f), RoundedCornerShape(Ridge.radiusPill))
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text.uppercase(),
            style = RidgeType.bodySm.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.88.sp),
            color = Ridge.inkMuted,
            maxLines = 1,
        )
    }
}

/** The board's not-started ridge: the trail as a faint dashed line to a summit flag. */
@Composable
private fun DashedRidgeLine() {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp),
    ) {
        val pts = listOf(0f to 50f, 28f to 40f, 52f to 44f, 86f to 28f, 112f to 36f, 146f to 20f, 172f to 28f, 206f to 14f, 236f to 22f, 272f to 8f, 300f to 16f, 320f to 8f)
        val sx = size.width / 326f
        val sy = size.height / 56f
        val trail = Path().apply {
            pts.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x * sx, y * sy) else lineTo(x * sx, y * sy) }
        }
        drawPath(
            trail,
            color = RidgeShade.cBEDCEB.copy(alpha = 0.34f),
            style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 10f))),
        )
        val flag = Path().apply {
            moveTo(320f * sx, 8f * sy)
            lineTo(320f * sx, 1f * sy)
            lineTo(328f * sx, 3f * sy)
            lineTo(320f * sx, 5f * sy)
        }
        drawPath(flag, color = Ridge.ink.copy(alpha = 0.6f), style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun LongTermAddRow(title: String, subtitle: String, onClick: () -> Unit) {
    GlassCard(
        modifier = Modifier.goalsCardFill()
            .fillMaxWidth()
            .clip(RoundedCornerShape(Ridge.radiusLg))
            .clickable(role = Role.Button, onClick = onClick),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SparkleGlyph(color = Ridge.brand)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(title, style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold), color = Ridge.ink)
                Text(
                    subtitle,
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                    color = Ridge.inkMuted,
                )
            }
            ChevronRightIcon(color = Ridge.inkSubtle)
        }
    }
}

/** A dashed rounded outline, as the board draws a not-started card. */
internal fun Modifier.dashedOutline(color: Color, radius: Dp): Modifier = drawBehind {
    val stroke = 1.dp.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(stroke / 2, stroke / 2),
        size = Size(size.width - stroke, size.height - stroke),
        cornerRadius = CornerRadius(radius.toPx()),
        style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
    )
}

/** The body-age drivers as the board lists them: name, a bar from the centre (left helps, right holds back), years. */
@Composable
internal fun BodyAgeDriverRows(drivers: List<Driver>) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        drivers.forEach { d ->
            val col = when {
                d.direction < 0 -> Ridge.brand
                d.direction > 0 -> Ridge.stateLow
                else -> Ridge.inkSubtle
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    driverLabel(d.key),
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = Ridge.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Canvas(
                    Modifier
                        .width(70.dp)
                        .height(6.dp),
                ) {
                    val r = CornerRadius(3.dp.toPx())
                    drawRoundRect(RidgeShade.cBEDCEB.copy(alpha = 0.12f), cornerRadius = r)
                    val half = size.width / 2f
                    val w = (kotlin.math.abs(d.years) / 3.0).coerceAtMost(1.0).toFloat() * half
                    val x = if (d.years < 0) half - w else half
                    drawRoundRect(col, topLeft = Offset(x, 0f), size = Size(w, size.height), cornerRadius = r)
                }
                Text(
                    signedYears(d.years),
                    style = RidgeType.bodySm.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold),
                    color = col,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(46.dp),
                )
            }
        }
    }
}

@Composable
internal fun ExpeditionRidgeTrail(walkedFraction: Float) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(82.dp),
    ) {
        val w = size.width
        val h = size.height
        val pts = listOf(
            0.00f to 0.92f,
            0.085f to 0.74f,
            0.16f to 0.80f,
            0.26f to 0.50f,
            0.34f to 0.64f,
            0.45f to 0.38f,
            0.53f to 0.50f,
            0.63f to 0.26f,
            0.72f to 0.40f,
            0.83f to 0.17f,
            0.92f to 0.28f,
            0.98f to 0.14f,
        )
        val trail = Path().apply {
            pts.forEachIndexed { i, (px, py) ->
                if (i == 0) moveTo(px * w, py * h) else lineTo(px * w, py * h)
            }
        }
        val fillPath = Path().apply {
            addPath(trail)
            lineTo(pts.last().first * w, h)
            lineTo(0f, h)
            close()
        }

        // Unwalked dashed ridge
        drawPath(
            path = trail,
            color = RidgeShade.cBEDCEB.copy(alpha = 0.40f),
            style = Stroke(
                width = 2.dp.toPx(),
                join = StrokeJoin.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 12f)),
            ),
        )

        // Walked mint portion
        val clipX = (w * walkedFraction.coerceIn(0f, 1f))
        clipRect(right = clipX) {
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    listOf(Ridge.brand.copy(alpha = 0.24f), Color.Transparent),
                ),
            )
            drawPath(
                path = trail,
                color = Ridge.brand,
                style = Stroke(width = 2.5.dp.toPx(), join = StrokeJoin.Round),
            )
        }

        // Milestone nodes
        listOf(3, 6, 8).forEach { idx ->
            val (px, py) = pts[idx]
            val nodeX = px * w
            drawCircle(
                color = if (nodeX <= clipX) Ridge.brand else Ridge.inkMuted,
                radius = 3.5.dp.toPx(),
                center = Offset(nodeX, py * h),
            )
        }

        // Current glowing marker on the ridge
        val curY = interpolateY(pts, walkedFraction) * h
        drawCircle(
            color = Ridge.brand.copy(alpha = 0.35f),
            radius = 10.dp.toPx(),
            center = Offset(clipX, curY),
        )
        drawCircle(
            color = Ridge.ink,
            radius = 5.5.dp.toPx(),
            center = Offset(clipX, curY),
        )

        // Summit flag at end
        val sx = pts.last().first * w
        val sy = pts.last().second * h
        val flag = Path().apply {
            moveTo(sx, sy)
            lineTo(sx, sy - 11.dp.toPx())
            lineTo(sx + 7.dp.toPx(), sy - 8.dp.toPx())
            lineTo(sx, sy - 5.dp.toPx())
        }
        drawPath(flag, color = Ridge.ink, style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private fun interpolateY(pts: List<Pair<Float, Float>>, x: Float): Float {
    val cx = x.coerceIn(pts.first().first, pts.last().first)
    for (i in 0 until pts.size - 1) {
        val (x0, y0) = pts[i]
        val (x1, y1) = pts[i + 1]
        if (cx in x0..x1) {
            val t = if (x1 > x0) (cx - x0) / (x1 - x0) else 0f
            return y0 + (y1 - y0) * t
        }
    }
    return pts.last().second
}

@Composable
private fun GoalProgressRow(
    progress: GoalEngine.GoalProgress,
    description: String? = null,
    bodyUnit: UnitSystem,
    distanceUnit: UnitSystem,
    onClick: () -> Unit,
) {
    val accent = metricAccentColor(progress.goal.metricKey)
    val statusColor = when (progress.status) {
        GoalEngine.PaceStatus.REACHED, GoalEngine.PaceStatus.ON_TRACK -> Ridge.brand
        GoalEngine.PaceStatus.CLOSE -> Ridge.stateLow
        GoalEngine.PaceStatus.BEHIND -> Ridge.stateDepleted
        GoalEngine.PaceStatus.PAUSED -> Ridge.stateModerate
        GoalEngine.PaceStatus.NO_DATA -> Ridge.inkSubtle
    }
    val countLabel = formatGoalCount(progress, bodyUnit, distanceUnit)
    val noteLabel = formatGoalNote(progress)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 40dp metric icon tile
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accent),
            contentAlignment = Alignment.Center,
        ) {
            MetricTileGlyph(metricKey = progress.goal.metricKey, tint = Ridge.inkOnLiquid)
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = progress.goal.title,
                    style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                    color = Ridge.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = countLabel,
                    style = RidgeType.body.copy(fontWeight = FontWeight.Bold),
                    color = if (progress.hasData) Ridge.ink else Ridge.inkSubtle,
                )
            }

            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
                    color = Ridge.inkMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Progress bar with vertical pace marker (`Goals.dc.html:88`)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val barH = 6.dp.toPx()
                    val barY = (size.height - barH) / 2f
                    val r = CornerRadius(barH / 2f, barH / 2f)
                    drawRoundRect(
                        color = RidgeShade.cBEDCEB.copy(alpha = 0.12f),
                        topLeft = Offset(0f, barY),
                        size = Size(size.width, barH),
                        cornerRadius = r,
                    )
                    if (progress.hasData && progress.progressFraction > 0f) {
                        val fillW = (size.width * progress.progressFraction).coerceAtLeast(barH)
                        drawRoundRect(
                            color = accent,
                            topLeft = Offset(0f, barY),
                            size = Size(fillW, barH),
                            cornerRadius = r,
                        )
                    }
                    // Pace marker tick
                    val paceX = (size.width * progress.paceFraction).coerceIn(1.dp.toPx(), size.width - 1.dp.toPx())
                    drawRoundRect(
                        color = Ridge.ink.copy(alpha = 0.72f),
                        topLeft = Offset(paceX - 1.dp.toPx(), 0f),
                        size = Size(2.dp.toPx(), size.height),
                        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                    )
                }
            }

            // Status, note, streak & compact history dots
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = progress.status.label,
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = statusColor,
                    )
                    if (noteLabel.isNotEmpty()) {
                        Text(
                            text = "· $noteLabel",
                            style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                            color = Ridge.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (progress.currentStreak > 0 || progress.history.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (progress.currentStreak > 0) {
                            Text(
                                text = "${progress.currentStreak}×",
                                style = RidgeType.eyebrow.copy(fontSize = 11.sp),
                                color = Ridge.brand,
                            )
                        }
                        GoalHistoryDots(history = progress.history.takeLast(4))
                    }
                }
            }
        }

        ChevronRightIcon(color = Ridge.inkSubtle)
    }
}

@Composable
private fun GoalHistoryDots(history: List<GoalPeriodRow>) {
    if (history.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        history.forEach { period ->
            val dotColor = when {
                period.value == null -> Ridge.inkSubtle.copy(alpha = 0.30f)
                period.met -> Ridge.brand
                else -> Ridge.stateDepleted.copy(alpha = 0.65f)
            }
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
    }
}

@Composable
private fun AddGoalActionRow(
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Canvas(modifier = Modifier.size(22.dp)) {
            val stroke = 2.dp.toPx()
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension / 2f - stroke
            drawCircle(Ridge.brand, radius = r, center = c, style = Stroke(width = stroke))
            drawLine(Ridge.brand, Offset(c.x, c.y - r * 0.45f), Offset(c.x, c.y + r * 0.45f), stroke, StrokeCap.Round)
            drawLine(Ridge.brand, Offset(c.x - r * 0.45f, c.y), Offset(c.x + r * 0.45f, c.y), stroke, StrokeCap.Round)
        }
        Text(
            text = label,
            style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
            color = Ridge.brand,
        )
    }
}

@Composable
private fun ChevronRightIcon(color: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.36f, h * 0.22f)
            lineTo(w * 0.68f, h * 0.50f)
            lineTo(w * 0.36f, h * 0.78f)
        }
        drawPath(path, color = color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun SparkleGlyph(color: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension * 0.42f
        val inner = r * 0.28f
        val p = Path().apply {
            moveTo(cx, cy - r)
            lineTo(cx + inner, cy - inner)
            lineTo(cx + r, cy)
            lineTo(cx + inner, cy + inner)
            lineTo(cx, cy + r)
            lineTo(cx - inner, cy + inner)
            lineTo(cx - r, cy)
            lineTo(cx - inner, cy - inner)
            close()
        }
        drawPath(p, color = color, style = Stroke(width = 1.8.dp.toPx(), join = StrokeJoin.Round))
    }
}

@Composable
internal fun MetricTileGlyph(metricKey: String, tint: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.9.dp.toPx()
        val s = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (metricKey) {
            GoalEngine.METRIC_SLEEP_NIGHTS_7H, GoalEngine.METRIC_SLEEP_REGULARITY -> {
                val p = Path().apply {
                    moveTo(w * 0.72f, h * 0.62f)
                    cubicTo(w * 0.42f, h * 0.66f, w * 0.34f, h * 0.38f, w * 0.42f, h * 0.16f)
                    cubicTo(w * 0.16f, h * 0.24f, w * 0.12f, h * 0.72f, w * 0.44f, h * 0.84f)
                    cubicTo(w * 0.64f, h * 0.90f, w * 0.82f, h * 0.78f, w * 0.72f, h * 0.62f)
                }
                drawPath(p, color = tint, style = s)
            }
            GoalEngine.METRIC_HYDRATION_ML -> {
                val p = Path().apply {
                    moveTo(w * 0.5f, h * 0.12f)
                    cubicTo(w * 0.80f, h * 0.46f, w * 0.84f, h * 0.86f, w * 0.5f, h * 0.88f)
                    cubicTo(w * 0.16f, h * 0.86f, w * 0.20f, h * 0.46f, w * 0.5f, h * 0.12f)
                }
                drawPath(p, color = tint, style = s)
            }
            GoalEngine.METRIC_ZONE2_MINUTES, GoalEngine.METRIC_RESTING_HR -> {
                val p = Path().apply {
                    moveTo(w * 0.5f, h * 0.84f)
                    cubicTo(w * 0.12f, h * 0.58f, w * 0.14f, h * 0.22f, w * 0.36f, h * 0.22f)
                    cubicTo(w * 0.46f, h * 0.22f, w * 0.5f, h * 0.32f, w * 0.5f, h * 0.32f)
                    cubicTo(w * 0.5f, h * 0.32f, w * 0.54f, h * 0.22f, w * 0.64f, h * 0.22f)
                    cubicTo(w * 0.86f, h * 0.22f, w * 0.88f, h * 0.58f, w * 0.5f, h * 0.84f)
                }
                drawPath(p, color = tint, style = s)
            }
            GoalEngine.METRIC_STRENGTH_SESSIONS -> {
                drawLine(tint, Offset(w * 0.14f, h * 0.36f), Offset(w * 0.14f, h * 0.64f), stroke, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.28f, h * 0.24f), Offset(w * 0.28f, h * 0.76f), stroke, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.28f, h * 0.50f), Offset(w * 0.72f, h * 0.50f), stroke, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.72f, h * 0.24f), Offset(w * 0.72f, h * 0.76f), stroke, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.86f, h * 0.36f), Offset(w * 0.86f, h * 0.64f), stroke, StrokeCap.Round)
            }
            GoalEngine.METRIC_ACTIVE_MINUTES -> {
                drawCircle(tint, radius = w * 0.34f, center = Offset(w * 0.5f, h * 0.56f), style = s)
                drawLine(tint, Offset(w * 0.5f, h * 0.56f), Offset(w * 0.5f, h * 0.38f), stroke, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.5f, h * 0.56f), Offset(w * 0.64f, h * 0.62f), stroke, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.38f, h * 0.14f), Offset(w * 0.62f, h * 0.14f), stroke, StrokeCap.Round)
            }
            else -> {
                // Flag / summit milestone glyph
                drawLine(tint, Offset(w * 0.26f, h * 0.16f), Offset(w * 0.26f, h * 0.86f), stroke, StrokeCap.Round)
                val flag = Path().apply {
                    moveTo(w * 0.26f, h * 0.18f)
                    lineTo(w * 0.78f, h * 0.18f)
                    lineTo(w * 0.66f, h * 0.36f)
                    lineTo(w * 0.78f, h * 0.54f)
                    lineTo(w * 0.26f, h * 0.54f)
                }
                drawPath(flag, color = tint, style = s)
            }
        }
    }
}

internal fun metricAccentColor(metricKey: String): Color = when (metricKey) {
    GoalEngine.METRIC_SLEEP_NIGHTS_7H, GoalEngine.METRIC_SLEEP_REGULARITY -> RidgeShade.c7B84F0
    GoalEngine.METRIC_WORKOUTS_COUNT, GoalEngine.METRIC_ACTIVE_MINUTES,
    GoalEngine.METRIC_STRENGTH_SESSIONS, GoalEngine.METRIC_DISTANCE_KM,
    GoalEngine.METRIC_EFFORT_TARGET_DAYS -> Ridge.effort
    GoalEngine.METRIC_MINDFUL_MINUTES, GoalEngine.METRIC_STRESS_AVG -> Ridge.dataMindfulness
    GoalEngine.METRIC_HYDRATION_ML -> Ridge.dataHydration
    GoalEngine.METRIC_STEPS_DAILY, GoalEngine.METRIC_STEPS_AVERAGE -> Ridge.stateGood
    GoalEngine.METRIC_ZONE2_MINUTES, GoalEngine.METRIC_RESTING_HR, GoalEngine.METRIC_VO2_MAX -> Ridge.dataHeart
    GoalEngine.METRIC_REST_DAYS -> Ridge.charge
    GoalEngine.METRIC_BODY_AGE, GoalEngine.METRIC_WEIGHT -> Ridge.rest
    else -> Ridge.brand
}

internal fun formatGoalCount(
    progress: GoalEngine.GoalProgress,
    bodyUnit: UnitSystem,
    distanceUnit: UnitSystem,
): String {
    val g = progress.goal
    val v = progress.value
    if (!progress.hasData || v == null) return "—"
    return when (g.metricKey) {
        GoalEngine.METRIC_WEIGHT ->
            "${UnitFormatter.massFromKilograms(v, bodyUnit)} / ${UnitFormatter.massFromKilograms(g.target, bodyUnit)}"
        GoalEngine.METRIC_DISTANCE_KM ->
            "${UnitFormatter.distanceFromKilometers(v, distanceUnit)} / ${UnitFormatter.distanceFromKilometers(g.target, distanceUnit)}"
        GoalEngine.METRIC_ACTIVE_MINUTES, GoalEngine.METRIC_ZONE2_MINUTES ->
            "${GoalEngine.formatCompactNumber(v)}/${GoalEngine.formatCompactNumber(g.target)} min"
        GoalEngine.METRIC_STEPS_DAILY -> {
            if (g.unit.equals("steps", ignoreCase = true) && g.target >= 10_000.0) {
                "${(v / 1000.0).roundToInt()}k/${(g.target / 1000.0).roundToInt()}k"
            } else {
                "${GoalEngine.formatCompactNumber(v)}/${GoalEngine.formatCompactNumber(g.target)}"
            }
        }
        GoalEngine.METRIC_RESTING_HR -> "${v.roundToInt()} / ${g.target.roundToInt()} bpm"
        GoalEngine.METRIC_VO2_MAX -> "${GoalEngine.formatCompactNumber(v)} / ${GoalEngine.formatCompactNumber(g.target)}"
        GoalEngine.METRIC_SLEEP_REGULARITY -> "${v.roundToInt()}% / ${g.target.roundToInt()}%"
        else -> "${GoalEngine.formatCompactNumber(v)}/${GoalEngine.formatCompactNumber(g.target)}"
    }
}

private fun formatGoalNote(progress: GoalEngine.GoalProgress): String {
    if (!progress.hasData) return "waiting for data"
    if (progress.met) return "target met"
    val v = progress.value ?: return ""
    val g = progress.goal
    return if (g.comparator == GoalRow.COMP_GTE) {
        val rem = (g.target - v).coerceAtLeast(0.0)
        if (g.unit.equals("days", ignoreCase = true) || g.unit.equals("sessions", ignoreCase = true)) {
            "${GoalEngine.formatCompactNumber(rem)} to go"
        } else {
            "${GoalEngine.formatCompactNumber(rem)} ${g.unit} left"
        }
    } else {
        "target ≤ ${GoalEngine.formatCompactNumber(g.target)} ${g.unit}"
    }
}

internal fun formatLongTermSubtitle(progress: GoalEngine.GoalProgress, state: GoalsUiState): String {
    val g = progress.goal
    // A goal started today has no data in its own period yet: show the recent value its page shows.
    val v = progress.value ?: state.longTermRoute?.currentValue
    return when (g.metricKey) {
        GoalEngine.METRIC_BODY_AGE -> {
            val cur = v?.let { GoalEngine.formatCompactNumber(it) } ?: "—"
            val tgt = GoalEngine.formatCompactNumber(g.target)
            val cal = state.calendarAge?.let { " · calendar age $it" }.orEmpty()
            "Body age $cur → $tgt$cal"
        }
        GoalEngine.METRIC_WEIGHT -> {
            val cur = v?.let { UnitFormatter.massFromKilograms(it, state.bodyUnitSystem) } ?: "—"
            val tgt = UnitFormatter.massFromKilograms(g.target, state.bodyUnitSystem)
            "$cur → $tgt"
        }
        GoalEngine.METRIC_DISTANCE_KM -> {
            val cur = v?.let { UnitFormatter.distanceFromKilometers(it, state.distanceUnitSystem) } ?: "—"
            val tgt = UnitFormatter.distanceFromKilometers(g.target, state.distanceUnitSystem)
            "$cur / $tgt"
        }
        // Resting HR in whole beats, as the goal's page writes it.
        GoalEngine.METRIC_RESTING_HR -> {
            val cur = v?.let { formatLongTermValue(g.metricKey, it, state.bodyUnitSystem) } ?: "—"
            val tgt = formatLongTermValue(g.metricKey, g.target, state.bodyUnitSystem)
            "$cur → $tgt ${g.unit}"
        }
        else -> {
            val cur = v?.let { GoalEngine.formatCompactNumber(it) } ?: "—"
            val tgt = GoalEngine.formatCompactNumber(g.target)
            "$cur → $tgt ${g.unit}"
        }
    }
}
