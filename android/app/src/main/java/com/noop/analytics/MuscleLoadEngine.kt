package com.noop.analytics

import com.noop.data.LiftExerciseRow
import com.noop.data.LiftMuscle
import com.noop.data.LiftSessionRow
import com.noop.data.LiftSetEntity
import com.noop.data.WorkoutRow
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure domain engine for Ridge 2.0's Muscle map (`R2-S6-02`, `R2-S6-03`).
 *
 * Computes per-muscle load over the selected window (`24 h`, `72 h`, `7 days`) and compares it
 * against the user's own trailing 28-day usual across four settled bands (D2-06):
 *  - [MuscleBand.USUAL]: within ±25% of usual (`ratio <= 1.25`)
 *  - [MuscleBand.ABOVE_USUAL]: `1.25 < ratio <= 1.60`
 *  - [MuscleBand.WELL_ABOVE]: `ratio > 1.60`
 *  - [MuscleBand.NOT_LATELY]: no load for ≥ 14 days (or never worked)
 *
 * No decay curve, no 3D model, no medical/injury claims ("worked" and "usual" only).
 * Reuses `LiftMuscle.directSetCredit` (1.0) and `LiftMuscle.indirectSetCredit` (0.5).
 */
object MuscleLoadEngine {

    const val BASELINE_DAYS: Int = 28
    const val NOT_LATELY_DAYS: Int = 14
    const val ABOVE_USUAL_RATIO: Double = 1.25
    const val WELL_ABOVE_RATIO: Double = 1.60
    const val BALANCE_WINDOW_DAYS: Int = 7

    private const val SECONDS_PER_HOUR: Long = 3_600L
    private const val SECONDS_PER_DAY: Long = 86_400L
    private const val DEDUP_TOLERANCE_SEC: Long = 900L // 15 minutes

    /** Time windows matching `MuscleMap.dc.html`. */
    enum class Window(val label: String, val hours: Int, val rangeDescription: String) {
        HOURS_24("24 h", 24, "Last 24 hours"),
        HOURS_72("72 h", 72, "Last 72 hours"),
        DAYS_7("7 days", 168, "Last 7 days"),
        ;

        val durationSec: Long get() = hours.toLong() * SECONDS_PER_HOUR
        val days: Double get() = hours.toDouble() / 24.0
    }

    /** Settled Ridge 2.0 4-band classification (D2-06). */
    enum class MuscleBand(val label: String) {
        USUAL("Usual"),
        ABOVE_USUAL("Above usual"),
        WELL_ABOVE("Well above"),
        NOT_LATELY("Not lately"),
    }

    /** One session that contributed load to a muscle within the selected window. */
    data class SessionContribution(
        val title: String,
        val detail: String,
        val timestampSec: Long,
        val isStrengthSet: Boolean,
        val load: Double,
    )

    /** Per-muscle computed status for one window. */
    data class MuscleStatus(
        val muscle: LiftMuscle,
        val displayName: String,
        val band: MuscleBand,
        /** `windowLoad / usualWindowLoad`, or `0.0` when not worked in the window. */
        val ratioVsUsual: Double,
        val windowLoad: Double,
        val usualWindowLoad: Double,
        val thisWeekLoad: Double,
        val fourWeekAvgWeeklyLoad: Double,
        val lastWorkedTs: Long?,
        val daysSinceLastWorked: Int?,
        val contributingSessions: List<SessionContribution>,
        val howEstimated: String,
    )

    /** One 7-day balance bar (Push/Pull, Upper/Lower, Front/Back). */
    data class BalanceBar(
        val leftLabel: String,
        val rightLabel: String,
        val leftPct: Int,
        val rightPct: Int,
        val verdict: String,
        val hasData: Boolean,
    )

    /** Full view-model snapshot produced by [compute]. */
    data class Snapshot(
        val window: Window,
        val sessionCountInWindow: Int,
        val isLearningRange: Boolean,
        val historyDays: Int,
        val hasAnyData: Boolean,
        val muscles: Map<LiftMuscle, MuscleStatus>,
        val mostWorked: List<MuscleStatus>,
        val notTrainedLately: List<MuscleStatus>,
        val balances: List<BalanceBar>,
        val callout: String?,
    )

    /** Internal event representing a single workout or lift session's per-muscle load. */
    private data class LoadEvent(
        val timestampSec: Long,
        val title: String,
        val detail: String,
        val isStrengthSet: Boolean,
        val muscleLoads: Map<LiftMuscle, Double>,
    )

    /**
     * Pure classification of a single muscle's band given its window load, trailing 28-day usual
     * load scaled to the window, and days since last worked.
     */
    fun classifyBand(
        windowLoad: Double,
        usualWindowLoad: Double,
        daysSinceLastWorked: Int?,
        isLearningRange: Boolean,
    ): Pair<MuscleBand, Double> {
        if (daysSinceLastWorked == null || daysSinceLastWorked >= NOT_LATELY_DAYS) {
            return MuscleBand.NOT_LATELY to 0.0
        }
        if (windowLoad <= 0.0) {
            return MuscleBand.USUAL to 0.0
        }
        if (isLearningRange) {
            return MuscleBand.USUAL to 1.0
        }
        if (usualWindowLoad <= 1e-6) {
            // Worked in this window, with essentially zero baseline over the trailing 28 days.
            return MuscleBand.ABOVE_USUAL to 1.5
        }
        val ratio = windowLoad / usualWindowLoad
        val band = when {
            ratio > WELL_ABOVE_RATIO -> MuscleBand.WELL_ABOVE
            ratio > ABOVE_USUAL_RATIO -> MuscleBand.ABOVE_USUAL
            else -> MuscleBand.USUAL
        }
        return band to ratio
    }

    /**
     * Compute the full [Snapshot] from raw workouts and optional Lift Log rows.
     *
     * @param workouts All available workouts (at least trailing 28+ days; older rows also inform
     *                 `daysSinceLastWorked` and `historyDays`).
     * @param liftSessions Optional `LiftSessionRow`s from the Lift Log.
     * @param liftSets Optional `LiftSetEntity`s belonging to [liftSessions].
     * @param liftExercises Optional `LiftExerciseRow`s carrying user-assigned muscle mappings.
     * @param window Selected time window (`24 h`, `72 h`, `7 days`).
     * @param nowSec Reference timestamp (unix seconds).
     */
    fun compute(
        workouts: List<WorkoutRow>,
        liftSessions: List<LiftSessionRow> = emptyList(),
        liftSets: List<LiftSetEntity> = emptyList(),
        liftExercises: List<LiftExerciseRow> = emptyList(),
        window: Window = Window.HOURS_72,
        nowSec: Long,
    ): Snapshot {
        val exerciseLookup = liftExercises.associateBy { SportMuscleCatalog.normalise(it.name) }
        val setsBySession = liftSets.groupBy { it.sessionId }

        val events = ArrayList<LoadEvent>(workouts.size + liftSessions.size)
        val pairedLiftTimestamps = ArrayList<Long>()

        // 1. Lift Log sessions with logged sets
        for (session in liftSessions) {
            if (session.startTs > nowSec) continue
            val sessionSets = setsBySession[session.id].orEmpty().filter { !it.isWarmup }
            if (sessionSets.isEmpty()) continue

            val loads = LinkedHashMap<LiftMuscle, Double>()
            for (set in sessionSets) {
                val (primary, secondary) = resolveSetMuscles(set, exerciseLookup)
                if (primary == null && secondary.isEmpty()) continue
                val baseLoad = setBaseLoad(set)
                if (primary != null) {
                    loads[primary] = (loads[primary] ?: 0.0) + baseLoad * LiftMuscle.directSetCredit
                }
                for (sec in secondary) {
                    if (sec == primary) continue
                    loads[sec] = (loads[sec] ?: 0.0) + baseLoad * LiftMuscle.indirectSetCredit
                }
            }
            if (loads.isNotEmpty()) {
                pairedLiftTimestamps.add(session.startTs)
                val title = session.programName?.takeIf { it.isNotBlank() }
                    ?: "${session.sport} · ${sessionSets.size} sets"
                val detail = "${sessionSets.size} working set${if (sessionSets.size == 1) "" else "s"}"
                events.add(
                    LoadEvent(
                        timestampSec = session.startTs,
                        title = title,
                        detail = detail,
                        isStrengthSet = true,
                        muscleLoads = loads,
                    ),
                )
            }
        }

        // 2. Workouts (sports without sets, plus strength fallback when no paired LiftSession exists)
        for (w in workouts) {
            if (w.startTs > nowSec) continue
            if (SportMuscleCatalog.isStrengthSport(w.sport) &&
                pairedLiftTimestamps.any { abs(it - w.startTs) <= DEDUP_TOLERANCE_SEC }
            ) {
                continue
            }
            val profile = SportMuscleCatalog.sportMuscles(w.sport) ?: continue
            val durationMin = ((w.durationS ?: (w.endTs - w.startTs).toDouble()) / 60.0).coerceAtLeast(1.0)
            val intensity = workoutIntensity(w, profile)
            val loads = LinkedHashMap<LiftMuscle, Double>()
            for ((muscle, weight) in profile.weights) {
                val contribution = durationMin * intensity * weight * 0.5
                if (contribution > 0.0) {
                    loads[muscle] = contribution
                }
            }
            if (loads.isNotEmpty()) {
                val durLabel = formatDurationCompact(durationMin.roundToInt())
                val title = w.sport.ifBlank { "Workout" }
                events.add(
                    LoadEvent(
                        timestampSec = w.startTs,
                        title = title,
                        detail = durLabel,
                        isStrengthSet = false,
                        muscleLoads = loads,
                    ),
                )
            }
        }

        val hasAnyData = events.isNotEmpty()
        val earliestTs = events.minOfOrNull { it.timestampSec }
        val historyDays = if (earliestTs == null) {
            0
        } else {
            ((nowSec - earliestTs).coerceAtLeast(0L) / SECONDS_PER_DAY).toInt() + 1
        }
        val isLearningRange = !hasAnyData || historyDays < BASELINE_DAYS

        val windowStart = nowSec - window.durationSec
        val baselineStart = nowSec - BASELINE_DAYS.toLong() * SECONDS_PER_DAY
        val weekStart = nowSec - BALANCE_WINDOW_DAYS.toLong() * SECONDS_PER_DAY

        val sessionCountInWindow = events.count { it.timestampSec >= windowStart }

        val muscleStatuses = LinkedHashMap<LiftMuscle, MuscleStatus>(LiftMuscle.entries.size)
        val weekLoads = LinkedHashMap<LiftMuscle, Double>(LiftMuscle.entries.size)

        for (muscle in LiftMuscle.entries) {
            var windowLoad = 0.0
            var baseline28Load = 0.0
            var thisWeekLoad = 0.0
            var lastWorkedTs: Long? = null
            val contribs = ArrayList<SessionContribution>()
            var hasStrength = false
            var hasSport = false

            for (ev in events) {
                val load = ev.muscleLoads[muscle] ?: continue
                if (load <= 0.0) continue

                if (lastWorkedTs == null || ev.timestampSec > lastWorkedTs) {
                    lastWorkedTs = ev.timestampSec
                }
                if (ev.timestampSec >= baselineStart) {
                    baseline28Load += load
                }
                if (ev.timestampSec >= weekStart) {
                    thisWeekLoad += load
                }
                if (ev.timestampSec >= windowStart) {
                    windowLoad += load
                    if (ev.isStrengthSet) hasStrength = true else hasSport = true
                    contribs.add(
                        SessionContribution(
                            title = ev.title,
                            detail = ev.detail,
                            timestampSec = ev.timestampSec,
                            isStrengthSet = ev.isStrengthSet,
                            load = load,
                        ),
                    )
                }
            }

            weekLoads[muscle] = thisWeekLoad
            val daysSince = lastWorkedTs?.let { ((nowSec - it).coerceAtLeast(0L) / SECONDS_PER_DAY).toInt() }
            val usualWindowLoad = (baseline28Load / BASELINE_DAYS.toDouble()) * window.days
            val fourWeekAvgWeekly = baseline28Load / 4.0

            val (band, ratio) = classifyBand(
                windowLoad = windowLoad,
                usualWindowLoad = usualWindowLoad,
                daysSinceLastWorked = daysSince,
                isLearningRange = isLearningRange,
            )

            val howEstimated = when {
                hasStrength && hasSport ->
                    "Logged strength sets (secondary muscles counted at half) plus sport sessions estimated from duration and Effort."
                hasStrength ->
                    "Logged strength sets. Primary muscles counted in full, secondary muscles at half."
                hasSport ->
                    "Estimated from activity type, duration and Effort. Terrain and form are not measured."
                else ->
                    "Nothing logged that worked this area in this window."
            }

            muscleStatuses[muscle] = MuscleStatus(
                muscle = muscle,
                displayName = SportMuscleCatalog.displayName(muscle),
                band = band,
                ratioVsUsual = ratio,
                windowLoad = windowLoad,
                usualWindowLoad = usualWindowLoad,
                thisWeekLoad = thisWeekLoad,
                fourWeekAvgWeeklyLoad = fourWeekAvgWeekly,
                lastWorkedTs = lastWorkedTs,
                daysSinceLastWorked = daysSince,
                contributingSessions = contribs.sortedByDescending { it.timestampSec },
                howEstimated = howEstimated,
            )
        }

        val mostWorked = muscleStatuses.values
            .filter { it.windowLoad > 0.0 }
            .sortedWith(
                compareByDescending<MuscleStatus> { it.ratioVsUsual }
                    .thenByDescending { it.windowLoad },
            )
            .take(4)

        val notTrainedLately = if (!hasAnyData) {
            emptyList()
        } else {
            muscleStatuses.values
                .filter { it.band == MuscleBand.NOT_LATELY && it.daysSinceLastWorked != null }
                .sortedByDescending { it.daysSinceLastWorked ?: Int.MAX_VALUE }
                .ifEmpty {
                    // When user has 28+ days of history and some major muscles were never trained,
                    // surface up to 4 notable untrained groups without overwhelming the card.
                    if (!isLearningRange) {
                        listOf(
                            LiftMuscle.upperBack, LiftMuscle.lats, LiftMuscle.biceps,
                            LiftMuscle.lowerBack, LiftMuscle.chest, LiftMuscle.hamstrings,
                        ).mapNotNull { muscleStatuses[it] }
                            .filter { it.band == MuscleBand.NOT_LATELY }
                            .take(4)
                    } else {
                        emptyList()
                    }
                }
        }

        val balances = listOf(
            computeBalance("Push", "Pull", weekLoads, SportMuscleCatalog.PUSH_MUSCLES, SportMuscleCatalog.PULL_MUSCLES),
            computeBalance("Upper", "Lower", weekLoads, SportMuscleCatalog.UPPER_MUSCLES, SportMuscleCatalog.LOWER_MUSCLES),
            computeBalance("Front", "Back", weekLoads, SportMuscleCatalog.FRONT_MUSCLES, SportMuscleCatalog.BACK_MUSCLES),
        )

        val callout = buildCallout(
            hasAnyData = hasAnyData,
            isLearningRange = isLearningRange,
            statuses = muscleStatuses,
            window = window,
        )

        return Snapshot(
            window = window,
            sessionCountInWindow = sessionCountInWindow,
            isLearningRange = isLearningRange,
            historyDays = historyDays,
            hasAnyData = hasAnyData,
            muscles = muscleStatuses,
            mostWorked = mostWorked,
            notTrainedLately = notTrainedLately,
            balances = balances,
            callout = callout,
        )
    }

    private fun resolveSetMuscles(
        set: LiftSetEntity,
        exerciseLookup: Map<String, LiftExerciseRow>,
    ): Pair<LiftMuscle?, List<LiftMuscle>> {
        val snapPrimary = LiftMuscle.fromRaw(set.primaryMuscle)
        val snapSecondary = LiftMuscle.decodeList(set.secondaryMuscles)
        if (snapPrimary != null || snapSecondary.isNotEmpty()) {
            return snapPrimary to snapSecondary
        }
        val exRow = exerciseLookup[SportMuscleCatalog.normalise(set.exercise)]
        if (exRow != null) {
            val p = LiftMuscle.fromRaw(exRow.primaryMuscle)
            val s = LiftMuscle.decodeList(exRow.secondaryMuscles)
            if (p != null || s.isNotEmpty()) return p to s
        }
        val catalog = SportMuscleCatalog.exerciseMuscles(set.exercise) ?: return null to emptyList()
        return catalog.primary to catalog.secondary
    }

    private fun setBaseLoad(set: LiftSetEntity): Double {
        val w = set.weightKg
        val r = set.reps
        return when {
            w != null && w > 0.0 && r != null && r > 0 -> (w * r.toDouble()) / 100.0
            r != null && r > 0 -> r.toDouble() * 0.5
            else -> 1.0
        }
    }

    private fun workoutIntensity(w: WorkoutRow, profile: SportMuscleCatalog.SportMuscleProfile): Double {
        val s = w.strain
        return if (s != null && s > 0.0) {
            (s / 50.0).coerceIn(0.4, 2.0)
        } else {
            profile.defaultIntensity
        }
    }

    private fun computeBalance(
        leftLabel: String,
        rightLabel: String,
        loads: Map<LiftMuscle, Double>,
        leftSet: Set<LiftMuscle>,
        rightSet: Set<LiftMuscle>,
    ): BalanceBar {
        val left = leftSet.sumOf { loads[it] ?: 0.0 }
        val right = rightSet.sumOf { loads[it] ?: 0.0 }
        val total = left + right
        if (total <= 1e-6) {
            return BalanceBar(
                leftLabel = leftLabel,
                rightLabel = rightLabel,
                leftPct = 50,
                rightPct = 50,
                verdict = "no data",
                hasData = false,
            )
        }
        val leftPct = ((left / total) * 100.0).roundToInt().coerceIn(0, 100)
        val rightPct = 100 - leftPct
        val verdict = if (abs(leftPct - 50) > 12) "lopsided" else "even"
        return BalanceBar(
            leftLabel = leftLabel,
            rightLabel = rightLabel,
            leftPct = leftPct,
            rightPct = rightPct,
            verdict = verdict,
            hasData = true,
        )
    }

    private fun buildCallout(
        hasAnyData: Boolean,
        isLearningRange: Boolean,
        statuses: Map<LiftMuscle, MuscleStatus>,
        window: Window,
    ): String? {
        if (!hasAnyData || isLearningRange) return null
        val lowerHot = SportMuscleCatalog.LOWER_MUSCLES.any { m ->
            val b = statuses[m]?.band
            b == MuscleBand.WELL_ABOVE || b == MuscleBand.ABOVE_USUAL
        }
        val upperHot = SportMuscleCatalog.UPPER_MUSCLES.any { m ->
            val b = statuses[m]?.band
            b == MuscleBand.WELL_ABOVE || b == MuscleBand.ABOVE_USUAL
        }
        return when {
            lowerHot && !upperHot ->
                "Lower body has been worked more than usual in the ${window.rangeDescription.lowercase()}. Keep today's Effort easy, or train upper body."
            upperHot && !lowerHot ->
                "Upper body has been worked more than usual in the ${window.rangeDescription.lowercase()}. Keep today's Effort easy, or train lower body."
            lowerHot && upperHot ->
                "Both upper and lower body have been worked above your usual range recently. An easier day lets load settle back toward usual."
            else -> null
        }
    }

    private fun formatDurationCompact(mins: Int): String {
        val clamped = max(1, mins)
        return if (clamped < 60) "${clamped}m" else "${clamped / 60}h ${clamped % 60}m"
    }
}
