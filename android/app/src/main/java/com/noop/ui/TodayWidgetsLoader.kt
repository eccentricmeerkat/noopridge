package com.noop.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.noop.R
import com.noop.analytics.BurnPoint
import com.noop.analytics.BurnUp
import com.noop.analytics.DetoxKind
import com.noop.analytics.FoodAnalytics
import com.noop.analytics.GoalEngine
import com.noop.analytics.HydrationStore
import com.noop.analytics.MuscleLoadEngine
import com.noop.analytics.StrainScorer
import com.noop.analytics.WidgetLimit
import com.noop.analytics.WorkoutsBreakdownLogic
import com.noop.analytics.cumulativeSteps
import com.noop.analytics.weeklyKgLifted
import com.noop.data.DailyMetric
import com.noop.data.FoodDay
import com.noop.data.FoodEntry
import com.noop.data.GoalRow
import com.noop.data.HrSample
import com.noop.data.JournalEntry
import com.noop.data.MindSessionRow
import com.noop.data.StepSample
import com.noop.data.WhoopRepository
import com.noop.data.WorkoutRow
import com.noop.ui.ridge.RidgeIcons
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

// RS-12a: everything the Today widgets read beyond what Today already has in hand. The grid stays free of database calls:
// Today works out what the placed widgets need, loads each source once, and hands the grid the result.

/** One metric the "any metric" and "7 days" widgets can show; [key] is its [MetricCatalog] key, stored in the layout. */
internal enum class WidgetMetric(
    val key: String,
    @StringRes val titleRes: Int,
    @StringRes val shortRes: Int,
    val unit: String,
    val accent: Color,
    val icon: ImageVector,
    val higherIsBetter: Boolean,
    val decimals: Int = 0,
) {
    RESTING_HR("rhr", R.string.wm_rhr, R.string.wm_rhr_short, "bpm", Ridge.dataHeart, RidgeIcons.heart, false),
    HRV("hrv", R.string.wm_hrv, R.string.wm_hrv, "ms", Ridge.dataHrv, RidgeIcons.pulse, true),
    CHARGE("recovery", R.string.wm_charge, R.string.wm_charge, "", Ridge.charge, RidgeIcons.bolt, true),
    EFFORT("strain", R.string.wm_effort, R.string.wm_effort, "", Ridge.effort, RidgeIcons.dumbbell, true),
    STRESS("stress", R.string.wm_stress, R.string.wm_stress, "", Ridge.stateModerate, RidgeIcons.chartAxis, false, 1),
    BREATHING("resp", R.string.wm_resp, R.string.wm_resp_short, "rpm", Ridge.dataBreath, RidgeIcons.wind, false, 1),
    SPO2("spo2", R.string.wm_spo2, R.string.wm_spo2_short, "%", Ridge.effort, RidgeIcons.droplet, true),
    SLEEP("sleep", R.string.wm_sleep, R.string.wm_sleep, "h", Ridge.rest, RidgeIcons.moon, true),
    EFFICIENCY("efficiency", R.string.wm_efficiency, R.string.wm_efficiency_short, "%", Ridge.rest, RidgeIcons.moon, true),
    STEPS("steps", R.string.wm_steps, R.string.wm_steps, "", Ridge.stateGood, RidgeIcons.runner, true),
    ACTIVE_ENERGY("hc_active_kcal", R.string.wm_active, R.string.wm_active_short, "kcal", Ridge.dataEnergy, RidgeIcons.flame, true),
    AVERAGE_HR("avg_hr", R.string.wm_avg_hr, R.string.wm_avg_hr_short, "bpm", Ridge.dataHeart, RidgeIcons.heart, false),
    SKIN_TEMP("skin", R.string.wm_skin, R.string.wm_skin_short, "°C", Ridge.dataEnergy, RidgeIcons.thermometer, false, 1),
    MOOD("mood", R.string.wm_mood, R.string.wm_mood, "", Ridge.stateGood, RidgeIcons.sparkle, true, 1),
    VO2_MAX("vo2max", R.string.wm_vo2, R.string.wm_vo2, "", Ridge.rest, RidgeIcons.trendUp, true, 1),
    WEIGHT("weight", R.string.wm_weight, R.string.wm_weight, "kg", Ridge.dataEnergy, RidgeIcons.scale, false, 1),
    KG_LIFTED(KG_KEY, R.string.wm_kg_weeks, R.string.wm_kg_short, "kg", Ridge.effort, RidgeIcons.dumbbell, true);

    companion object {
        /** The "any metric" picker, in the board's order. */
        val forAnyMetric = listOf(
            RESTING_HR, HRV, CHARGE, EFFORT, STRESS, BREATHING, SPO2, SLEEP, EFFICIENCY, STEPS, ACTIVE_ENERGY, AVERAGE_HR,
            SKIN_TEMP, MOOD, VO2_MAX,
        )

        /** The "7 days" picker, in the board's order. */
        val forWeek = listOf(STEPS, SLEEP, ACTIVE_ENERGY, WEIGHT, RESTING_HR, HRV, KG_LIFTED)

        /** These add up over a day, so they draw as bars with the average as the number; the rest are levels. */
        val dailyTotals = setOf(STEPS, SLEEP, ACTIVE_ENERGY, KG_LIFTED)

        fun fromKey(key: String?, among: List<WidgetMetric>): WidgetMetric = among.firstOrNull { it.key == key } ?: among.first()
    }
}

private const val KG_KEY = "kg"

/** What the burn-up widget can follow; [metricKey] is the detail page its tap opens (null: the metric's own page). */
internal enum class BurnMetric(
    val key: String,
    @StringRes val titleRes: Int,
    val unit: String,
    val accent: Color,
    val icon: ImageVector,
    val metricKey: String?,
) {
    STEPS("steps", R.string.wm_steps, "", Ridge.stateGood, RidgeIcons.runner, "steps"),
    WATER("water", R.string.widget_water, "L", Ridge.dataHydration, RidgeIcons.droplet, null),
    PROTEIN("protein", R.string.wm_protein, "g", Ridge.dataEnergy, RidgeIcons.forkKnife, "protein_g"),
    ACTIVE_ENERGY("kcal", R.string.wm_active, "kcal", Ridge.dataEnergy, RidgeIcons.flame, "hc_active_kcal"),
    EFFORT("effort", R.string.wm_effort, "", Ridge.effort, RidgeIcons.bolt, "strain"),
    ZONE_2("z2", R.string.widget_zone2, "min", Ridge.dataHeart, RidgeIcons.heart, null),
    MINDFUL("mind", R.string.widget_mindful, "min", Ridge.dataMindfulness, RidgeIcons.mind, "mindful_min");

    companion object {
        fun fromKey(key: String?): BurnMetric = entries.firstOrNull { it.key == key } ?: STEPS
    }
}

/** The bars the Targets widget can hold; [key] is what [TodayWidgetPlacement.targetKeys] stores. */
internal enum class WidgetTarget(val key: String, @StringRes val titleRes: Int, val unit: String, val accent: Color) {
    ACTIVE("active", R.string.wt_active, "min", Ridge.effort),
    WATER("water", R.string.widget_water, "L", Ridge.dataHydration),
    CAFFEINE("caf", R.string.widget_caffeine, "mg", Ridge.charge),
    STEPS("steps", R.string.wm_steps, "", Ridge.stateGood),
    PROTEIN("protein", R.string.wm_protein, "g", Ridge.dataEnergy),
    MINDFUL("mindful", R.string.widget_mindful, "min", Ridge.dataMindfulness);

    companion object {
        val DEFAULT = listOf(ACTIVE, WATER, CAFFEINE)

        /** The stored choice in the picker's order; an empty or unreadable one is the default three. */
        fun chosen(keys: List<String>?): List<WidgetTarget> =
            entries.filter { it.key in keys.orEmpty() }.ifEmpty { DEFAULT }
    }
}

/** Daily goals, taken from the user's own goals where they have one and otherwise the figure the app already counts by. */
internal data class WidgetTargets(
    val steps: Double = GoalEngine.DEFAULT_STEPS_DAY_THRESHOLD.toDouble(),
    val mindfulMin: Double = 10.0,
    val zone2Min: Double = TodayTargets.ZONE2_MIN,
    val activeMinWeek: Double = 150.0,
) {
    companion object {
        fun from(goals: List<GoalRow>): WidgetTargets {
            val live = goals.filter { it.status != GoalRow.STATUS_ARCHIVED && it.target > 0.0 }
            fun GoalRow.days() = if (kind == GoalRow.KIND_MONTHLY) 30.0 else 7.0
            // A long-term goal's steps can share a metric ("one steady 45 minutes" beside 150 a week); the largest is the total.
            fun goal(key: String) = live.filter { it.metricKey == key }.maxByOrNull { it.target / it.days() }
            val base = WidgetTargets()
            return WidgetTargets(
                steps = goal(GoalEngine.METRIC_STEPS_AVERAGE)?.target
                    ?: goal(GoalEngine.METRIC_STEPS_DAILY)?.takeIf { it.unit.equals("steps", true) }?.let { it.target / it.days() }
                    ?: base.steps,
                mindfulMin = goal(GoalEngine.METRIC_MINDFUL_MINUTES)?.takeIf { !it.unit.equals("days", true) }
                    ?.let { it.target / it.days() } ?: base.mindfulMin,
                zone2Min = goal(GoalEngine.METRIC_ZONE2_MINUTES)?.let { it.target / it.days() } ?: base.zone2Min,
                activeMinWeek = goal(GoalEngine.METRIC_ACTIVE_MINUTES)?.takeIf { it.parentGoalId == null }
                    ?.let { it.target / it.days() * 7.0 } ?: base.activeMinWeek,
            )
        }
    }
}

/** The user's own maximums over [WidgetLimit]'s defaults. One pref, carried in the backup. */
internal object WidgetLimitPrefs {
    const val KEY_LIMITS = "today.widgetLimits"

    fun load(context: Context): Map<WidgetLimit, Double> = WidgetLimit.decode(NoopPrefs.of(context).getString(KEY_LIMITS, null))

    fun set(context: Context, limit: WidgetLimit, max: Double): Map<WidgetLimit, Double> {
        val next = load(context) + (limit to max)
        NoopPrefs.of(context).edit().putString(KEY_LIMITS, WidgetLimit.encode(next)).apply()
        return next
    }
}

/** What the placed widgets need read. A source nothing on Today shows is never queried. */
internal data class WidgetNeeds(
    val series: Set<String> = emptySet(),
    val burn: Set<BurnMetric> = emptySet(),
    val lifts: Boolean = false,
    val muscle: Boolean = false,
    val food: Boolean = false,
    val foodEntries: Boolean = false,
    val journal: Boolean = false,
    val workouts: Boolean = false,
) {
    operator fun plus(o: WidgetNeeds) = WidgetNeeds(
        series + o.series, burn + o.burn, lifts || o.lifts, muscle || o.muscle, food || o.food, foodEntries || o.foodEntries,
        journal || o.journal, workouts || o.workouts,
    )

    companion object {
        fun from(widgets: List<TodayWidgetPlacement>): WidgetNeeds = widgets.fold(WidgetNeeds()) { acc, w -> acc + of(w) }

        /** What the library's previews need: one of each widget as it is first added. */
        val library: WidgetNeeds by lazy {
            from(TodayWidgetType.library.flatMap { it.second }.map { (type, size) -> TodayWidgetPlacement(type.raw, type, size) })
        }

        private fun of(w: TodayWidgetPlacement): WidgetNeeds {
            val metric = w.config[TodayWidgetPlacement.CONFIG_METRIC]
            return when (w.type) {
                TodayWidgetType.ANY_METRIC -> WidgetNeeds(series = setOf(WidgetMetric.fromKey(metric, WidgetMetric.forAnyMetric).key))
                TodayWidgetType.WEEK -> WidgetMetric.fromKey(metric, WidgetMetric.forWeek).let {
                    if (it == WidgetMetric.KG_LIFTED) WidgetNeeds(lifts = true) else WidgetNeeds(series = setOf(it.key))
                }
                TodayWidgetType.WEIGHT -> WidgetNeeds(series = setOf(WidgetMetric.WEIGHT.key))
                TodayWidgetType.KG_LIFTED -> WidgetNeeds(lifts = true)
                TodayWidgetType.MUSCLE_LOAD -> WidgetNeeds(lifts = true, muscle = true, workouts = true)
                TodayWidgetType.ENERGY, TodayWidgetType.CALORIES, TodayWidgetType.ENERGY_BARS, TodayWidgetType.ENERGY_RINGS ->
                    WidgetNeeds(food = true)
                TodayWidgetType.LIMIT -> when (WidgetLimit.fromKey(w.config[TodayWidgetPlacement.CONFIG_LIMIT])) {
                    WidgetLimit.CAFFEINE -> WidgetNeeds()
                    WidgetLimit.SATURATED_FAT -> WidgetNeeds(foodEntries = true)
                    else -> WidgetNeeds(food = true)
                }
                TodayWidgetType.BURN_UP -> BurnMetric.fromKey(metric).let {
                    WidgetNeeds(
                        burn = setOf(it),
                        series = if (it == BurnMetric.ACTIVE_ENERGY) setOf(WidgetMetric.ACTIVE_ENERGY.key) else emptySet(),
                        food = it == BurnMetric.PROTEIN,
                        foodEntries = it == BurnMetric.PROTEIN,
                        workouts = it == BurnMetric.ZONE_2,
                    )
                }
                TodayWidgetType.TARGETS -> WidgetNeeds(food = true, workouts = true)
                TodayWidgetType.SUPPLEMENTS -> WidgetNeeds(journal = true)
                TodayWidgetType.DETOX -> when (DetoxKind.fromKey(w.config[TodayWidgetPlacement.CONFIG_KIND])) {
                    DetoxKind.CAFFEINE -> WidgetNeeds(journal = true, food = true)
                    DetoxKind.ALCOHOL -> WidgetNeeds(journal = true)
                    else -> WidgetNeeds()
                }
                else -> WidgetNeeds()
            }
        }
    }
}

/** The database behind the widgets, as an interface so a test can count the reads. */
internal interface TodayWidgetSource {
    suspend fun series(key: String): List<SeriesPoint>
    suspend fun lifts(sinceTs: Long): AppViewModel.LiftDataSnapshot
    suspend fun workouts(fromTs: Long, toTs: Long): List<WorkoutRow>
    suspend fun foodDays(from: String, to: String): List<FoodDay>
    suspend fun foodEntries(day: String): List<FoodEntry>
    suspend fun journal(from: String, to: String): List<JournalEntry>
    suspend fun waterLog(day: String): List<Pair<Long, Double>>
    suspend fun heartRate(fromTs: Long, toTs: Long): List<HrSample>
    suspend fun steps(fromTs: Long, toTs: Long): List<StepSample>
}

internal class RepoWidgetSource(private val vm: AppViewModel, private val days: List<DailyMetric>) : TodayWidgetSource {
    private var inputs: com.noop.metrics.V10MetricInputs? = null

    // Two months covers seven days of readings and the previous one of a metric that is not read every day.
    override suspend fun series(key: String): List<SeriesPoint> = MetricCatalog.forKey(key)
        ?.loadSeries(vm, days.sortedBy { it.day }.takeLast(60), { inputs ?: registryInputsFor(vm).also { inputs = it } }).orEmpty()

    override suspend fun lifts(sinceTs: Long) = vm.loadLiftDataSince(sinceTs)
    override suspend fun workouts(fromTs: Long, toTs: Long) = vm.repo.workoutsAllSources(vm.deviceId, fromTs, toTs)
    override suspend fun foodDays(from: String, to: String) = vm.repo.foodDaysInRange(from, to)
    override suspend fun foodEntries(day: String) = vm.repo.foodEntriesForDay(day)
    override suspend fun journal(from: String, to: String): List<JournalEntry> = mergeJournalEntries(
        imported = vm.repo.journal("my-whoop", from, to),
        native = vm.repo.journal(JOURNAL_DEVICE_ID, from, to),
    )
    override suspend fun waterLog(day: String) = HydrationStore.intakeLog(vm.repo, day)
    override suspend fun heartRate(fromTs: Long, toTs: Long) = vm.repo.hrSamplesUnion(vm.activeStrapId, fromTs, toTs)
    override suspend fun steps(fromTs: Long, toTs: Long): List<StepSample> =
        WhoopRepository.importedSourceIdsFor(vm.activeStrapId).asSequence().toList()
            .firstNotNullOfOrNull { id -> vm.repo.stepSamples(id, fromTs, toTs).takeIf { it.size > 1 } }.orEmpty()
}

/** Who is being measured, for turning heart rate into an Effort line. */
internal data class WidgetHrProfile(val maxHr: Double?, val restingHr: Double, val method: StrainScorer.Method, val sex: String)

/** The extra readings behind the RS-12 widgets. Every absent reading stays null or empty, and shows as a dash. */
internal data class TodayWidgetsExtras(
    val series: Map<String, List<SeriesPoint>> = emptyMap(),
    /** Kilograms lifted in each of the last four weeks, this one last; null until read. */
    val kgWeeks: List<Double>? = null,
    val muscle: MuscleLoadEngine.Snapshot? = null,
    val food: FoodDay? = null,
    val saturatedFatG: Double? = null,
    /** Supplements ticked in today's Journal, and how many it asks about. */
    val supplements: Pair<Int, Int>? = null,
    val lastCaffeineDay: LocalDate? = null,
    val lastAlcoholDay: LocalDate? = null,
    val activeMinWeek: Double? = null,
    val burn: Map<BurnMetric, List<BurnPoint>> = emptyMap(),
)

internal object TodayWidgetsLoader {
    /** Everything read once, whichever and however many widgets ask for it. */
    suspend fun load(
        source: TodayWidgetSource,
        needs: WidgetNeeds,
        today: LocalDate,
        dayStartTs: Long,
        nowTs: Long,
        weekStart: DayOfWeek,
        zone: ZoneId,
        mindSessions: List<MindSessionRow> = emptyList(),
        journalItems: List<JournalCatalogItem> = emptyList(),
        hr: WidgetHrProfile? = null,
    ): TodayWidgetsExtras {
        val key = today.toString()
        val series = needs.series.associateWith { source.series(it) }
        // The muscle map compares against the usual load, so it reads as far back as its own page does.
        val lifts = if (needs.lifts) source.lifts(nowTs - (if (needs.muscle) 90L else 35L) * DAY) else null
        val workouts = if (needs.workouts) source.workouts(nowTs - (if (needs.muscle) 90L else 8L) * DAY, nowTs) else emptyList()
        // A detox can run for 90 days, and a run only breaks on a logged day inside it.
        val since = today.minusDays(91).toString()
        val foodDays = if (needs.food) source.foodDays(if (needs.journal) since else key, key) else emptyList()
        val entries = if (needs.foodEntries) source.foodEntries(key) else emptyList()
        val journal = if (needs.journal) source.journal(since, key) else emptyList()
        val beats = if (BurnMetric.EFFORT in needs.burn || BurnMetric.ACTIVE_ENERGY in needs.burn) source.heartRate(dayStartTs, nowTs) else emptyList()

        val burn = needs.burn.associateWith { m ->
            when (m) {
                BurnMetric.STEPS -> cumulativeSteps(source.steps(dayStartTs, nowTs))
                BurnMetric.WATER -> BurnUp.cumulative(source.waterLog(key))
                BurnMetric.PROTEIN -> BurnUp.cumulative(entries.mapNotNull { e -> e.proteinG?.let { e.startTs to it } })
                BurnMetric.MINDFUL -> BurnUp.cumulative(
                    com.noop.analytics.MindAnalytics.qualifyingSessions(mindSessions).filter { it.day == key }
                        .map { it.endedAt to Math.round(it.durationSec / 60.0).toDouble().coerceAtLeast(1.0) },
                )
                BurnMetric.ZONE_2 -> BurnUp.cumulative(
                    workouts.filter { it.startTs >= dayStartTs }.flatMap { w ->
                        listOf(w.startTs to 0.0, w.endTs to WorkoutsBreakdownLogic.workoutZoneMinutes(w)[1])
                    },
                    stepped = false,
                )
                BurnMetric.EFFORT -> effortLine(beats, hr)
                BurnMetric.ACTIVE_ENERGY -> activeLine(beats, hr)
            }
        }
        val weekDay = today.with(TemporalAdjusters.previousOrSame(weekStart)).atStartOfDay(zone).toEpochSecond()
        val lastFoodCaffeine = foodDays.filter { it.caffeineMg >= DetoxKind.FOOD_CAFFEINE_BREAK_MG }.maxOfOrNull { it.day }
        return TodayWidgetsExtras(
            series = series,
            kgWeeks = lifts?.let { weeklyKgLifted(it.sessions, it.sets, today, weekStart, zone) },
            muscle = if (needs.muscle && lifts != null) {
                MuscleLoadEngine.compute(workouts, lifts.sessions, lifts.sets, lifts.exercises, MuscleLoadEngine.Window.HOURS_72, nowTs)
            } else null,
            food = foodDays.firstOrNull { it.day == key && it.mealCount > 0 },
            saturatedFatG = entries.takeIf { it.isNotEmpty() }
                ?.let { FoodAnalytics.fullNutrients(it).firstOrNull { row -> row.key == "saturated_fat_g" }?.amount },
            supplements = if (needs.journal) supplementsToday(journalItems, journal.filter { it.day == key }) else null,
            lastCaffeineDay = latestDay(listOfNotNull(lastLogged(journal, "caffeine"), lastFoodCaffeine)),
            lastAlcoholDay = latestDay(listOfNotNull(lastLogged(journal, "alcohol"))),
            activeMinWeek = if (needs.workouts) {
                workouts.filter { it.startTs >= weekDay }.sumOf { ((it.durationS ?: (it.endTs - it.startTs).toDouble()) / 60.0).coerceAtLeast(0.0) }
            } else null,
            burn = burn,
        )
    }

    private fun lastLogged(journal: List<JournalEntry>, word: String): String? =
        journal.filter { it.answeredYes && it.question.contains(word, ignoreCase = true) }.maxOfOrNull { it.day }

    private fun latestDay(days: List<String>): LocalDate? =
        days.maxOrNull()?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    private fun supplementsToday(items: List<JournalCatalogItem>, today: List<JournalEntry>): Pair<Int, Int>? {
        val asked = items.filter { it.group == JournalGroup.Supplements && !it.hidden }
        if (asked.isEmpty()) return null
        val yes = today.filter { it.answeredYes }.mapTo(HashSet()) { normJournalKey(it.question) }
        return asked.count { normJournalKey(it.canonical) in yes } to asked.size
    }

    /** Effort is not a sum, so its line is the day scored again at a dozen moments, by the scorer the ring uses. */
    private fun effortLine(beats: List<HrSample>, hr: WidgetHrProfile?): List<BurnPoint> {
        if (hr == null || beats.size < 2) return emptyList()
        val step = ((beats.last().ts - beats.first().ts) / EFFORT_MOMENTS).coerceAtLeast(60L)
        val out = ArrayList<BurnPoint>()
        var next = beats.first().ts + step
        beats.forEachIndexed { i, b ->
            if (b.ts < next && i != beats.lastIndex) return@forEachIndexed
            next = b.ts + step
            StrainScorer.strain(beats.subList(0, i + 1), hr.maxHr, hr.restingHr, hr.method, hr.sex)
                ?.let { out.add(BurnPoint(b.ts, maxOf(it, out.lastOrNull()?.value ?: 0.0))) }
        }
        return out
    }

    /** The shape of the day's active energy, from beats above resting. [BurnUp.fitTo] gives it Health Connect's total. */
    private fun activeLine(beats: List<HrSample>, hr: WidgetHrProfile?): List<BurnPoint> {
        if (hr == null || beats.size < 2) return emptyList()
        var sum = 0.0
        return beats.groupBy { it.ts / 600L }.toSortedMap().map { (_, bin) ->
            // The first 20 beats above resting are standing and pottering about, not activity.
            sum += (bin.map { it.bpm }.average() - hr.restingHr - 20.0).coerceAtLeast(0.0)
            BurnPoint(bin.last().ts, sum)
        }
    }

    private const val DAY = 86_400L
    private const val EFFORT_MOMENTS = 14L
}

/** The app's logical day, moving on at its own rollover while Today is left open. Recomposes only when the day changes. */
@Composable
internal fun rememberLogicalDay(): LocalDate {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var day by remember { mutableStateOf(logicalDayNow()) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                day = logicalDayNow()
                delay(60_000L - System.currentTimeMillis() % 60_000L)
            }
        }
    }
    return day
}

/** One coffee, as the Caffeine card's own Coffee button logs it. */
internal const val COFFEE_MG = 95

/**
 * The time in unix seconds, moving on once a minute while the screen is in front, at once when it comes back, and at once when
 * one of [logged] changes: a drink logged now is later than the last minute, and would be missing from its own curve.
 */
@Composable
internal fun rememberMinuteClock(vararg logged: Any?): Long {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
    LaunchedEffect(lifecycle, *logged) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                now = System.currentTimeMillis() / 1000L
                delay(60_000L - System.currentTimeMillis() % 60_000L)
            }
        }
    }
    return now
}

/**
 * The placed widgets' extra readings, read again when the day's data, one of their tables or the placed widgets change. The
 * strap's own streams land every second, so what they feed (steps, Effort and energy so far) is read on a five-minute beat.
 */
@OptIn(kotlinx.coroutines.FlowPreview::class)
@Composable
internal fun rememberWidgetExtras(
    vm: AppViewModel,
    needs: WidgetNeeds,
    days: List<DailyMetric>,
    today: LocalDate,
    mindSessions: List<MindSessionRow>,
    weekStart: DayOfWeek,
    restingHr: Int?,
    nowTs: Long,
): TodayWidgetsExtras {
    val context = LocalContext.current
    // Kept with Today's other tiles, so scrolling the grid away and back doesn't blank every card.
    var extras by remember { mutableStateOf(vm.todayTiles.widgetExtras) }
    var tables by remember { mutableIntStateOf(0) }
    LaunchedEffect(vm) { vm.repo.widgetTablesFlow().debounce(400L).collect { tables++ } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { vm.syncHealthConnectIfStale() } }
    val beat = if (needs.burn.isEmpty()) 0L else nowTs / 300L
    LaunchedEffect(needs, days, today, mindSessions, weekStart, restingHr, tables, beat) {
        if (needs == WidgetNeeds()) return@LaunchedEffect
        val zone = ZoneId.systemDefault()
        val profile = ProfileStore.from(context)
        val loaded = runCatching {
            withContext(Dispatchers.Default) {
                TodayWidgetsLoader.load(
                    source = RepoWidgetSource(vm, days),
                    needs = needs,
                    today = today,
                    dayStartTs = today.atStartOfDay(zone).toEpochSecond(),
                    nowTs = System.currentTimeMillis() / 1000L,
                    weekStart = weekStart,
                    zone = zone,
                    mindSessions = mindSessions,
                    journalItems = if (needs.journal) resolveJournalItems(emptyList(), loadJournalCatalogItems(context)) else emptyList(),
                    // The same inputs the Effort ring is scored with.
                    hr = WidgetHrProfile(
                        maxHr = profile.hrMaxOverride.takeIf { it > 0 }?.toDouble()
                            ?: if (profile.age > 0) StrainScorer.tanakaHRmax(profile.age.toDouble()) else null,
                        restingHr = restingHr?.toDouble() ?: StrainScorer.defaultRestingHR,
                        method = NoopPrefs.effortMethod(context),
                        sex = profile.sex,
                    ),
                )
            }
        }
        // A cancelled read is a newer one starting; a failed one keeps what is on screen.
        loaded.getOrNull()?.let {
            extras = it
            vm.todayTiles.widgetExtras = it
        }
    }
    return extras
}
