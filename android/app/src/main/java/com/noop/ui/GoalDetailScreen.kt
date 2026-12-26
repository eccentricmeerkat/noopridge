package com.noop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.analytics.GoalEngine
import com.noop.analytics.LongTermGoalPath
import com.noop.data.GoalPrefs
import com.noop.data.GoalRow
import com.noop.ui.ridge.RidgeBackButton
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Everything [GoalDetailContent] draws, so a snapshot can render it without a database. */
internal data class GoalDetailUiState(
    val goal: GoalRow,
    val route: LongTermGoalPath.Route,
    /** The weekly habits under the goal, measured this week. */
    val habits: List<GoalEngine.GoalProgress> = emptyList(),
    val habitDescriptions: Map<String, String> = emptyMap(),
    val drivers: List<Driver> = emptyList(),
    val calendarAge: Int? = null,
    val bodyUnitSystem: UnitSystem = UnitSystem.METRIC,
    val distanceUnitSystem: UnitSystem = UnitSystem.METRIC,
    /** The day the goal was ended; null while it runs. */
    val endedOn: LocalDate? = null,
    /** Reference day for day-of-week labels; pinned by snapshot tests for determinism. */
    val today: LocalDate = LocalDate.now(),
) {
    val isYounger: Boolean get() = goal.metricKey == GoalEngine.METRIC_BODY_AGE
}

/**
 * A long-term goal's own page (`GoalDetail.dc.html`, 20.12): the goal and its dates, progress so far with waypoints,
 * the weekly habits under it, and Edit / End. Ending archives the goal and its habits; the page then shows it ended.
 */
@Composable
fun GoalDetailScreen(
    vm: AppViewModel,
    goalId: String,
    onBack: () -> Unit,
    onEditYounger: (goalId: String) -> Unit,
    onEditOther: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val goals by vm.repo.goalsAllFlow().collectAsStateWithLifecycle(initialValue = null)
    val all = goals ?: return
    val goal = all.firstOrNull { it.id == goalId }
    if (goal == null) {
        onBack()
        return
    }
    val ended = goal.status == GoalRow.STATUS_ARCHIVED
    val zoneId = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now() }
    val weekStart = remember { GoalPrefs.weekStart(context) }
    val paused = remember { GoalPrefs.paused(context) }
    val bodyUnit = remember { UnitPrefs.system(context) }
    val distanceUnit = remember { UnitPrefs.distanceSystem(context) }
    val profile = remember { ProfileStore.from(context) }
    val goalStart = remember(goal.startDate) { runCatching { LocalDate.parse(goal.startDate) }.getOrNull() }
    val from = remember(goalStart, today) { minOf(today.minusDays(120), (goalStart ?: today).minusDays(21)) }
    val sources = rememberGoalDataSources(vm, today, zoneId, from)

    val habitRows = all.filter { it.parentGoalId == goal.id && (ended || it.status != GoalRow.STATUS_ARCHIVED) }
    val state = remember(goal, habitRows, sources, paused) {
        GoalDetailUiState(
            goal = goal,
            route = LongTermGoalPath.route(goal, sources, today, zoneId, paused),
            habits = habitRows.sortedBy { it.sortOrder }.map { h ->
                GoalEngine.evaluateGoal(h, sources, today, weekStart, zoneId, globalPaused = paused)
            },
            habitDescriptions = habitRows.mapNotNull { h ->
                GoalPrefs.resolveGoalDescription(context, h.id, h.metricKey)?.let { h.id to it }
            }.toMap(),
            drivers = if (goal.metricKey == GoalEngine.METRIC_BODY_AGE) {
                buildDrivers(vitalityContributions(sources.dailyMetrics.sortedBy { it.day }, profile.age))
            } else {
                emptyList()
            },
            calendarAge = profile.age.takeIf { it > 0 },
            bodyUnitSystem = bodyUnit,
            distanceUnitSystem = distanceUnit,
            endedOn = if (ended) Instant.ofEpochSecond(goal.updatedAt).atZone(zoneId).toLocalDate() else null,
            today = today,
        )
    }

    GoalDetailContent(
        state = state,
        onBack = onBack,
        onEdit = { if (state.isYounger) onEditYounger(goal.id) else onEditOther() },
        onEnd = {
            val now = System.currentTimeMillis() / 1000
            val rows = (listOf(goal) + habitRows).filter { it.status != GoalRow.STATUS_ARCHIVED }
            scope.launch { vm.repo.upsertGoals(rows.map { it.copy(status = GoalRow.STATUS_ARCHIVED, updatedAt = now) }) }
        },
    )
}

/** A number range ("34 → 31") and a reached mark ("33 ✓"): symbols, the same in every language. */
private const val RANGE_ARROW = " \u2192 "
private const val REACHED_TICK = " \u2713"

private val DAY_FMT: DateTimeFormatter get() = DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())
private val SHORT_FMT: DateTimeFormatter get() = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GoalDetailContent(
    state: GoalDetailUiState,
    onBack: () -> Unit = {},
    onEdit: () -> Unit = {},
    onEnd: () -> Unit = {},
) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    val g = state.goal
    val r = state.route
    val ended = state.endedOn != null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Ridge.bg100),
    ) {
        Image(
            painter = painterResource(R.drawable.ridge_goals_hero),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            alpha = 0.3f,
            modifier = Modifier
                .fillMaxWidth()
                .height(420.dp),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(430.dp)
                .background(Brush.verticalGradient(0f to Ridge.bg100.copy(alpha = 0.4f), 0.7f to Ridge.bg100)),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .pageStatusBarPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(top = 20.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                RidgeBackButton(onClick = onBack, description = stringResource(R.string.goal_detail_back))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(if (ended) R.string.goal_detail_eyebrow_ended else R.string.goal_detail_eyebrow).uppercase(),
                        style = RidgeType.eyebrow,
                        color = if (ended) Ridge.inkMuted else RidgeShade.c8FF3C6,
                    )
                    Text(
                        g.title,
                        style = RidgeType.titleLg.copy(fontSize = 30.sp, lineHeight = 34.sp),
                        color = Ridge.ink,
                        modifier = Modifier.semantics { heading() },
                    )
                }
            }

            state.endedOn?.let { day ->
                Text(
                    stringResource(R.string.goal_detail_ended, day.format(SHORT_FMT)),
                    style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
                    color = Ridge.ink,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Ridge.radiusLg))
                        .background(Ridge.stateDepleted.copy(alpha = 0.08f))
                        .border(1.dp, Ridge.stateDepleted.copy(alpha = 0.45f), RoundedCornerShape(Ridge.radiusLg))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                )
            }

            TheGoalCard(state)
            ProgressCard(state)
            ActivitiesCard(state)

            if (!ended) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                    DetailButton(stringResource(R.string.goal_detail_edit), Ridge.ink, Ridge.inkMuted, Color.Transparent, Modifier.weight(1f), onEdit)
                    DetailButton(
                        stringResource(R.string.goal_detail_end_goal), Ridge.stateDepleted, Ridge.stateDepleted, Color.Transparent,
                        Modifier.weight(1f),
                    ) { confirm = true }
                }
            }
        }

        if (confirm) {
            EndGoalSheet(
                week = r.weekNumber,
                weeks = r.totalWeeks,
                onKeep = { confirm = false },
                onEnd = {
                    confirm = false
                    onEnd()
                },
            )
        }
    }
}

@Composable
private fun TheGoalCard(state: GoalDetailUiState) {
    val g = state.goal
    val r = state.route
    val shape = RoundedCornerShape(Ridge.radiusLg)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Ridge.bg100.copy(alpha = 0.8f))
            .background(Brush.linearGradient(listOf(RidgeShade.c1A4038.copy(alpha = 0.55f), RidgeShade.c101E24.copy(alpha = 0.7f))))
            .border(1.dp, Ridge.brand.copy(alpha = 0.32f), shape)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.goal_detail_the_goal).uppercase(), style = RidgeType.eyebrow, color = Ridge.inkMuted)
        val from = r.startValue?.let { formatLongTermValue(g.metricKey, it, state.bodyUnitSystem) } ?: "—"
        val to = formatLongTermValue(g.metricKey, g.target, state.bodyUnitSystem)
        val range = listOf(from, to).joinToString(RANGE_ARROW)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(range, style = RidgeType.titleLg.copy(fontSize = 44.sp, lineHeight = 48.sp), color = Ridge.ink)
            longTermUnitLabel(g.metricKey)?.let {
                Text(
                    it,
                    style = RidgeType.bodySm.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
                    color = Ridge.inkMuted,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
        }
        val line = buildString {
            append(stringResource(R.string.goal_detail_from_to, from, to, r.totalWeeks))
            if (state.isYounger) state.calendarAge?.let { append(' ').append(stringResource(R.string.goal_detail_calendar_age, it)) }
        }
        Text(line, style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp), color = Ridge.inkMuted)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind { drawLine(Ridge.brand.copy(alpha = 0.22f), Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }
                .padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            DateColumn(stringResource(R.string.goal_detail_start), r.start, Modifier.weight(1f))
            Box(
                Modifier
                    .width(1.dp)
                    .height(56.dp)
                    .background(Ridge.glassStroke),
            )
            DateColumn(stringResource(R.string.goal_detail_end), r.end, Modifier.weight(1f))
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ProgressBar(r.timeFraction, Brush.horizontalGradient(listOf(Ridge.brandDeep, Ridge.brand)), height = 8.dp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val small = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
                val dayNo = GoalEngine.dayInWeek(state.today)
                Text(
                    stringResource(R.string.goal_detail_week_of, r.weekNumber, r.totalWeeks) + " · " + stringResource(R.string.goal_day_of_week, dayNo),
                    style = small, color = Ridge.inkMuted,
                )
                Text(pluralStringResource(R.plurals.goal_detail_weeks_left, r.weeksLeft, r.weeksLeft), style = small, color = Ridge.inkMuted)
            }
        }
    }
}

@Composable
private fun DateColumn(label: String, day: LocalDate, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label.uppercase(), style = RidgeType.eyebrow.copy(fontSize = 10.sp), color = Ridge.inkMuted)
        Text(day.format(DAY_FMT), style = RidgeType.titleSm.copy(fontSize = 20.sp, lineHeight = 24.sp), color = Ridge.ink)
        Text(day.year.toString(), style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp), color = Ridge.inkSubtle)
    }
}

@Composable
private fun ProgressCard(state: GoalDetailUiState) {
    val g = state.goal
    val r = state.route
    DetailCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.goal_detail_progress).uppercase(), style = RidgeType.eyebrow, color = Ridge.inkMuted)
            StatusPill(r.status)
        }
        val now = r.currentValue
        if (now == null) {
            Text(stringResource(R.string.goal_detail_waiting), style = RidgeType.body.copy(fontSize = 14.sp), color = Ridge.inkMuted)
        } else {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    formatLongTermNow(g.metricKey, now, state.bodyUnitSystem),
                    style = RidgeType.titleLg.copy(fontSize = 40.sp, lineHeight = 44.sp),
                    color = Ridge.brand,
                )
                val moved = r.moved?.let { signedChange(g.metricKey, it, state.bodyUnitSystem) } ?: "—"
                val unit = longTermUnitLabel(g.metricKey)
                Text(
                    if (unit != null) stringResource(R.string.goal_detail_now, unit, moved) else stringResource(R.string.goal_detail_now_bare, moved),
                    style = RidgeType.bodySm.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
                    color = Ridge.inkMuted,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
        }
        ExpeditionRidgeTrail(walkedFraction = r.walkedFractionOrTime())
        if (r.waypoints.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                r.waypoints.forEach { w -> WaypointTile(g.metricKey, w, state.bodyUnitSystem, Modifier.weight(1f)) }
            }
        }
        if (state.isYounger && state.drivers.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind { drawLine(Ridge.glassStroke, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Text(
                    stringResource(R.string.goal_lt_drivers),
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
                    color = Ridge.inkSubtle,
                )
                BodyAgeDriverRows(state.drivers)
            }
        }
    }
}

private fun LongTermGoalPath.Route.walkedFractionOrTime(): Float =
    if (startValue != null && currentValue != null) progressFraction.coerceIn(0.05f, 1f) else timeFraction.coerceIn(0.05f, 0.95f)

@Composable
private fun WaypointTile(metricKey: String, w: LongTermGoalPath.Waypoint, unit: UnitSystem, modifier: Modifier) {
    val reached = w.reachedOn != null
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (reached) Ridge.brand.copy(alpha = 0.12f) else Ridge.glassFill)
            .border(1.dp, if (reached) Ridge.brand.copy(alpha = 0.4f) else Ridge.glassStroke, shape)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val v = formatLongTermValue(metricKey, w.value, unit)
        val shown = if (reached) v + REACHED_TICK else v
        Text(
            shown,
            style = RidgeType.titleSm.copy(fontSize = 19.sp, lineHeight = 24.sp),
            color = if (reached) Ridge.brand else Ridge.ink,
            maxLines = 1,
        )
        val sub = when {
            w.reachedOn != null -> stringResource(R.string.goal_detail_reached_on, w.reachedOn.format(SHORT_FMT))
            w.isSummit -> stringResource(R.string.goal_detail_summit, w.due.format(SHORT_FMT))
            else -> stringResource(R.string.goal_detail_due, roughDate(w.due))
        }
        Text(
            sub,
            style = RidgeType.bodySm.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
            color = Ridge.inkMuted,
            maxLines = 2,
        )
    }
}

/** "early Nov", "mid Nov", "late Nov": a waypoint's due date is a pace, not a deadline. */
@Composable
private fun roughDate(d: LocalDate): String {
    val month = d.format(DateTimeFormatter.ofPattern("MMM", Locale.getDefault()))
    return stringResource(
        when {
            d.dayOfMonth <= 10 -> R.string.goal_detail_early
            d.dayOfMonth <= 20 -> R.string.goal_detail_mid
            else -> R.string.goal_detail_late
        },
        month,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActivitiesCard(state: GoalDetailUiState) {
    DetailCard(bottomPadding = 8.dp) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.goal_detail_activities).uppercase(), style = RidgeType.eyebrow, color = Ridge.inkMuted)
            Text(
                stringResource(R.string.goal_detail_this_week) + " · " + stringResource(R.string.goal_day_of_week, GoalEngine.dayInWeek(state.today)),
                style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
                color = Ridge.inkMuted,
            )
        }
        Column {
            if (state.habits.isEmpty()) {
                Text(
                    stringResource(R.string.goal_detail_no_habits),
                    style = RidgeType.bodySm.copy(fontSize = 13.sp),
                    color = Ridge.inkMuted,
                    modifier = Modifier
                        .topRule()
                        .padding(vertical = 12.dp),
                )
            }
            state.habits.forEach { p -> HabitRow(p, state.habitDescriptions[p.goal.id], state) }
            if (state.isYounger && state.drivers.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .topRule()
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        stringResource(R.string.goal_detail_tracked),
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
                        color = Ridge.inkSubtle,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    state.drivers.forEach { d ->
                        Text(
                            driverLabel(d.key),
                            style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
                            color = Ridge.ink,
                            modifier = Modifier
                                .heightIn(min = 28.dp)
                                .background(Ridge.glassFill, RoundedCornerShape(Ridge.radiusPill))
                                .border(1.dp, Ridge.glassStroke, RoundedCornerShape(Ridge.radiusPill))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HabitRow(p: GoalEngine.GoalProgress, description: String?, state: GoalDetailUiState) {
    val color = if (p.met) Ridge.brand else Ridge.effort
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .topRule()
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Ridge.glassFill)
                    .border(1.dp, Ridge.glassStroke, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) { MetricTileGlyph(p.goal.metricKey, Ridge.ink) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(p.goal.title, style = RidgeType.body.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold), color = Ridge.ink)
                description?.let {
                    Text(it, style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp), color = Ridge.inkMuted, maxLines = 2)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    p.value?.takeIf { p.hasData }?.let(::habitNumber) ?: "—",
                    style = RidgeType.titleSm.copy(fontSize = 17.sp, lineHeight = 20.sp),
                    color = color,
                )
                Text(
                    stringResource(R.string.goal_detail_of, habitNumber(p.goal.target)),
                    style = RidgeType.bodySm.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
                    color = Ridge.inkSubtle,
                )
            }
        }
        ProgressBar(p.progressFraction, Brush.horizontalGradient(listOf(color, color)), height = 6.dp)
    }
}

@Composable
private fun StatusPill(status: GoalEngine.PaceStatus) {
    val (label, color) = when (status) {
        GoalEngine.PaceStatus.ON_TRACK -> R.string.goal_status_on_pace to Ridge.brand
        GoalEngine.PaceStatus.REACHED -> R.string.goal_status_reached to Ridge.brand
        GoalEngine.PaceStatus.CLOSE -> R.string.goal_status_close to Ridge.charge
        GoalEngine.PaceStatus.BEHIND -> R.string.goal_status_behind to Ridge.stateLow
        GoalEngine.PaceStatus.PAUSED -> R.string.goal_status_paused to Ridge.inkMuted
        GoalEngine.PaceStatus.NO_DATA -> R.string.goal_status_no_data to Ridge.inkMuted
    }
    Text(
        stringResource(label),
        style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
        color = color,
        modifier = Modifier
            .background(color.copy(alpha = 0.12f), RoundedCornerShape(Ridge.radiusPill))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(Ridge.radiusPill))
            .padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

@Composable
private fun EndGoalSheet(week: Int, weeks: Int, onKeep: () -> Unit, onEnd: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RidgeShade.c060B0F.copy(alpha = 0.7f)),
    ) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onKeep),
        )
        val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Ridge.bg400)
                .border(1.dp, Ridge.glassStroke, shape)
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 18.dp, top = 22.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                stringResource(R.string.goal_detail_end_title),
                style = RidgeType.titleSm.copy(fontSize = 24.sp, lineHeight = 28.sp),
                color = Ridge.ink,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.goal_detail_end_body, week, weeks),
                style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = Ridge.inkMuted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DetailButton(stringResource(R.string.goal_detail_keep), Ridge.ink, Ridge.inkMuted, Color.Transparent, Modifier.weight(1f), onKeep)
                DetailButton(
                    stringResource(R.string.goal_detail_end_goal), Ridge.stateDepleted, Ridge.stateDepleted,
                    Ridge.stateDepleted.copy(alpha = 0.14f), Modifier.weight(1f), onEnd,
                )
            }
        }
    }
}

@Composable
private fun DetailButton(text: String, ink: Color, stroke: Color, fill: Color, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Ridge.radiusPill)
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(fill)
            .border(1.5.dp, stroke, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text.uppercase(), style = RidgeType.button, color = ink, maxLines = 1)
    }
}

@Composable
private fun DetailCard(bottomPadding: androidx.compose.ui.unit.Dp = 20.dp, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(Ridge.radiusLg)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Ridge.bg100.copy(alpha = 0.8f))
            .background(Ridge.glassFill)
            .border(1.dp, Ridge.glassStroke, shape)
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) { content() }
}

@Composable
private fun ProgressBar(fraction: Float, fill: Brush, height: androidx.compose.ui.unit.Dp) {
    val shape = RoundedCornerShape(height / 2)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(RidgeShade.cBEDCEB.copy(alpha = 0.12f)),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .clip(shape)
                .background(fill),
        )
    }
}

/** A habit's count with digit grouping from 1,000 up ("8,640"); smaller values as the goal cards show them. */
private fun habitNumber(v: Double): String =
    if (abs(v) >= 1000) java.text.NumberFormat.getIntegerInstance(Locale.getDefault()).format(v.roundToInt()) else GoalEngine.formatCompactNumber(v)

private fun Modifier.topRule(): Modifier =
    drawBehind { drawLine(Ridge.glassStroke, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }

/** A long-term goal's value as its card shows it: weight in the reader's unit, the rest as numbers. */
internal fun formatLongTermValue(metricKey: String, v: Double, unit: UnitSystem): String = when (metricKey) {
    GoalEngine.METRIC_WEIGHT -> UnitFormatter.massFromKilograms(v, unit)
    GoalEngine.METRIC_RESTING_HR -> v.roundToInt().toString()
    GoalEngine.METRIC_SLEEP_REGULARITY -> "${v.roundToInt()}%"
    else -> GoalEngine.formatCompactNumber(v)
}

/** The value now, one decimal for body age so a tenth of a year shows. */
private fun formatLongTermNow(metricKey: String, v: Double, unit: UnitSystem): String =
    if (metricKey == GoalEngine.METRIC_BODY_AGE) String.format(Locale.getDefault(), "%.1f", v) else formatLongTermValue(metricKey, v, unit)

/** A change with a true minus or a plus ("−0.9", "+2"), weight in the reader's unit. */
private fun signedChange(metricKey: String, delta: Double, unit: UnitSystem): String {
    val sign = when {
        delta < -1e-9 -> "\u2212"
        delta > 1e-9 -> "+"
        else -> ""
    }
    val body = when (metricKey) {
        GoalEngine.METRIC_WEIGHT -> UnitFormatter.massFromKilograms(abs(delta), unit)
        GoalEngine.METRIC_BODY_AGE -> String.format(Locale.getDefault(), "%.1f", abs(delta))
        else -> GoalEngine.formatCompactNumber(abs(delta))
    }
    return sign + body
}

@Composable
private fun longTermUnitLabel(metricKey: String): String? = when (metricKey) {
    GoalEngine.METRIC_BODY_AGE -> stringResource(R.string.goal_detail_unit_body_age)
    GoalEngine.METRIC_RESTING_HR -> stringResource(R.string.goal_detail_unit_rhr)
    GoalEngine.METRIC_VO2_MAX -> stringResource(R.string.goal_detail_unit_vo2)
    GoalEngine.METRIC_SLEEP_REGULARITY -> stringResource(R.string.goal_detail_unit_regularity)
    GoalEngine.METRIC_STRESS_AVG -> stringResource(R.string.goal_detail_unit_stress)
    else -> null
}
