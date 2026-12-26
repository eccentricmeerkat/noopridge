package com.noop.ui

import com.noop.R
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.analytics.FoodAnalytics
import com.noop.analytics.FoodAnalytics.FoodMeetsRecoverySummary
import com.noop.analytics.FoodAnalytics.FoodRange
import com.noop.analytics.FoodAnalytics.FoodRangeSummary
import com.noop.analytics.FoodAnalytics.FullNutrientRow
import com.noop.analytics.FoodAnalytics.MacroBreakdown
import com.noop.analytics.FoodAnalytics.MacroRangeStatus
import com.noop.analytics.FoodAnalytics.TargetZone
import com.noop.analytics.HydrationGoal
import com.noop.analytics.HydrationStore
import com.noop.data.DailyMetric
import com.noop.data.FoodDay
import com.noop.data.FoodEntry
import com.noop.data.JournalEntry
import com.noop.ingest.HealthConnectImporter
import com.noop.ingest.HealthConnectImporter.NutritionAccessState
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgePageBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Ridge 2.0 Hydration colour (`AGENT_BRIEF.md` / `Food.dc.html`: `#79c7f5`). Kept local so RidgeTheme.kt stays untouched. */
private val HydrationBlue = RidgeShade.c79C7F5

/** Fat macro bar accent (`Food.dc.html`: `#d8e86e`). */
private val FatYellow = RidgeShade.cD8E86E

/** Tri-state value for Tonight's tags (`Food.dc.html`: No / Not sure / Yes). */
private enum class FoodTagState(val label: String) {
    NO("No"),
    NOT_SURE("Not sure"),
    YES("Yes");

    fun next(): FoodTagState = when (this) {
        NO -> NOT_SURE
        NOT_SURE -> YES
        YES -> NO
    }
}

/**
 * Ridge 2.0 Food & nutrition screen (`Food.dc.html`, Ridge-S4 / R2-S4-05 & R2-S4-06).
 *
 * - Health Connect is the ONLY food source (zero network calls, no food DB, no barcode scanner).
 * - D2-14: Scan, Search, and Quick log buttons are omitted.
 * - Water reads directly from [HydrationStore] and links to Hydration via [onOpenHydration].
 * - Energy balance uses existing expenditure via [CalorieMetrics] (no second formula).
 */
@Composable
fun FoodScreen(
    viewModel: AppViewModel,
    onBack: () -> Unit,
    onOpenHydration: () -> Unit,
    onConnectHealthConnect: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val todayMetric by viewModel.today.collectAsStateWithLifecycle()
    val hydrationSeq by HydrationStore.mutationSeq.collectAsStateWithLifecycle()
    val activeStrapId by viewModel.activeStrapIdFlow.collectAsStateWithLifecycle()

    val unitSystem = remember(context) { UnitPrefs.system(context) }
    val profileSex = remember(context) { ProfileStore.from(context).sex }
    val waterGoalMl = remember(profileSex, todayMetric?.strain) {
        HydrationGoal.dailyGoalMl(profileSex, todayMetric?.strain)
    }

    val zone = remember { ZoneId.systemDefault() }
    val todayDate = remember { LocalDate.now(zone) }
    // RS-11g (C11): the page can show any earlier day. Everything below that was "today" now follows [selectedDate].
    var selectedDate by remember { mutableStateOf(todayDate) }
    val isToday = selectedDate == todayDate
    val todayKey = remember(selectedDate) { selectedDate.toString() }
    val dateSubtitle = remember(selectedDate, todayDate) {
        val fmt = selectedDate.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK))
        if (selectedDate == todayDate) fmt else fmt
    }
    val nowTimeLabel = remember(isToday) {
        if (isToday) "at " + LocalTime.now(zone).format(DateTimeFormatter.ofPattern("HH:mm", Locale.UK)) else "whole day"
    }
    // A past day is finished, so it is never a partial day.
    val currentHour = if (isToday) remember { LocalTime.now(zone).hour } else 24

    var accessState by remember { mutableStateOf(NutritionAccessState.NO_PERMISSION) }
    var selectedRange by remember { mutableStateOf(FoodRange.D) }
    // RS-11a (C8.4): the eye toggle was removed from the header; numbers are always shown.
    val hideNumbers = false
    var showFullNutrients by remember { mutableStateOf(false) }
    var syncing by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableIntStateOf(0) }

    var todayEntries by remember { mutableStateOf<List<FoodEntry>>(emptyList()) }
    var foodDays by remember { mutableStateOf<List<FoodDay>>(emptyList()) }
    var expenditureByDay by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }
    var activeEnergyByDay by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }
    var waterMl by remember { mutableStateOf(0.0) }
    var foodRecovery by remember { mutableStateOf<FoodMeetsRecoverySummary?>(null) }

    val tagStates = remember {
        mutableStateMapOf<String, FoodTagState>().apply {
            FoodAnalytics.FOOD_TAGS.forEach { this[it] = FoodTagState.NO }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract(),
    ) { granted ->
        scope.launch {
            if (HealthConnectImporter.NUTRITION_PERMISSION in granted) {
                accessState = NutritionAccessState.GRANTED
                syncing = true
                withContext(Dispatchers.IO) {
                    HealthConnectImporter.syncNutritionForeground(context, viewModel.repo)
                }
                syncing = false
                reloadTick += 1
            } else {
                accessState = HealthConnectImporter.nutritionAccessState(context)
            }
        }
    }

    val requestNutritionPermission: () -> Unit = {
        if (onConnectHealthConnect != null) {
            onConnectHealthConnect()
        } else {
            runCatching {
                permissionLauncher.launch(setOf(HealthConnectImporter.NUTRITION_PERMISSION))
            }
        }
    }

    // Load Health Connect access state + foreground sync when granted.
    LaunchedEffect(Unit) {
        val state = withContext(Dispatchers.IO) { HealthConnectImporter.nutritionAccessState(context) }
        accessState = state
        if (state == NutritionAccessState.GRANTED) {
            syncing = true
            withContext(Dispatchers.IO) {
                HealthConnectImporter.syncNutritionForeground(context, viewModel.repo)
            }
            syncing = false
            reloadTick += 1
        }
    }

    // Load cached food entries, daily summaries, existing expenditure, water, and journal tags.
    LaunchedEffect(reloadTick, hydrationSeq, activeStrapId, selectedDate) {
        withContext(Dispatchers.IO) {
            val fromYear = todayDate.minusDays(364).toString()
            val deviceId = activeStrapId ?: "my-whoop"
            val computedId = "$deviceId-noop"

            val loadedEntries = runCatching { viewModel.repo.foodEntriesForDay(todayKey) }.getOrDefault(emptyList())
            val loadedDays = runCatching { viewModel.repo.foodDaysInRange(fromYear, todayDate.toString()) }.getOrDefault(emptyList())
            val loadedWater = runCatching {
                if (isToday) HydrationStore.total(viewModel.repo)
                else HydrationStore.total(viewModel.repo, selectedDate.atTime(12, 0).atZone(zone).toEpochSecond())
            }.getOrDefault(0.0)

            // Existing expenditure (no second formula): strap dailyMetric.activeKcalEst + Health Connect AppleDaily.
            val strapRaw = runCatching { viewModel.repo.dailyMetrics(deviceId, fromYear, todayKey) }.getOrDefault(emptyList())
            val strapComp = runCatching { viewModel.repo.dailyMetrics(computedId, fromYear, todayKey) }.getOrDefault(emptyList())
            val hcRows = runCatching { viewModel.repo.appleDaily("health-connect", fromYear, todayKey) }.getOrDefault(emptyList())
            val appleRows = runCatching { viewModel.repo.appleDaily("apple-health", fromYear, todayKey) }.getOrDefault(emptyList())

            val totalExp = loadCaloriesByDay(viewModel.repo, viewModel.activeStrapId, fromYear, todayKey)
            val hcActive = CalorieMetrics.hcActiveByDay(hcRows)

            // Journal tags for today + 90-day recovery pairing.
            val from90 = todayDate.minusDays(90).toString()
            val journalRows = runCatching { viewModel.repo.journal(deviceId, from90, todayKey) }.getOrDefault(emptyList())
            val todayJournal = journalRows.filter { it.day == todayKey }
            val mergedDaily: List<DailyMetric> = (strapRaw + strapComp).distinctBy { it.day }
            val recoverySummary = FoodAnalytics.foodMeetsRecovery(journalRows, mergedDaily)

            withContext(Dispatchers.Main) {
                todayEntries = loadedEntries
                foodDays = loadedDays
                waterMl = loadedWater
                expenditureByDay = totalExp
                activeEnergyByDay = hcActive
                foodRecovery = recoverySummary
                for (tag in FoodAnalytics.FOOD_TAGS) {
                    val row = todayJournal.firstOrNull { it.question.equals(tag, ignoreCase = true) }
                    tagStates[tag] = when {
                        row == null -> FoodTagState.NO
                        row.answeredYes -> FoodTagState.YES
                        else -> FoodTagState.NOT_SURE
                    }
                }
            }
        }
    }

    val todaySummary = remember(foodDays, expenditureByDay, activeEnergyByDay, todayKey, currentHour) {
        FoodAnalytics.summarizeRange(
            range = FoodRange.D,
            todayDay = todayKey,
            foodDays = foodDays,
            expenditureByDay = expenditureByDay,
            activeEnergyByDay = activeEnergyByDay,
            currentLocalHour = currentHour,
        )
    }

    val rangeSummary = remember(selectedRange, foodDays, expenditureByDay, activeEnergyByDay, todayKey, currentHour) {
        if (selectedRange == FoodRange.D) {
            todaySummary
        } else {
            FoodAnalytics.summarizeRange(
                range = selectedRange,
                todayDay = todayKey,
                foodDays = foodDays,
                expenditureByDay = expenditureByDay,
                activeEnergyByDay = activeEnergyByDay,
                currentLocalHour = currentHour,
            )
        }
    }

    val fullNutrientRows = remember(todayEntries) { FoodAnalytics.fullNutrients(todayEntries) }

    val cycleTag: (String) -> Unit = { tag ->
        val next = (tagStates[tag] ?: FoodTagState.NO).next()
        tagStates[tag] = next
        val deviceId = activeStrapId ?: "my-whoop"
        scope.launch(Dispatchers.IO) {
            runCatching {
                when (next) {
                    FoodTagState.NO -> viewModel.repo.deleteJournalEntry(deviceId, todayKey, tag)
                    FoodTagState.NOT_SURE -> viewModel.repo.upsertJournal(
                        listOf(JournalEntry(deviceId = deviceId, day = todayKey, question = tag, answeredYes = false)),
                    )
                    FoodTagState.YES -> viewModel.repo.upsertJournal(
                        listOf(JournalEntry(deviceId = deviceId, day = todayKey, question = tag, answeredYes = true)),
                    )
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Ridge.bg100),
    ) {
        // RS-11g (C11): the backdrop follows this list's own scroll, like the pages built on the scaffold.
        val foodListState = androidx.compose.foundation.lazy.rememberLazyListState()
        val foodScrollPx = rememberListScrollPx(foodListState, Ridge.space4)
        androidx.compose.runtime.CompositionLocalProvider(LocalPageScrollPx provides foodScrollPx) { RidgePageBackdrop() }

        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyColumn(
            state = foodListState,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(
                start = Ridge.space4,
                end = Ridge.space4,
                top = Ridge.space4,
                bottom = 48.dp + BottomBarStyleStore.barHeightForContent() + navBarBottom,
            ),
            verticalArrangement = Arrangement.spacedBy(Ridge.space4),
        ) {
            // Header
            item(key = "header") {
                FoodHeader(
                    dateSubtitle = dateSubtitle,
                    mealCount = todayEntries.size,
                    accessState = accessState,
                    syncing = syncing,
                    onBack = onBack,
                    isToday = isToday,
                    onPrevDay = { selectedDate = selectedDate.minusDays(1) },
                    onNextDay = { if (!isToday) selectedDate = selectedDate.plusDays(1) },
                    onRefresh = {
                        if (accessState == NutritionAccessState.GRANTED && !syncing) {
                            scope.launch {
                                syncing = true
                                withContext(Dispatchers.IO) {
                                    HealthConnectImporter.syncNutritionForeground(context, viewModel.repo)
                                }
                                syncing = false
                                reloadTick += 1
                                // RS-11g (C8.7): say what came in, so a missing meal can be told apart from a missing record.
                                val st = com.noop.ingest.NutritionImporter.lastPull
                                android.widget.Toast.makeText(
                                    context,
                                    "Health Connect: ${st.recordsRead} records read, ${st.mealsKept} kept" +
                                        if (st.failed > 0) ", ${st.failed} could not be read" else "",
                                    android.widget.Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                    },
                )
            }

            // State-specific top section (R2-S4-06, RS-13 #1: also surface CSV-imported food data without Health Connect)
            val hasFoodData = foodDays.isNotEmpty() || todayEntries.isNotEmpty()
            val showFoodDashboard = accessState == NutritionAccessState.GRANTED || hasFoodData

            if (!showFoodDashboard) {
                when (accessState) {
                    NutritionAccessState.UNAVAILABLE -> {
                        item(key = "hc_unavailable") {
                            HealthConnectUnavailableCard()
                        }
                        item(key = "water_standalone") {
                            WaterQuickCard(
                                waterMl = waterMl,
                                goalMl = waterGoalMl,
                                unitSystem = unitSystem,
                                hideNumbers = hideNumbers,
                                onOpenHydration = onOpenHydration,
                            )
                        }
                    }

                    NutritionAccessState.NO_PERMISSION -> {
                        item(key = "hc_no_permission") {
                            HealthConnectPermissionCard(onConnect = requestNutritionPermission)
                        }
                        item(key = "water_standalone") {
                            WaterQuickCard(
                                waterMl = waterMl,
                                goalMl = waterGoalMl,
                                unitSystem = unitSystem,
                                hideNumbers = hideNumbers,
                                onOpenHydration = onOpenHydration,
                            )
                        }
                    }

                    NutritionAccessState.GRANTED -> Unit
                }
            } else {
                // The board's full layout with or without meals; with none it shows blanks.
                // Energy balance card
                item(key = "energy_balance") {
                    EnergyBalanceCard(
                        isToday = isToday,
                        summary = todaySummary,
                        nowTimeLabel = nowTimeLabel,
                        waterMl = waterMl,
                        waterGoalMl = waterGoalMl,
                        unitSystem = unitSystem,
                        hideNumbers = hideNumbers,
                        onOpenHydration = onOpenHydration,
                    )
                }

                // Today's meals list (D2-14: NO Scan / Search / Quick log buttons)
                item(key = "meals_header") {
                    val isCsvOnlyDay = todayEntries.isNotEmpty() &&
                        todayEntries.all { it.sourcePackage == com.noop.ingest.NutritionCsvImporter.SOURCE_ID }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "TODAY'S MEALS",
                            style = RidgeType.eyebrow,
                            color = Ridge.inkMuted,
                        )
                        Text(
                            text = if (isCsvOnlyDay) {
                                androidx.compose.ui.res.stringResource(com.noop.R.string.rs13_food_from_csv)
                            } else {
                                "from Health Connect"
                            },
                            style = RidgeType.bodySm,
                            color = Ridge.inkSubtle,
                        )
                    }
                }

                itemsIndexed(
                    items = todayEntries,
                    key = { _, entry -> entry.hcRecordId },
                ) { _, entry ->
                    MealRowCard(
                        entry = entry,
                        zone = zone,
                        hideNumbers = hideNumbers,
                    )
                }
                if (todayEntries.isEmpty()) {
                    item(key = "empty_meals") { BlankMealRows() }
                }

                // Insights section (shown whenever we have any food history or today's meals)
                if (foodDays.isNotEmpty()) {
                    item(key = "insights_section") {
                        InsightsSection(
                            selectedRange = selectedRange,
                            summary = rangeSummary,
                            hideNumbers = hideNumbers,
                            onSelectRange = { selectedRange = it },
                            onOpenFullNutrients = { showFullNutrients = true },
                        )
                    }
                }

                if (accessState == NutritionAccessState.NO_PERMISSION) {
                    item(key = "hc_no_permission") {
                        HealthConnectPermissionCard(onConnect = requestNutritionPermission)
                    }
                }
            }

            // Tonight's tags (always available for food/recovery journal correlation)
            item(key = "tonights_tags") {
                TonightsTagsCard(
                    tagStates = tagStates,
                    onCycleTag = cycleTag,
                )
            }

            // Food meets recovery (only shown when enough paired nights exist)
            foodRecovery?.let { rec ->
                item(key = "food_meets_recovery") {
                    FoodMeetsRecoveryCard(summary = rec)
                }
            }

            // Disclaimer footer
            item(key = "disclaimer") {
                Text(
                    text = "Burn is an estimate from your strap, about ±10%. Meals and nutrients come from Health Connect, so they show what your logging app writes there. Not a meal plan or medical advice.",
                    style = RidgeType.bodySm.copy(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
                    color = Ridge.inkSubtle,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }

        // Full nutrients full-screen sheet (`Food.dc.html:147-161`)
        if (showFullNutrients) {
            FullNutrientsSheet(
                rows = fullNutrientRows,
                hideNumbers = hideNumbers,
                onClose = { showFullNutrients = false },
            )
        }
    }
}

@Composable
private fun FoodHeader(
    dateSubtitle: String,
    mealCount: Int,
    accessState: NutritionAccessState,
    syncing: Boolean,
    onBack: () -> Unit,
    isToday: Boolean,
    onPrevDay: () -> Unit,
    onNextDay: () -> Unit,
    onRefresh: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = Ridge.ink,
                modifier = Modifier.size(22.dp),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Nutrition",
                style = RidgeType.titleLg,
                color = Ridge.ink,
            )
            val sub = when {
                accessState != NutritionAccessState.GRANTED && mealCount == 0 -> "$dateSubtitle · Health Connect"
                mealCount == 0 -> "$dateSubtitle · No meals logged"
                mealCount == 1 -> "$dateSubtitle · 1 meal logged"
                else -> "$dateSubtitle · $mealCount meals logged"
            }
            Text(
                text = if (syncing) "$dateSubtitle · Syncing…" else sub,
                style = RidgeType.bodySm,
                color = Ridge.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DayStepButton(forward = false, enabled = true, onClick = onPrevDay)
        DayStepButton(forward = true, enabled = !isToday, onClick = onNextDay)
        if (accessState == NutritionAccessState.GRANTED) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Ridge.glassFill)
                    .border(1.dp, Ridge.glassStroke, CircleShape)
                    .clickable(role = Role.Button, onClick = onRefresh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Sync from Health Connect",
                    tint = Ridge.inkMuted,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** RS-11g (C11): step the Food page a day back or forward; forward is dimmed on today. */
@Composable
private fun DayStepButton(forward: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(Ridge.glassFill)
            .border(1.dp, Ridge.glassStroke, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (forward) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDescription = stringResource(if (forward) R.string.food_day_next else R.string.food_day_prev),
            tint = Ridge.inkMuted.copy(alpha = if (enabled) 1f else 0.35f),
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun StatusPill(text: String, tint: Color) {
    Surface(
        shape = RoundedCornerShape(Ridge.radiusPill),
        color = tint.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.40f)),
    ) {
        Text(
            text = text,
            style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
            color = tint,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun HealthConnectUnavailableCard() {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(Ridge.space4),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StatusPill(text = "Needs Health Connect", tint = Ridge.dataEnergy)
            Text(
                text = "Health Connect is not available on this device",
                style = RidgeType.listTitle,
                color = Ridge.ink,
            )
            Text(
                text = "Ridge reads food and nutrition only from Health Connect — there is no built-in food database or cloud sync. Install or update Health Connect to view meals and nutrients here.",
                style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = Ridge.inkMuted,
            )
        }
    }
}

@Composable
private fun HealthConnectPermissionCard(onConnect: () -> Unit) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Ridge.dataEnergy.copy(alpha = 0.32f), RoundedCornerShape(Ridge.radiusLg)),
        contentPadding = PaddingValues(Ridge.space4),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StatusPill(text = "Needs Health Connect", tint = Ridge.dataEnergy)
            Text(
                text = "Connect Health Connect to see your meals",
                style = RidgeType.listTitle,
                color = Ridge.ink,
            )
            Text(
                text = "Ridge reads meals, macros, and micronutrients from the food app you already use via Health Connect. Nothing leaves your device.",
                style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = Ridge.inkMuted,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Ridge.radiusPill))
                    .background(Ridge.dataEnergy)
                    .clickable(role = Role.Button, onClick = onConnect)
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Connect Health Connect",
                    style = RidgeType.button,
                    color = Ridge.inkOnLiquid,
                )
            }
        }
    }
}

/** What a value with nothing to show reads as. */
private const val BLANK_VALUE = "\u2014"

/** Today's three meals while Health Connect has none: the board's rows, left blank. */
@Composable
private fun BlankMealRows() {
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
        Column {
            listOf(R.string.food_meal_breakfast, R.string.food_meal_lunch, R.string.food_meal_dinner).forEach { meal ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(meal), style = RidgeType.listTitle, color = Ridge.ink)
                        Text(stringResource(R.string.food_meal_not_logged), style = RidgeType.bodySm, color = Ridge.inkSubtle)
                    }
                    Text(BLANK_VALUE, style = RidgeType.titleSm, color = Ridge.inkSubtle)
                }
            }
        }
    }
}

@Composable
private fun WaterQuickCard(
    waterMl: Double,
    goalMl: Int,
    unitSystem: UnitSystem,
    hideNumbers: Boolean,
    onOpenHydration: () -> Unit,
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpenHydration),
        contentPadding = PaddingValues(Ridge.space4),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "WATER TODAY",
                    style = RidgeType.eyebrow,
                    color = HydrationBlue,
                )
                Text(
                    text = if (hideNumbers) "—" else FoodAnalytics.formatWaterMl(waterMl, unitSystem),
                    style = RidgeType.numeralMd,
                    color = HydrationBlue,
                )
                Text(
                    text = if (hideNumbers) "Open Hydration" else "of ${FoodAnalytics.formatWaterMl(goalMl.toDouble(), unitSystem)} goal · tap to open Hydration",
                    style = RidgeType.bodySm,
                    color = Ridge.inkMuted,
                )
            }
            Text(
                text = "Hydration ›",
                style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                color = HydrationBlue,
            )
        }
    }
}

@Composable
internal fun EnergyBalanceCard(
    summary: FoodRangeSummary,
    nowTimeLabel: String,
    waterMl: Double,
    waterGoalMl: Int,
    unitSystem: UnitSystem,
    hideNumbers: Boolean,
    onOpenHydration: () -> Unit,
    isToday: Boolean = true,
) {
    // RS-11g: a finished day reads "that day", not "so far".
    val soFar = if (isToday) "so far" else "that day"
    val eaten = summary.avgEnergyKcal
    val burned = summary.avgBurnedKcal
    // No meals is a blank, not a zero: nothing eaten, no protein and no gap to the burn.
    val noMeals = summary.mealCountToday == 0
    val gap = summary.energyGapKcal.takeUnless { noMeals }
    val maxScale = maxOf(eaten, burned ?: 0.0, 2400.0) * 1.15

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Ridge.dataEnergy.copy(alpha = 0.32f), RoundedCornerShape(Ridge.radiusLg)),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (isToday) "Energy so far" else stringResource(R.string.food_energy_that_day),
                    style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                    color = Ridge.ink,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (summary.isPartialDay) {
                        StatusPill(text = "Partial day", tint = Ridge.dataEnergy)
                    }
                    Text(
                        text = nowTimeLabel,
                        style = RidgeType.bodySm.copy(fontSize = 12.sp),
                        color = Ridge.inkSubtle,
                    )
                }
            }

            if (!hideNumbers) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = if (noMeals) BLANK_VALUE else FoodAnalytics.formatKcal(eaten),
                        style = RidgeType.numeralLg.copy(fontSize = 52.sp, lineHeight = 54.sp),
                        color = Ridge.dataEnergy,
                    )
                    Text(
                        text = "kcal in",
                        style = RidgeType.body.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
                        color = Ridge.inkMuted,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
            } else {
                val word = when {
                    gap == null -> if (isToday) "Logged today" else "Logged that day"
                    gap > 400.0 -> "Under so far"
                    gap < -300.0 -> "Over so far"
                    else -> "About even"
                }
                Text(
                    text = word,
                    style = RidgeType.titleLg.copy(fontSize = 34.sp, lineHeight = 40.sp),
                    color = Ridge.dataEnergy,
                )
            }

            // Eaten vs Burned horizontal bars with ±10% uncertainty band on Burned
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                EnergyBarRow(
                    fraction = (eaten / maxScale).toFloat().coerceIn(0f, 1f),
                    fillColor = Ridge.dataEnergy,
                    uncertaintyBand = null,
                )
                if (burned != null) {
                    EnergyBarRow(
                        fraction = (burned / maxScale).toFloat().coerceIn(0f, 1f),
                        fillColor = Ridge.effort,
                        uncertaintyBand = ((burned * 0.90) / maxScale).toFloat().coerceIn(0f, 1f) to
                            ((burned * 1.10) / maxScale).toFloat().coerceIn(0f, 1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    LegendDot(color = Ridge.dataEnergy, label = "Eaten")
                    if (burned != null) {
                        LegendDot(color = Ridge.effort, label = "Burned, resting + active")
                    }
                }
            }

            val unhealthyDeficit = FoodAnalytics.isUnhealthyDeficit(summary)
            val balLine = when {
                hideNumbers -> "Words only. Turn the eye back on to see numbers."
                noMeals -> stringResource(R.string.food_nothing_from_health_connect)
                gap == null -> "Wear your strap or sync activity to compare against daily burn."
                gap > 0.0 -> {
                    val g = FoodAnalytics.formatKcal(FoodAnalytics.roundedGapKcal(gap).toDouble())
                    if (unhealthyDeficit) {
                        "Calorie deficit of about $g kcal, more than a quarter of what you burned. Eating this far under for long can cost you energy and recovery."
                    } else if (summary.isPartialDay) {
                        "About $g under what you have burned $soFar. Partial day — later meals usually close most of it."
                    } else {
                        "About $g under what you have burned $soFar."
                    }
                }
                else -> {
                    val g = FoodAnalytics.formatKcal(FoodAnalytics.roundedGapKcal(gap).toDouble())
                    "About $g over what you have burned $soFar."
                }
            }
            Text(
                text = balLine,
                style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = if (unhealthyDeficit) Ridge.stateDepleted else Ridge.ink,
            )

            HorizontalDivider(color = Ridge.glassStroke)

            // 3-column summary: Protein | Water (links to Hydration) | Burned so far
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val protVal = if (noMeals) {
                        BLANK_VALUE
                    } else if (hideNumbers) {
                        if (summary.avgProteinG >= 100.0) "On track" else "Building"
                    } else {
                        FoodAnalytics.formatGrams(summary.avgProteinG)
                    }
                    Text(text = protVal, style = RidgeType.titleSm, color = Ridge.ink)
                    val protTarget = summary.macros.firstOrNull { it.name == "Protein" }?.targetGrams
                    Text(
                        text = if (protTarget != null && !hideNumbers) "Protein of ${protTarget.roundToInt()} g" else "Protein",
                        style = RidgeType.bodySm.copy(fontSize = 12.sp),
                        color = Ridge.inkMuted,
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(Ridge.radiusSm))
                        .clickable(role = Role.Button, onClick = onOpenHydration)
                        .semantics { contentDescription = "Open Hydration" },
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = if (hideNumbers) "—" else FoodAnalytics.formatWaterCompact(waterMl, unitSystem),
                        style = RidgeType.titleSm,
                        color = HydrationBlue,
                    )
                    Text(
                        text = if (hideNumbers) "Water" else "Water of ${FoodAnalytics.formatWaterCompact(waterGoalMl.toDouble(), unitSystem)}",
                        style = RidgeType.bodySm.copy(fontSize = 12.sp),
                        color = Ridge.inkMuted,
                    )
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = when {
                            hideNumbers || burned == null -> "—"
                            else -> FoodAnalytics.formatKcal(burned)
                        },
                        style = RidgeType.titleSm,
                        color = Ridge.effort,
                    )
                    Text(
                        text = if (isToday) "Burned so far" else stringResource(R.string.food_burned_that_day),
                        style = RidgeType.bodySm.copy(fontSize = 12.sp),
                        color = Ridge.inkMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun EnergyBarRow(
    fraction: Float,
    fillColor: Color,
    uncertaintyBand: Pair<Float, Float>?,
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(14.dp),
    ) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(
            color = Color(190, 220, 235).copy(alpha = 0.12f),
            cornerRadius = radius,
        )
        if (fraction > 0f) {
            val fillW = (size.width * fraction).coerceAtLeast(size.height)
            drawRoundRect(
                color = fillColor,
                size = Size(fillW.coerceAtMost(size.width), size.height),
                cornerRadius = radius,
            )
        }
        if (uncertaintyBand != null) {
            val left = size.width * uncertaintyBand.first
            val right = size.width * uncertaintyBand.second
            val w = (right - left).coerceAtLeast(4f)
            drawRoundRect(
                color = fillColor.copy(alpha = 0.90f),
                topLeft = Offset(left, 0f),
                size = Size(w, size.height),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                style = Stroke(
                    width = 1.2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f)),
                ),
            )
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = label,
            style = RidgeType.bodySm.copy(fontSize = 12.sp),
            color = Ridge.inkMuted,
        )
    }
}

@Composable
private fun MealRowCard(
    entry: FoodEntry,
    zone: ZoneId,
    hideNumbers: Boolean,
) {
    val timeText = remember(entry.startTs, zone) {
        Instant.ofEpochSecond(entry.startTs)
            .atZone(zone)
            .toLocalTime()
            .format(DateTimeFormatter.ofPattern("HH:mm", Locale.UK))
    }
    val mealTitle = FoodAnalytics.mealTypeLabel(entry.mealType)
    val sourceLabel = FoodAnalytics.sourceAppLabel(entry.sourcePackage)

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Ridge.brand.copy(alpha = 0.90f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = Ridge.markAllReadInk,
                    modifier = Modifier.size(18.dp),
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = mealTitle,
                        style = RidgeType.body.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                        color = Ridge.ink,
                    )
                    Text(
                        text = timeText,
                        style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                        color = Ridge.brand,
                    )
                }
                entry.name?.takeIf { it.isNotBlank() }?.let { mealName ->
                    Text(
                        text = mealName,
                        style = RidgeType.bodySm.copy(fontWeight = FontWeight.Normal),
                        color = Ridge.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!hideNumbers && (entry.carbsG != null || entry.fatG != null || entry.proteinG != null)) {
                    val parts = buildList {
                        entry.carbsG?.let { add("Carbs ${it.roundToInt()} g") }
                        entry.fatG?.let { add("Fat ${it.roundToInt()} g") }
                        entry.proteinG?.let { add("Protein ${it.roundToInt()} g") }
                    }
                    Text(
                        text = parts.joinToString(" · "),
                        style = RidgeType.bodySm.copy(fontSize = 12.sp),
                        color = Ridge.inkMuted,
                    )
                }
                Text(
                    text = sourceLabel,
                    style = RidgeType.bodySm.copy(fontSize = 11.sp),
                    color = Ridge.inkSubtle,
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                val kcalText = when {
                    hideNumbers -> "—"
                    entry.energyKcal != null -> FoodAnalytics.formatKcal(entry.energyKcal)
                    else -> "—"
                }
                Text(
                    text = kcalText,
                    style = RidgeType.titleSm,
                    color = Ridge.dataEnergy,
                )
                if (!hideNumbers && entry.energyKcal != null) {
                    Text(
                        text = "kcal",
                        style = RidgeType.bodySm.copy(fontSize = 11.sp),
                        color = Ridge.inkMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun InsightsSection(
    selectedRange: FoodRange,
    summary: FoodRangeSummary,
    hideNumbers: Boolean,
    onSelectRange: (FoodRange) -> Unit,
    onOpenFullNutrients: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "INSIGHTS · ${selectedRange.title.uppercase(Locale.UK)}",
                style = RidgeType.eyebrow,
                color = Ridge.inkMuted,
            )
            val sub = if (selectedRange == FoodRange.D) {
                summary.toDay
            } else {
                "${summary.loggedDays} logged days · daily avg"
            }
            Text(
                text = sub,
                style = RidgeType.bodySm.copy(fontSize = 12.sp),
                color = Ridge.inkSubtle,
            )
        }

        // D / W / M / 3M / Y range switcher
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FoodRange.entries.forEach { r ->
                val selected = r == selectedRange
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(Ridge.radiusPill))
                        .background(if (selected) Ridge.dataEnergy.copy(alpha = 0.18f) else Ridge.glassFill)
                        .border(
                            width = 1.dp,
                            color = if (selected) Ridge.dataEnergy else Ridge.glassStroke,
                            shape = RoundedCornerShape(Ridge.radiusPill),
                        )
                        .clickable(role = Role.Tab) { onSelectRange(r) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = r.shortLabel,
                        style = RidgeType.bodySm.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                        color = if (selected) Ridge.dataEnergy else Ridge.inkMuted,
                    )
                }
            }
        }

        // Calorie target card (shown when expenditure target is available)
        if (summary.targetLowKcal != null && summary.targetHighKcal != null && summary.loggedDays > 0) {
            CalorieTargetCard(summary = summary, hideNumbers = hideNumbers)
        }

        // Your progress card
        ProgressCard(summary = summary, hideNumbers = hideNumbers)

        // Macros goal card + View full nutrients button
        MacrosGoalCard(
            summary = summary,
            hideNumbers = hideNumbers,
            onOpenFullNutrients = onOpenFullNutrients,
        )
    }
}

@Composable
internal fun CalorieTargetCard(
    summary: FoodRangeSummary,
    hideNumbers: Boolean,
) {
    val lo = summary.targetLowKcal ?: return
    val hi = summary.targetHighKcal ?: return
    val kc = summary.avgEnergyKcal
    val maxK = maxOf(hi * 1.25, kc * 1.1, 3200.0)
    val zoneIndex = when (summary.targetZone) {
        TargetZone.UNDER -> 0
        TargetZone.ON_TARGET -> 1
        TargetZone.OVER -> 2
        null -> 0
    }
    val zoneFrac = when (zoneIndex) {
        0 -> (kc / lo).coerceIn(0.0, 1.0)
        1 -> ((kc - lo) / (hi - lo).coerceAtLeast(1.0)).coerceIn(0.0, 1.0)
        else -> ((kc - hi) / (maxK - hi).coerceAtLeast(1.0)).coerceIn(0.0, 1.0)
    }.toFloat()

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Ridge.dataEnergy.copy(alpha = 0.32f), RoundedCornerShape(Ridge.radiusLg)),
        contentPadding = PaddingValues(Ridge.space4),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Your calorie target",
                    style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                    color = Ridge.ink,
                )
                Text(
                    text = if (hideNumbers) "—" else "${FoodAnalytics.formatKcal(kc)} kcal",
                    style = RidgeType.titleSm.copy(fontSize = 20.sp),
                    color = Ridge.dataEnergy,
                )
            }

            if (!hideNumbers) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    Text(
                        text = FoodAnalytics.formatKcal(lo),
                        style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                        color = Ridge.ink,
                    )
                    Text(
                        text = FoodAnalytics.formatKcal(hi),
                        style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                        color = Ridge.ink,
                    )
                }
            }

            // 3-zone segmented bar + position indicator
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp),
            ) {
                val gapPx = 4.dp.toPx()
                val segW = (size.width - gapPx * 2f) / 3f
                val bgColors = listOf(
                    Color(190, 220, 235).copy(alpha = 0.12f),
                    Ridge.brand.copy(alpha = 0.20f),
                    Ridge.stateDepleted.copy(alpha = 0.16f),
                )
                for (i in 0..2) {
                    val x = i * (segW + gapPx)
                    drawRoundRect(
                        color = bgColors[i],
                        topLeft = Offset(x, 1.dp.toPx()),
                        size = Size(segW, 18.dp.toPx()),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                    )
                    val f = when {
                        i < zoneIndex -> 1f
                        i == zoneIndex -> zoneFrac
                        else -> 0f
                    }
                    if (f > 0f) {
                        drawRoundRect(
                            color = Ridge.dataEnergy,
                            topLeft = Offset(x, 1.dp.toPx()),
                            size = Size(segW * f, 18.dp.toPx()),
                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                        )
                    }
                }
                val dotX = ((zoneIndex + zoneFrac) / 3f * size.width).coerceIn(9.dp.toPx(), size.width - 9.dp.toPx())
                drawCircle(color = Ridge.bg100, radius = 9.dp.toPx(), center = Offset(dotX, size.height / 2f))
                drawCircle(color = Ridge.ink, radius = 6.dp.toPx(), center = Offset(dotX, size.height / 2f))
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("Under", "On target", "Over").forEachIndexed { i, label ->
                    Text(
                        text = label,
                        style = RidgeType.bodySm.copy(
                            fontWeight = if (i == zoneIndex) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = if (i == zoneIndex) Ridge.ink else Ridge.inkSubtle,
                        textAlign = when (i) {
                            0 -> TextAlign.Start
                            1 -> TextAlign.Center
                            else -> TextAlign.End
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            val gapK = when (zoneIndex) {
                0 -> lo - kc
                2 -> kc - hi
                else -> 0.0
            }
            val gapText = FoodAnalytics.formatKcal(FoodAnalytics.roundedGapKcal(gapK).toDouble())
            val isD = summary.range == FoodRange.D
            val line = when {
                hideNumbers -> when (zoneIndex) {
                    0 -> if (isD) "Under your range so far." else "Under your range."
                    1 -> "Inside your range."
                    else -> "Over your range."
                }
                isD -> when (zoneIndex) {
                    0 -> if (summary.isPartialDay) {
                        "$gapText kcal to your range. Partial day — later meals usually close most of it."
                    } else {
                        "$gapText kcal under your range."
                    }
                    1 -> "Inside your target range."
                    else -> "About $gapText kcal over your range."
                }
                else -> when (zoneIndex) {
                    0 -> "Your daily average sits about $gapText kcal under your range."
                    1 -> "Your daily average sits inside your range."
                    else -> "Your daily average sits about $gapText kcal over your range."
                }
            }
            Text(
                text = line,
                style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = Ridge.ink,
            )
        }
    }
}

@Composable
private fun ProgressCard(
    summary: FoodRangeSummary,
    hideNumbers: Boolean,
) {
    val isD = summary.range == FoodRange.D
    val rows = buildList<Triple<String, String, Color>> {
        if (summary.targetLowKcal != null && summary.targetHighKcal != null) {
            val targetStr = if (hideNumbers) "—" else {
                "${FoodAnalytics.formatKcal(summary.targetLowKcal)} to ${FoodAnalytics.formatKcal(summary.targetHighKcal)}"
            }
            add(Triple("Daily target", targetStr, Ridge.ink))
        }
        add(
            Triple(
                if (isD) "Calorie intake" else "Average intake",
                if (hideNumbers) "—" else "${FoodAnalytics.formatKcal(summary.avgEnergyKcal)} kcal",
                Ridge.ink,
            ),
        )
        summary.avgActiveEnergyKcal?.let { act ->
            add(
                Triple(
                    if (isD) "Active energy burned" else "Average active energy",
                    if (hideNumbers) "—" else "${FoodAnalytics.formatKcal(act)} kcal",
                    Ridge.ink,
                ),
            )
        }
        if (summary.targetZone != null && summary.targetLowKcal != null && summary.targetHighKcal != null) {
            val (label, value, color) = when (summary.targetZone) {
                TargetZone.UNDER -> {
                    // RS-11g (C8.6): a deficit is burn minus intake; red once it is more than a quarter of the burn.
                    val deficit = FoodAnalytics.deficitKcal(summary) ?: (summary.targetLowKcal - summary.avgEnergyKcal)
                    Triple(
                        if (isD) "Calorie deficit" else "Average calorie deficit",
                        if (hideNumbers) "—" else "${FoodAnalytics.formatKcal(deficit)} kcal",
                        if (FoodAnalytics.isUnhealthyDeficit(summary)) Ridge.stateDepleted else Ridge.dataEnergy,
                    )
                }
                TargetZone.ON_TARGET -> Triple("Against target", "On target", Ridge.brand)
                TargetZone.OVER -> Triple(
                    if (isD) "Calories over target" else "Average over target",
                    if (hideNumbers) "—" else "${FoodAnalytics.formatKcal(summary.avgEnergyKcal - summary.targetHighKcal)} kcal",
                    Ridge.stateDepleted,
                )
            }
            add(Triple(label, value, color))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(text = "YOUR PROGRESS", style = RidgeType.eyebrow, color = Ridge.inkMuted)
            Text(
                text = "Based on your measured expenditure from your strap and Health Connect.",
                style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                color = Ridge.inkMuted,
            )
        }

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        ) {
            Column {
                rows.forEachIndexed { idx, (label, value, color) ->
                    if (idx > 0) HorizontalDivider(color = Ridge.glassStroke)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = label,
                            style = RidgeType.body.copy(fontWeight = FontWeight.Medium),
                            color = Ridge.ink,
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            shape = RoundedCornerShape(Ridge.radiusPill),
                            color = if (color == Ridge.ink) Ridge.glassFillStrong else color.copy(alpha = 0.18f),
                        ) {
                            Text(
                                text = value,
                                style = RidgeType.bodySm.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                                color = color,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MacrosGoalCard(
    summary: FoodRangeSummary,
    hideNumbers: Boolean,
    onOpenFullNutrients: () -> Unit,
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(Ridge.space4),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Macros goal",
                    style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                    color = Ridge.ink,
                )
                Text(
                    text = "View full nutrients",
                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                    color = Ridge.brand,
                    modifier = Modifier
                        .clip(RoundedCornerShape(Ridge.radiusSm))
                        .clickable(role = Role.Button, onClick = onOpenFullNutrients)
                        .padding(vertical = 4.dp, horizontal = 4.dp),
                )
            }
            Text(
                text = stringResource(R.string.food_macros_explainer),
                style = RidgeType.bodySm.copy(fontWeight = FontWeight.Normal),
                color = Ridge.inkMuted,
            )

            // RS-11h (H7): as in Google Fit, the three bars share one grams scale (110% of the three targets added up), so
            // the dashed target bands sit at different places and the bars compare with each other.
            val sharedScale = summary.macros.mapNotNull { it.targetGrams }.takeIf { it.size == summary.macros.size && it.isNotEmpty() }
                ?.sum()?.times(1.1)
            summary.macros.forEach { macro ->
                MacroRow(macro = macro, hideNumbers = hideNumbers, sharedScaleGrams = sharedScale)
            }

            Text(
                text = if (summary.range == FoodRange.D) {
                    "The dashed band is your range for the day. Midday, sitting below it is normal."
                } else {
                    "The dashed band is your daily range. Bars show your daily average."
                },
                style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                color = Ridge.inkSubtle,
            )
        }
    }
}

@Composable
private fun MacroRow(
    macro: MacroBreakdown,
    hideNumbers: Boolean,
    sharedScaleGrams: Double? = null,
) {
    val barColor = when (macro.name) {
        "Carbs" -> Ridge.dataEnergy
        "Fat" -> FatYellow
        else -> Ridge.dataHrv
    }
    val label = buildString {
        append(macro.name)
        append(" · ")
        append("${macro.sharePct}%")
        if (!hideNumbers) {
            append(" · ")
            // Google Fit's form: "109.87 of 347.24g", the target being the middle of the dashed band.
            append(String.format(java.util.Locale.getDefault(), "%.2f", macro.grams))
            if (macro.targetGrams != null) {
                append(" of ${String.format(java.util.Locale.getDefault(), "%.2f", macro.targetGrams)}g")
            } else {
                append("g")
            }
        }
    }
    val chipSpec: Pair<String, Color>? = when (macro.status) {
        MacroRangeStatus.BELOW -> "Below range" to Ridge.dataEnergy
        MacroRangeStatus.IN_RANGE -> "In range" to Ridge.brand
        MacroRangeStatus.ABOVE -> "Above range" to Ridge.stateDepleted
        null -> null
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = label,
                    style = RidgeType.bodySm.copy(fontSize = 14.sp),
                    color = Ridge.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            chipSpec?.let { (chipText, chipColor) ->
                Surface(
                    shape = RoundedCornerShape(Ridge.radiusPill),
                    color = chipColor.copy(alpha = 0.20f),
                ) {
                    Text(
                        text = chipText,
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = chipColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }

        val target = macro.targetGrams
        val axis = sharedScaleGrams ?: target?.let { 1.5 * it }
        val fillFrac = if (target != null && target > 0.0 && axis != null) {
            (macro.grams / axis).toFloat().coerceIn(0f, 1f)
        } else {
            (macro.sharePct / 100f).coerceIn(0f, 1f)
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp),
        ) {
            val radius = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(
                color = Color(190, 220, 235).copy(alpha = 0.12f),
                cornerRadius = radius,
            )
            if (fillFrac > 0f) {
                val fillW = (size.width * fillFrac).coerceAtLeast(size.height)
                drawRoundRect(
                    color = barColor,
                    size = Size(fillW.coerceAtMost(size.width), size.height),
                    cornerRadius = radius,
                )
            }
            if (target != null && target > 0.0) {
                // The bar's full width is the shared scale (or 1.5 x the target alone). The band is drawn on that scale.
                val scale = (axis ?: (1.5 * target)).toFloat()
                val lo = macro.lowGrams?.toFloat()
                val hi = macro.highGrams?.toFloat()
                val bandLeft = if (lo != null && hi != null) size.width * (lo / scale).coerceIn(0f, 1f) else size.width * 0.60f
                val bandW = if (lo != null && hi != null) {
                    (size.width * ((hi - lo) / scale)).coerceAtMost(size.width - bandLeft).coerceAtLeast(6.dp.toPx())
                } else size.width * 0.133f
                drawRoundRect(
                    color = Ridge.ink.copy(alpha = 0.10f),
                    topLeft = Offset(bandLeft, 0f),
                    size = Size(bandW, size.height),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                )
                drawRoundRect(
                    color = Ridge.ink.copy(alpha = 0.70f),
                    topLeft = Offset(bandLeft, 0f),
                    size = Size(bandW, size.height),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                    style = Stroke(
                        width = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f)),
                    ),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TonightsTagsCard(
    tagStates: Map<String, FoodTagState>,
    onCycleTag: (String) -> Unit,
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Tonight's tags",
                    style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                    color = Ridge.ink,
                )
                Text(
                    text = "tap: no · not sure · yes",
                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                    color = Ridge.inkSubtle,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FoodAnalytics.FOOD_TAGS.forEach { tag ->
                    val state = tagStates[tag] ?: FoodTagState.NO
                    val (borderColor, bgColor, textColor) = when (state) {
                        FoodTagState.YES -> Triple(Ridge.dataEnergy, Ridge.dataEnergy.copy(alpha = 0.16f), Ridge.dataEnergy)
                        FoodTagState.NOT_SURE -> Triple(Ridge.glassStroke.copy(alpha = 0.45f), Ridge.glassFillStrong, Ridge.inkMuted)
                        FoodTagState.NO -> Triple(Ridge.glassStroke, Color.Transparent, Ridge.inkSubtle)
                    }
                    Box(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(Ridge.radiusPill))
                            .background(bgColor)
                            .border(1.dp, borderColor, RoundedCornerShape(Ridge.radiusPill))
                            .clickable(role = Role.Button) { onCycleTag(tag) }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "$tag · ${state.label}",
                            style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                            color = textColor,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FoodMeetsRecoveryCard(summary: FoodMeetsRecoverySummary) {
    val direction = if (summary.deltaCharge < 0) "lower" else "higher"
    val absDelta = abs(summary.deltaCharge)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Ridge.radiusLg))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(70, 56, 26).copy(alpha = 0.50f),
                        Color(22, 30, 34).copy(alpha = 0.75f),
                    ),
                ),
            )
            .border(1.dp, Ridge.charge.copy(alpha = 0.35f), RoundedCornerShape(Ridge.radiusLg))
            .padding(Ridge.space4),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "FOOD MEETS RECOVERY · ${summary.totalNights} NIGHTS",
                style = RidgeType.eyebrow,
                color = Ridge.charge,
            )
            Text(
                text = "After ${summary.tagName.lowercase(Locale.UK)}, Charge ran about $absDelta $direction next morning",
                style = RidgeType.titleSm.copy(fontSize = 19.sp, lineHeight = 24.sp),
                color = Ridge.ink,
            )
            RecoveryBarRow(
                label = summary.tagName,
                score = summary.withTagMeanCharge,
                count = summary.withTagNights,
                alpha = 1f,
            )
            RecoveryBarRow(
                label = "Without",
                score = summary.withoutTagMeanCharge,
                count = summary.withoutTagNights,
                alpha = 0.6f,
            )
            Text(
                text = "Observational pattern only (${summary.withTagNights} tagged nights) — correlation is not causation.",
                style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                color = Ridge.inkMuted,
            )
        }
    }
}

@Composable
private fun RecoveryBarRow(
    label: String,
    score: Int,
    count: Int,
    alpha: Float,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = label,
            style = RidgeType.bodySm,
            color = Ridge.inkMuted,
            modifier = Modifier.width(84.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Color(190, 220, 235).copy(alpha = 0.12f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((score / 100f).coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(5.dp))
                    .background(Ridge.charge.copy(alpha = alpha)),
            )
        }
        Text(
            text = "$score · n $count",
            style = RidgeType.bodySm,
            color = Ridge.ink,
        )
    }
}

@Composable
private fun FullNutrientsSheet(
    rows: List<FullNutrientRow>,
    hideNumbers: Boolean,
    onClose: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Ridge.bg100)
            .statusBarsPadding(),
    ) {
        val sheetNavBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = Ridge.space4,
                end = Ridge.space4,
                top = Ridge.space4,
                bottom = 48.dp + BottomBarStyleStore.barHeightForContent() + sheetNavBarBottom,
            ),
            verticalArrangement = Arrangement.spacedBy(Ridge.space4),
        ) {
            item(key = "sheet_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = onClose),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Close full nutrients",
                            tint = Ridge.ink,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(text = "Full nutrients", style = RidgeType.titleLg, color = Ridge.ink)
                        Text(text = "Today · from your logged meals", style = RidgeType.bodySm, color = Ridge.inkMuted)
                    }
                }
            }

            item(key = "table_card") {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Ridge.glassFillStrong)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Item",
                                style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                color = Ridge.inkMuted,
                                modifier = Modifier.weight(1.5f),
                            )
                            Text(
                                text = "Quantity",
                                style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                color = Ridge.inkMuted,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "% daily total",
                                style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                color = Ridge.inkMuted,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        rows.forEachIndexed { idx, row ->
                            if (idx > 0) HorizontalDivider(color = Ridge.glassStroke.copy(alpha = 0.7f))
                            FullNutrientRowItem(row = row, hideNumbers = hideNumbers)
                        }
                    }
                }
            }

            item(key = "sheet_note") {
                Text(
                    text = "% daily total uses general adult reference amounts, not medical advice. Nutrients not reported by your logging app show —.",
                    style = RidgeType.bodySm.copy(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
                    color = Ridge.inkSubtle,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun FullNutrientRowItem(
    row: FullNutrientRow,
    hideNumbers: Boolean,
) {
    val qtyText = if (hideNumbers) "—" else FoodAnalytics.formatNutrientQuantity(row)
    val pct = row.pctOfDaily
    val pctText = if (hideNumbers || pct == null) "—" else "$pct%"
    val barColor = when {
        row.isUpperLimit -> Ridge.inkMuted
        pct != null && pct >= 100 -> Ridge.brand
        else -> Ridge.dataEnergy
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = row.name,
            style = RidgeType.bodySm.copy(fontSize = 14.sp),
            color = Ridge.ink,
            modifier = Modifier.weight(1.5f),
        )
        Text(
            text = qtyText,
            style = RidgeType.bodySm.copy(fontSize = 14.sp, fontWeight = FontWeight.Normal),
            color = Ridge.inkMuted,
            modifier = Modifier.weight(1f),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = pctText,
                style = RidgeType.bodySm.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                color = Ridge.ink,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(190, 220, 235).copy(alpha = 0.12f)),
            ) {
                if (!hideNumbers && pct != null && pct > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((pct / 100f).coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(2.dp))
                            .background(barColor),
                    )
                }
            }
        }
    }
}
