package com.noop.analytics

import com.noop.data.DismissedWorkout
import com.noop.data.LiftExerciseRow
import com.noop.data.LiftSessionRow
import com.noop.data.LiftSetEntity
import com.noop.data.WorkoutRow
import com.noop.ui.UnitFormatter
import com.noop.ui.UnitSystem
import com.noop.ui.WorkoutEditing
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * RS-12c: single range-scoped summary object that feeds every section of the Workouts page
 * (Hero, Overview KPIs, Top workouts by time, Calories burned calendar, Cardio, Strength)
 * so every total agrees, while keeping [allDedupedSessions] complete for the All sessions table.
 *
 * Also hosts the RS-14 #6 Strength volume chart tooltip formatter (`"DDD ## MMM - x kg lifted"`).
 */
enum class WorkoutsRangeOption(val days: Int) {
    DAYS_7(7),
    DAYS_30(30),
    DAYS_60(60),
}

/** Effort intensity band for the Hero status chip (`Workouts.dc.html`). */
enum class WorkoutsEffortBand {
    NONE,
    LIGHT,
    MODERATE,
    HIGH,
    ALL_OUT,
}

/** One row in "Top workouts by time", sorted by total minutes descending. */
data class TopSportEntry(
    val sport: String,
    val displayName: String,
    val sessionCount: Int,
    val totalMinutes: Double,
    val fractionOfMax: Float,
)

/** One day cell in the Monday-aligned Calories burned calendar. */
data class WorkoutsCalendarCell(
    val date: LocalDate,
    val inRange: Boolean,
    val isToday: Boolean,
    val totalKcal: Double,
    /** 0 = no workout, 1..4 = progressively darker red. */
    val level: Int,
    val sessions: List<WorkoutRow>,
) {
    val hasWorkouts: Boolean get() = sessions.isNotEmpty()

    /**
     * Human-readable sport names for this day's workouts. When two sports occur on one day,
     * both are named (e.g. `"Running and Strength"`).
     */
    val combinedSportLabel: String
        get() = formatCombinedSportNames(sessions.map { WorkoutEditing.displaySport(it.sport) })
}

/** Complete, consistent summary for the Workouts page for a chosen [rangeDays] window. */
data class WorkoutsRangeSummary(
    val rangeDays: Int,
    val anchorDate: LocalDate,
    val allDedupedSessions: List<WorkoutRow>,
    val windowSessions: List<WorkoutRow>,
    val workoutCount: Int,
    val workoutsPerWeek: Double,
    val totalMinutes: Double,
    val avgMinutesPerWorkout: Double?,
    /** Sum of workout calories in range, or null if no workouts in range carry calorie data. */
    val totalCaloriesKcal: Double?,
    val avgCaloriesPerWorkout: Double?,
    /** Cardio-only Zones 4–5 minutes, sourced directly from [breakdown].cardio. */
    val zones45CardioMinutes: Double,
    val avgEffort: Double?,
    val effortBand: WorkoutsEffortBand,
    val topSportName: String?,
    val topSports: List<TopSportEntry>,
    val calendarDays: List<WorkoutsCalendarCell>,
    val breakdown: WorkoutsBreakdownLogic.CombinedBreakdown,
) {
    val isEmpty: Boolean get() = windowSessions.isEmpty()
}

/** Pure computation engine for [WorkoutsRangeSummary] and RS-14 #6 tooltip formatting. */
object WorkoutsSummaryEngine {

    private val tooltipDateFmt: DateTimeFormatter =
        DateTimeFormatter.ofPattern("EEE dd MMM", Locale.ENGLISH)

    /**
     * Compute one unified [WorkoutsRangeSummary] from raw workout rows (across strap, Health Connect,
     * activity files, lifting imports, and detected bouts).
     *
     * Dismissed detected bouts are filtered out and cross-source duplicates are collapsed via
     * [WorkoutEditing.dedupCrossSource] before any totals are summed.
     */
    fun compute(
        rawRows: List<WorkoutRow>,
        dismissed: List<DismissedWorkout> = emptyList(),
        rangeDays: Int = WorkoutsRangeOption.DAYS_30.days,
        liftSessions: List<LiftSessionRow> = emptyList(),
        liftSets: List<LiftSetEntity> = emptyList(),
        liftExercises: List<LiftExerciseRow> = emptyList(),
        anchorDate: LocalDate? = null,
        zone: ZoneId = ZoneId.systemDefault(),
    ): WorkoutsRangeSummary {
        val visible = WorkoutEditing.filterDismissed(rawRows, dismissed)
        val deduped = WorkoutEditing.dedupCrossSource(visible)
            .sortedByDescending { it.startTs }

        val resolvedAnchor = anchorDate
            ?: deduped.firstOrNull()?.let { Instant.ofEpochSecond(it.startTs).atZone(zone).toLocalDate() }
            ?: LocalDate.now(zone)
        val startDate = resolvedAnchor.minusDays((rangeDays - 1).coerceAtLeast(0).toLong())

        val windowRows = deduped.filter { row ->
            val d = Instant.ofEpochSecond(row.startTs).atZone(zone).toLocalDate()
            !d.isBefore(startDate) && !d.isAfter(resolvedAnchor)
        }

        val breakdown = WorkoutsBreakdownLogic.compute(
            windowRows = windowRows,
            allRows = deduped,
            rangeDays = rangeDays,
            liftSessions = liftSessions,
            liftSets = liftSets,
            liftExercises = liftExercises,
            zone = zone,
            anchorDateOverride = resolvedAnchor,
        )

        val count = windowRows.size
        val weeks = if (rangeDays <= 7) 1.0 else rangeDays.toDouble() / 7.0
        val totalMinutes = windowRows.sumOf { durationMinutes(it) }
        val avgMinutes = if (count > 0) totalMinutes / count else null

        val kcalValues = windowRows.mapNotNull { it.energyKcal?.takeIf { k -> k > 0.0 } }
        val totalKcal = if (kcalValues.isNotEmpty()) kcalValues.sum() else null
        val avgKcal = if (totalKcal != null && count > 0) totalKcal / count else null

        val strains = windowRows.mapNotNull { it.strain?.takeIf { s -> s >= 0.0 } }
        val avgEffort = if (strains.isNotEmpty()) strains.sum() / strains.size else null
        val band = effortBandFor(count, avgEffort)

        val zones45 = breakdown.cardio.zoneMinutes[3] + breakdown.cardio.zoneMinutes[4]

        // Top workouts by total time descending
        val bySport = windowRows.groupBy { WorkoutEditing.displaySport(it.sport) }
        val rawSports = bySport.map { (display, list) ->
            val mins = list.sumOf { durationMinutes(it) }
            Triple(list.first().sport, display, list.size to mins)
        }.sortedWith(
            compareByDescending<Triple<String, String, Pair<Int, Double>>> { it.third.second }
                .thenByDescending { it.third.first }
                .thenBy { it.second },
        )
        val maxSportMins = rawSports.firstOrNull()?.third?.second?.coerceAtLeast(1.0) ?: 1.0
        val topSports = rawSports.map { (rawSport, display, pair) ->
            TopSportEntry(
                sport = rawSport,
                displayName = display,
                sessionCount = pair.first,
                totalMinutes = pair.second,
                fractionOfMax = (pair.second / maxSportMins).toFloat().coerceIn(0.03f, 1f),
            )
        }

        // Calories burned calendar: Monday-aligned whole weeks covering [startDate..resolvedAnchor]
        val calendarDays = buildCalendarCells(
            windowRows = windowRows,
            startDate = startDate,
            anchorDate = resolvedAnchor,
            zone = zone,
        )

        return WorkoutsRangeSummary(
            rangeDays = rangeDays,
            anchorDate = resolvedAnchor,
            allDedupedSessions = deduped,
            windowSessions = windowRows,
            workoutCount = count,
            workoutsPerWeek = count / weeks,
            totalMinutes = totalMinutes,
            avgMinutesPerWorkout = avgMinutes,
            totalCaloriesKcal = totalKcal,
            avgCaloriesPerWorkout = avgKcal,
            zones45CardioMinutes = zones45,
            avgEffort = avgEffort,
            effortBand = band,
            topSportName = topSports.firstOrNull()?.displayName,
            topSports = topSports,
            calendarDays = calendarDays,
            breakdown = breakdown,
        )
    }

    /** Classify average Effort (0–100 scale) into the board's status band. */
    fun effortBandFor(workoutCount: Int, avgEffort: Double?): WorkoutsEffortBand {
        if (workoutCount <= 0) return WorkoutsEffortBand.NONE
        val e = avgEffort ?: return WorkoutsEffortBand.NONE
        return when {
            e < 45.0 -> WorkoutsEffortBand.LIGHT
            e < 67.0 -> WorkoutsEffortBand.MODERATE
            e < 86.0 -> WorkoutsEffortBand.HIGH
            else -> WorkoutsEffortBand.ALL_OUT
        }
    }

    /** Map a day's total workout calories to its 1..4 red intensity level (0 when no workouts). */
    fun calendarHeatLevel(totalKcal: Double, hasWorkouts: Boolean): Int {
        if (!hasWorkouts) return 0
        return when {
            totalKcal < 300.0 -> 1
            totalKcal < 500.0 -> 2
            totalKcal < 900.0 -> 3
            else -> 4
        }
    }

    /**
     * RS-14 #6: Format the scrollable tooltip on the Strength volume chart in the exact form
     * `"DDD ## MMM - x kg lifted"` (e.g. `"Mon 14 Dec - 4,250 kg lifted"`).
     */
    fun formatStrengthVolumeTooltip(
        date: LocalDate,
        volumeKg: Double,
        system: UnitSystem = UnitSystem.METRIC,
    ): String {
        val datePart = date.format(tooltipDateFmt)
        val displayMass = if (system == UnitSystem.IMPERIAL) {
            UnitFormatter.kgToPounds(volumeKg)
        } else {
            volumeKg
        }.roundToInt().coerceAtLeast(0)
        val formattedMass = NumberFormat.getIntegerInstance(Locale.US).format(displayMass)
        val unit = UnitFormatter.massUnit(system)
        return "$datePart - $formattedMass $unit lifted"
    }

    private fun buildCalendarCells(
        windowRows: List<WorkoutRow>,
        startDate: LocalDate,
        anchorDate: LocalDate,
        zone: ZoneId,
    ): List<WorkoutsCalendarCell> {
        val byDate = windowRows.groupBy {
            Instant.ofEpochSecond(it.startTs).atZone(zone).toLocalDate()
        }
        val leadDays = (startDate.dayOfWeek.value - DayOfWeek.MONDAY.value).coerceAtLeast(0)
        val trailDays = (DayOfWeek.SUNDAY.value - anchorDate.dayOfWeek.value).coerceAtLeast(0)
        val gridStart = startDate.minusDays(leadDays.toLong())
        val gridEnd = anchorDate.plusDays(trailDays.toLong())

        val cells = ArrayList<WorkoutsCalendarCell>()
        var cursor = gridStart
        while (!cursor.isAfter(gridEnd)) {
            val inRange = !cursor.isBefore(startDate) && !cursor.isAfter(anchorDate)
            val sessions = if (inRange) byDate[cursor].orEmpty() else emptyList()
            val kcal = sessions.sumOf { it.energyKcal?.takeIf { k -> k > 0.0 } ?: 0.0 }
            cells.add(
                WorkoutsCalendarCell(
                    date = cursor,
                    inRange = inRange,
                    isToday = cursor == anchorDate,
                    totalKcal = kcal,
                    level = calendarHeatLevel(kcal, sessions.isNotEmpty()),
                    sessions = sessions,
                ),
            )
            cursor = cursor.plusDays(1)
        }
        return cells
    }

    private fun durationMinutes(w: WorkoutRow): Double =
        ((w.durationS ?: (w.endTs - w.startTs).toDouble()) / 60.0).coerceAtLeast(0.0)
}

/** Join sport names on the same day so two sports are both named (`"Running and Strength"`). */
internal fun formatCombinedSportNames(names: List<String>): String {
    val distinct = names.distinct()
    return when (distinct.size) {
        0 -> ""
        1 -> distinct[0]
        2 -> "${distinct[0]} and ${distinct[1]}"
        else -> distinct.dropLast(1).joinToString(", ") + " and " + distinct.last()
    }
}
