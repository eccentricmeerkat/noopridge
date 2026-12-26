package com.noop.ui

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.analytics.AchievementCatalog
import com.noop.analytics.AchievementCelebrations
import com.noop.analytics.AchievementEngine
import com.noop.analytics.AchievementSyncWorker
import com.noop.data.AchievementPrefs
import com.noop.data.AchievementRow
import com.noop.data.GoalPrefs
import com.noop.ui.ridge.AchievementBadge
import com.noop.ui.ridge.AchievementBadgeGlyph
import com.noop.ui.ridge.AchievementBadgeState
import com.noop.ui.ridge.AchievementBadgeTier
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeBackButton
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import com.noop.ui.ridge.RidgeSheet
import com.noop.ui.ridge.RidgeToggle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Display item for a single badge on [AchievementsScreenContent]. */
internal data class AchievementBadgeItem(
    val id: String,
    val tier: AchievementBadgeTier,
    val state: AchievementBadgeState,
    val bigValue: String,
    val badgeLabel: String,
    val iconKey: String,
    val title: String,
    val description: String,
    /** RS-11d: what the badge's vague words count, from [com.noop.analytics.AchievementExplainers]. */
    val explainer: String? = null,
    val whereLabel: String,
    val groupTitle: String,
    val categoryId: String,
    val progress: Float,
    val unlockedAt: Long?,
    val whenLabel: String,
    val statLabel: String,
)

/** Grouped badges inside a category card. */
internal data class AchievementGroupUi(
    val title: String,
    val earnedCount: Int,
    val totalCount: Int,
    val items: List<AchievementBadgeItem>,
)

/** Collapsible category section on [AchievementsScreenContent]. */
internal data class AchievementCategoryUi(
    val id: String,
    val title: String,
    val iconKey: String,
    val accent: Color,
    val earnedCount: Int,
    val totalCount: Int,
    val groups: List<AchievementGroupUi>,
)

/** Per-tier count shown in the 5-column summary strip (`Achievements.dc.html`). */
internal data class TierSummaryCount(
    val tier: AchievementBadgeTier,
    val earnedCount: Int,
)

/** Pure, stateless UI model for [AchievementsScreenContent] (used by Roborazzi snapshots too). */
internal data class AchievementsUiState(
    val earnedCount: Int = 0,
    val totalCount: Int = AchievementCatalog.ALL.size,
    val latestLabel: String? = null,
    val tierCounts: List<TierSummaryCount> = AchievementBadgeTier.entries.map { TierSummaryCount(it, 0) },
    val nextBadge: AchievementBadgeItem? = null,
    val latestShelf: List<AchievementBadgeItem> = emptyList(),
    val personalRecords: List<AchievementEngine.PersonalRecord> = emptyList(),
    val streaks: List<AchievementEngine.StreakStat> = emptyList(),
    val notableStats: List<AchievementEngine.NotableStat> = emptyList(),
    val categories: List<AchievementCategoryUi> = emptyList(),
    val expandedCategoryIds: Set<String> = emptySet(),
    val notableStatsExpanded: Boolean = true,
    val selectedTierFilter: AchievementBadgeTier? = null,
    val selectedBadge: AchievementBadgeItem? = null,
    val pinnedWidgetBadgeId: String? = null,
    val badgesEnabled: Boolean = true,
) {
    companion object {
        private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

        /** Build [AchievementsUiState] from persisted [AchievementRow]s and computed stats. */
        fun fromData(
            rows: List<AchievementRow>,
            personalRecords: List<AchievementEngine.PersonalRecord>,
            streaks: List<AchievementEngine.StreakStat>,
            notableStats: List<AchievementEngine.NotableStat>,
            expandedCategoryIds: Set<String>,
            notableStatsExpanded: Boolean,
            selectedTierFilter: AchievementBadgeTier?,
            selectedBadgeId: String?,
            pinnedWidgetBadgeId: String? = null,
            badgesEnabled: Boolean,
            zoneId: ZoneId = ZoneId.systemDefault(),
        ): AchievementsUiState {
            val rowById = rows.associateBy { it.id }
            val allItems = AchievementCatalog.ALL.map { def ->
                val row = rowById[def.id]
                val tier = AchievementBadgeTier.fromCatalog(def.tier)
                val unlockedAt = row?.unlockedAt
                val progress = (row?.progress ?: 0.0).toFloat().coerceIn(0f, 1f)
                val state = when {
                    unlockedAt != null -> AchievementBadgeState.UNLOCKED
                    progress > 0f -> AchievementBadgeState.IN_PROGRESS
                    else -> AchievementBadgeState.LOCKED
                }
                val whenStr = unlockedAt?.let {
                    Instant.ofEpochSecond(it).atZone(zoneId).toLocalDate().format(shortDate)
                }.orEmpty()
                val statStr = if (unlockedAt != null) whenStr else "${(progress * 100f).roundToInt()}%"
                AchievementBadgeItem(
                    id = def.id,
                    tier = tier,
                    state = state,
                    bigValue = def.bigValue,
                    badgeLabel = def.badgeLabel,
                    iconKey = def.iconKey,
                    title = def.title,
                    description = def.description,
                    explainer = com.noop.analytics.AchievementExplainers.lineFor(def),
                    whereLabel = "${def.groupTitle} · ${def.category.title}",
                    groupTitle = def.groupTitle,
                    categoryId = def.category.id,
                    progress = if (unlockedAt != null) 1f else progress,
                    unlockedAt = unlockedAt,
                    whenLabel = whenStr,
                    statLabel = statStr,
                )
            }

            val earnedItems = allItems.filter { it.state == AchievementBadgeState.UNLOCKED }
            val latestItem = earnedItems.maxByOrNull { it.unlockedAt ?: Long.MIN_VALUE }

            val tierCounts = AchievementBadgeTier.entries.map { tier ->
                TierSummaryCount(tier, earnedItems.count { it.tier == tier })
            }

            val latestShelf = AchievementBadgeTier.entries.mapNotNull { tier ->
                earnedItems
                    .filter { it.tier == tier }
                    .maxByOrNull { it.unlockedAt ?: Long.MIN_VALUE }
            }.sortedByDescending { it.unlockedAt ?: Long.MIN_VALUE }

            val nextBadge = allItems
                .filter { it.state != AchievementBadgeState.UNLOCKED }
                .maxWithOrNull(compareBy<AchievementBadgeItem> { it.progress }.thenByDescending { -it.tier.ordinal })

            val filteredItems = if (selectedTierFilter != null) {
                allItems.filter { it.tier == selectedTierFilter }
            } else {
                allItems
            }

            val categories = AchievementCatalog.Category.entries.mapNotNull { cat ->
                val catItems = filteredItems.filter { it.categoryId == cat.id }
                if (catItems.isEmpty()) return@mapNotNull null
                val groups = catItems.groupBy { it.groupTitle }.map { (groupTitle, items) ->
                    AchievementGroupUi(
                        title = groupTitle,
                        earnedCount = items.count { it.state == AchievementBadgeState.UNLOCKED },
                        totalCount = items.size,
                        items = items,
                    )
                }
                AchievementCategoryUi(
                    id = cat.id,
                    title = cat.title,
                    iconKey = cat.iconKey,
                    accent = Color(cat.accentHex),
                    earnedCount = catItems.count { it.state == AchievementBadgeState.UNLOCKED },
                    totalCount = catItems.size,
                    groups = groups,
                )
            }

            return AchievementsUiState(
                earnedCount = earnedItems.size,
                totalCount = allItems.size,
                latestLabel = latestItem?.whenLabel?.takeIf { it.isNotBlank() },
                tierCounts = tierCounts,
                nextBadge = nextBadge,
                latestShelf = latestShelf,
                personalRecords = personalRecords,
                streaks = streaks,
                notableStats = notableStats,
                categories = categories,
                expandedCategoryIds = expandedCategoryIds,
                notableStatsExpanded = notableStatsExpanded,
                selectedTierFilter = selectedTierFilter,
                selectedBadge = selectedBadgeId?.let { id -> allItems.firstOrNull { it.id == id } },
                pinnedWidgetBadgeId = pinnedWidgetBadgeId,
                badgesEnabled = badgesEnabled,
            )
        }

        /** Deterministic populated sample for Roborazzi visual snapshots (`Achievements.dc.html`). */
        fun sampleForSnapshot(): AchievementsUiState {
            val now = 1_765_238_400L // 2025-12-09 UTC
            val sampleUnlocked = setOf(
                "steps_day_10k",
                "steps_day_15k",
                "steps_day_20k",
                "steps_total_100k",
                "steps_total_250k",
                "workouts_10",
                "workouts_25",
                "run_longest_5k",
                "run_longest_10k",
                "run_longest_21k",
                "sleep_7h_total_10",
                "sleep_7h_streak_3",
                "sleep_7h_streak_7",
                "sleep_7h_streak_14",
                "rest_perfect_90",
                "deep_sleep_90m",
                "charge_80_total_10",
                "charge_80_streak_7",
                "days_data_7",
                "days_data_30",
                "days_data_100",
                "days_data_1000",
                "mind_sessions_1",
                "mind_sessions_10",
                "first_goal_set",
                "weekly_goals_1",
                "weekly_goals_5",
            )
            val rows = AchievementCatalog.ALL.mapIndexed { idx, def ->
                val unlocked = def.id in sampleUnlocked
                val prog = when {
                    unlocked -> 1.0
                    def.id == "steps_day_25k" -> 0.97
                    else -> ((idx * 17) % 75) / 100.0
                }
                AchievementRow(
                    id = def.id,
                    tier = def.tier.id,
                    unlockedAt = if (unlocked) now - (idx * 86_400L) else null,
                    progress = prog,
                    bestValue = if (unlocked) def.threshold else def.threshold * prog,
                    notified = true,
                    updatedAt = now,
                )
            }
            return fromData(
                rows = rows,
                personalRecords = listOf(
                    AchievementEngine.PersonalRecord("pr_workouts_week", "Most workouts in a week", "w/c 12 Oct", "5", 5.0),
                    AchievementEngine.PersonalRecord("pr_steps_day", "Most steps in a day", "3 Aug", "24,310", 24310.0),
                    AchievementEngine.PersonalRecord("pr_longest_run", "Longest run", "19 Oct", "21.1 km", 21.1),
                    AchievementEngine.PersonalRecord("pr_goal_weeks", "Longest run of goal weeks", "Nov 2026", "3 weeks", 3.0),
                ),
                streaks = listOf(
                    AchievementEngine.StreakStat("streak_sleep_7h", "18 nights", "7 h+ sleep", 0xFF59ECAA, "moon", 18),
                    AchievementEngine.StreakStat("streak_charge_60", "4 days", "Charge 60+", 0xFFE8B84F, "bolt", 4),
                    AchievementEngine.StreakStat("streak_effort_65", "1 day", "Effort 65+", 0xFF6BA1FD, "dumbbell", 1),
                ),
                notableStats = listOf(
                    AchievementEngine.NotableStat("ns_low_rhr", "Lowest resting HR", "14 Oct", "51 bpm", "heart", false),
                    AchievementEngine.NotableStat("ns_high_rhr", "Highest resting HR", "22 Aug", "69 bpm", "heart", true),
                    AchievementEngine.NotableStat("ns_low_hrv", "Lowest HRV", "19 Nov", "28 ms", "wave", false),
                    AchievementEngine.NotableStat("ns_high_hrv", "Highest HRV", "4 Oct", "62 ms", "wave", true),
                    AchievementEngine.NotableStat("ns_max_hr", "Max heart rate", "12 Oct · tempo run", "179 bpm", "heart", true),
                    AchievementEngine.NotableStat("ns_longest_sleep", "Longest sleep", "2 Aug", "9 h 54", "moon", true),
                    AchievementEngine.NotableStat("ns_low_charge", "Lowest Charge", "11 Sep", "19", "bolt", false),
                ),
                expandedCategoryIds = setOf(AchievementCatalog.Category.STEPS_AND_WORKOUTS.id),
                notableStatsExpanded = true,
                selectedTierFilter = null,
                selectedBadgeId = null,
                badgesEnabled = true,
                zoneId = ZoneId.of("UTC"),
            )
        }
    }
}

/** A one-shot request to open [AchievementsScreen] on one badge's detail, set just before navigating there. */
internal object AchievementsOpenRequest {
    private val pending = mutableStateOf<String?>(null)

    var badgeId: String?
        get() = pending.value
        set(value) {
            pending.value = value
        }

    /** The requested badge, cleared so a later visit opens on the plain list. */
    fun take(): String? = pending.value.also { pending.value = null }
}

/**
 * Full-screen Ridge 2.0 Achievements screen (`Achievements.dc.html`, Ridge-S12).
 *
 * Evaluates local Room history silently on first launch (`notified = true`), observes live
 * [AchievementRow] updates, and surfaces pending live unlock celebrations via [GoalReachedDialog].
 */
@Composable
fun AchievementsScreen(
    vm: AppViewModel,
    onBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val handleBack: () -> Unit = {
        if (onBack != null) onBack() else backDispatcher?.onBackPressed()
    }

    val rows by vm.repo.achievementsAllFlow().collectAsStateWithLifecycle(initialValue = emptyList())

    var personalRecords by remember { mutableStateOf<List<AchievementEngine.PersonalRecord>>(emptyList()) }
    var streaks by remember { mutableStateOf<List<AchievementEngine.StreakStat>>(emptyList()) }
    var notableStats by remember { mutableStateOf<List<AchievementEngine.NotableStat>>(emptyList()) }
    var expandedCategories by remember {
        mutableStateOf(setOf(AchievementCatalog.Category.STEPS_AND_WORKOUTS.id))
    }
    var notableExpanded by remember { mutableStateOf(true) }
    var selectedTierFilter by remember { mutableStateOf<AchievementBadgeTier?>(null) }
    // The Today widget's picker and celebration pop-up open this screen on the badge they picked.
    var selectedBadgeId by remember { mutableStateOf(AchievementsOpenRequest.take()) }
    val pendingBadgeId = AchievementsOpenRequest.badgeId
    LaunchedEffect(pendingBadgeId) {
        if (pendingBadgeId != null) {
            selectedBadgeId = AchievementsOpenRequest.take()
        }
    }
    var pinnedWidgetBadgeId by remember { mutableStateOf(AchievementPrefs.pinnedWidgetAchievementId(context)) }
    var badgesEnabled by remember { mutableStateOf(AchievementPrefs.enabled(context)) }
    var activeCelebrationRow by remember { mutableStateOf<AchievementRow?>(null) }

    // Run idempotent evaluation + compute PRs / streaks / notable stats off the main thread.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            AchievementSyncWorker.evaluateAndPersist(context, vm.repo)
            val input = AchievementSyncWorker.loadInput(vm.repo)
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val distUnit = UnitPrefs.distanceSystem(context)
            val weekStart = GoalPrefs.weekStart(context)
            val prs = AchievementEngine.computePersonalRecords(input, distUnit, weekStart, zone)
            val sk = AchievementEngine.computeStreaks(input, today, zone)
            val ns = AchievementEngine.computeNotableStats(input, today, zone)
            // RS-11d (B11.1): celebrate only the newest unlock from the last two weeks, and mark the whole backlog seen
            // so the next visit does not replay an older one.
            val nowSec = System.currentTimeMillis() / 1000L
            val unseen = vm.repo.achievementsPendingNotification()
            val pending = AchievementCelebrations.pick(unseen, nowSec)
            if (unseen.isNotEmpty()) vm.repo.markAllUnlockedAchievementsNotified(nowSec)
            withContext(Dispatchers.Main) {
                personalRecords = prs
                streaks = sk
                notableStats = ns
                if (badgesEnabled && GoalPrefs.notifNewBadge(context)) {
                    activeCelebrationRow = pending
                }
            }
        }
    }

    val uiState = remember(
        rows,
        personalRecords,
        streaks,
        notableStats,
        expandedCategories,
        notableExpanded,
        selectedTierFilter,
        selectedBadgeId,
        pinnedWidgetBadgeId,
        badgesEnabled,
    ) {
        AchievementsUiState.fromData(
            rows = rows,
            personalRecords = personalRecords,
            streaks = streaks,
            notableStats = notableStats,
            expandedCategoryIds = expandedCategories,
            notableStatsExpanded = notableExpanded,
            selectedTierFilter = selectedTierFilter,
            selectedBadgeId = selectedBadgeId,
            pinnedWidgetBadgeId = pinnedWidgetBadgeId,
            badgesEnabled = badgesEnabled,
        )
    }

    AchievementsScreenContent(
        state = uiState,
        onBack = handleBack,
        onSelectBadge = { selectedBadgeId = it.id },
        onDismissSheet = { selectedBadgeId = null },
        onTogglePinToToday = { badge ->
            val nextId = if (pinnedWidgetBadgeId == badge.id) null else badge.id
            pinnedWidgetBadgeId = nextId
            AchievementPrefs.setPinnedWidgetAchievementId(context, nextId)
            if (nextId != null) {
                val layout = TodayWidgetLayoutPrefs.load(context)
                val hasAch = layout.widgets.any { it.type == TodayWidgetType.ACHIEVEMENT_TARGET }
                val updatedWidgets = if (hasAch) {
                    var updated = false
                    layout.widgets.map { w ->
                        if (!updated && w.type == TodayWidgetType.ACHIEVEMENT_TARGET) {
                            updated = true
                            w.copy(badgeId = nextId)
                        } else {
                            w
                        }
                    }
                } else {
                    layout.widgets + TodayWidgetPlacement(
                        id = "a1",
                        type = TodayWidgetType.ACHIEVEMENT_TARGET,
                        size = TodayWidgetSize.PILL_1X1,
                        badgeId = nextId,
                    )
                }
                TodayWidgetLayoutPrefs.save(context, layout.copy(widgets = updatedWidgets))
            }
        },
        onToggleCategory = { id ->
            expandedCategories = if (id in expandedCategories) expandedCategories - id else expandedCategories + id
        },
        onToggleAllCategories = {
            val allIds = uiState.categories.map { it.id }.toSet()
            expandedCategories = if (expandedCategories.containsAll(allIds)) emptySet() else allIds
        },
        onToggleNotableStats = { notableExpanded = !notableExpanded },
        onToggleTierFilter = { tier ->
            selectedTierFilter = if (selectedTierFilter == tier) null else tier
            // RS-11d: a filter opens every category once; after that each can still be collapsed by hand.
            if (selectedTierFilter != null) expandedCategories = uiState.categories.map { it.id }.toSet()
        },
        onToggleEnabled = { on ->
            badgesEnabled = on
            AchievementPrefs.setEnabled(context, on)
        },
    )

    activeCelebrationRow?.let { celebrationRow ->
        val def = AchievementCatalog.byId(celebrationRow.id)
        if (def != null) {
            GoalReachedDialog(
                celebration = GoalCelebration.fromAchievement(def),
                onOpenAchievements = {
                    val id = celebrationRow.id
                    activeCelebrationRow = null
                    selectedBadgeId = id
                    scope.launch(Dispatchers.IO) { vm.repo.markAchievementNotified(id) }
                },
                onDismiss = {
                    val id = celebrationRow.id
                    activeCelebrationRow = null
                    scope.launch(Dispatchers.IO) { vm.repo.markAchievementNotified(id) }
                },
            )
        }
    }
}

/**
 * Pure, stateless content of [AchievementsScreen], exposed `internal` for Roborazzi visual snapshots.
 */
@Composable
internal fun AchievementsScreenContent(
    state: AchievementsUiState,
    onBack: () -> Unit = {},
    onSelectBadge: (AchievementBadgeItem) -> Unit = {},
    onDismissSheet: () -> Unit = {},
    onTogglePinToToday: (AchievementBadgeItem) -> Unit = {},
    onToggleCategory: (String) -> Unit = {},
    onToggleAllCategories: () -> Unit = {},
    onToggleNotableStats: () -> Unit = {},
    onToggleTierFilter: (AchievementBadgeTier) -> Unit = {},
    onToggleEnabled: (Boolean) -> Unit = {},
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Ridge.bg100),
    ) {
        // RS-11d (B11): the mountain backdrop is part of the scrolling content, so it moves 1:1 with the page (no parallax).
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Box(modifier = Modifier.fillMaxWidth()) {
                // Mountain ridge backdrop matching Achievements.dc.html
                Image(
                    painter = painterResource(id = R.drawable.ridge_goals_hero),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    alpha = 0.52f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(390.dp)
                        .background(
                            Brush.verticalGradient(
                                0.0f to Ridge.bg100.copy(alpha = 0.35f),
                                0.92f to Ridge.bg100,
                                1.0f to Ridge.bg100,
                            ),
                        ),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pageStatusBarPadding()
                        .navigationBarsPadding()
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = 12.dp,
                            bottom = 48.dp + BottomBarStyleStore.barHeightForContent(),
                        ),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Header
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RidgeBackButton(onClick = onBack, description = "Back")
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Achievements",
                                style = RidgeType.titleLg,
                                color = Ridge.ink,
                                modifier = Modifier.semantics { heading() },
                            )
                            Text(
                                text = "Earned from your own data, on this device",
                                style = RidgeType.bodySm,
                                color = Ridge.inkMuted,
                            )
                        }
                    }

                    if (state.badgesEnabled) {
                        // 1. Summary card with 5-tier strip & Next badge
                        AchievementsSummaryCard(
                            state = state,
                            onToggleTierFilter = onToggleTierFilter,
                            onSelectBadge = onSelectBadge,
                        )

                        // 2. Latest earned · one of each tier
                        if (state.latestShelf.isNotEmpty()) {
                            LatestEarnedShelfSection(
                                shelf = state.latestShelf,
                                onSelectBadge = onSelectBadge,
                            )
                        }

                        // 3. Personal records
                        if (state.personalRecords.isNotEmpty()) {
                            PersonalRecordsSection(records = state.personalRecords)
                        }

                        // 4. Notable stats (Streaks + 90-day extremes)
                        if (state.streaks.isNotEmpty() || state.notableStats.isNotEmpty()) {
                            NotableStatsCard(
                                streaks = state.streaks,
                                notableStats = state.notableStats,
                                expanded = state.notableStatsExpanded,
                                onToggle = onToggleNotableStats,
                            )
                        }

                        // 5. Filterable categories & badge grids
                        CategoriesSection(
                            categories = state.categories,
                            expandedIds = state.expandedCategoryIds,
                            selectedTierFilter = state.selectedTierFilter,
                            onClearFilter = { state.selectedTierFilter?.let(onToggleTierFilter) },
                            onToggleCategory = onToggleCategory,
                            onToggleAll = onToggleAllCategories,
                            onSelectBadge = onSelectBadge,
                        )
                    } else {
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(20.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Achievements are hidden",
                                    style = RidgeType.titleSm,
                                    color = Ridge.ink,
                                )
                                Text(
                                    text = "Your earned badges and records stay safely on this device. Switch them back on below whenever you like.",
                                    style = RidgeType.body,
                                    color = Ridge.inkMuted,
                                )
                            }
                        }
                    }

                    // 6. Master visibility switch (Achievements.dc.html:120-122)
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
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
                                    text = "Badges, streaks and records",
                                    style = RidgeType.body.copy(fontWeight = FontWeight.Medium),
                                    color = Ridge.ink,
                                )
                                Text(
                                    text = "Worked out on this device from your own data. Turn off to hide them everywhere.",
                                    style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
                                    color = Ridge.inkMuted,
                                )
                            }
                            RidgeToggle(
                                checked = state.badgesEnabled,
                                onCheckedChange = onToggleEnabled,
                                contentDescription = "Badges, streaks and records",
                            )
                        }
                    }
                }
            }
        }
    }

    // Badge detail bottom sheet (Achievements.dc.html:127-141)
    state.selectedBadge?.let { badge ->
        BadgeDetailSheet(
            badge = badge,
            isPinnedToToday = state.pinnedWidgetBadgeId == badge.id,
            onTogglePinToToday = { onTogglePinToToday(badge) },
            onDismiss = onDismissSheet,
        )
    }
}

@Composable
private fun AchievementsSummaryCard(
    state: AchievementsUiState,
    onToggleTierFilter: (AchievementBadgeTier) -> Unit,
    onSelectBadge: (AchievementBadgeItem) -> Unit,
) {
    val shape = RoundedCornerShape(Ridge.radiusLg)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Ridge.glassFill)
            .border(1.dp, RidgeShade.cF2C14E.copy(alpha = 0.30f), shape)
            .padding(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "${state.earnedCount} badges",
                        style = RidgeType.titleSm.copy(fontSize = 24.sp, lineHeight = 28.sp),
                        color = Ridge.ink,
                    )
                    Text(
                        text = " /${state.totalCount}",
                        style = RidgeType.bodySm,
                        color = Ridge.inkMuted,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
                if (!state.latestLabel.isNullOrBlank()) {
                    Text(
                        text = "latest · ${state.latestLabel}",
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp),
                        color = Ridge.inkMuted,
                    )
                }
            }

            // 5-tier summary strip (Blue, Bronze, Silver, Gold, Platinum) — tap to filter grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                state.tierCounts.forEach { tc ->
                    val selected = state.selectedTierFilter == tc.tier
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) tc.tier.accent.copy(alpha = 0.14f) else Color.Transparent,
                            )
                            .border(
                                width = if (selected) 1.dp else 0.dp,
                                color = if (selected) tc.tier.accent.copy(alpha = 0.6f) else Color.Transparent,
                                shape = RoundedCornerShape(12.dp),
                            )
                            .clickable(role = Role.Button) { onToggleTierFilter(tc.tier) }
                            .padding(vertical = 6.dp, horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        TierPill(tier = tc.tier)
                        Text(
                            text = tc.earnedCount.toString(),
                            style = RidgeType.titleSm.copy(fontSize = 16.sp, lineHeight = 20.sp),
                            color = Ridge.ink,
                        )
                        Text(
                            text = tc.tier.subtitle,
                            style = RidgeType.tab.copy(fontSize = 10.sp, lineHeight = 13.sp),
                            color = Ridge.inkSubtle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            // Next closest badge row
            state.nextBadge?.let { next ->
                HorizontalDivider(color = Ridge.glassStroke)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { onSelectBadge(next) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AchievementBadge(
                        tier = next.tier,
                        state = next.state,
                        bigValue = next.bigValue,
                        label = next.badgeLabel,
                        size = 52.dp,
                        iconKey = next.iconKey,
                        progress = next.progress,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Next: ${next.title}",
                            style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                            color = Ridge.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        ProgressBarTrack(
                            progress = next.progress,
                            accent = next.tier.accent,
                            height = 8.dp,
                        )
                        Text(
                            text = "${(next.progress * 100f).roundToInt()}% of the way there",
                            style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
                            color = Ridge.inkMuted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LatestEarnedShelfSection(
    shelf: List<AchievementBadgeItem>,
    onSelectBadge: (AchievementBadgeItem) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "LATEST EARNED · ONE OF EACH TIER",
            style = RidgeType.eyebrow,
            color = Ridge.inkSubtle,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Top,
            ) {
                shelf.take(5).forEach { item ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(role = Role.Button) { onSelectBadge(item) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        AchievementBadge(
                            tier = item.tier,
                            state = AchievementBadgeState.UNLOCKED,
                            bigValue = item.bigValue,
                            label = item.badgeLabel,
                            size = 62.dp,
                            iconKey = item.iconKey,
                            contentDescription = "${item.title}, earned ${item.whenLabel}",
                        )
                        Text(
                            text = item.whenLabel,
                            style = RidgeType.tab.copy(fontSize = 10.sp, lineHeight = 13.sp),
                            color = Ridge.inkSubtle,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonalRecordsSection(
    records: List<AchievementEngine.PersonalRecord>,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "PERSONAL RECORDS",
            style = RidgeType.eyebrow,
            color = Ridge.inkSubtle,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                records.forEachIndexed { idx, pr ->
                    if (idx > 0) HorizontalDivider(color = Ridge.glassStroke)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AchievementBadgeGlyph(
                            iconKey = "trophy",
                            tint = RidgeShade.cF2C14E,
                            modifier = Modifier.size(22.dp),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = pr.name,
                                style = RidgeType.body.copy(fontWeight = FontWeight.Medium),
                                color = Ridge.ink,
                            )
                            Text(
                                text = pr.whenLabel,
                                style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
                                color = Ridge.inkMuted,
                            )
                        }
                        Text(
                            text = pr.valueText,
                            style = RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 22.sp),
                            color = Ridge.ink,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NotableStatsCard(
    streaks: List<AchievementEngine.StreakStat>,
    notableStats: List<AchievementEngine.NotableStat>,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(0.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onToggle)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Notable stats",
                        style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                        color = Ridge.ink,
                    )
                    Text(
                        text = "Streaks and personal extremes · last 90 days",
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
                        color = Ridge.inkMuted,
                    )
                }
                ChevronDownIcon(rotated = expanded)
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    HorizontalDivider(color = Ridge.glassStroke)

                    if (streaks.isNotEmpty()) {
                        EyebrowDivider(label = "STREAKS")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            streaks.forEach { sk ->
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    HexIconBadge(
                                        iconKey = sk.iconKey,
                                        accent = Color(sk.accentHex),
                                        size = 44.dp,
                                    )
                                    Text(
                                        text = sk.valueText,
                                        style = RidgeType.titleSm.copy(fontSize = 17.sp, lineHeight = 22.sp),
                                        color = Ridge.ink,
                                        textAlign = TextAlign.Center,
                                    )
                                    Text(
                                        text = sk.subtitle,
                                        style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
                                        color = Ridge.inkMuted,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                    }

                    if (notableStats.isNotEmpty()) {
                        EyebrowDivider(label = "NOTABLE STATS")
                        Column(modifier = Modifier.fillMaxWidth()) {
                            notableStats.forEachIndexed { idx, stat ->
                                if (idx > 0) HorizontalDivider(color = Ridge.glassStroke)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    HexIconBadge(
                                        iconKey = stat.iconKey,
                                        accent = RidgeShade.cF2C14E,
                                        size = 38.dp,
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = stat.name,
                                            style = RidgeType.body.copy(fontWeight = FontWeight.Medium),
                                            color = Ridge.ink,
                                        )
                                        Text(
                                            text = stat.whenLabel,
                                            style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
                                            color = Ridge.inkMuted,
                                        )
                                    }
                                    Text(
                                        text = stat.valueText,
                                        style = RidgeType.titleSm.copy(fontSize = 19.sp, lineHeight = 24.sp),
                                        color = Ridge.ink,
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = "Extremes cover the last 90 days. Charge is shown on a 0–100 scale.",
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal),
                        color = Ridge.inkSubtle,
                    )
                }
            }
        }
    }
}

@Composable
internal fun CategoriesSection(
    categories: List<AchievementCategoryUi>,
    expandedIds: Set<String>,
    selectedTierFilter: AchievementBadgeTier?,
    onClearFilter: () -> Unit,
    onToggleCategory: (String) -> Unit,
    onToggleAll: () -> Unit,
    onSelectBadge: (AchievementBadgeItem) -> Unit,
) {
    val allExpanded = categories.isNotEmpty() && categories.all { it.id in expandedIds }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "${categories.size} CATEGORIES",
                    style = RidgeType.eyebrow,
                    color = Ridge.inkSubtle,
                )
                if (selectedTierFilter != null) {
                    Text(
                        text = "· ${selectedTierFilter.displayName} only ✕",
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = selectedTierFilter.accent,
                        modifier = Modifier.clickable(role = Role.Button, onClick = onClearFilter),
                    )
                }
            }
            Text(
                text = if (allExpanded) "Collapse all" else "Expand all",
                style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                color = Ridge.brand,
                modifier = Modifier
                    .clickable(role = Role.Button, onClick = onToggleAll)
                    .padding(vertical = 4.dp),
            )
        }

        categories.forEach { cat ->
            val isOpen = cat.id in expandedIds
            CategoryCard(
                category = cat,
                expanded = isOpen,
                onToggle = { onToggleCategory(cat.id) },
                onSelectBadge = onSelectBadge,
            )
        }
    }
}

@Composable
private fun CategoryCard(
    category: AchievementCategoryUi,
    expanded: Boolean,
    onToggle: () -> Unit,
    onSelectBadge: (AchievementBadgeItem) -> Unit,
) {
    val ratio = if (category.totalCount > 0) category.earnedCount.toFloat() / category.totalCount else 0f

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(0.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(category.accent.copy(alpha = 0.14f))
                        .border(1.dp, category.accent.copy(alpha = 0.34f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    AchievementBadgeGlyph(
                        iconKey = category.iconKey,
                        tint = category.accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Text(
                            text = category.title,
                            style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                            color = Ridge.ink,
                        )
                        Text(
                            text = "${category.earnedCount} of ${category.totalCount}",
                            style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                            color = Ridge.inkMuted,
                        )
                    }
                    ProgressBarTrack(progress = ratio, accent = category.accent, height = 4.dp)
                }
                ChevronDownIcon(rotated = expanded)
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    HorizontalDivider(color = Ridge.glassStroke)
                    category.groups.forEach { group ->
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = group.title.uppercase(),
                                    style = RidgeType.eyebrow.copy(letterSpacing = 0.08.em),
                                    color = Ridge.inkSubtle,
                                )
                                Text(
                                    text = "${group.earnedCount}/${group.totalCount}",
                                    style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                    color = Ridge.inkMuted,
                                )
                            }

                            // 3-column badge grid matching Achievements.dc.html:103
                            group.items.chunked(3).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    rowItems.forEach { item ->
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable(role = Role.Button) { onSelectBadge(item) }
                                                .padding(vertical = 2.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            AchievementBadge(
                                                tier = item.tier,
                                                state = item.state,
                                                bigValue = item.bigValue,
                                                label = item.badgeLabel,
                                                size = 84.dp,
                                                iconKey = item.iconKey,
                                                progress = item.progress,
                                                showProgressBar = item.state == AchievementBadgeState.IN_PROGRESS,
                                                contentDescription = "${item.title}, ${item.statLabel}",
                                            )
                                            Text(
                                                text = item.title,
                                                style = RidgeType.tab.copy(fontSize = 11.sp, lineHeight = 14.sp),
                                                color = Ridge.inkMuted,
                                                textAlign = TextAlign.Center,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = item.statLabel,
                                                style = RidgeType.tab.copy(fontSize = 10.sp, lineHeight = 13.sp),
                                                color = Ridge.inkSubtle,
                                            )
                                        }
                                    }
                                    repeat(3 - rowItems.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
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
private fun BadgeDetailSheet(
    badge: AchievementBadgeItem,
    isPinnedToToday: Boolean = false,
    onTogglePinToToday: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    // A badge is looked at against the list it came from, so the page is dimmed less than under other sheets.
    RidgeSheet(onDismiss = onDismiss, top = RidgeShade.c1D2F38, scrim = Ridge.sheetScrim.copy(alpha = 0.35f)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AchievementBadge(
                tier = badge.tier,
                state = badge.state,
                bigValue = badge.bigValue,
                label = badge.badgeLabel,
                size = 150.dp,
                iconKey = badge.iconKey,
                progress = badge.progress,
            )
            TierPill(tier = badge.tier)
            Text(
                text = badge.title,
                style = RidgeType.titleSm.copy(fontSize = 26.sp, lineHeight = 30.sp),
                color = Ridge.ink,
                textAlign = TextAlign.Center,
            )
            Text(
                text = badge.whereLabel.uppercase(),
                style = RidgeType.eyebrow.copy(letterSpacing = 0.06.em),
                color = Ridge.inkSubtle,
                textAlign = TextAlign.Center,
            )
            Text(
                text = buildString {
                    append(badge.description)
                    if (badge.state == AchievementBadgeState.UNLOCKED && badge.whenLabel.isNotBlank()) {
                        append(" Earned ")
                        append(badge.whenLabel)
                        append(".")
                    }
                },
                style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = Ridge.inkMuted,
                textAlign = TextAlign.Center,
            )
            badge.explainer?.let {
                Text(
                    text = it,
                    style = RidgeType.bodySm.copy(lineHeight = 18.sp),
                    color = Ridge.inkSubtle,
                    textAlign = TextAlign.Center,
                )
            }
            if (badge.state != AchievementBadgeState.UNLOCKED) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ProgressBarTrack(progress = badge.progress, accent = badge.tier.accent, height = 8.dp)
                    Text(
                        text = "${(badge.progress * 100f).roundToInt()}% of the way there",
                        style = RidgeType.bodySm.copy(fontSize = 12.sp),
                        color = Ridge.inkMuted,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            RidgeButton(
                text = if (isPinnedToToday) "Pinned to Today · Unpin" else "Pin to Today widget",
                onClick = onTogglePinToToday,
                kind = if (isPinnedToToday) RidgeButtonKind.Secondary else RidgeButtonKind.Primary,
                modifier = Modifier.fillMaxWidth(),
            )
            RidgeButton(
                text = "Close",
                onClick = onDismiss,
                kind = RidgeButtonKind.Secondary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun TierPill(tier: AchievementBadgeTier) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(tier.accent.copy(alpha = 0.12f))
            .border(1.dp, tier.accent.copy(alpha = 0.54f), RoundedCornerShape(999.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp),
    ) {
        Text(
            text = tier.displayName.uppercase(),
            style = RidgeType.tab.copy(
                fontSize = 9.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.04.em,
            ),
            color = tier.accent,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun ProgressBarTrack(
    progress: Float,
    accent: Color,
    height: androidx.compose.ui.unit.Dp,
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(RidgeShade.cBEDCEB.copy(alpha = 0.12f)),
    ) {
        if (clamped > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .height(height)
                    .clip(RoundedCornerShape(height / 2))
                    .background(accent),
            )
        }
    }
}

@Composable
private fun EyebrowDivider(label: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text = label, style = RidgeType.eyebrow, color = Ridge.inkSubtle)
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(Ridge.glassStroke),
        )
    }
}

@Composable
private fun HexIconBadge(
    iconKey: String,
    accent: Color,
    size: androidx.compose.ui.unit.Dp,
) {
    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val hex = Path().apply {
                moveTo(w * 0.50f, h * 0.08f)
                lineTo(w * 0.86f, h * 0.28f)
                lineTo(w * 0.86f, h * 0.72f)
                lineTo(w * 0.50f, h * 0.92f)
                lineTo(w * 0.14f, h * 0.72f)
                lineTo(w * 0.14f, h * 0.28f)
                close()
            }
            drawPath(
                path = hex,
                color = accent,
                style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
        AchievementBadgeGlyph(
            iconKey = iconKey,
            tint = accent,
            modifier = Modifier.size(size * 0.44f),
        )
    }
}

@Composable
private fun ChevronDownIcon(rotated: Boolean) {
    Canvas(
        modifier = Modifier
            .size(18.dp)
            .rotate(if (rotated) 180f else 0f),
    ) {
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(w * 0.25f, h * 0.38f)
            lineTo(w * 0.50f, h * 0.64f)
            lineTo(w * 0.75f, h * 0.38f)
        }
        drawPath(
            path = p,
            color = Ridge.inkSubtle,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}
