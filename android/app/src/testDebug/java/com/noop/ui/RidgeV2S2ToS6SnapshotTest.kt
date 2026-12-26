package com.noop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.noop.analytics.FoodAnalytics
import com.noop.analytics.MindAnalytics
import com.noop.analytics.MuscleLoadEngine
import com.noop.analytics.SportMuscleCatalog
import com.noop.analytics.WorkoutsBreakdownLogic
import com.noop.data.LiftMuscle
import com.noop.ui.ridge.BodySex
import com.noop.ui.ridge.BodySide
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.MuscleFigure
import com.noop.ui.ridge.RidgeEyebrow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Visual verification snapshots for Ridge 2.0 Sprints S2–S6. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h900dp-xxhdpi")
class RidgeV2S2ToS6SnapshotTest {

    @get:Rule val compose = createComposeRule()

    private fun capture(name: String, content: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalPageScrollPx provides { 0f }) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Ridge.bg000)
                        .padding(horizontal = 16.dp, vertical = 20.dp),
                ) {
                    content()
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/$name.png")
    }

    @Test
    fun s2TodayWidgetGrid() {
        val layout = TodayWidgetLayoutV2(
            version = 2,
            widgets = listOf(
                TodayWidgetPlacement("water", TodayWidgetType.WATER, TodayWidgetSize.PILL_1X1),
                TodayWidgetPlacement("energy", TodayWidgetType.ENERGY, TodayWidgetSize.PILL_1X1),
                TodayWidgetPlacement("cafpill", TodayWidgetType.CAFFEINE_PILL, TodayWidgetSize.PILL_1X1),
                TodayWidgetPlacement("steppill", TodayWidgetType.STEPS_PILL, TodayWidgetSize.PILL_1X1),
                TodayWidgetPlacement("m_bodyage", TodayWidgetType.BODY_AGE, TodayWidgetSize.TALL_1X2),
                TodayWidgetPlacement("m_battery", TodayWidgetType.STRAP_BATTERY, TodayWidgetSize.TALL_1X2),
                TodayWidgetPlacement("sleep", TodayWidgetType.SLEEP, TodayWidgetSize.WIDE_2X1),
            ),
        )
        val data = TodayWidgetsData(
            hydrationMl = 1750.0,
            hydrationGoalMl = 2500,
            stepsToday = 8420,
            caloriesBurned = 2140.0,
            caffeineMgToday = 140,
            caffeineActiveMg = 45,
            sleepAsleepMin = 458.0,
            sleepNeedMin = 480.0,
            sleepAwakeMin = 24.0,
            sleepRemMin = 104.0,
            sleepLightMin = 250.0,
            sleepDeepMin = 104.0,
            sleepWindowLabel = "23:12 – 07:14",
            bodyAge = 33.4,
            strapBatteryPct = 82,
        )
        capture("r2_s2_today_widgets") {
            val listState = rememberLazyListState()
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RidgeEyebrow("RIDGE-S2 · TODAY 2.0 WIDGET GRID")
                TodayWidgetGridSection(
                    layout = layout,
                    data = data,
                    listState = listState,
                    actions = TodayWidgetActions(),
                    onLayoutChange = {},
                )
            }
        }
    }

    @Test
    fun rs11fTargetWidgets() {
        val layout = TodayWidgetLayoutV2(
            version = 2,
            widgets = listOf(
                TodayWidgetPlacement("energy", TodayWidgetType.ENERGY, TodayWidgetSize.PILL_1X1),
                TodayWidgetPlacement("steppill", TodayWidgetType.STEPS_PILL, TodayWidgetSize.PILL_1X1),
                TodayWidgetPlacement("efftgt", TodayWidgetType.EFFORT_TARGET, TodayWidgetSize.WIDE_2X1),
                TodayWidgetPlacement("z2tgt", TodayWidgetType.ZONE2_TARGET, TodayWidgetSize.WIDE_2X1),
                TodayWidgetPlacement("z45tgt", TodayWidgetType.ZONE45_TARGET, TodayWidgetSize.WIDE_2X1),
            ),
        )
        val data = TodayWidgetsData(
            stepsToday = 8420,
            caloriesBurned = 2140.0,
            effort = 38.0,
            charge = 62.0,
            zone2Min = 22.0,
            zone45Min = 11.0,
        )
        capture("rs11f_target_widgets") {
            val listState = rememberLazyListState()
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RidgeEyebrow("RS-11F · TARGET WIDGETS")
                TodayWidgetGridSection(
                    layout = layout,
                    data = data,
                    listState = listState,
                    actions = TodayWidgetActions(),
                    onLayoutChange = {},
                )
                PastBedtimeCardContent(bedMin = 23 * 60, pastMin = 35, onDismiss = {})
            }
        }
    }

    @Test
    fun rs11fEnergyRings() {
        val layout = TodayWidgetLayoutV2(
            version = 2,
            widgets = listOf(TodayWidgetPlacement("enrings", TodayWidgetType.ENERGY_RINGS, TodayWidgetSize.DETAIL_2X2)),
        )
        val data = TodayWidgetsData(caloriesBurned = 2140.0, kcalEaten = 1620.0)
        capture("rs11f_energy_rings") {
            val listState = rememberLazyListState()
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RidgeEyebrow("RS-11F · ENERGY RINGS 2x2")
                TodayWidgetGridSection(layout = layout, data = data, listState = listState, actions = TodayWidgetActions(), onLayoutChange = {})
            }
        }
    }

    @Test
    fun rs11bTrendsMindfulness90d() {
        val today = java.time.LocalDate.of(2026, 12, 21)
        val sessions = (0 until 90 step 2).map { i ->
            ActivityDay(today.minusDays(i.toLong()), "Meditation", (8 + (i * 7) % 22).toDouble())
        }
        capture("rs11b_trends_mindfulness_90d") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RidgeEyebrow("RS-11B · TRENDS MINDFULNESS, 90 DAYS")
                RidgeMindCard(sessions = sessions, days = 90, today = today, onOpen = null)
            }
        }
    }

    @Test
    fun s2EffortOrbSheetCards() {
        capture("r2_s2_effort_sheet") {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                RidgeEyebrow("RIDGE-S2 · EFFORT ORB SHEET")
                Text("Effort", style = RidgeType.titleLg, color = Ridge.ink)
                EffortTargetBarCard(
                    currentEffort = 38,
                    hasEffort = true,
                    band = EffortTargetBand(target = 38, low = 35, high = 41),
                )
                EffortHrZonesCard(
                    zoneMinutes = listOf(18.0, 34.0, 22.0, 11.0, 4.0),
                    totalMinutes = 89,
                    z45Minutes = 15,
                    maxHrBpm = 188.0,
                )
            }
        }
    }

    @Test
    fun s3AboutRidgeScreen() {
        compose.setContent {
            CompositionLocalProvider(LocalPageScrollPx provides { 0f }) {
                AboutRidgeScreen()
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/r2_s3_about_ridge.png")
    }

    @Test
    fun s4FoodScreenCards() {
        val summary = FoodAnalytics.FoodRangeSummary(
            range = FoodAnalytics.FoodRange.D,
            fromDay = "2026-12-17",
            toDay = "2026-12-17",
            loggedDays = 1,
            mealCountToday = 3,
            avgEnergyKcal = 1860.0,
            avgProteinG = 132.0,
            avgCarbsG = 215.0,
            avgFatG = 64.0,
            avgFibreG = 28.0,
            avgSugarG = 34.0,
            avgSodiumMg = 1650.0,
            avgCaffeineMg = 120.0,
            avgBurnedKcal = 2420.0,
            avgActiveEnergyKcal = 580.0,
            targetLowKcal = 2120.0,
            targetHighKcal = 2520.0,
            targetZone = FoodAnalytics.TargetZone.UNDER,
            energyGapKcal = 560.0,
            isPartialDay = true,
            macros = listOf(
                FoodAnalytics.MacroBreakdown("Carbs", 215.0, 250.0, 45, FoodAnalytics.MacroRangeStatus.IN_RANGE),
                FoodAnalytics.MacroBreakdown("Fat", 64.0, 75.0, 30, FoodAnalytics.MacroRangeStatus.IN_RANGE),
                FoodAnalytics.MacroBreakdown("Protein", 132.0, 150.0, 25, FoodAnalytics.MacroRangeStatus.IN_RANGE),
            ),
            sourcePackages = listOf("com.cronometer.android"),
        )
        capture("r2_s4_food") {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                RidgeEyebrow("RIDGE-S4 · FOOD & NUTRITION (HEALTH CONNECT ONLY)")
                Text("Food", style = RidgeType.titleLg, color = Ridge.ink)
                EnergyBalanceCard(
                    summary = summary,
                    nowTimeLabel = "18:30",
                    waterMl = 1750.0,
                    waterGoalMl = 2500,
                    unitSystem = UnitSystem.METRIC,
                    hideNumbers = false,
                    onOpenHydration = {},
                )
                CalorieTargetCard(summary = summary, hideNumbers = false)
            }
        }
    }

    @Test
    fun s5MindAndStress7DayCards() {
        val minsList = listOf(10, 0, 15, 10, 12, 0, 20, 10, 8, 0, 15, 10, 12, 16)
        val bars = minsList.mapIndexed { idx, mins ->
            MindAnalytics.DayMinutesBar(
                dayIso = "2026-12-${(idx + 4).toString().padStart(2, '0')}",
                minutes = mins,
                sessionCount = if (mins > 0) 1 else 0,
                isToday = idx == minsList.lastIndex,
            )
        }
        val chart = MindAnalytics.FourteenDayChart(
            bars = bars,
            totalMinutes = minsList.sum(),
            totalSessions = minsList.count { it > 0 },
            startDateLabel = "4 Dec",
        )
        val weekZones = StressWeekZones(
            days = listOf(
                StressDayZoneBar(java.time.LocalDate.of(2026, 12, 11), "Fri", "Friday, 11 Dec", 420, 180, 45, true),
                StressDayZoneBar(java.time.LocalDate.of(2026, 12, 12), "Sat", "Saturday, 12 Dec", 480, 140, 20, true),
                StressDayZoneBar(java.time.LocalDate.of(2026, 12, 13), "Sun", "Sunday, 13 Dec", 510, 110, 15, true),
                StressDayZoneBar(java.time.LocalDate.of(2026, 12, 14), "Mon", "Monday, 14 Dec", 350, 210, 95, true),
                StressDayZoneBar(java.time.LocalDate.of(2026, 12, 15), "Tue", "Tuesday, 15 Dec", 390, 195, 65, true),
                StressDayZoneBar(java.time.LocalDate.of(2026, 12, 16), "Wed", "Wednesday, 16 Dec", 440, 160, 40, true),
                StressDayZoneBar(java.time.LocalDate.of(2026, 12, 17), "Today", "Today, 17 Dec", 410, 145, 30, true),
            ),
            avgHighMinPerDay = 44,
        )
        capture("r2_s5_mind_and_stress") {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                MindHeader(
                    summaryLine = "3 of 5 days this week · 38 min",
                    progressFraction = 0.6f,
                    daysThisWeek = 3,
                    weeklyTarget = 5,
                    onBack = {},
                )
                MindFourteenDayChartCard(chart = chart)
                StressLast7DaysCard(weekZones = weekZones)
            }
        }
    }

    @Test
    fun s6MuscleMapFigure() {
        val statuses = LiftMuscle.entries.associateWith { m ->
            val band = when (m) {
                LiftMuscle.quads, LiftMuscle.glutes -> MuscleLoadEngine.MuscleBand.WELL_ABOVE
                LiftMuscle.chest, LiftMuscle.hamstrings, LiftMuscle.calves -> MuscleLoadEngine.MuscleBand.ABOVE_USUAL
                LiftMuscle.rearDelts, LiftMuscle.forearms, LiftMuscle.adductors -> MuscleLoadEngine.MuscleBand.NOT_LATELY
                else -> MuscleLoadEngine.MuscleBand.USUAL
            }
            MuscleLoadEngine.MuscleStatus(
                muscle = m,
                displayName = SportMuscleCatalog.displayName(m),
                band = band,
                ratioVsUsual = when (band) {
                    MuscleLoadEngine.MuscleBand.WELL_ABOVE -> 1.85
                    MuscleLoadEngine.MuscleBand.ABOVE_USUAL -> 1.40
                    MuscleLoadEngine.MuscleBand.NOT_LATELY -> 0.0
                    MuscleLoadEngine.MuscleBand.USUAL -> 1.0
                },
                windowLoad = 120.0,
                usualWindowLoad = 100.0,
                thisWeekLoad = 120.0,
                fourWeekAvgWeeklyLoad = 100.0,
                lastWorkedTs = 1_765_900_000L,
                daysSinceLastWorked = if (band == MuscleLoadEngine.MuscleBand.NOT_LATELY) 18 else 2,
                contributingSessions = emptyList(),
                howEstimated = "From logged sets and workouts.",
            )
        }
        capture("r2_s6_muscle_map") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RidgeEyebrow("RIDGE-S6 · MUSCLE MAP (VS YOUR USUAL · 28 DAYS)")
                Text("Muscle map", style = RidgeType.titleLg, color = Ridge.ink)
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(440.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MuscleFigure(
                            sex = BodySex.MALE,
                            side = BodySide.FRONT,
                            statuses = statuses,
                            selectedMuscle = LiftMuscle.quads,
                            onSelectMuscle = {},
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize(),
                        )
                        MuscleFigure(
                            sex = BodySex.MALE,
                            side = BodySide.BACK,
                            statuses = statuses,
                            selectedMuscle = null,
                            onSelectMuscle = {},
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize(),
                        )
                    }
                }
            }
        }
    }

    @Test
    fun s6WorkoutsCardioStrength() {
        val cardio = WorkoutsBreakdownLogic.CardioBreakdown(
            sessionCount = 4,
            sessionsPerWeek = 3.5,
            totalMinutes = 192.0,
            totalDistanceMeters = 28_400.0,
            runningPaceSecPerKm = 318.0,
            avgHr = 148,
            maxHr = 176,
            zoneMinutes = listOf(22.0, 96.0, 44.0, 24.0, 6.0),
            buckets = listOf(
                WorkoutsBreakdownLogic.CardioBucket("W1", listOf(15.0, 70.0, 30.0, 15.0, 5.0), 3),
                WorkoutsBreakdownLogic.CardioBucket("W2", listOf(20.0, 82.0, 38.0, 18.0, 4.0), 4),
                WorkoutsBreakdownLogic.CardioBucket("W3", listOf(18.0, 90.0, 40.0, 22.0, 5.0), 4),
                WorkoutsBreakdownLogic.CardioBucket("Now", listOf(22.0, 96.0, 44.0, 24.0, 6.0), 4),
            ),
            maxBucketMinutes = 192.0,
            maxBucketSessions = 4,
            easyPct = 61,
            moderatePct = 23,
            hardPct = 16,
            verdict = WorkoutsBreakdownLogic.AerobicVerdict.WELL_POLARISED,
            isDailyBuckets = false,
        )
        val strength = WorkoutsBreakdownLogic.StrengthBreakdown(
            sessionCount = 3,
            sessionsPerWeek = 3.0,
            totalSets = 48,
            totalReps = 410,
            totalVolumeKg = 14_250.0,
            avgVolumePerSessionKg = 4_750.0,
            totalMinutes = 155.0,
            volumeBuckets = listOf(
                WorkoutsBreakdownLogic.StrengthVolumeBucket("W1", 11_800.0),
                WorkoutsBreakdownLogic.StrengthVolumeBucket("W2", 12_900.0),
                WorkoutsBreakdownLogic.StrengthVolumeBucket("W3", 13_400.0),
                WorkoutsBreakdownLogic.StrengthVolumeBucket("Now", 14_250.0),
            ),
            maxBucketVolumeKg = 14_250.0,
            avgWeeklyVolumeKg = 13_087.5,
            consistencyWeeks = listOf(
                WorkoutsBreakdownLogic.ConsistencyWeek("W1", 3),
                WorkoutsBreakdownLogic.ConsistencyWeek("W2", 3),
                WorkoutsBreakdownLogic.ConsistencyWeek("W3", 2),
                WorkoutsBreakdownLogic.ConsistencyWeek("Now", 3),
            ),
            weeksHitTarget = 3,
            consistencyPct = 75,
            muscleGroups = listOf(
                WorkoutsBreakdownLogic.CoarseMuscleRow(SportMuscleCatalog.CoarseGroup.LEGS, 16.0, 4.0),
                WorkoutsBreakdownLogic.CoarseMuscleRow(SportMuscleCatalog.CoarseGroup.CHEST, 12.0, 3.0),
                WorkoutsBreakdownLogic.CoarseMuscleRow(SportMuscleCatalog.CoarseGroup.BACK, 10.0, 2.5),
                WorkoutsBreakdownLogic.CoarseMuscleRow(SportMuscleCatalog.CoarseGroup.SHOULDERS, 6.0, 1.5),
                WorkoutsBreakdownLogic.CoarseMuscleRow(SportMuscleCatalog.CoarseGroup.ARMS, 4.0, 1.0),
            ),
            maxWeeklyMuscleSets = 4.0,
            isDailyBuckets = false,
        )
        capture("r2_s6_workouts_cardio_strength") {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                RidgeEyebrow("RIDGE-S6 · WORKOUTS CARDIO & STRENGTH")
                WorkoutsCardioCard(cardio = cardio, rangeDays = 28)
                WorkoutsStrengthCard(strength = strength, rangeDays = 28, onOpenMuscleMap = {})
            }
        }
    }
}
