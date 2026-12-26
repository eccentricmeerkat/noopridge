package com.noop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** RS-12b (b3): each widget opens its own page, and nothing leaves Today in edit mode. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h900dp-xhdpi")
class TodayWidgetTapsTest {
    @get:Rule val compose = createComposeRule()

    private val went = ArrayList<String>()
    private val actions = TodayWidgetActions(
        onAddWater250ml = { went += "+water" }, onAddCoffee = { went += "+coffee" }, onOpenHydration = { went += "hydration" },
        onOpenSleep = { went += "sleep" }, onOpenTrends = { went += "trends" }, onOpenJournal = { went += "journal:$it" },
        onOpenProfile = { went += "profile" }, onOpenDevices = { went += "devices" }, onOpenBaseline = { went += "baseline" },
        onOpenFood = { went += "food" }, onOpenMind = { went += "mind" }, onOpenGoals = { went += "goals" },
        onOpenGoalDetail = { went += "goal:$it" }, onOpenAchievements = { went += "achievements:${AchievementsOpenRequest.take()}" },
        onOpenWorkouts = { went += "workouts" }, onOpenMuscleMap = { went += "muscle" }, onOpenMetric = { went += "metric:$it" },
    )

    private data class Case(val widget: TodayWidgetPlacement, val lands: String)

    private fun case(type: TodayWidgetType, lands: String, vararg config: Pair<String, String>, badge: String? = null) =
        Case(TodayWidgetPlacement(type.raw + config.joinToString { it.second }, type, badgeId = badge, config = config.toMap()), lands)

    private val badge = com.noop.analytics.AchievementCatalog.ALL[5].id

    private val cases = listOf(
        case(TodayWidgetType.WATER, "hydration"), case(TodayWidgetType.WATER_GLASS, "hydration"), case(TodayWidgetType.HEAT_DAY, "hydration"),
        case(TodayWidgetType.BURNED, "food"), case(TodayWidgetType.ENERGY, "food"), case(TodayWidgetType.CALORIES, "food"),
        case(TodayWidgetType.ENERGY_BARS, "food"), case(TodayWidgetType.ENERGY_RINGS, "food"), case(TodayWidgetType.BURNED_TARGET, "food"),
        case(TodayWidgetType.STEPS_PILL, "trends"), case(TodayWidgetType.STEPS_TARGET, "trends"), case(TodayWidgetType.MIND_PILL, "mind"),
        case(TodayWidgetType.CAFFEINE_PILL, "journal:caffeine"), case(TodayWidgetType.CAFFEINE_ACTIVE, "journal:caffeine"),
        case(TodayWidgetType.CAFFEINE_CURVE, "journal:caffeine"), case(TodayWidgetType.SUPPLEMENTS, "journal:null"),
        case(TodayWidgetType.BEDTIME, "sleep"), case(TodayWidgetType.BEDTIME_COUNTDOWN, "sleep"), case(TodayWidgetType.SLEEP, "sleep"),
        case(TodayWidgetType.KG_LIFTED, "workouts"), case(TodayWidgetType.MUSCLE_LOAD, "muscle"), case(TodayWidgetType.GOALS, "goals"),
        case(TodayWidgetType.WEEKLY_GOALS, "goals"), case(TodayWidgetType.MONTHLY_GOALS, "goals"), case(TodayWidgetType.TARGETS, "goals"),
        case(TodayWidgetType.GET_YOUNGER, "goals"), case(TodayWidgetType.WEIGHT, "metric:weight"), case(TodayWidgetType.BODY_AGE, "baseline"),
        case(TodayWidgetType.STRAP_BATTERY, "devices"), case(TodayWidgetType.EFFORT_TARGET, "metric:strain"),
        case(TodayWidgetType.ZONE2_TARGET, "trends"), case(TodayWidgetType.ZONE45_TARGET, "trends"),
        case(TodayWidgetType.ACHIEVEMENT_TARGET, "picker", badge = badge),
        case(TodayWidgetType.ANY_METRIC, "metric:rhr"), case(TodayWidgetType.ANY_METRIC, "metric:strain", "metric" to "strain"),
        case(TodayWidgetType.WEEK, "metric:weight", "metric" to "weight"), case(TodayWidgetType.WEEK, "workouts", "metric" to "kg"),
        case(TodayWidgetType.BURN_UP, "metric:steps"), case(TodayWidgetType.BURN_UP, "hydration", "metric" to "water"),
        case(TodayWidgetType.BURN_UP, "metric:mindful_min", "metric" to "mind"),
        case(TodayWidgetType.LIMIT, "journal:caffeine"), case(TodayWidgetType.LIMIT, "food", "limit" to "sug"),
        case(TodayWidgetType.DETOX, "picker"),
    )

    private var shown by mutableStateOf(cases.first())
    private var editing by mutableStateOf(false)

    private fun show() = compose.setContent {
        Box(Modifier.width(360.dp).testTag("card")) {
            key(shown, editing) { WidgetCardContent(shown.widget, TodayWidgetsData(), actions, onConfigure = { went += "picker" }, editMode = editing) }
        }
    }

    /** Right of the middle: clear of the + buttons, which are on the left. */
    private fun tap(): String {
        went.clear()
        compose.waitForIdle()
        compose.onNodeWithTag("card").performTouchInput { click(Offset(width * 0.62f, height * 0.5f)) }
        compose.waitForIdle()
        return went.joinToString()
    }

    @Test
    fun everyWidgetOpensItsPage() {
        assertEquals("every widget is covered", TodayWidgetType.entries.toSet(), cases.map { it.widget.type }.toSet())
        show()
        for (c in cases) { shown = c; assertEquals(c.widget.id, c.lands, tap()) }
    }

    @Test
    fun inEditModeATapNeverLeavesToday() {
        show()
        editing = true
        for (c in cases) { shown = c; assertEquals(c.widget.id, if (c.widget.type.hasPicker) "picker" else "", tap()) }
    }

    @Test
    fun quickAddsLogWithoutOpeningThePage() {
        shown = cases.first { it.widget.type == TodayWidgetType.TARGETS }
        show()
        compose.onNodeWithContentDescription("Add 250 ml of water").performClick()
        compose.onNodeWithContentDescription("Add a coffee, 95 mg").performClick()
        assertEquals(listOf("+water", "+coffee"), went)
        editing = true
        compose.waitForIdle()
        assertEquals("", went.apply { clear() }.joinToString())
    }
}
