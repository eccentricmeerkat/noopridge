package com.noop.analytics

import com.noop.data.LiftExerciseRow
import com.noop.data.LiftMuscle
import com.noop.data.LiftSessionRow
import com.noop.data.LiftSetEntity
import com.noop.data.WorkoutRow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure Cardio & Strength breakdown engine for `WorkoutsScreen` (`Workouts.dc.html`, `R2-S6-08`).
 *
 * Computes:
 *  - Cardio KPIs, Z1–Z5 heart-rate zone totals, Zones over time (daily/weekly stacked buckets),
 *    Cardio session frequency, and Aerobic distribution (Easy / Moderate / Hard polarization).
 *  - Strength KPIs (from Lift Log `LiftSetEntity` + `LiftingImporter` fallback notes), Training
 *    volume over time, weekly Consistency circles, and 6-group Muscle groups trained.
 */
object WorkoutsBreakdownLogic {

    private const val SECONDS_PER_DAY = 86_400L
    private const val DEDUP_TOLERANCE_SEC = 900L

    enum class AerobicVerdict(val label: String, val note: String) {
        WELL_POLARISED(
            "Well polarised",
            "Most of your cardio is easy, with a little hard work on top. That is the mix that builds an aerobic base.",
        ),
        SLIGHTLY_MODERATE(
            "Slightly moderate-heavy",
            "About 80% of cardio time is usually easy. Making your easy days easier leaves more to give on the hard ones.",
        ),
        TOO_MUCH_MIDDLE(
            "Too much in the middle",
            "About 80% of cardio time is usually easy. Making your easy days easier leaves more to give on the hard ones.",
        ),
    }

    data class CardioBucket(
        val label: String,
        val zoneMinutes: List<Double>, // size 5 (Z1..Z5)
        val sessionCount: Int,
    ) {
        val totalZoneMinutes: Double get() = zoneMinutes.sum()
    }

    data class CardioBreakdown(
        val sessionCount: Int,
        val sessionsPerWeek: Double,
        val totalMinutes: Double,
        val totalDistanceMeters: Double,
        /** Running average pace in seconds per km, or null if no distance runs. */
        val runningPaceSecPerKm: Double?,
        val avgHr: Int?,
        val maxHr: Int?,
        /** Total minutes in Z1..Z5 across the range. */
        val zoneMinutes: List<Double>,
        val buckets: List<CardioBucket>,
        val maxBucketMinutes: Double,
        val maxBucketSessions: Int,
        val easyPct: Int,
        val moderatePct: Int,
        val hardPct: Int,
        val verdict: AerobicVerdict?,
        val isDailyBuckets: Boolean,
    ) {
        val totalZoneMinutes: Double get() = zoneMinutes.sum()
    }

    data class StrengthVolumeBucket(
        val label: String,
        val volumeKg: Double,
        val endDate: LocalDate? = null,
    )

    data class ConsistencyWeek(
        val label: String,
        val sessionCount: Int,
    )

    data class CoarseMuscleRow(
        val group: SportMuscleCatalog.CoarseGroup,
        val totalSets: Double,
        val weeklyAvgSets: Double,
    )

    data class StrengthBreakdown(
        val sessionCount: Int,
        val sessionsPerWeek: Double,
        val totalSets: Int,
        val totalReps: Int,
        val totalVolumeKg: Double,
        val avgVolumePerSessionKg: Double,
        val totalMinutes: Double,
        val volumeBuckets: List<StrengthVolumeBucket>,
        val maxBucketVolumeKg: Double,
        val avgWeeklyVolumeKg: Double,
        val consistencyWeeks: List<ConsistencyWeek>,
        val weeksHitTarget: Int,
        val consistencyPct: Int,
        val muscleGroups: List<CoarseMuscleRow>,
        val maxWeeklyMuscleSets: Double,
        val isDailyBuckets: Boolean,
    )

    data class CombinedBreakdown(
        val cardio: CardioBreakdown,
        val strength: StrengthBreakdown,
    )

    fun compute(
        windowRows: List<WorkoutRow>,
        allRows: List<WorkoutRow>,
        rangeDays: Int,
        liftSessions: List<LiftSessionRow> = emptyList(),
        liftSets: List<LiftSetEntity> = emptyList(),
        liftExercises: List<LiftExerciseRow> = emptyList(),
        zone: ZoneId = ZoneId.systemDefault(),
        anchorDateOverride: LocalDate? = null,
    ): CombinedBreakdown {
        val anchorTs = anchorDateOverride?.plusDays(1)?.atStartOfDay(zone)?.toEpochSecond()?.minus(1)
            ?: listOfNotNull(
                allRows.maxOfOrNull { it.startTs },
                windowRows.maxOfOrNull { it.startTs },
                liftSessions.maxOfOrNull { it.startTs },
            ).maxOrNull()
            ?: (System.currentTimeMillis() / 1000L)
        val anchorDate = anchorDateOverride ?: Instant.ofEpochSecond(anchorTs).atZone(zone).toLocalDate()
        val weeks = if (rangeDays <= 7) 1.0 else rangeDays.toDouble() / 7.0
        val isDaily = rangeDays <= 7
        val bucketCount = if (isDaily) 7 else ceil(rangeDays.toDouble() / 7.0).toInt().coerceAtLeast(1)
        val bucketDays = if (isDaily) 1 else 7

        val cardioRows = windowRows.filter { !SportMuscleCatalog.isStrengthSport(it.sport) }
        val strengthRows = windowRows.filter { SportMuscleCatalog.isStrengthSport(it.sport) }

        val cardio = computeCardio(
            cardioRows = cardioRows,
            anchorDate = anchorDate,
            bucketCount = bucketCount,
            bucketDays = bucketDays,
            weeks = weeks,
            isDaily = isDaily,
            zone = zone,
        )

        val strength = computeStrength(
            windowStrengthRows = strengthRows,
            allStrengthRows = allRows.filter { SportMuscleCatalog.isStrengthSport(it.sport) },
            liftSessions = liftSessions,
            liftSets = liftSets,
            liftExercises = liftExercises,
            anchorTs = anchorTs,
            anchorDate = anchorDate,
            rangeDays = rangeDays,
            bucketCount = bucketCount,
            bucketDays = bucketDays,
            weeks = weeks,
            isDaily = isDaily,
            zone = zone,
        )

        return CombinedBreakdown(cardio = cardio, strength = strength)
    }

    private fun computeCardio(
        cardioRows: List<WorkoutRow>,
        anchorDate: LocalDate,
        bucketCount: Int,
        bucketDays: Int,
        weeks: Double,
        isDaily: Boolean,
        zone: ZoneId,
    ): CardioBreakdown {
        val totalZone = DoubleArray(5)
        var totalMinutes = 0.0
        var totalDistanceM = 0.0
        var runMinutes = 0.0
        var runDistanceKm = 0.0
        var weightedHrSum = 0.0
        var weightedHrMins = 0.0
        var maxHr = 0

        for (w in cardioRows) {
            val mins = durationMinutes(w)
            totalMinutes += mins
            val distM = w.distanceM?.takeIf { it > 0.0 } ?: 0.0
            totalDistanceM += distM
            if (isRunningSport(w.sport) && distM > 0.0) {
                runMinutes += mins
                runDistanceKm += distM / 1000.0
            }
            w.avgHr?.takeIf { it > 0 }?.let { hr ->
                weightedHrSum += hr * mins
                weightedHrMins += mins
            }
            w.maxHr?.takeIf { it > maxHr }?.let { maxHr = it }

            val zMins = workoutZoneMinutes(w)
            for (i in 0 until 5) totalZone[i] += zMins[i]
        }

        val runningPaceSecPerKm = if (runDistanceKm > 0.0 && runMinutes > 0.0) {
            (runMinutes * 60.0) / runDistanceKm
        } else {
            null
        }
        val avgHr = if (weightedHrMins > 0.0) (weightedHrSum / weightedHrMins).roundToInt() else null

        // Build chronological buckets (oldest -> newest)
        val buckets = (bucketCount - 1 downTo 0).mapIndexed { idx, k ->
            val endDate = anchorDate.minusDays(k.toLong() * bucketDays.toLong())
            val startDate = endDate.minusDays((bucketDays - 1).toLong())
            val bucketZones = DoubleArray(5)
            var count = 0
            for (w in cardioRows) {
                val d = Instant.ofEpochSecond(w.startTs).atZone(zone).toLocalDate()
                if (!d.isBefore(startDate) && !d.isAfter(endDate)) {
                    count++
                    val zm = workoutZoneMinutes(w)
                    for (i in 0 until 5) bucketZones[i] += zm[i]
                }
            }
            CardioBucket(
                label = bucketLabel(endDate, idx, bucketCount, isDaily),
                zoneMinutes = bucketZones.toList(),
                sessionCount = count,
            )
        }

        val maxBucketMin = max(45.0, buckets.maxOfOrNull { it.totalZoneMinutes } ?: 0.0)
        val maxBucketSess = max(2, buckets.maxOfOrNull { it.sessionCount } ?: 0)

        val zSum = totalZone.sum()
        val easyPct: Int
        val modPct: Int
        val hardPct: Int
        val verdict: AerobicVerdict?
        if (zSum > 0.0) {
            easyPct = (((totalZone[0] + totalZone[1]) / zSum) * 100.0).roundToInt().coerceIn(0, 100)
            modPct = ((totalZone[2] / zSum) * 100.0).roundToInt().coerceIn(0, 100 - easyPct)
            hardPct = (100 - easyPct - modPct).coerceAtLeast(0)
            verdict = when {
                easyPct >= 75 -> AerobicVerdict.WELL_POLARISED
                easyPct >= 60 -> AerobicVerdict.SLIGHTLY_MODERATE
                else -> AerobicVerdict.TOO_MUCH_MIDDLE
            }
        } else {
            easyPct = 0
            modPct = 0
            hardPct = 0
            verdict = null
        }

        return CardioBreakdown(
            sessionCount = cardioRows.size,
            sessionsPerWeek = cardioRows.size / weeks,
            totalMinutes = totalMinutes,
            totalDistanceMeters = totalDistanceM,
            runningPaceSecPerKm = runningPaceSecPerKm,
            avgHr = avgHr,
            maxHr = maxHr.takeIf { it > 0 },
            zoneMinutes = totalZone.toList(),
            buckets = buckets,
            maxBucketMinutes = maxBucketMin,
            maxBucketSessions = maxBucketSess,
            easyPct = easyPct,
            moderatePct = modPct,
            hardPct = hardPct,
            verdict = verdict,
            isDailyBuckets = isDaily,
        )
    }

    private data class StrengthSessionMetrics(
        val startTs: Long,
        val durationMin: Double,
        val sets: Int,
        val reps: Int,
        val volumeKg: Double,
        val coarseSets: Map<SportMuscleCatalog.CoarseGroup, Double>,
    )

    private fun computeStrength(
        windowStrengthRows: List<WorkoutRow>,
        allStrengthRows: List<WorkoutRow>,
        liftSessions: List<LiftSessionRow>,
        liftSets: List<LiftSetEntity>,
        liftExercises: List<LiftExerciseRow>,
        anchorTs: Long,
        anchorDate: LocalDate,
        rangeDays: Int,
        bucketCount: Int,
        bucketDays: Int,
        weeks: Double,
        isDaily: Boolean,
        zone: ZoneId,
    ): StrengthBreakdown {
        val cutoffTs = anchorTs - rangeDays.toLong() * SECONDS_PER_DAY
        val setsBySession = liftSets.groupBy { it.sessionId }
        val exerciseLookup = liftExercises.associateBy { SportMuscleCatalog.normalise(it.name) }

        val sessions = ArrayList<StrengthSessionMetrics>()
        val pairedTimestamps = ArrayList<Long>()

        for (ls in liftSessions) {
            if (ls.startTs < cutoffTs || ls.startTs > anchorTs) continue
            val working = setsBySession[ls.id].orEmpty().filter { !it.isWarmup }
            if (working.isEmpty()) continue
            pairedTimestamps.add(ls.startTs)

            var vol = 0.0
            var reps = 0
            val coarse = LinkedHashMap<SportMuscleCatalog.CoarseGroup, Double>()
            for (s in working) {
                val r = s.reps ?: 0
                val w = s.weightKg ?: 0.0
                if (r > 0) reps += r
                if (w > 0.0 && r > 0) vol += w * r.toDouble()

                val primary = LiftMuscle.fromRaw(s.primaryMuscle)
                    ?: exerciseLookup[SportMuscleCatalog.normalise(s.exercise)]?.primaryMuscle?.let { LiftMuscle.fromRaw(it) }
                    ?: SportMuscleCatalog.exerciseMuscles(s.exercise)?.primary
                val secondaries = LiftMuscle.decodeList(s.secondaryMuscles).ifEmpty {
                    exerciseLookup[SportMuscleCatalog.normalise(s.exercise)]?.secondaryMuscles?.let { LiftMuscle.decodeList(it) }
                        ?: SportMuscleCatalog.exerciseMuscles(s.exercise)?.secondary.orEmpty()
                }
                if (primary != null) {
                    val g = SportMuscleCatalog.coarseGroup(primary)
                    coarse[g] = (coarse[g] ?: 0.0) + LiftMuscle.directSetCredit
                }
                for (sec in secondaries) {
                    if (sec == primary) continue
                    val g = SportMuscleCatalog.coarseGroup(sec)
                    coarse[g] = (coarse[g] ?: 0.0) + LiftMuscle.indirectSetCredit
                }
            }
            val durMin = ls.endTs?.let { ((it - ls.startTs).coerceAtLeast(60L)) / 60.0 } ?: 45.0
            sessions.add(
                StrengthSessionMetrics(
                    startTs = ls.startTs,
                    durationMin = durMin,
                    sets = working.size,
                    reps = reps,
                    volumeKg = vol,
                    coarseSets = coarse,
                ),
            )
        }

        // Unpaired Strength WorkoutRows (e.g. Hevy/Liftosaur CSV imports or manual Strength logs)
        for (w in windowStrengthRows) {
            if (pairedTimestamps.any { abs(it - w.startTs) <= DEDUP_TOLERANCE_SEC }) continue
            val parsedVol = parseVolumeKgFromNotes(w.notes)
            val parsedSets = parseSetsFromNotes(w.notes)
            sessions.add(
                StrengthSessionMetrics(
                    startTs = w.startTs,
                    durationMin = durationMinutes(w),
                    sets = parsedSets,
                    reps = if (parsedSets > 0) parsedSets * 8 else 0,
                    volumeKg = parsedVol,
                    coarseSets = emptyMap(),
                ),
            )
        }

        val totalSets = sessions.sumOf { it.sets }
        val totalReps = sessions.sumOf { it.reps }
        val totalVol = sessions.sumOf { it.volumeKg }
        val totalMin = sessions.sumOf { it.durationMin }

        val volBuckets = (bucketCount - 1 downTo 0).mapIndexed { idx, k ->
            val endDate = anchorDate.minusDays(k.toLong() * bucketDays.toLong())
            val startDate = endDate.minusDays((bucketDays - 1).toLong())
            var v = 0.0
            for (s in sessions) {
                val d = Instant.ofEpochSecond(s.startTs).atZone(zone).toLocalDate()
                if (!d.isBefore(startDate) && !d.isAfter(endDate)) v += s.volumeKg
            }
            StrengthVolumeBucket(
                label = bucketLabel(endDate, idx, bucketCount, isDaily),
                volumeKg = v,
                endDate = endDate,
            )
        }
        val maxVol = max(1000.0, volBuckets.maxOfOrNull { it.volumeKg } ?: 0.0)

        // Consistency circles: 4 weeks for 7d range, else ceil(rangeDays / 7) weeks
        val consWeekCount = if (rangeDays <= 7) 4 else ceil(rangeDays.toDouble() / 7.0).toInt().coerceAtLeast(4)
        // Combine all strength workout timestamps + lift session timestamps (deduped)
        val allStrengthTimestamps = ArrayList<Long>(allStrengthRows.size + liftSessions.size)
        for (ls in liftSessions) allStrengthTimestamps.add(ls.startTs)
        for (w in allStrengthRows) {
            if (allStrengthTimestamps.none { abs(it - w.startTs) <= DEDUP_TOLERANCE_SEC }) {
                allStrengthTimestamps.add(w.startTs)
            }
        }
        val consWeeks = (consWeekCount - 1 downTo 0).mapIndexed { idx, k ->
            val endDate = anchorDate.minusDays(k.toLong() * 7L)
            val startDate = endDate.minusDays(6L)
            val count = allStrengthTimestamps.count { ts ->
                val d = Instant.ofEpochSecond(ts).atZone(zone).toLocalDate()
                !d.isBefore(startDate) && !d.isAfter(endDate)
            }
            val label = if (consWeekCount > 8) {
                if ((consWeekCount - 1 - idx) % 3 == 0) shortDateLabel(endDate) else ""
            } else {
                shortDateLabel(endDate)
            }
            ConsistencyWeek(label = label, sessionCount = count)
        }
        val weeksHit = consWeeks.count { it.sessionCount >= 2 }
        val consPct = ((weeksHit.toDouble() / consWeekCount.toDouble()) * 100.0).roundToInt()

        val coarseTotals = LinkedHashMap<SportMuscleCatalog.CoarseGroup, Double>()
        for (s in sessions) {
            for ((g, v) in s.coarseSets) {
                coarseTotals[g] = (coarseTotals[g] ?: 0.0) + v
            }
        }
        val muscleGroups = SportMuscleCatalog.CoarseGroup.entries.map { g ->
            val tot = coarseTotals[g] ?: 0.0
            CoarseMuscleRow(group = g, totalSets = tot, weeklyAvgSets = tot / weeks)
        }
        val maxWeeklySets = max(12.0, muscleGroups.maxOfOrNull { it.weeklyAvgSets } ?: 0.0)

        return StrengthBreakdown(
            sessionCount = sessions.size,
            sessionsPerWeek = sessions.size / weeks,
            totalSets = totalSets,
            totalReps = totalReps,
            totalVolumeKg = totalVol,
            avgVolumePerSessionKg = if (sessions.isNotEmpty()) totalVol / sessions.size else 0.0,
            totalMinutes = totalMin,
            volumeBuckets = volBuckets,
            maxBucketVolumeKg = maxVol,
            avgWeeklyVolumeKg = totalVol / weeks,
            consistencyWeeks = consWeeks,
            weeksHitTarget = weeksHit,
            consistencyPct = consPct,
            muscleGroups = muscleGroups,
            maxWeeklyMuscleSets = maxWeeklySets,
            isDailyBuckets = isDaily,
        )
    }

    /**
     * Extract Z1–Z5 minutes for a single workout:
     *  1. Prefer stored `zonesJSON` percentages when present.
     *  2. Fall back to a transparent average-HR distribution when `avgHr` (> 0) is recorded without zone JSON.
     *  3. Sessions without HR or zones return all zeros (counted in time, left out of zones).
     */
    internal fun workoutZoneMinutes(w: WorkoutRow): DoubleArray {
        val mins = durationMinutes(w)
        if (mins <= 0.0) return DoubleArray(5)
        val pcts = parseZonePercents(w.zonesJSON)
        if (pcts != null) {
            return DoubleArray(5) { i -> mins * pcts[i] / 100.0 }
        }
        val avg = w.avgHr?.takeIf { it > 0 } ?: return DoubleArray(5)
        val shares = when {
            avg < 115 -> doubleArrayOf(0.55, 0.35, 0.10, 0.0, 0.0)
            avg < 130 -> doubleArrayOf(0.30, 0.45, 0.20, 0.05, 0.0)
            avg < 148 -> doubleArrayOf(0.10, 0.30, 0.35, 0.20, 0.05)
            else -> doubleArrayOf(0.05, 0.15, 0.25, 0.40, 0.15)
        }
        return DoubleArray(5) { i -> mins * shares[i] }
    }

    private val zoneObjectKeyRegex = Regex("\"z(?:one)?([1-5])\"\\s*:\\s*(-?[0-9]+(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?)")
    private val numberTokenRegex = Regex("-?[0-9]+(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?")

    private fun parseZonePercents(json: String?): DoubleArray? {
        if (json.isNullOrBlank()) return null
        val trimmed = json.trim()
        if (trimmed.startsWith("[")) {
            val nums = numberTokenRegex.findAll(trimmed).mapNotNull { it.value.toDoubleOrNull() }.toList()
            if (nums.size < 5) return null
            val out = DoubleArray(5) { i -> nums[i].coerceAtLeast(0.0) }
            return if (out.sum() > 0.0) out else null
        }
        val out = DoubleArray(5)
        var any = false
        for (m in zoneObjectKeyRegex.findAll(trimmed)) {
            val idx = m.groupValues[1].toIntOrNull()?.minus(1) ?: continue
            val v = m.groupValues[2].toDoubleOrNull() ?: continue
            out[idx] = v.coerceIn(0.0, 100.0)
            any = true
        }
        return if (any && out.sum() > 0.0) out else null
    }

    private val volumeRegex = Regex("""volume load\s+([\d,]+(?:\.\d+)?)\s*kg""", RegexOption.IGNORE_CASE)
    private val setsRegex = Regex("""(\d+)\s+sets?\b""", RegexOption.IGNORE_CASE)

    internal fun parseVolumeKgFromNotes(notes: String?): Double {
        if (notes.isNullOrBlank()) return 0.0
        val m = volumeRegex.find(notes) ?: return 0.0
        return m.groupValues[1].replace(",", "").toDoubleOrNull() ?: 0.0
    }

    internal fun parseSetsFromNotes(notes: String?): Int {
        if (notes.isNullOrBlank()) return 0
        val m = setsRegex.find(notes) ?: return 0
        return m.groupValues[1].toIntOrNull() ?: 0
    }

    private fun durationMinutes(w: WorkoutRow): Double =
        ((w.durationS ?: (w.endTs - w.startTs).toDouble()) / 60.0).coerceAtLeast(0.0)

    private fun isRunningSport(sport: String): Boolean {
        val n = SportMuscleCatalog.normalise(sport)
        return n.contains("running") || n.contains("treadmill run") || n == "run"
    }

    private fun bucketLabel(
        endDate: LocalDate,
        idx: Int,
        count: Int,
        isDaily: Boolean,
    ): String {
        if (isDaily) {
            return endDate.dayOfWeek.name.first().toString()
        }
        val step = if (count > 8) 3 else 1
        return if ((count - 1 - idx) % step == 0) shortDateLabel(endDate) else ""
    }

    private val shortDateFmt = DateTimeFormatter.ofPattern("d MMM", Locale.US)

    private fun shortDateLabel(date: LocalDate): String = date.format(shortDateFmt)
}
