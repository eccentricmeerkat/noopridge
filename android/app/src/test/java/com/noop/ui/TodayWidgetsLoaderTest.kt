package com.noop.ui

import com.noop.analytics.CaffeineIntake
import com.noop.analytics.GoalEngine
import com.noop.analytics.MuscleLoadEngine
import com.noop.data.FoodDay
import com.noop.data.FoodEntry
import com.noop.data.GoalRow
import com.noop.data.HrSample
import com.noop.data.JournalEntry
import com.noop.data.StepSample
import com.noop.data.WorkoutRow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** RS-12a: what the widgets read, how often, and which day they belong to. */
class TodayWidgetsLoaderTest {
    private val zone = ZoneId.of("Europe/London")
    private val today = LocalDate.of(2026, 12, 23)
    private val start = today.atStartOfDay(zone).toEpochSecond()

    private class CountingSource(
        val journal: List<JournalEntry> = emptyList(),
        val food: List<FoodDay> = emptyList(),
    ) : TodayWidgetSource {
        val reads = ArrayList<String>()
        override suspend fun series(key: String): List<SeriesPoint> { reads += "series:$key"; return emptyList() }
        override suspend fun lifts(sinceTs: Long): AppViewModel.LiftDataSnapshot { reads += "lifts"; return AppViewModel.LiftDataSnapshot() }
        override suspend fun workouts(fromTs: Long, toTs: Long): List<WorkoutRow> { reads += "workouts"; return emptyList() }
        override suspend fun foodDays(from: String, to: String): List<FoodDay> { reads += "foodDays"; return food }
        override suspend fun foodEntries(day: String): List<FoodEntry> { reads += "foodEntries"; return emptyList() }
        override suspend fun journal(from: String, to: String): List<JournalEntry> { reads += "journal"; return journal }
        override suspend fun waterLog(day: String): List<Pair<Long, Double>> { reads += "waterLog"; return emptyList() }
        override suspend fun heartRate(fromTs: Long, toTs: Long): List<HrSample> { reads += "heartRate"; return emptyList() }
        override suspend fun steps(fromTs: Long, toTs: Long): List<StepSample> { reads += "steps"; return emptyList() }
    }

    private fun load(source: TodayWidgetSource, needs: WidgetNeeds, items: List<JournalCatalogItem> = emptyList()) = runBlocking {
        TodayWidgetsLoader.load(source, needs, today, start, start + 50_000, DayOfWeek.MONDAY, zone, journalItems = items)
    }

    @Test
    fun aFullGridReadsEachSourceOnce() {
        var layout = TodayWidgetLayoutV2()
        // Every widget, and every choice of every widget that has one.
        TodayWidgetType.library.flatMap { it.second }.forEach { (type, size) ->
            repeat(if (type.idPrefix == null) 1 else 15) {
                layout = layout.copy(widgets = layout.widgets + newPlacement(layout.nextId(type), type, size, layout.widgets, TodayWidgetsData(today = today)))
            }
        }
        val source = CountingSource()
        val extras = load(source, WidgetNeeds.from(layout.widgets))
        assertEquals("a source was read twice: ${source.reads}", source.reads.size, source.reads.toSet().size)
        assertTrue(source.reads.containsAll(listOf("lifts", "workouts", "foodDays", "foodEntries", "journal", "waterLog", "heartRate", "steps")))
        assertNotNull(extras.muscle)
        assertEquals(MuscleLoadEngine.Window.HOURS_72, extras.muscle!!.window)
    }

    @Test
    fun aGridThatNeedsNothingExtraReadsNothing() {
        val source = CountingSource()
        val plain = listOf(TodayWidgetType.WATER, TodayWidgetType.STEPS_PILL, TodayWidgetType.SLEEP, TodayWidgetType.CAFFEINE_PILL)
        assertEquals(TodayWidgetsExtras(), load(source, WidgetNeeds.from(plain.map { TodayWidgetPlacement(it.raw, it) })))
        assertTrue(source.reads.isEmpty())
    }

    @Test
    fun everyCatalogueMetricAWidgetNamesExists() {
        (WidgetMetric.entries - WidgetMetric.KG_LIFTED).forEach { assertNotNull(it.key, MetricCatalog.forKey(it.key)) }
        BurnMetric.entries.mapNotNull { it.metricKey }.forEach { assertNotNull(it, MetricCatalog.forKey(it)) }
    }

    @Test
    fun aLoggedCoffeeOrDrinkIsFoundAndATraceInFoodIsNot() {
        fun yes(day: LocalDate, q: String, a: Boolean = true) = JournalEntry("j", day.toString(), q, a)
        fun food(day: LocalDate, mg: Double) = FoodDay(day.toString(), 2000.0, 90.0, 200.0, 60.0, 20.0, 30.0, 1500.0, mg, 3, "x", 0L)
        val source = CountingSource(
            journal = listOf(
                yes(today.minusDays(9), CAFFEINE_JOURNAL_QUESTION), yes(today, CAFFEINE_JOURNAL_QUESTION, false),
                yes(today.minusDays(4), "Did you drink any alcohol?"), yes(today, "Did you take magnesium?"),
            ),
            food = listOf(food(today.minusDays(6), 95.0), food(today, 8.0)),
        )
        val items = resolveJournalItems(emptyList(), emptyList())
        val extras = load(source, WidgetNeeds(journal = true, food = true), items)
        assertEquals(today.minusDays(6), extras.lastCaffeineDay)
        assertEquals(today.minusDays(4), extras.lastAlcoholDay)
        assertEquals(1 to 1, extras.supplements)
        assertEquals(8.0, extras.food!!.caffeineMg, 0.0)
        // With no supplements in the Journal there is nothing to count, not zero of zero.
        assertNull(load(source, WidgetNeeds(journal = true), items.filter { it.group != JournalGroup.Supplements }).supplements)
    }

    @Test
    fun targetsComeFromTheUsersGoals() {
        fun goal(key: String, target: Double, unit: String, kind: String = GoalRow.KIND_WEEKLY, status: String = GoalRow.STATUS_ACTIVE) = GoalRow(
            id = key + kind + status, title = key, kind = kind, metricKey = key, target = target, unit = unit, status = status, cadence = GoalRow.CADENCE_WEEKLY, startDate = "2026-12-01", createdAt = 0L, updatedAt = 0L,
        )
        assertEquals(8000.0, WidgetTargets.from(emptyList()).steps, 0.0)
        val t = WidgetTargets.from(
            listOf(
                goal(GoalEngine.METRIC_STEPS_DAILY, 70_000.0, "steps"), goal(GoalEngine.METRIC_MINDFUL_MINUTES, 105.0, "min"),
                goal(GoalEngine.METRIC_ZONE2_MINUTES, 600.0, "min", GoalRow.KIND_MONTHLY), goal(GoalEngine.METRIC_ACTIVE_MINUTES, 200.0, "min"),
            ),
        )
        assertEquals(WidgetTargets(10_000.0, 15.0, 20.0, 200.0), t)
        // "One steady 45 minutes" inside a long-term goal is a session, not the week's total.
        val step = goal(GoalEngine.METRIC_ACTIVE_MINUTES, 45.0, "min").copy(parentGoalId = "long")
        assertEquals(150.0, WidgetTargets.from(listOf(step)).activeMinWeek, 0.0)
        // "5 days at 8,000" is a count of days, not a step figure; an archived goal no longer sets one.
        assertEquals(8000.0, WidgetTargets.from(listOf(goal(GoalEngine.METRIC_STEPS_DAILY, 5.0, "days"))).steps, 0.0)
        assertEquals(8000.0, WidgetTargets.from(listOf(goal(GoalEngine.METRIC_STEPS_AVERAGE, 12_000.0, "steps", status = GoalRow.STATUS_ARCHIVED))).steps, 0.0)
    }

    @Test
    fun theDayRollsAtItsOwnBoundaryInEveryZone() {
        val config = mapOf("kind" to "nic", "length" to "30", "startDay" to "2026-12-20")
        val detox = TodayWidgetPlacement("x1", TodayWidgetType.DETOX, config = config)
        fun done(now: ZonedDateTime) = TodayWidgetsData(today = logicalDay(now)).detoxProgress(detox).done
        // 03:59 is still the 22nd's day and 04:00 the 23rd's.
        assertEquals(2, done(ZonedDateTime.of(2026, 12, 23, 3, 59, 0, 0, zone)))
        assertEquals(3, done(ZonedDateTime.of(2026, 12, 23, 4, 0, 0, 0, zone)))
        // The same instant after flying to Tokyo is already the next day there.
        val evening = ZonedDateTime.of(2026, 12, 23, 20, 0, 0, 0, zone)
        assertEquals(3, done(evening))
        assertEquals(4, done(evening.withZoneSameInstant(ZoneId.of("Asia/Tokyo"))))
    }

    @Test
    fun wakingWindowUsesTheUsersOwnTimes() {
        val woke = today.atTime(8, 10).atZone(zone).toEpochSecond()
        assertEquals(woke to today.atTime(22, 30).atZone(zone).toEpochSecond(), wakingWindow(today, woke, 22 * 60 + 30, 23 * 60, zone))
        // A half past midnight bedtime is tonight's, and last night's wake is not today's.
        val (wake, bed) = wakingWindow(today, woke - 86_400, 30, 23 * 60, zone)
        assertEquals(today.atTime(7, 0).atZone(zone).toEpochSecond(), wake)
        assertEquals(today.plusDays(1).atTime(0, 30).atZone(zone).toEpochSecond(), bed)
    }

    @Test
    fun aCurveIsOnlyDrawnWhenItsTimesAddUpToTheFigure() {
        val log = mapOf(BurnMetric.WATER to com.noop.analytics.BurnUp.cumulative(listOf(start + 30_000 to 500.0, start + 40_000 to 500.0)))
        fun data(ml: Double) = TodayWidgetsData(
            hydrationMl = ml, today = today, nowTs = start + 50_000, wakeTs = start + 25_000, bedTs = start + 82_000, extras = TodayWidgetsExtras(burn = log),
        )
        assertFalse(data(1000.0).burnModel(BurnMetric.WATER).points.isEmpty())
        // Another 700 ml came from Health Connect with no times, so the number stands alone.
        val imported = data(1700.0).burnModel(BurnMetric.WATER)
        assertTrue(imported.points.isEmpty())
        assertEquals(1.7, imported.now!!, 1e-9)
    }

    @Test
    fun readingsAndTheirChange() {
        fun p(ago: Long, v: Double) = SeriesPoint(today.minusDays(ago).toString(), v)
        assertEquals(56.0 to 58.0, latestPair(listOf(p(1, 58.0), p(0, 56.0)), today))
        assertNull(latestPair(listOf(p(20, 58.0)), today))
        assertNull(latestPair(emptyList(), today))
        assertEquals("▼ 2", changeArrow(56.0, 58.0) { widgetNumber(it) })
        assertNull(changeArrow(56.0, 56.2) { widgetNumber(it) })
        assertNull(changeArrow(56.0, null) { widgetNumber(it) })
        assertEquals(listOf(null, null, null, null, null, 58.0, 56.0), lastSevenDays(listOf(p(1, 58.0), p(0, 56.0), p(9, 1.0)), today))
        assertEquals("−1,100", netKcal(1280.0, 2380.0))
        assertNull(netKcal(null, 2380.0))
        assertEquals(listOf("2", "1.5", "1.75"), listOf(2000.0, 1500.0, 1750.0).map(::widgetLitres))
    }

    @Test
    fun aCoffeeJustLoggedEndsTheRunBeforeTheJournalIsReadAgain() {
        val detox = TodayWidgetPlacement("x1", TodayWidgetType.DETOX, config = mapOf("kind" to "caf", "length" to "30", "startDay" to "2026-12-11"))
        assertEquals(12, TodayWidgetsData(today = today).detoxProgress(detox).done)
        val noon = today.atTime(12, 0).atZone(ZoneId.systemDefault()).toEpochSecond()
        assertEquals(0, TodayWidgetsData(today = today, caffeineIntakes = listOf(CaffeineIntake("1", noon, 95.0))).detoxProgress(detox).done)
    }
}
