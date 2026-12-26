package com.noop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.noop.analytics.GoalDecompositionEngine
import com.noop.analytics.GoalDecompositionEngine.BodyAgeBaseline
import com.noop.analytics.GoalDecompositionEngine.BodyAgeDriverId
import com.noop.analytics.GoalDecompositionEngine.LongTermOutcomeId
import com.noop.analytics.GoalDecompositionEngine.OutcomePace
import com.noop.analytics.GoalDecompositionEngine.PushMode
import com.noop.analytics.GoalEngine
import com.noop.analytics.LongTermGoalPath
import com.noop.analytics.MindAnalytics
import com.noop.analytics.PopulationNorms
import com.noop.analytics.WeekReviewEngine
import com.noop.data.DailyMetric
import com.noop.data.GoalPeriodRow
import com.noop.data.GoalRow
import com.noop.data.MindSessionRow
import com.noop.data.WorkoutRow
import com.noop.ui.ridge.StrapOrbState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

/** Visual verification snapshots for Ridge 2.0 Sprints S7–S12. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h900dp-xxhdpi")
class RidgeV2S7ToS12SnapshotTest {

    @get:Rule val compose = createComposeRule()

    private fun captureScreen(name: String, content: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalPageScrollPx provides { 0f }) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Ridge.bg000),
                ) {
                    content()
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/$name.png")
    }

    @Test
    fun s7PeersScreen() {
        val sex = PopulationNorms.NormSex.MALE
        val age = 36
        val cards = listOfNotNull(
            PopulationNorms.lookup(PopulationNorms.NormMetric.RESTING_HR, 52.0, age, sex, 50.0..56.0)?.let(::toCardState),
            PopulationNorms.lookup(PopulationNorms.NormMetric.VO2_MAX, 48.0, age, sex, 45.0..50.0)?.let(::toCardState),
            PopulationNorms.lookup(PopulationNorms.NormMetric.SLEEP_DURATION, 456.0, age, sex, 430.0..480.0)?.let(::toCardState),
            PopulationNorms.lookup(PopulationNorms.NormMetric.DAILY_STEPS, 9400.0, age, sex, 8000.0..11000.0)?.let(::toCardState),
            PopulationNorms.lookup(PopulationNorms.NormMetric.RESP_RATE, 14.2, age, sex, 13.5..15.0)?.let(::toCardState),
        )
        val state = PeersUiState(
            profileSummary = "Men, 30–39 · 78.5 kg",
            groupBannerText = "Men aged 30–39 · Published population cohorts and adult guidelines. Local only — nothing leaves your device.",
            missingProfile = false,
            missingProfileReason = null,
            cards = cards,
            hrvSummary = "74 ms (30-day avg) · usual 62–84 ms",
            isLoading = false,
        )
        captureScreen("r2_s7_peers") {
            // The page's mountains render off the main thread; warm them first so the capture never races the render.
            val config = androidx.compose.ui.platform.LocalConfiguration.current
            val density = androidx.compose.ui.platform.LocalDensity.current
            val wPx = with(density) { config.screenWidthDp.dp.roundToPx() }
            val hPx = with(density) { (config.screenHeightDp.dp + 64.dp).roundToPx() }
            kotlinx.coroutines.runBlocking { com.noop.ui.ridge.RidgeBackdropCache.prewarm(wPx, hPx) }
            PeersScreenContent(
                state = state,
                yourRangeOnly = false,
                onToggleYourRangeOnly = {},
                onBack = {},
                onOpenBaseline = {},
                onOpenProfile = {},
            )
        }
    }

    @Test
    fun s8GoalsHomeScreen() {
        val today = LocalDate.of(2026, 12, 17)
        val nowSec = 1_766_000_000L
        val longGoal = GoalRow(
            id = "g-long-1",
            kind = GoalRow.KIND_LONG,
            title = "Get 2 years younger",
            metricKey = GoalEngine.METRIC_BODY_AGE,
            comparator = GoalRow.COMP_LTE,
            target = 32.0,
            unit = "years",
            cadence = GoalRow.CADENCE_LONG,
            mode = GoalRow.MODE_STEADY,
            startDate = "2026-10-01",
            endDate = "2027-06-15",
            createdAt = nowSec,
            updatedAt = nowSec,
        )
        val sleepGoal = GoalRow(
            id = "g-w-sleep",
            kind = GoalRow.KIND_WEEKLY,
            parentGoalId = "g-long-1",
            title = "Nights of enough sleep",
            metricKey = GoalEngine.METRIC_SLEEP_NIGHTS_7H,
            target = 5.0,
            unit = "nights",
            cadence = GoalRow.CADENCE_WEEKLY,
            startDate = "2026-10-01",
            createdAt = nowSec,
            updatedAt = nowSec,
        )
        val workoutGoal = GoalRow(
            id = "g-w-work",
            kind = GoalRow.KIND_WEEKLY,
            title = "Workouts this week",
            metricKey = GoalEngine.METRIC_WORKOUTS_COUNT,
            target = 4.0,
            unit = "sessions",
            cadence = GoalRow.CADENCE_WEEKLY,
            startDate = "2026-10-01",
            createdAt = nowSec,
            updatedAt = nowSec,
        )
        val stepsGoal = GoalRow(
            id = "g-m-steps",
            kind = GoalRow.KIND_MONTHLY,
            title = "8,000-step days",
            metricKey = GoalEngine.METRIC_STEPS_DAILY,
            target = 22.0,
            unit = "days",
            cadence = GoalRow.CADENCE_MONTHLY,
            startDate = "2026-10-01",
            createdAt = nowSec,
            updatedAt = nowSec,
        )
        val weekPeriod = GoalEngine.PeriodBounds(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 20))
        val monthPeriod = GoalEngine.PeriodBounds(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31))
        val longPeriod = GoalEngine.PeriodBounds(LocalDate.of(2026, 10, 1), LocalDate.of(2027, 6, 15))
        fun hist(goalId: String, mets: List<Boolean>) = mets.mapIndexed { idx, met ->
            GoalPeriodRow(
                goalId = goalId,
                periodStart = "2026-11-${10 + idx}",
                periodEnd = "2026-11-${16 + idx}",
                value = if (met) 5.0 else 3.0,
                met = met,
                updatedAt = nowSec + idx,
            )
        }
        val state = GoalsUiState(
            longTerm = listOf(
                GoalEngine.GoalProgress(
                    goal = longGoal,
                    period = longPeriod,
                    value = 33.4,
                    hasData = true,
                    met = false,
                    progressFraction = 0.42f,
                    paceFraction = 0.30f,
                    status = GoalEngine.PaceStatus.ON_TRACK,
                    currentStreak = 0,
                    bestStreak = 0,
                    daysLeft = 180,
                    history = emptyList(),
                ),
            ),
            weekly = listOf(
                GoalEngine.GoalProgress(
                    goal = sleepGoal,
                    period = weekPeriod,
                    value = 4.0,
                    hasData = true,
                    met = false,
                    progressFraction = 0.80f,
                    paceFraction = 0.57f,
                    status = GoalEngine.PaceStatus.ON_TRACK,
                    currentStreak = 3,
                    bestStreak = 5,
                    daysLeft = 3,
                    history = hist(sleepGoal.id, listOf(true, true, false, true, true, true)),
                ),
                GoalEngine.GoalProgress(
                    goal = workoutGoal,
                    period = weekPeriod,
                    value = 4.0,
                    hasData = true,
                    met = true,
                    progressFraction = 1.0f,
                    paceFraction = 0.57f,
                    status = GoalEngine.PaceStatus.REACHED,
                    currentStreak = 5,
                    bestStreak = 5,
                    daysLeft = 3,
                    history = hist(workoutGoal.id, listOf(true, true, true, true, true, true)),
                ),
            ),
            monthly = listOf(
                GoalEngine.GoalProgress(
                    goal = stepsGoal,
                    period = monthPeriod,
                    value = 15.0,
                    hasData = true,
                    met = false,
                    progressFraction = 0.68f,
                    paceFraction = 0.55f,
                    status = GoalEngine.PaceStatus.ON_TRACK,
                    currentStreak = 2,
                    bestStreak = 3,
                    daysLeft = 14,
                    history = hist(stepsGoal.id, listOf(true, false, true, true)),
                ),
            ),
            weekDaysLeft = 3,
            monthName = "December",
            monthDaysLeft = 14,
            calendarAge = 36,
            today = today,
            drivers = sampleDrivers,
            longTermRoute = LongTermGoalPath.route(longGoal, bodyAgeSources(LocalDate.of(2026, 10, 1), today), today, ZoneId.of("UTC")),
        )
        captureScreen("r2_s8_goals_home") {
            GoalsScreenContent(state = state)
        }
    }

    private fun bodyAgeSources(start: LocalDate, until: LocalDate): GoalEngine.GoalDataSources {
        val byDay = LinkedHashMap<String, Double>()
        byDay[start.minusDays(7).toString()] = 34.0
        var d = start
        var i = 0
        while (!d.isAfter(until)) {
            byDay[d.toString()] = 34.0 - 0.033 * i
            d = d.plusDays(1)
            i++
        }
        return GoalEngine.GoalDataSources(bodyAgeByDay = byDay)
    }

    private val sampleDrivers = listOf(
        Driver("vo2max", -1.0, -1, -2.6),
        Driver("steps", -0.7, -1, -1.8),
        Driver("rhr", -0.54, -1, -1.4),
        Driver("consistency", -0.3, -1, -0.8),
        Driver("hrv", 0.23, 1, 0.6),
    )

    private fun youngerGoal(start: LocalDate, nowSec: Long) = GoalRow(
        id = "g-younger", kind = GoalRow.KIND_LONG, title = "Get younger", metricKey = GoalEngine.METRIC_BODY_AGE,
        comparator = GoalRow.COMP_LTE, target = 31.0, unit = "years", cadence = GoalRow.CADENCE_LONG, mode = "Age",
        startDate = start.toString(), endDate = start.plusWeeks(16).minusDays(1).toString(), createdAt = nowSec, updatedAt = nowSec,
    )

    @Test
    @Config(qualifiers = "w411dp-h2000dp-xxhdpi")
    fun s8GoalDetail() {
        val start = LocalDate.of(2026, 9, 14)
        val today = LocalDate.of(2026, 10, 15)
        val nowSec = 1_766_000_000L
        val goal = youngerGoal(start, nowSec)
        val sources = bodyAgeSources(start, today)
        val week = GoalEngine.PeriodBounds(LocalDate.of(2026, 10, 12), LocalDate.of(2026, 10, 18))
        fun habit(id: String, title: String, metric: String, target: Double, value: Double, met: Boolean) = GoalEngine.GoalProgress(
            goal = GoalRow(
                id = id, kind = GoalRow.KIND_WEEKLY, parentGoalId = goal.id, title = title, metricKey = metric, target = target,
                unit = "", cadence = GoalRow.CADENCE_WEEKLY, startDate = start.toString(), createdAt = nowSec, updatedAt = nowSec,
            ),
            period = week, value = value, hasData = true, met = met, progressFraction = (value / target).toFloat().coerceAtMost(1f),
            paceFraction = 0.5f, status = GoalEngine.PaceStatus.ON_TRACK, currentStreak = 0, bestStreak = 0, daysLeft = 3, history = emptyList(),
        )
        val state = GoalDetailUiState(
            goal = goal,
            route = LongTermGoalPath.route(goal, sources, today, ZoneId.of("UTC")),
            habits = listOf(
                habit("h1", "Zone 2 cardio", GoalEngine.METRIC_ZONE2_MINUTES, 150.0, 96.0, false),
                habit("h2", "Intervals", GoalEngine.METRIC_WORKOUTS_COUNT, 1.0, 1.0, true),
                habit("h3", "Daily steps", GoalEngine.METRIC_STEPS_AVERAGE, 8000.0, 8640.0, true),
                habit("h4", "Regular bedtime", GoalEngine.METRIC_SLEEP_REGULARITY, 5.0, 3.0, false),
            ),
            habitDescriptions = mapOf("h1" to "Builds VO₂ max · 150 min a week", "h2" to "Builds VO₂ max · 1 session a week"),
            drivers = sampleDrivers,
            calendarAge = 40,
            today = today,
        )
        captureScreen("r2_s8_goal_detail") { GoalDetailContent(state = state) }
    }

    @Test
    @Config(qualifiers = "w411dp-h1500dp-xxhdpi")
    fun s8GoalsLongTermStates() {
        val today = LocalDate.of(2026, 10, 15)
        val nowSec = 1_766_000_000L
        val start = LocalDate.of(2026, 9, 14)
        val weight = GoalRow(
            id = "g-weight", kind = GoalRow.KIND_LONG, title = "Reach 78 kg", metricKey = GoalEngine.METRIC_WEIGHT,
            comparator = GoalRow.COMP_LTE, target = 78.0, unit = "kg", cadence = GoalRow.CADENCE_LONG,
            startDate = start.toString(), endDate = start.plusWeeks(12).minusDays(1).toString(), createdAt = nowSec, updatedAt = nowSec,
        )
        val sources = GoalEngine.GoalDataSources(weightByDay = mapOf(start.minusDays(3).toString() to 82.0, today.minusDays(1).toString() to 80.4))
        val progress = GoalEngine.evaluateGoal(weight, sources, today)
        captureScreen("r2_s8_goals_lt_other") {
            GoalsScreenContent(
                state = GoalsUiState(
                    longTerm = listOf(progress),
                    longTermRoute = LongTermGoalPath.route(weight, sources, today),
                    today = today,
                ),
            )
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h1500dp-xxhdpi")
    fun s8GoalsLongTermNone() {
        captureScreen("r2_s8_goals_lt_none") {
            GoalsScreenContent(state = GoalsUiState(today = LocalDate.of(2026, 10, 15)))
        }
    }

    @Test
    fun s8GoalReachedDialog() {
        captureScreen("r2_s8_goal_reached") {
            GoalReachedContent(
                celebration = GoalCelebration(
                    eyebrow = "GOAL REACHED",
                    title = "Four Weeks Strong",
                    description = "You hit all your weekly goals four weeks in a row.",
                    bigValue = "4",
                    unitLabel = "Weeks",
                    tier = GoalCelebrationTier.PLATINUM,
                    ctaLabel = "View achievement",
                ),
            )
        }
    }

    @Test
    fun s9WeekReviewScreen() {
        val today = LocalDate.of(2026, 12, 17)
        val nowSec = 1_766_000_000L
        val zone = ZoneId.of("UTC")
        val workoutGoal = GoalRow(
            id = "g-w-1",
            kind = GoalRow.KIND_WEEKLY,
            title = "Workouts this week",
            metricKey = GoalEngine.METRIC_WORKOUTS_COUNT,
            target = 4.0,
            unit = "sessions",
            cadence = GoalRow.CADENCE_WEEKLY,
            startDate = "2026-10-01",
            createdAt = nowSec,
            updatedAt = nowSec,
        )
        val days = (0..13).map { LocalDate.of(2026, 12, 17).minusDays(it.toLong()) }
        val dailyMetrics = days.mapIndexed { i, d ->
            DailyMetric(
                deviceId = "my-whoop",
                day = d.toString(),
                totalSleepMin = 455.0 + (i % 3) * 15.0,
                efficiency = 93.0,
                deepMin = 96.0,
                remMin = 102.0,
                lightMin = 257.0,
                restingHr = 52 + (i % 3),
                avgHrv = 68.0 + (i % 5) * 3.0,
                recovery = 74.0 + (i % 4) * 4.0,
                strain = 42.0 + (i % 3) * 6.0,
                steps = 8800 + (i % 4) * 900,
                activeKcalEst = 520.0 + (i % 3) * 80.0,
            )
        }
        val workouts = listOf(14, 15, 16, 17).mapIndexed { i, dom ->
            val d = LocalDate.of(2026, 12, dom)
            val start = d.atTime(7, 30).atZone(zone).toEpochSecond()
            WorkoutRow(
                deviceId = "my-whoop",
                startTs = start,
                endTs = start + 2700L,
                sport = if (i % 2 == 0) "Running" else "Weightlifting",
                source = "my-whoop",
                durationS = 2700.0,
                energyKcal = 420.0,
            )
        }
        val report = WeekReviewEngine.build(
            WeekReviewEngine.WeekReviewInput(
                today = today,
                weekOffset = 0,
                weekStart = DayOfWeek.MONDAY,
                zoneId = zone,
                sources = GoalEngine.GoalDataSources(
                    dailyMetrics = dailyMetrics,
                    workouts = workouts,
                ),
                goals = listOf(workoutGoal),
                persistedGoalPeriods = emptyList(),
                globalGoalsPaused = false,
                sageAvailable = false,
                sageInsight = null,
                earnedBadges = listOf(
                    WeekReviewEngine.WeekReviewBadgePreview(
                        id = "b1",
                        tier = "gold",
                        bigText = "4",
                        label = "Weeks",
                        dayShort = "Thu",
                    ),
                ),
                calendarAge = 36,
            ),
        )
        captureScreen("r2_s9_week_review") {
            WeekReviewScreenContent(
                report = report,
                bodyUnitSystem = UnitSystem.METRIC,
                effortScale = EffortScale.HUNDRED,
                shareLabel = "Share",
                onBack = {},
                onPrevWeek = {},
                onNextWeek = {},
                onOpenGoals = {},
                onOpenAchievements = {},
                onShare = {},
            )
        }
    }

    @Test
    fun s10GoalSetupGetYounger() {
        val state = GoalSetupUiState(
            step = 3,
            baseline = BodyAgeBaseline(
                currentBodyAge = 34.4,
                calendarAge = 36,
                sixMonthAgoBodyAge = 36.2,
                currentVo2Max = 47.4,
                currentWeeklyActivityHours = 4.1,
                currentRestingHr = 55.0,
                currentSleepRegularityPct = 78.0,
                currentHrvMs = 64.0,
            ),
            mode = PushMode.STEADY,
            selectedDrivers = GoalDecompositionEngine.defaultDriversFor(PushMode.STEADY),
        )
        captureScreen("r2_s10_goal_setup") {
            GoalSetupScreenContent(state = state)
        }
    }

    @Test
    fun s10GoalSetupStep1() {
        val state = GoalSetupUiState(
            step = 1,
            baseline = BodyAgeBaseline(currentBodyAge = 31.1, calendarAge = 32, currentRestingHr = 55.0),
        )
        captureScreen("r2_s10_goal_setup_step1") {
            GoalSetupScreenContent(state = state)
        }
    }

    @Test
    fun s10GoalSetupStep2() {
        val state = GoalSetupUiState(
            step = 2,
            baseline = BodyAgeBaseline(currentBodyAge = 31.1, calendarAge = 32, currentRestingHr = 55.0),
        )
        captureScreen("r2_s10_goal_setup_step2") {
            GoalSetupScreenContent(state = state)
        }
    }

    @Test
    fun s9BadgesEarnedCard() {
        captureScreen("r2_s9_badges_earned") {
            BadgesReviewCard(
                badges = listOf(
                    WeekReviewEngine.WeekReviewBadgePreview("b1", "blue", "10", "Workouts", "Wed", "run"),
                ),
                onOpenAchievements = {},
            )
        }
    }

    @Test
    fun s10GoalNewLongTerm() {
        val state = GoalNewUiState(
            step = 2,
            selectedOutcome = LongTermOutcomeId.VO2_MAX,
            currentValues = mapOf(
                LongTermOutcomeId.VO2_MAX to 46.0,
                LongTermOutcomeId.RESTING_HR to 54.0,
            ),
            pace = OutcomePace.STEADY,
        )
        captureScreen("r2_s10_goal_new") {
            GoalNewScreenContent(state = state)
        }
    }

    @Test
    fun rs11cGoalNewStep1() {
        val state = GoalNewUiState(
            step = 1,
            selectedOutcome = LongTermOutcomeId.RESTING_HR,
            currentValues = mapOf(LongTermOutcomeId.VO2_MAX to 46.0, LongTermOutcomeId.RESTING_HR to 54.0),
        )
        captureScreen("rs11c_goal_new_step1") {
            GoalNewScreenContent(state = state)
        }
    }

    @Test
    fun s11GoalAddScreen() {
        val state = GoalAddUiState(
            kind = GoalRow.KIND_WEEKLY,
            selectedMetricKey = GoalEngine.METRIC_SLEEP_NIGHTS_7H,
            targetSi = 5.0,
            showInTodayWidget = true,
        )
        captureScreen("r2_s11_goal_add") {
            GoalAddScreenContent(state = state)
        }
    }

    @Test
    fun s11GoalEditScreen() {
        val nowSec = 1_766_000_000L
        val goal = GoalRow(
            id = "g-edit-1",
            kind = GoalRow.KIND_WEEKLY,
            title = "Nights of enough sleep",
            metricKey = GoalEngine.METRIC_SLEEP_NIGHTS_7H,
            target = 5.0,
            unit = "nights",
            cadence = GoalRow.CADENCE_WEEKLY,
            startDate = "2026-10-01",
            createdAt = nowSec,
            updatedAt = nowSec,
        )
        val history = listOf(4.0, 5.0, 6.0, 5.0, 3.0, 5.0, 6.0, 4.0).mapIndexed { i, v ->
            GoalPeriodRow(
                goalId = goal.id,
                periodStart = "2026-10-${12 + i}",
                periodEnd = "2026-10-${18 + i}",
                value = v,
                met = v >= 5.0,
                updatedAt = nowSec + i,
            )
        }
        val state = GoalEditUiState(
            goalId = goal.id,
            title = goal.title,
            metricKey = goal.metricKey,
            kind = goal.kind,
            targetSi = 5.0,
            unit = "nights",
            paused = false,
            showInTodayWidget = true,
            progress = GoalEngine.GoalProgress(
                goal = goal,
                period = GoalEngine.PeriodBounds(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 20)),
                value = 4.0,
                hasData = true,
                met = false,
                progressFraction = 0.8f,
                paceFraction = 0.57f,
                status = GoalEngine.PaceStatus.ON_TRACK,
                currentStreak = 3,
                bestStreak = 5,
                daysLeft = 3,
                history = history,
            ),
            history = history,
            canSave = true,
        )
        captureScreen("r2_s11_goal_edit") {
            GoalEditScreenContent(state = state)
        }
    }

    @Test
    fun s12AchievementsScreen() {
        captureScreen("r2_s12_achievements") {
            AchievementsScreenContent(
                state = AchievementsUiState.sampleForSnapshot(),
            )
        }
    }

    @Test
    fun s3Hub2Screen() {
        captureScreen("r2_s3_hub2") {
            RidgeHubContent(
                unreadCount = 2,
                alarmActive = true,
                goalsSummary = "3 of 4 on track",
                batteryPct = 82,
                connected = true,
                lowBattery = false,
                orbState = StrapOrbState.LEVEL,
                devicesSub = "WHOOP 5.0 / MG",
                profileSub = "Alex",
            )
        }
    }

    @Test
    fun s5MindFullScreen() {
        val today = LocalDate.of(2026, 12, 17)
        val zone = ZoneId.of("UTC")
        val sessions = listOf(0, 1, 3, 5, 7, 10).mapIndexed { i, back ->
            val d = today.minusDays(back.toLong())
            val start = d.atTime(7, 30).atZone(zone).toEpochSecond()
            MindSessionRow(
                id = "m-$i",
                day = d.toString(),
                startedAt = start,
                endedAt = start + 600L,
                durationSec = 600,
                kind = MindSessionRow.KIND_RIDGE_BREATH,
                source = "noop",
                createdAt = start,
            )
        }
        val rhythm = MindAnalytics.computeRhythm(sessions, today = today, weeklyTargetDays = 4)
        captureScreen("r2_s5_mind_full") {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF123942), Color(0xFF0D232B), Color(0xFF0A1A21)),
                        ),
                    ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = Ridge.space4, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    MindHeader(
                        summaryLine = rhythm.summaryLine,
                        progressFraction = rhythm.weeklyProgressFraction,
                        daysThisWeek = rhythm.daysThisWeek,
                        weeklyTarget = rhythm.weeklyTargetDays,
                        onBack = {},
                    )
                    MindStartSessionCard(
                        selectedKind = MindSessionKind.RIDGE_BREATH,
                        onSelectKind = {},
                        selectedDurationMin = 10,
                        onSelectDuration = {},
                        onBegin = {},
                    )
                    MindBreatheEntryCard(onClick = {})
                    MindKpiRow(rhythm = rhythm)
                    MindCalendarCard(rhythm = rhythm)
                }
            }
        }
    }

    @Test
    fun s5MindSessionScreen() {
        captureScreen("r2_s5_mind_session") {
            MindSessionContent(
                sessionKind = MindSessionKind.RIDGE_BREATH,
                safeDurationMin = 10,
                leftLabel = "6:45",
                frac = 0.325f,
                running = true,
                finished = false,
                elapsedSec = 195,
                isInhale = true,
                ringScale = 0.82f,
                ringColor = MindAccent,
                phaseLabel = "Breathe in",
                phaseSubLabel = "Heart rate 59 bpm · started at 65",
            )
        }
    }
}
