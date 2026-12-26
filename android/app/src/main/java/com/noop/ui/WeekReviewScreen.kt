package com.noop.ui

import com.noop.ui.ridge.AchievementBadgeTier
import com.noop.ui.ridge.AchievementBadgeState
import com.noop.ui.ridge.AchievementBadge
import androidx.compose.ui.graphics.graphicsLayer
import android.content.Intent
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SportsScore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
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
import com.noop.ai.AiKeyStore
import com.noop.analytics.GoalEngine
import com.noop.analytics.HydrationStore
import com.noop.analytics.WeekReviewEngine
import com.noop.data.GoalPrefs
import com.noop.ui.ridge.RidgeBackButton
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val WrGround = RidgeShade.c0C1824
private val WrEyebrowBlue = RidgeShade.cA9CFF5
private val WrCardBorder = RidgeShade.c6BA1FD_aB3
private val WrCardBgTop = RidgeShade.c1A2028_aB3
private val WrCardBgBottom = RidgeShade.c06080B_aE6
private val WrOrbCardTop = RidgeShade.c2C649C_a6B
private val WrOrbCardBottom = RidgeShade.c0E2236_aD1
private val WrPillBg = RidgeShade.c0E2236_a9E
private val WrPillBorder = RidgeShade.c78B4F0_a66
private val WrMintLight = RidgeShade.c8FF3C6
private val WrSleepDot = RidgeShade.c7B84F0

/**
 * Week in Review screen (`WeekReview.dc.html`, Ridge-S9).
 *
 * Displays calendar-week Charge/Effort/Rest averages with week-over-week deltas, Goals pace,
 * Key metrics, Training & activity, Recovery & sleep, Best/Hardest day, Get younger progress
 * (when an active long-term Body Age goal exists, D2-16), optional Badges preview (S12 wires live
 * badges; hidden when empty), Sage "one thing" (hidden unless `AiKeyStore.hasKey(context)`, D2-15),
 * Next week focus, and Share.
 */
@Composable
fun WeekReviewScreen(
    vm: AppViewModel,
    onBack: (() -> Unit)? = null,
    onOpenGoals: () -> Unit = {},
    onOpenAchievements: () -> Unit = {},
    earnedBadges: List<WeekReviewEngine.WeekReviewBadgePreview> = emptyList(),
    sageInsight: WeekReviewEngine.SageOneThing? = null,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val handleBack: () -> Unit = {
        if (onBack != null) onBack() else backDispatcher?.onBackPressed()
    }

    val goals by vm.repo.goalsAllFlow().collectAsStateWithLifecycle(initialValue = emptyList())
    val persistedPeriods by vm.repo.goalPeriodsAllFlow().collectAsStateWithLifecycle(initialValue = emptyList())
    val recentDays by vm.recentDays.collectAsStateWithLifecycle()
    val mindSessions by vm.repo.mindSessionsAllFlow().collectAsStateWithLifecycle(initialValue = emptyList())

    // The review runs Sunday to Saturday, so that a whole week is ready on Sunday morning.
    val weekStart = DayOfWeek.SUNDAY
    val globalPaused = remember { GoalPrefs.paused(context) }
    val bodyUnit = remember { UnitPrefs.system(context) }
    val effortScale = remember { UnitPrefs.effortScale(context) }
    val sageAvailable = remember { AiKeyStore.hasKey(context) }
    val profileAge = remember { ProfileStore.from(context).age.takeIf { it > 0 } }
    val today = remember { LocalDate.now() }
    val zoneId = remember { ZoneId.systemDefault() }

    var weekOffset by remember { mutableIntStateOf(0) }
    // Page 0 is the latest published report, never the week in progress.
    val latestOffset = remember { WeekReviewEngine.latestPublishedOffset(LocalDateTime.now()) }
    var shared by remember { mutableStateOf(false) }
    var captureBounds by remember { mutableStateOf<Rect?>(null) }
    var dataSources by remember { mutableStateOf(GoalEngine.GoalDataSources()) }

    LaunchedEffect(recentDays, mindSessions, today, weekOffset) {
        val anchorEnd = today.plusWeeks(weekOffset.toLong()).plusDays(7)
        val fromDate = anchorEnd.minusDays(150)
        val fromIso = fromDate.toString()
        val toIso = anchorEnd.toString()
        val fromSec = fromDate.atStartOfDay(zoneId).toEpochSecond()
        val toSec = anchorEnd.plusDays(1).atStartOfDay(zoneId).toEpochSecond()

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

        dataSources = GoalEngine.GoalDataSources(
            calorieRange = CalorieGoalProfile.rangeOrNull(context),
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

    // The badges unlocked in the week on show (the screen's caller may supply its own).
    val achievements by vm.repo.achievementsAllFlow().collectAsStateWithLifecycle(initialValue = emptyList())
    val weekBadges = remember(achievements, today, latestOffset, weekOffset) {
        val week = GoalEngine.weekBounds(today.plusWeeks((latestOffset + weekOffset).toLong()), weekStart)
        WeekReviewEngine.badgesEarnedIn(achievements, week.start, week.end, zoneId)
    }

    val report = remember(
        weekBadges,
        today,
        weekOffset,
        weekStart,
        zoneId,
        dataSources,
        goals,
        persistedPeriods,
        globalPaused,
        sageAvailable,
        sageInsight,
        earnedBadges,
        profileAge,
    ) {
        WeekReviewEngine.build(
            WeekReviewEngine.WeekReviewInput(
                today = today,
                weekOffset = latestOffset + weekOffset,
                weekStart = weekStart,
                zoneId = zoneId,
                sources = dataSources,
                goals = goals,
                persistedGoalPeriods = persistedPeriods,
                globalGoalsPaused = globalPaused,
                sageAvailable = sageAvailable,
                sageInsight = sageInsight,
                earnedBadges = earnedBadges.ifEmpty { weekBadges },
                calendarAge = profileAge,
            ),
        )
    }

    WeekReviewScreenContent(
        report = report,
        bodyUnitSystem = bodyUnit,
        effortScale = effortScale,
        shareLabel = if (shared) "Shared" else "Share",
        onBack = handleBack,
        onPrevWeek = {
            weekOffset -= 1
            shared = false
        },
        onNextWeek = {
            if (weekOffset < 0) {
                weekOffset += 1
                shared = false
            }
        },
        onOpenGoals = onOpenGoals,
        onOpenAchievements = onOpenAchievements,
        onShare = {
            val bounds = captureBounds
            val bmp = bounds?.let { RecapShare.captureCropped(view, it) }
            if (bmp != null) {
                shared = true
                scope.launch {
                    RecapShare.share(context, bmp, report.weekBounds.startIso)
                }
            } else {
                val summaryText = buildWeekShareFallbackText(report, effortScale)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Noop Ridge · Week in review (${report.rangeLabel})")
                    putExtra(Intent.EXTRA_TEXT, summaryText)
                }
                runCatching {
                    context.startActivity(Intent.createChooser(send, "Share week in review"))
                    shared = true
                }
            }
        },
        modifier = Modifier.onGloballyPositioned { coords ->
            captureBounds = coords.boundsInRoot()
        },
    )
}

/**
 * Pure stateless UI for [WeekReviewScreen], exposed `internal` for deterministic Roborazzi visual
 * snapshots.
 */
@Composable
internal fun WeekReviewScreenContent(
    report: WeekReviewEngine.WeekReviewReport,
    bodyUnitSystem: UnitSystem = UnitSystem.METRIC,
    effortScale: EffortScale = EffortScale.HUNDRED,
    shareLabel: String = "Share",
    onBack: () -> Unit = {},
    onPrevWeek: () -> Unit = {},
    onNextWeek: () -> Unit = {},
    onOpenGoals: () -> Unit = {},
    onOpenAchievements: () -> Unit = {},
    onShare: () -> Unit = {},
    animatedOrbs: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(WrGround),
    ) {
        // Snowy mountain hero backdrop + blue atmospheric glow (`WeekReview.dc.html:33-37`)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(484.dp)
                // Parallax: the mountain leaves at half the pace of the cards, as on Goals.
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
            // Soft cool-blue wash
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(484.dp)
                    .background(
                        Brush.verticalGradient(
                            0.0f to RidgeShade.c286EC8_a38,
                            1.0f to RidgeShade.c1E5AAA_a28,
                        ),
                    ),
            )
            // Top dark scrim
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .background(
                        Brush.verticalGradient(
                            0.0f to WrGround.copy(alpha = 0.55f),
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
                            1.0f to WrGround,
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
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            // Header: Back + Week Switcher pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RidgeBackButton(onClick = onBack, description = "Back")
                Spacer(Modifier.weight(1f))
                WeekSwitcherPill(
                    rangeLabel = report.rangeLabel,
                    canGoNext = report.canGoNext,
                    onPrev = onPrevWeek,
                    onNext = onNextWeek,
                )
            }

            // Hero Title Block
            Column(
                modifier = Modifier.padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "WEEKLY REPORT",
                    style = RidgeType.eyebrow,
                    color = WrEyebrowBlue,
                )
                Text(
                    text = report.headline,
                    style = RidgeType.titleXl.copy(fontSize = 38.sp, lineHeight = 42.sp),
                    color = Ridge.ink,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = report.subtitle,
                    style = RidgeType.body.copy(fontWeight = FontWeight.Medium),
                    color = Ridge.ink.copy(alpha = 0.90f),
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(Ridge.radiusPill))
                        .background(WrPillBg)
                        .border(1.dp, WrPillBorder.copy(alpha = 0.35f), RoundedCornerShape(Ridge.radiusPill))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = report.generatedLabel,
                        style = RidgeType.tab.copy(fontWeight = FontWeight.SemiBold),
                        color = WrEyebrowBlue,
                    )
                }
            }

            // Mountain ridge breathing space
            Spacer(Modifier.height(80.dp))

            // 1. Averages Orb Trio (Charge / Effort / Rest)
            AveragesOrbTrioCard(
                charge = report.chargeAvg,
                effort = report.effortAvg,
                rest = report.restAvg,
                effortScale = effortScale,
                animatedOrbs = animatedOrbs,
            )

            // 2. Rule-based Callouts (when thresholds are met)
            if (report.callouts.isNotEmpty()) {
                CalloutsSection(callouts = report.callouts)
            }

            // 3. Goals Section (hidden with no active goals)
            if (report.goals.hasAnyGoals) {
                GoalsReviewSection(
                    goals = report.goals,
                    onOpenGoals = onOpenGoals,
                )
            }

            // 4. Key Metrics Section
            KeyMetricsReviewSection(
                metrics = report.keyMetrics,
                bodyUnitSystem = bodyUnitSystem,
            )

            // 5. Training & Activity Section
            TrainingActivitySection(
                training = report.training,
                effortScale = effortScale,
            )

            // 6. Recovery & Sleep Section
            RecoverySleepSection(
                recovery = report.recoverySleep,
            )

            // 7. Best Day / Hardest Day cards (shown when >= 2 tracked days)
            if (report.recoverySleep.bestDay != null && report.recoverySleep.hardestDay != null) {
                BestHardestDayRow(
                    best = report.recoverySleep.bestDay,
                    hardest = report.recoverySleep.hardestDay,
                )
            }

            // 8. Get Younger Progress (D2-16: range + "typical pace; people differ" caveat)
            report.getYounger?.let { gy ->
                GetYoungerReviewCard(summary = gy)
            }

            // 9. Badges Earned This Week (hidden when empty; S12 wires live badges)
            if (report.hasBadges) {
                BadgesReviewCard(
                    badges = report.earnedBadges,
                    onOpenAchievements = onOpenAchievements,
                )
            }

            // 10. Sage "One Thing" (D2-15: hidden when Sage has no validated key)
            report.sageOneThing?.let { sage ->
                SageOneThingCard(sage = sage)
            }

            // 11. Next Week + Review goals / Share CTAs
            NextWeekActionCard(
                focusText = report.nextWeekFocus,
                shareLabel = shareLabel,
                onOpenGoals = onOpenGoals,
                onShare = onShare,
            )

            // Footer disclaimer
            Text(
                text = "Built on this device from your own data. Sharing exports an image you choose to send. Estimates, not a diagnosis.",
                style = RidgeType.tab.copy(fontWeight = FontWeight.Normal, lineHeight = 16.sp),
                color = Ridge.inkSubtle,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

// MARK: - Section Composables

@Composable
private fun WeekSwitcherPill(
    rangeLabel: String,
    canGoNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(Ridge.radiusPill))
            .background(WrPillBg)
            .border(1.dp, WrPillBorder, RoundedCornerShape(Ridge.radiusPill))
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onPrev)
                .semantics { contentDescription = "Previous week" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.ChevronLeft,
                contentDescription = null,
                tint = Ridge.ink,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = rangeLabel,
            style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
            color = Ridge.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 96.dp),
        )
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable(enabled = canGoNext, role = Role.Button, onClick = onNext)
                .semantics { contentDescription = "Next week" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = if (canGoNext) Ridge.ink else Ridge.ink.copy(alpha = 0.30f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun WeekReviewGlassCard(
    modifier: Modifier = Modifier,
    borderColor: Color = WrCardBorder,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(Ridge.radiusLg)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(WrCardBgTop, WrCardBgBottom)))
            .border(1.dp, borderColor, shape)
            .padding(contentPadding),
    ) {
        content()
    }
}

@Composable
private fun AveragesOrbTrioCard(
    charge: WeekReviewEngine.MetricDelta,
    effort: WeekReviewEngine.MetricDelta,
    rest: WeekReviewEngine.MetricDelta,
    effortScale: EffortScale,
    animatedOrbs: Boolean,
) {
    val shape = RoundedCornerShape(Ridge.radiusLg)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(WrOrbCardTop, WrOrbCardBottom)))
            .border(1.dp, WrCardBorder, shape)
            .padding(horizontal = 10.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            OrbDeltaColumn(
                label = "Charge",
                liquid = RidgeLiquid.CHARGE,
                fraction = (charge.current ?: 0.0) / 100.0,
                display = charge.current?.roundToInt()?.toString() ?: "—",
                deltaText = formatSignedIntDelta(charge.delta),
                animated = animatedOrbs,
                modifier = Modifier.weight(1f),
            )
            OrbDeltaColumn(
                label = "Effort",
                liquid = RidgeLiquid.EFFORT,
                fraction = (effort.current ?: 0.0) / 100.0,
                display = effort.current?.let { formatEffortOrbValue(it, effortScale) } ?: "—",
                deltaText = effort.delta?.let { formatEffortDelta(it, effortScale) } ?: "—",
                animated = animatedOrbs,
                modifier = Modifier.weight(1f),
            )
            OrbDeltaColumn(
                label = "Rest",
                liquid = RidgeLiquid.REST,
                fraction = (rest.current ?: 0.0) / 100.0,
                display = rest.current?.roundToInt()?.toString() ?: "—",
                deltaText = formatSignedIntDelta(rest.delta),
                animated = animatedOrbs,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = "Daily averages · change vs the week before",
            style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
            color = Ridge.inkSubtle,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun OrbDeltaColumn(
    label: String,
    liquid: RidgeLiquid,
    fraction: Double,
    display: String,
    deltaText: String,
    animated: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = "Average $label $display, change $deltaText"
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        LiquidOrb(
            fraction = if (display == "—") 0.0 else fraction.coerceIn(0.0, 1.0),
            display = display,
            liquid = liquid,
            diameter = 78.dp,
            animated = animated,
            glass = true,
        )
        Text(
            text = label,
            style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
            color = Ridge.ink,
        )
        Text(
            text = deltaText,
            style = RidgeType.tab,
            color = Ridge.inkMuted,
        )
    }
}

@Composable
private fun CalloutsSection(callouts: List<WeekReviewEngine.WeekCallout>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        callouts.forEach { c ->
            val accent = when (c.kind) {
                WeekReviewEngine.CalloutKind.PERSONAL_BEST -> Ridge.charge
                WeekReviewEngine.CalloutKind.CONSISTENCY_STREAK -> Ridge.brand
                WeekReviewEngine.CalloutKind.RECOVERY_DEFICIT -> Ridge.stateLow
            }
            val eyebrow = when (c.kind) {
                WeekReviewEngine.CalloutKind.PERSONAL_BEST -> "PERSONAL BEST"
                WeekReviewEngine.CalloutKind.CONSISTENCY_STREAK -> "CONSISTENCY"
                WeekReviewEngine.CalloutKind.RECOVERY_DEFICIT -> "RECOVERY NOTE"
            }
            WeekReviewGlassCard(
                borderColor = accent.copy(alpha = 0.45f),
                contentPadding = PaddingValues(14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = eyebrow,
                        style = RidgeType.eyebrow.copy(fontSize = 10.sp),
                        color = accent,
                    )
                    Text(
                        text = c.title,
                        style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                        color = Ridge.ink,
                    )
                    Text(
                        text = c.detail,
                        style = RidgeType.bodySm.copy(fontWeight = FontWeight.Normal),
                        color = Ridge.inkMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun GoalsReviewSection(
    goals: WeekReviewEngine.GoalsSummary,
    onOpenGoals: () -> Unit,
) {
    WeekReviewGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Goals",
                    style = RidgeType.titleSm.copy(fontSize = 20.sp, lineHeight = 24.sp),
                    color = Ridge.ink,
                    modifier = Modifier.semantics { heading() },
                )
                if (goals.hasWeeklyGoals) {
                    Text(
                        text = "${goals.weeklyHitCount} of ${goals.weeklyTotalCount} hit",
                        style = RidgeType.body.copy(fontWeight = FontWeight.Bold),
                        color = Ridge.brand,
                    )
                }
            }

            if (!goals.hasAnyGoals) {
                Text(
                    text = "No weekly or monthly goals set yet. Add goals to track your weekly hit rate and monthly pace here.",
                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.Normal),
                    color = Ridge.inkMuted,
                )
                Text(
                    text = "Set up goals ›",
                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                    color = Ridge.brand,
                    modifier = Modifier.clickable(role = Role.Button, onClick = onOpenGoals),
                )
            } else {
                goals.weeklyGoals.forEach { g ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .then(
                                    if (g.met) {
                                        Modifier.background(Ridge.brand)
                                    } else {
                                        Modifier.border(1.5.dp, Ridge.inkSubtle.copy(alpha = 0.5f), CircleShape)
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (g.met) Icons.Filled.Check else Icons.Filled.Remove,
                                contentDescription = null,
                                tint = if (g.met) Ridge.inkOnLiquid else Ridge.inkSubtle,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Text(
                            text = g.title,
                            style = RidgeType.bodySm.copy(fontSize = 14.sp),
                            color = Ridge.ink,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val curText = if (g.hasData && g.value != null) {
                            GoalEngine.formatCompactNumber(g.value)
                        } else {
                            "—"
                        }
                        val tgtText = GoalEngine.formatCompactNumber(g.target)
                        Text(
                            text = "$curText/$tgtText",
                            style = RidgeType.bodySm.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                            color = Ridge.inkMuted,
                        )
                    }
                }

                if (goals.hasMonthlyGoals) {
                    HorizontalDivider(color = Ridge.glassStroke)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "${goals.monthName} goals",
                                style = RidgeType.bodySm,
                                color = Ridge.ink,
                            )
                            Text(
                                text = goals.monthlyPaceLabel,
                                style = RidgeType.bodySm,
                                color = Ridge.inkMuted,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(RidgeShade.cBEDCEB_a1F),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth((goals.monthPercentThrough / 100f).coerceIn(0f, 1f))
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Ridge.brand),
                            )
                        }
                        Text(
                            text = goals.monthProgressLabel,
                            style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                            color = Ridge.inkSubtle,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyMetricsReviewSection(
    metrics: List<WeekReviewEngine.KeyMetricRow>,
    bodyUnitSystem: UnitSystem,
) {
    WeekReviewGlassCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Key metrics",
                    style = RidgeType.titleSm.copy(fontSize = 20.sp, lineHeight = 24.sp),
                    color = Ridge.ink,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = "vs week before",
                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                    color = Ridge.inkSubtle,
                )
            }

            metrics.forEach { row ->
                HorizontalDivider(color = RidgeChart.grid)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(keyMetricDotColor(row.kind)),
                    )
                    Text(
                        text = row.label,
                        style = RidgeType.bodySm.copy(fontSize = 14.sp),
                        color = Ridge.ink,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = formatKeyMetricValue(row, bodyUnitSystem),
                        style = RidgeType.titleSm.copy(fontSize = 16.sp, lineHeight = 20.sp),
                        color = Ridge.ink,
                    )
                    val deltaStr = formatKeyMetricDelta(row, bodyUnitSystem)
                    Box(
                        modifier = Modifier.width(74.dp),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        if (deltaStr != null) {
                            val tone = directionColor(row.direction)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(Ridge.radiusPill))
                                    .background(tone.copy(alpha = 0.14f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = deltaStr,
                                    style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                    color = tone,
                                    maxLines = 1,
                                )
                            }
                        } else {
                            Text(
                                text = "—",
                                style = RidgeType.bodySm.copy(fontSize = 12.sp),
                                color = Ridge.inkSubtle,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrainingActivitySection(
    training: WeekReviewEngine.TrainingSummary,
    effortScale: EffortScale,
) {
    WeekReviewGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Training and activity",
                    style = RidgeType.titleSm.copy(fontSize = 20.sp, lineHeight = 24.sp),
                    color = Ridge.ink,
                    modifier = Modifier.semantics { heading() },
                )
                val avgLabel = training.effortAvg?.let {
                    "Effort avg ${formatEffortOrbValue(it, effortScale)}"
                } ?: "Effort —"
                Text(
                    text = avgLabel,
                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                    color = Ridge.effort,
                )
            }

            Text(
                text = "DAILY EFFORT · SESSIONS",
                style = RidgeType.eyebrow.copy(fontSize = 10.sp),
                color = Ridge.inkSubtle,
            )

            // 7-day Effort bar chart with usual reference line
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(156.dp),
            ) {
                // Dashed "usual Effort" line
                training.usualEffort?.let { usual ->
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val barAreaHeight = size.height - 20.dp.toPx()
                        val frac = (usual / 100.0).coerceIn(0.0, 1.0).toFloat()
                        val y = size.height - (barAreaHeight * frac)
                        drawLine(
                            color = Ridge.ink.copy(alpha = 0.55f),
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.5.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(0.dp, Color.Transparent),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    training.days.forEach { slot ->
                        val effort = slot.effort
                        val aboveUsual = effort != null && training.usualEffort != null && effort >= training.usualEffort
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom,
                        ) {
                            Text(
                                text = effort?.let { formatEffortOrbValue(it, effortScale) } ?: "—",
                                style = RidgeType.tab.copy(fontWeight = FontWeight.SemiBold),
                                color = Ridge.inkMuted,
                                maxLines = 1,
                            )
                            Spacer(Modifier.height(4.dp))
                            if (effort != null) {
                                val barHeight = (130f * (effort / 100.0).coerceIn(0.03, 1.0)).dp
                                Box(
                                    modifier = Modifier
                                        .width(24.dp)
                                        .height(barHeight)
                                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                                        .background(
                                            if (aboveUsual) {
                                                Brush.verticalGradient(listOf(RidgeShade.c8DB8FF, Ridge.effort))
                                            } else {
                                                Brush.verticalGradient(listOf(Ridge.effort.copy(alpha = 0.48f), Ridge.effort.copy(alpha = 0.38f)))
                                            },
                                        ),
                                )
                            } else {
                                Spacer(Modifier.height(4.dp))
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = RidgeChart.axis)

            // Workout icons row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                training.days.forEach { slot ->
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (slot.workoutKind != null) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Ridge.effort.copy(alpha = 0.16f))
                                    .border(1.dp, Ridge.effort.copy(alpha = 0.55f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = when (slot.workoutKind) {
                                        WeekReviewEngine.WorkoutKind.RUN -> Icons.AutoMirrored.Filled.DirectionsRun
                                        WeekReviewEngine.WorkoutKind.STRENGTH -> Icons.Filled.FitnessCenter
                                        WeekReviewEngine.WorkoutKind.RIDE -> Icons.AutoMirrored.Filled.DirectionsBike
                                        WeekReviewEngine.WorkoutKind.OTHER -> Icons.Filled.SportsScore
                                    },
                                    contentDescription = slot.workoutKind.name,
                                    tint = Ridge.effort,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(RidgeShade.cBEDCEB_a47),
                            )
                        }
                    }
                }
            }

            // Day labels row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                training.days.forEach { slot ->
                    Text(
                        text = slot.dayShort,
                        style = RidgeType.tab.copy(fontWeight = FontWeight.SemiBold),
                        color = Ridge.inkSubtle,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Legend
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                training.usualEffort?.let { usual ->
                    Text(
                        text = "--- Your usual Effort · ${formatEffortOrbValue(usual, effortScale)}",
                        style = RidgeType.tab,
                        color = Ridge.inkSubtle,
                    )
                }
                Text(
                    text = "● Workout",
                    style = RidgeType.tab,
                    color = Ridge.effort.copy(alpha = 0.9f),
                )
            }

            Text(
                text = training.sessionsSummary,
                style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                color = Ridge.inkMuted,
            )

            // 7-day Training Load vs usual range
            if (training.hasLoadComparison) {
                HorizontalDivider(color = Ridge.glassStroke)
                TrainingLoadBandBlock(training = training)
            }

            // Active Calories mini bar chart
            HorizontalDivider(color = Ridge.glassStroke)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "ACTIVE CALORIES",
                        style = RidgeType.eyebrow.copy(fontSize = 10.sp),
                        color = Ridge.inkSubtle,
                    )
                    Text(
                        text = training.avgActiveKcal?.let { "avg ${it.roundToInt()} kcal/day" } ?: "No data",
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = Ridge.dataEnergy,
                    )
                }
                if (training.hasActiveKcalData) {
                    val maxKcal = (training.days.mapNotNull { it.activeKcal }.maxOrNull() ?: 900.0).coerceAtLeast(300.0)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        training.days.forEach { slot ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                contentAlignment = Alignment.BottomCenter,
                            ) {
                                val k = slot.activeKcal
                                if (k != null) {
                                    val h = (56f * (k / maxKcal).coerceIn(0.05, 1.0)).dp
                                    Box(
                                        modifier = Modifier
                                            .width(24.dp)
                                            .height(h)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(Ridge.dataEnergy.copy(alpha = if (slot.workoutCount > 0) 0.90f else 0.45f)),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrainingLoadBandBlock(training: WeekReviewEngine.TrainingSummary) {
    val load = training.trainingLoad7d ?: return
    val base = training.usualTrainingLoad7d ?: return
    val ratio = training.trainingLoadRatio ?: return
    val pct = training.trainingLoadPercentDelta ?: 0
    val inRange = training.trainingLoadInUsualRange
    val chipColor = if (inRange) Ridge.brand else Ridge.stateLow
    val pctText = if (pct >= 0) "+$pct% vs usual" else "−${abs(pct)}% vs usual"

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "TRAINING LOAD · 7 DAYS",
                style = RidgeType.eyebrow.copy(fontSize = 10.sp),
                color = Ridge.inkSubtle,
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(Ridge.radiusPill))
                    .background(chipColor.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = pctText,
                    style = RidgeType.tab.copy(fontWeight = FontWeight.SemiBold),
                    color = chipColor,
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = "${load.roundToInt()}",
                style = RidgeType.titleSm,
                color = Ridge.ink,
            )
            Text(
                text = "vs your usual ${base.roundToInt()}",
                style = RidgeType.bodySm.copy(fontSize = 12.sp),
                color = Ridge.inkMuted,
            )
        }

        // Band bar (ratio 0.5..1.5, usual range 0.8..1.3)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp),
        ) {
            val trackH = 8.dp.toPx()
            val trackY = (size.height - trackH) / 2f
            drawRoundRect(
                color = RidgeShade.cBEDCEB_a1F,
                topLeft = Offset(0f, trackY),
                size = Size(size.width, trackH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()),
            )
            val lx = { r: Double -> ((r - 0.5) / 1.0).coerceIn(0.0, 1.0).toFloat() * size.width }
            val bandLeft = lx(0.8)
            val bandRight = lx(1.3)
            drawRect(
                color = Ridge.brand.copy(alpha = 0.24f),
                topLeft = Offset(bandLeft, trackY),
                size = Size(bandRight - bandLeft, trackH),
            )
            val markerX = lx(ratio)
            drawCircle(
                color = Ridge.effort,
                radius = 7.dp.toPx(),
                center = Offset(markerX, size.height / 2f),
            )
            drawCircle(
                color = Ridge.ink,
                radius = 4.dp.toPx(),
                center = Offset(markerX, size.height / 2f),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Lighter", style = RidgeType.tab.copy(fontSize = 10.sp), color = Ridge.inkSubtle)
            Text("Usual range", style = RidgeType.tab.copy(fontSize = 10.sp), color = Ridge.brand)
            Text("Heavier", style = RidgeType.tab.copy(fontSize = 10.sp), color = Ridge.inkSubtle)
        }
    }
}

@Composable
private fun RecoverySleepSection(recovery: WeekReviewEngine.RecoverySleepSummary) {
    val chipColor = if (recovery.verdictBalanced) Ridge.brand else Ridge.stateLow
    WeekReviewGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Recovery and sleep",
                    style = RidgeType.titleSm.copy(fontSize = 20.sp, lineHeight = 24.sp),
                    color = Ridge.ink,
                    modifier = Modifier.semantics { heading() },
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(Ridge.radiusPill))
                        .background(chipColor.copy(alpha = 0.12f))
                        .border(1.dp, chipColor.copy(alpha = 0.50f), RoundedCornerShape(Ridge.radiusPill))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = recovery.verdictLabel,
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = chipColor,
                    )
                }
            }

            Text(
                text = recovery.summaryLine,
                style = RidgeType.bodySm.copy(fontWeight = FontWeight.Normal),
                color = Ridge.inkMuted,
            )

            // Sleep duration bars vs 7–9 h target band
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "SLEEP DURATION · TARGET 7–9 H",
                        style = RidgeType.eyebrow.copy(fontSize = 10.sp),
                        color = Ridge.inkSubtle,
                    )
                    Text(
                        text = recovery.sleepAvgMin?.let { "avg ${WeekReviewEngine.formatCompactClock(it)}" } ?: "No sleep data",
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = Ridge.brand,
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(126.dp),
                ) {
                    // 7-9 h target band (scale 4h=240m to 9.5h=570m)
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val barArea = size.height - 18.dp.toPx()
                        val sy = { m: Double ->
                            val f = ((m - 240.0) / (570.0 - 240.0)).coerceIn(0.0, 1.0).toFloat()
                            size.height - (barArea * f)
                        }
                        val topY = sy(WeekReviewEngine.SLEEP_TARGET_MAX_MINUTES)
                        val botY = sy(WeekReviewEngine.SLEEP_TARGET_MIN_MINUTES)
                        drawRect(
                            color = Ridge.brand.copy(alpha = 0.10f),
                            topLeft = Offset(0f, topY),
                            size = Size(size.width, (botY - topY).coerceAtLeast(1f)),
                        )
                        val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                        drawLine(Ridge.brand.copy(alpha = 0.55f), Offset(0f, topY), Offset(size.width, topY), 1.dp.toPx(), pathEffect = dash)
                        drawLine(Ridge.brand.copy(alpha = 0.55f), Offset(0f, botY), Offset(size.width, botY), 1.dp.toPx(), pathEffect = dash)
                    }

                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        recovery.days.forEach { slot ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Bottom,
                            ) {
                                Text(
                                    text = WeekReviewEngine.formatCompactClock(slot.sleepMin),
                                    style = RidgeType.tab.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                                    color = Ridge.inkMuted,
                                    maxLines = 1,
                                )
                                Spacer(Modifier.height(3.dp))
                                val mins = slot.sleepMin
                                if (mins != null) {
                                    val frac = ((mins - 240.0) / (570.0 - 240.0)).coerceIn(0.08, 1.0)
                                    val barH = (104.0 * frac).dp
                                    Box(
                                        modifier = Modifier
                                            .width(24.dp)
                                            .height(barH)
                                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                                            .background(if (slot.inTargetRange) Ridge.brand else Ridge.stateLow),
                                    )
                                } else {
                                    Spacer(Modifier.height(4.dp))
                                }
                            }
                        }
                    }
                }
            }

            // Sleep score ring row
            HorizontalDivider(color = Ridge.glassStroke)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "SLEEP SCORE",
                        style = RidgeType.eyebrow.copy(fontSize = 10.sp),
                        color = Ridge.inkSubtle,
                    )
                    Text(
                        text = recovery.restAvg?.let { "avg ${it.roundToInt()}" } ?: "—",
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = Ridge.brand,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    recovery.days.forEach { slot ->
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            SleepScoreMiniRing(score = slot.sleepScore)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    recovery.days.forEach { slot ->
                        Text(
                            text = slot.dayShort,
                            style = RidgeType.tab.copy(fontWeight = FontWeight.SemiBold),
                            color = Ridge.inkSubtle,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SleepScoreMiniRing(score: Int?) {
    val ringColor = when {
        score == null -> RidgeShade.cBEDCEB_a24
        score >= 80 -> Ridge.brand
        score >= 70 -> Ridge.stateModerate
        else -> Ridge.stateLow
    }
    Box(
        modifier = Modifier.size(34.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 3.5.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = RidgeShade.cBEDCEB_a24,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            if (score != null) {
                val sweep = (score.coerceIn(0, 100) / 100f) * 360f
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        Text(
            text = score?.toString() ?: "—",
            style = RidgeType.tab.copy(fontWeight = FontWeight.Bold),
            color = if (score != null) Ridge.ink else Ridge.inkSubtle,
        )
    }
}

@Composable
private fun BestHardestDayRow(
    best: WeekReviewEngine.HighlightDay,
    hardest: WeekReviewEngine.HighlightDay,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WeekReviewGlassCard(
            modifier = Modifier.weight(1f),
            borderColor = Ridge.brand.copy(alpha = 0.40f),
            contentPadding = PaddingValues(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "BEST DAY",
                    style = RidgeType.eyebrow.copy(fontSize = 10.sp),
                    color = WrMintLight,
                )
                Text(
                    text = best.dayName,
                    style = RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 22.sp),
                    color = Ridge.ink,
                )
                Text(
                    text = best.summary,
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                    color = Ridge.inkMuted,
                )
            }
        }

        WeekReviewGlassCard(
            modifier = Modifier.weight(1f),
            borderColor = Ridge.stateLow.copy(alpha = 0.40f),
            contentPadding = PaddingValues(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "HARDEST DAY",
                    style = RidgeType.eyebrow.copy(fontSize = 10.sp),
                    color = Ridge.stateLow,
                )
                Text(
                    text = hardest.dayName,
                    style = RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 22.sp),
                    color = Ridge.ink,
                )
                Text(
                    text = hardest.summary,
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                    color = Ridge.inkMuted,
                )
            }
        }
    }
}

@Composable
private fun GetYoungerReviewCard(summary: WeekReviewEngine.GetYoungerSummary) {
    WeekReviewGlassCard(borderColor = Ridge.brand.copy(alpha = 0.42f)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = summary.title,
                    style = RidgeType.titleSm.copy(fontSize = 20.sp, lineHeight = 24.sp),
                    color = Ridge.ink,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = summary.rangeDisplay,
                    style = RidgeType.titleSm.copy(fontSize = 16.sp, lineHeight = 20.sp),
                    color = Ridge.brand,
                )
            }
            Text(
                text = "Body age · ${summary.weekProgressLabel} · ${summary.caveat}",
                style = RidgeType.bodySm.copy(fontWeight = FontWeight.Normal),
                color = Ridge.inkMuted,
            )
            summary.drivers.forEach { d ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = d.label,
                        style = RidgeType.bodySm,
                        color = Ridge.ink,
                    )
                    Text(
                        text = d.transitionText,
                        style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                        color = directionColor(d.direction),
                    )
                }
            }
        }
    }
}

@Composable
internal fun BadgesReviewCard(
    badges: List<WeekReviewEngine.WeekReviewBadgePreview>,
    onOpenAchievements: () -> Unit,
) {
    WeekReviewGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Earned this week · ${badges.size}",
                    style = RidgeType.titleSm.copy(fontSize = 20.sp, lineHeight = 24.sp),
                    color = Ridge.ink,
                )
                Text(
                    text = "All badges ›",
                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                    color = Ridge.brand,
                    modifier = Modifier.clickable(role = Role.Button, onClick = onOpenAchievements),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                badges.forEach { b ->
                    Column(
                        modifier = Modifier.width(72.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        AchievementBadge(
                            tier = AchievementBadgeTier.fromId(b.tier),
                            state = AchievementBadgeState.UNLOCKED,
                            bigValue = b.bigText,
                            label = b.label,
                            size = 62.dp,
                            iconKey = b.iconKey,
                        )
                        Text(
                            text = b.dayShort,
                            style = RidgeType.tab,
                            color = Ridge.inkSubtle,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SageOneThingCard(sage: WeekReviewEngine.SageOneThing) {
    val shape = RoundedCornerShape(Ridge.radiusLg)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(RidgeShade.c1E4840_a80, RidgeShade.c10242A_aB3),
                ),
            )
            .border(1.dp, Ridge.brand.copy(alpha = 0.40f), shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Image(
                painter = painterResource(id = R.drawable.ridge_sage),
                contentDescription = null,
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape),
            )
            Text(
                text = "SAGE · ONE THING",
                style = RidgeType.eyebrow,
                color = WrMintLight,
            )
        }
        Text(
            text = sage.headline,
            style = RidgeType.body.copy(fontWeight = FontWeight.Medium),
            color = Ridge.ink,
        )
        Text(
            text = sage.sampleNote,
            style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
            color = Ridge.inkSubtle,
        )
    }
}

@Composable
private fun NextWeekActionCard(
    focusText: String,
    shareLabel: String,
    onOpenGoals: () -> Unit,
    onShare: () -> Unit,
) {
    WeekReviewGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Next week",
                style = RidgeType.titleSm.copy(fontSize = 20.sp, lineHeight = 24.sp),
                color = Ridge.ink,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = focusText,
                style = RidgeType.bodySm.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
                color = Ridge.inkMuted,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RidgeButton(
                    text = "Review goals",
                    onClick = onOpenGoals,
                    kind = RidgeButtonKind.Primary,
                    modifier = Modifier.weight(1.4f),
                )
                RidgeButton(
                    text = shareLabel,
                    onClick = onShare,
                    kind = RidgeButtonKind.Secondary,
                    icon = Icons.Filled.Share,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

// MARK: - Formatting Helpers (routed through Units.kt per D2-02)

private fun formatEffortOrbValue(effort100: Double, scale: EffortScale): String = when (scale) {
    EffortScale.HUNDRED -> "${effort100.roundToInt()}"
    EffortScale.WHOOP -> UnitFormatter.effortDisplay(effort100, scale)
}

private fun formatEffortDelta(delta100: Double, scale: EffortScale): String = when (scale) {
    EffortScale.HUNDRED -> formatSignedIntDelta(delta100)
    EffortScale.WHOOP -> {
        val scaled = UnitFormatter.effortValue(delta100, scale)
        when {
            abs(scaled) < 0.05 -> "0.0"
            scaled > 0 -> "+${String.format(Locale.US, "%.1f", scaled)}"
            else -> "−${String.format(Locale.US, "%.1f", abs(scaled))}"
        }
    }
}

private fun formatSignedIntDelta(delta: Double?): String {
    if (delta == null || !delta.isFinite()) return "—"
    val r = delta.roundToInt()
    return when {
        r > 0 -> "+$r"
        r < 0 -> "−${abs(r)}"
        else -> "0"
    }
}

private fun keyMetricDotColor(kind: WeekReviewEngine.KeyMetricKind): Color = when (kind) {
    WeekReviewEngine.KeyMetricKind.SLEEP_AVG_MIN -> WrSleepDot
    WeekReviewEngine.KeyMetricKind.RESTING_HR_BPM -> Ridge.dataHeart
    WeekReviewEngine.KeyMetricKind.HRV_MS -> Ridge.dataHrv
    WeekReviewEngine.KeyMetricKind.ACTIVE_MINUTES -> Ridge.effort
    WeekReviewEngine.KeyMetricKind.WORKOUTS_COUNT -> Ridge.effort
    WeekReviewEngine.KeyMetricKind.STEPS_PER_DAY -> Ridge.stateGood
    WeekReviewEngine.KeyMetricKind.STRESS_AVG -> Ridge.stateModerate
    WeekReviewEngine.KeyMetricKind.WEIGHT_KG -> Ridge.dataEnergy
    WeekReviewEngine.KeyMetricKind.MINDFUL_MINUTES -> Ridge.dataMindfulness
    WeekReviewEngine.KeyMetricKind.FOOD_KCAL_PER_DAY -> Ridge.dataEnergy
}

private fun directionColor(dir: WeekReviewEngine.DeltaDirection): Color = when (dir) {
    WeekReviewEngine.DeltaDirection.FAVORABLE -> Ridge.brand
    WeekReviewEngine.DeltaDirection.ATTENTION -> Ridge.stateLow
    WeekReviewEngine.DeltaDirection.NEUTRAL, WeekReviewEngine.DeltaDirection.NONE -> Ridge.inkSubtle
}

private fun formatKeyMetricValue(
    row: WeekReviewEngine.KeyMetricRow,
    bodyUnitSystem: UnitSystem,
): String {
    val v = row.current ?: return "—"
    return when (row.kind) {
        WeekReviewEngine.KeyMetricKind.SLEEP_AVG_MIN -> WeekReviewEngine.formatHoursMinutes(v)
        WeekReviewEngine.KeyMetricKind.RESTING_HR_BPM -> "${v.roundToInt()} bpm"
        WeekReviewEngine.KeyMetricKind.HRV_MS -> "${v.roundToInt()} ms"
        WeekReviewEngine.KeyMetricKind.ACTIVE_MINUTES -> "${v.roundToInt()}"
        WeekReviewEngine.KeyMetricKind.WORKOUTS_COUNT -> "${v.roundToInt()}"
        WeekReviewEngine.KeyMetricKind.STEPS_PER_DAY -> String.format(Locale.US, "%,d", v.roundToInt())
        WeekReviewEngine.KeyMetricKind.STRESS_AVG -> String.format(Locale.US, "%.1f /3", v)
        WeekReviewEngine.KeyMetricKind.WEIGHT_KG -> UnitFormatter.massFromKilograms(v, bodyUnitSystem)
        WeekReviewEngine.KeyMetricKind.MINDFUL_MINUTES -> "${v.roundToInt()}"
        WeekReviewEngine.KeyMetricKind.FOOD_KCAL_PER_DAY -> "${String.format(Locale.US, "%,d", v.roundToInt())} kcal"
    }
}

private fun formatKeyMetricDelta(
    row: WeekReviewEngine.KeyMetricRow,
    bodyUnitSystem: UnitSystem,
): String? {
    val d = row.delta ?: return null
    return when (row.kind) {
        WeekReviewEngine.KeyMetricKind.SLEEP_AVG_MIN -> {
            val r = d.roundToInt()
            when {
                r > 0 -> "+$r min"
                r < 0 -> "−${abs(r)} min"
                else -> "0 min"
            }
        }
        WeekReviewEngine.KeyMetricKind.STRESS_AVG -> {
            val r = (d * 10.0).roundToInt() / 10.0
            when {
                abs(r) < 0.05 -> "0.0"
                r > 0 -> "+${String.format(Locale.US, "%.1f", r)}"
                else -> "−${String.format(Locale.US, "%.1f", abs(r))}"
            }
        }
        WeekReviewEngine.KeyMetricKind.WEIGHT_KG -> {
            val converted = if (bodyUnitSystem == UnitSystem.IMPERIAL) UnitFormatter.kgToPounds(d) else d
            val r = (converted * 10.0).roundToInt() / 10.0
            when {
                abs(r) < 0.05 -> "0.0"
                r > 0 -> "+${String.format(Locale.US, "%.1f", r)}"
                else -> "−${String.format(Locale.US, "%.1f", abs(r))}"
            }
        }
        WeekReviewEngine.KeyMetricKind.STEPS_PER_DAY,
        WeekReviewEngine.KeyMetricKind.FOOD_KCAL_PER_DAY -> {
            val r = d.roundToInt()
            when {
                r > 0 -> "+${String.format(Locale.US, "%,d", r)}"
                r < 0 -> "−${String.format(Locale.US, "%,d", abs(r))}"
                else -> "0"
            }
        }
        else -> formatSignedIntDelta(d)
    }
}

private fun buildWeekShareFallbackText(
    report: WeekReviewEngine.WeekReviewReport,
    effortScale: EffortScale,
): String = buildString {
    appendLine("Noop Ridge · Week in review (${report.rangeLabel})")
    appendLine(report.headline)
    val c = report.chargeAvg.current?.roundToInt()?.toString() ?: "—"
    val e = report.effortAvg.current?.let { formatEffortOrbValue(it, effortScale) } ?: "—"
    val r = report.restAvg.current?.roundToInt()?.toString() ?: "—"
    appendLine("Charge $c · Effort $e · Rest $r")
    if (report.goals.hasWeeklyGoals) {
        appendLine("Goals: ${report.goals.weeklyHitCount} of ${report.goals.weeklyTotalCount} hit")
    }
    append("Built on device · Estimates, not a diagnosis.")
}
