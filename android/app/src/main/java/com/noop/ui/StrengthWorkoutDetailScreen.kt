package com.noop.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.analytics.HrZoneSet
import com.noop.analytics.LiftMetrics
import com.noop.analytics.MuscleLoadEngine
import com.noop.data.LiftMuscle
import com.noop.data.LiftSessionRow
import com.noop.data.LiftSetEntity
import com.noop.data.WorkoutRow
import com.noop.ingest.LiftingImporter
import com.noop.ui.ridge.BodySex
import com.noop.ui.ridge.BodySide
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.MuscleBandColors
import com.noop.ui.ridge.MuscleFigure
import com.noop.ui.ridge.RidgeBackButton
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import com.noop.ui.ridge.RidgeEyebrow
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** One set chip rendered inside an exercise block on the Strength workout detail screen (RS-12d). */
internal data class StrengthSetChip(
    val weightKg: Double?,
    val reps: Int?,
    val rpe: Double?,
    val setType: String,
    val isWarmup: Boolean,
    val targetReps: Int?,
    val targetWeightKg: Double?,
)

/** One exercise group in "What you lifted", with warm-ups separated and superset label resolved. */
internal data class StrengthExerciseBlock(
    val rawName: String,
    val displayName: String,
    val equipment: String?,
    val supersetLabel: String?,
    val workingSets: List<StrengthSetChip>,
    val warmupSets: List<StrengthSetChip>,
    val note: String?,
    val targetSummary: String?,
    val targetDeltaReps: Int?,
)

/** One row in "Compared with last time": best working set in the previous session vs this session. */
internal data class StrengthComparisonRow(
    val exerciseName: String,
    val lastWeightKg: Double?,
    val lastReps: Int?,
    val thisWeightKg: Double?,
    val thisReps: Int?,
    val deltaKg: Double?,
    val deltaReps: Int?,
)

/** One ranked muscle row for both the card and the Muscle map pop-up (primary = 1.0, assisting = 0.5). */
internal data class StrengthMuscleRow(
    val muscle: LiftMuscle,
    val displayName: String,
    val directSets: Int,
    val indirectSets: Int,
    val fractionalSets: Double,
)

/** Heart-rate trace and zone summary for the Strength session window; null when no HR exists. */
internal data class StrengthHrSummary(
    val hrValues: List<Double>,
    val hrTimestamps: List<Long>,
    val zoneSet: HrZoneSet,
    val zoneMinutes: List<Double>,
    val avgHr: Int?,
    val maxHr: Int?,
    val caloriesKcal: Int?,
)

/** Complete pure view state for the RS-12d Strength workout detail screen. */
internal data class StrengthWorkoutDetailState(
    val sessionId: String,
    val startTs: Long,
    val endTs: Long?,
    val dateHeader: String,
    val title: String,
    val sourceLabel: String,
    val effortText: String?,
    val durationMinutes: Int?,
    val workingSetCount: Int,
    val warmupSetCount: Int,
    val volumeLoadKg: Double,
    val heaviestKg: Double?,
    val heaviestReps: Int?,
    val avgSetRpe: Double?,
    val sessionRpe: Int?,
    val sessionNote: String,
    val noteFromImport: Boolean,
    val startClock: String,
    val endClock: String?,
    val startProvenance: String,
    val endProvenance: String?,
    val exercises: List<StrengthExerciseBlock>,
    val comparisonDateLabel: String?,
    val comparisonRows: List<StrengthComparisonRow>,
    val comparisonWeightUpCount: Int,
    val comparisonRepsUpCount: Int,
    val muscles: List<StrengthMuscleRow>,
    val musclesFromSource: Boolean,
    val muscleSnapshot: MuscleLoadEngine.Snapshot,
    val sessionRelativeDate: String,
    val hrSummary: StrengthHrSummary?,
    val importedFields: List<String>,
    val importedSummaryLine: String,
)

/**
 * Pure builder for [StrengthWorkoutDetailState], testable without Compose or Room.
 * Warm-ups are always excluded from working set counts, kg lifted, heaviest set, avg RPE, and muscles.
 */
internal object StrengthWorkoutDetailBuilder {

    fun build(
        session: LiftSessionRow,
        sets: List<LiftSetEntity>,
        workoutRow: WorkoutRow?,
        previousSessions: List<LiftSessionRow>,
        previousSets: List<LiftSetEntity>,
        hrSummary: StrengthHrSummary?,
        effortScale: EffortScale = EffortScale.HUNDRED,
        nowEpochSec: Long = System.currentTimeMillis() / 1000L,
        zone: ZoneId = ZoneId.systemDefault(),
    ): StrengthWorkoutDetailState {
        val sortedSets = sets.sortedBy { it.ord }
        val workingSets = sortedSets.filter { !it.isWarmup }
        val warmupSets = sortedSets.filter { it.isWarmup }

        val volumeLoadKg = workingSets.sumOf { s ->
            val w = s.weightKg ?: 0.0
            val r = s.reps ?: 0
            if (w > 0.0 && r > 0) w * r.toDouble() else 0.0
        }

        val heaviest = workingSets
            .filter { (it.reps ?: 0) > 0 }
            .maxWithOrNull(compareBy<LiftSetEntity>({ it.weightKg ?: 0.0 }, { it.reps ?: 0 }))

        val ratedRpes = workingSets.mapNotNull { it.rpe?.takeIf { v -> v in 1.0..10.0 } }
        val avgSetRpe = if (ratedRpes.isNotEmpty()) ratedRpes.average() else null

        val sourceLabel = inferSourceLabel(session, sortedSets, workoutRow)
        val effectiveEndTs = session.endTs?.takeIf { it > session.startTs }
            ?: workoutRow?.endTs?.takeIf { it > session.startTs }
        val durationMinutes = effectiveEndTs?.let { ((it - session.startTs) / 60L).toInt().coerceAtLeast(1) }

        val endFromStrap = session.endTs == null && workoutRow?.endTs != null && workoutRow.endTs > session.startTs
        val startProvenance = "from $sourceLabel"
        val endProvenance = when {
            effectiveEndTs == null -> null
            endFromStrap -> "from your strap"
            else -> "from $sourceLabel"
        }

        val effortText = workoutRow?.strain?.takeIf { it > 0.0 }?.let {
            val shown = UnitFormatter.effortValue(it, effortScale)
            if (effortScale == EffortScale.WHOOP) String.format(Locale.US, "%.1f", shown)
            else shown.roundToInt().toString()
        }

        // Build exercise groups in completion order, mapping unique supersetIds to A, B, C...
        val supersetLetters = LinkedHashMap<String, String>()
        val exerciseOrder = ArrayList<String>()
        val grouped = LinkedHashMap<String, MutableList<LiftSetEntity>>()
        for (s in sortedSets) {
            val key = s.exercise
            if (grouped[key] == null) {
                exerciseOrder.add(key)
                grouped[key] = ArrayList()
            }
            grouped.getValue(key).add(s)
            val ssId = s.supersetId?.trim()?.ifEmpty { null }
            if (ssId != null && supersetLetters[ssId] == null) {
                val letter = ('A' + (supersetLetters.size % 26)).toString()
                supersetLetters[ssId] = letter
            }
        }

        val exercises = exerciseOrder.map { rawName ->
            val exSets = grouped.getValue(rawName)
            val eq = exSets.firstNotNullOfOrNull { it.equipment?.trim()?.ifEmpty { null } }
                ?: LiftingImporter.extractEquipment(rawName)
            val displayName = stripEquipmentSuffix(rawName, eq)
            val ssId = exSets.firstNotNullOfOrNull { it.supersetId?.trim()?.ifEmpty { null } }
            val ssLabel = ssId?.let { supersetLetters[it] }
            val exWorking = exSets.filter { !it.isWarmup }.map { it.toChip() }
            val exWarmups = exSets.filter { it.isWarmup }.map { it.toChip() }
            val exNote = exSets.firstNotNullOfOrNull { it.note?.trim()?.ifEmpty { null } }

            val planned = exWorking.filter { it.targetReps != null }
            val targetSummary: String?
            val targetDeltaReps: Int?
            if (planned.isNotEmpty() && planned.size == exWorking.size) {
                val plannedTotal = planned.sumOf { it.targetReps ?: 0 }
                val doneTotal = exWorking.sumOf { it.reps ?: 0 }
                val sameTarget = planned.all { it.targetReps == planned.first().targetReps }
                val targetW = planned.first().targetWeightKg
                targetSummary = buildString {
                    append("Plan ${exWorking.size}")
                    if (sameTarget) append(" × ${planned.first().targetReps}") else append(" sets")
                    if (targetW != null && targetW > 0.0) append(" @ ${formatKg(targetW)} kg")
                }
                targetDeltaReps = doneTotal - plannedTotal
            } else {
                targetSummary = null
                targetDeltaReps = null
            }

            StrengthExerciseBlock(
                rawName = rawName,
                displayName = displayName,
                equipment = eq,
                supersetLabel = ssLabel,
                workingSets = exWorking,
                warmupSets = exWarmups,
                note = exNote,
                targetSummary = targetSummary,
                targetDeltaReps = targetDeltaReps,
            )
        }

        // Compared with last time: most recent previous session containing the same exercise.
        val prevSessionById = previousSessions
            .filter { it.id != session.id && it.startTs < session.startTs }
            .associateBy { it.id }
        val prevSetsByExercise = HashMap<String, MutableList<Pair<Long, LiftSetEntity>>>()
        for (ps in previousSets) {
            if (ps.isWarmup) continue
            val owner = prevSessionById[ps.sessionId] ?: continue
            val normKey = normalizeExerciseKey(ps.exercise)
            prevSetsByExercise.getOrPut(normKey) { ArrayList() }.add(owner.startTs to ps)
        }

        val comparisonRows = ArrayList<StrengthComparisonRow>()
        var latestComparedTs: Long? = null
        var weightUpCount = 0
        var repsUpCount = 0

        for (ex in exercises) {
            val prevEntries = prevSetsByExercise[normalizeExerciseKey(ex.rawName)] ?: continue
            val lastTs = prevEntries.maxOfOrNull { it.first } ?: continue
            val lastSessionSets = prevEntries.filter { it.first == lastTs }.map { it.second }
            val prevBest = bestWorkingSet(lastSessionSets.map { it.weightKg to it.reps }) ?: continue
            val currBest = bestWorkingSet(ex.workingSets.map { it.weightKg to it.reps }) ?: continue

            if (latestComparedTs == null || lastTs > latestComparedTs) latestComparedTs = lastTs
            val pw = prevBest.first ?: 0.0
            val cw = currBest.first ?: 0.0
            val pr = prevBest.second ?: 0
            val cr = currBest.second ?: 0
            val dk = cw - pw
            val dr = cr - pr
            if (abs(dk) >= 0.05) {
                if (dk > 0) weightUpCount++
            } else if (dr > 0) {
                repsUpCount++
            }
            comparisonRows.add(
                StrengthComparisonRow(
                    exerciseName = ex.displayName,
                    lastWeightKg = prevBest.first,
                    lastReps = prevBest.second,
                    thisWeightKg = currBest.first,
                    thisReps = currBest.second,
                    deltaKg = if (abs(dk) >= 0.05) dk else null,
                    deltaReps = if (abs(dk) < 0.05) dr else null,
                ),
            )
        }

        val dateFmt = DateTimeFormatter.ofPattern("EEE d MMM · HH:mm", Locale.getDefault()).withZone(zone)
        val shortDateFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()).withZone(zone)
        val clockFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()).withZone(zone)

        // Muscles worked: MuscleLoadEngine over this session only + direct/indirect fractional breakdown.
        val sessionAsOfSec = (effectiveEndTs ?: session.startTs) + 60L
        val muscleSnapshot = MuscleLoadEngine.compute(
            workouts = emptyList(),
            liftSessions = listOf(session),
            liftSets = sortedSets,
            window = MuscleLoadEngine.Window.HOURS_24,
            nowSec = sessionAsOfSec,
        )
        val metricRows = sortedSets.map { s ->
            LiftMetrics.Row(
                ord = s.ord,
                exercise = s.exercise,
                isWarmup = s.isWarmup,
                weightKg = s.weightKg,
                reps = s.reps,
                rpe = s.rpe,
                primaryMuscle = s.primaryMuscle?.let { LiftMuscle.fromRaw(it) },
                secondaryMuscles = LiftMuscle.decodeList(s.secondaryMuscles),
            )
        }
        val counts = LiftMetrics.muscleCounts(metricRows)
        val allMuscles = (counts.direct.keys + counts.indirect.keys).distinct()
        val muscleRows = allMuscles
            .map { m ->
                StrengthMuscleRow(
                    muscle = m,
                    displayName = muscleSnapshot.muscles[m]?.displayName ?: m.name,
                    directSets = counts.direct[m] ?: 0,
                    indirectSets = counts.indirect[m] ?: 0,
                    fractionalSets = counts.fractional[m] ?: 0.0,
                )
            }
            .sortedWith(
                compareByDescending<StrengthMuscleRow> { it.directSets }
                    .thenByDescending { it.fractionalSets }
                    .thenBy { it.displayName },
            )

        val musclesFromSource = sourceLabel.equals("Liftosaur", ignoreCase = true)

        // Imported fields: ONLY fields actually present in this session.
        val importedFields = detectSentFields(session, sortedSets, sourceLabel, musclesFromSource)
        val importedSummaryLine = buildString {
            append("$sourceLabel · ${exercises.size} ")
            append(if (exercises.size == 1) "exercise" else "exercises")
            append(" · ${workingSets.size} ")
            append(if (workingSets.size == 1) "working set" else "working sets")
            if (warmupSets.isNotEmpty()) {
                append(" · ${warmupSets.size} ")
                append(if (warmupSets.size == 1) "warm-up set" else "warm-up sets")
            }
            if (hrSummary != null) {
                append(". Heart rate, Effort and calories come from your strap.")
            }
        }

        val sessionRelDate = formatRelativeSessionDate(session.startTs, nowEpochSec, zone)
        val title = session.programName?.trim()?.ifEmpty { null }
            ?: workoutRow?.sport?.let { WorkoutEditing.displaySport(it) }
            ?: WorkoutEditing.displaySport(session.sport)

        return StrengthWorkoutDetailState(
            sessionId = session.id,
            startTs = session.startTs,
            endTs = effectiveEndTs,
            dateHeader = dateFmt.format(Instant.ofEpochSecond(session.startTs)),
            title = title,
            sourceLabel = sourceLabel,
            effortText = effortText,
            durationMinutes = durationMinutes,
            workingSetCount = workingSets.size,
            warmupSetCount = warmupSets.size,
            volumeLoadKg = volumeLoadKg,
            heaviestKg = heaviest?.weightKg,
            heaviestReps = heaviest?.reps,
            avgSetRpe = avgSetRpe,
            sessionRpe = session.sessionRpe?.roundToInt()?.coerceIn(1, 10),
            sessionNote = session.note.orEmpty(),
            noteFromImport = !session.note.isNullOrBlank(),
            startClock = clockFmt.format(Instant.ofEpochSecond(session.startTs)),
            endClock = effectiveEndTs?.let { clockFmt.format(Instant.ofEpochSecond(it)) },
            startProvenance = startProvenance,
            endProvenance = endProvenance,
            exercises = exercises,
            comparisonDateLabel = latestComparedTs?.let { shortDateFmt.format(Instant.ofEpochSecond(it)) },
            comparisonRows = comparisonRows,
            comparisonWeightUpCount = weightUpCount,
            comparisonRepsUpCount = repsUpCount,
            muscles = muscleRows,
            musclesFromSource = musclesFromSource,
            muscleSnapshot = muscleSnapshot,
            sessionRelativeDate = sessionRelDate,
            hrSummary = hrSummary,
            importedFields = importedFields,
            importedSummaryLine = importedSummaryLine,
        )
    }

    internal fun formatRelativeSessionDate(sessionTs: Long, nowEpochSec: Long, zone: ZoneId): String {
        val diffHours = ((nowEpochSec - sessionTs) / 3600L).coerceAtLeast(0L)
        val sessionDate = Instant.ofEpochSecond(sessionTs).atZone(zone).toLocalDate()
        val todayDate = Instant.ofEpochSecond(nowEpochSec).atZone(zone).toLocalDate()
        return when {
            sessionDate == todayDate -> "Today"
            diffHours in 1L..48L -> "T-${diffHours}h"
            else -> DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()).withZone(zone)
                .format(Instant.ofEpochSecond(sessionTs))
        }
    }

    internal fun bestWorkingSet(sets: List<Pair<Double?, Int?>>): Pair<Double?, Int?>? =
        sets.filter { (it.second ?: 0) > 0 }.maxWithOrNull { a, b ->
            val aw = a.first ?: 0.0
            val bw = b.first ?: 0.0
            val cmpW = aw.compareTo(bw)
            if (cmpW != 0) cmpW else (a.second ?: 0).compareTo(b.second ?: 0)
        }

    private fun inferSourceLabel(
        session: LiftSessionRow,
        sets: List<LiftSetEntity>,
        workoutRow: WorkoutRow?,
    ): String {
        val hasTargets = sets.any { it.targetReps != null || it.targetWeightKg != null }
        val hasAmrap = sets.any { it.setType.equals("amrap", ignoreCase = true) }
        val hasSuperset = sets.any { !it.supersetId.isNullOrBlank() }
        val hasParenEquip = sets.any { it.exercise.trim().endsWith(")") }
        val hasCommaEquip = sets.any { it.exercise.contains(", ") }
        return when {
            hasTargets || hasAmrap || hasCommaEquip -> "Liftosaur"
            hasSuperset || hasParenEquip || session.endTs != null -> "Hevy"
            workoutRow?.source.equals(LiftingImporter.SOURCE_ID, ignoreCase = true) -> "Lifting"
            else -> "Lifting"
        }
    }

    private fun detectSentFields(
        session: LiftSessionRow,
        sets: List<LiftSetEntity>,
        sourceLabel: String,
        musclesFromSource: Boolean,
    ): List<String> {
        val fields = ArrayList<String>()
        if (!session.programName.isNullOrBlank()) fields.add("Workout title")
        fields.add("Start time")
        if (session.endTs != null && session.endTs > session.startTs) fields.add("End time")
        if (sets.isNotEmpty()) fields.add("Exercise")
        if (sets.any { it.isWarmup }) fields.add("Warm-up flag")
        if (sets.any { it.weightKg != null }) fields.add("Weight")
        if (sets.any { it.reps != null }) fields.add("Reps")
        if (sets.any { it.rpe != null }) fields.add("RPE")
        if (sets.any { !it.supersetId.isNullOrBlank() }) fields.add("Superset")
        if (sets.any { !it.note.isNullOrBlank() }) fields.add("Exercise notes")
        if (!session.note.isNullOrBlank()) fields.add("Session notes")
        if (sets.any { it.setType.equals("failure", ignoreCase = true) }) fields.add("Failure sets")
        if (sets.any { it.setType.equals("amrap", ignoreCase = true) }) fields.add("AMRAP sets")
        if (sets.any { it.setType.equals("drop", ignoreCase = true) }) fields.add("Drop sets")
        if (sets.any { it.targetReps != null || it.targetWeightKg != null }) fields.add("Plan targets")
        if (sets.any { !it.equipment.isNullOrBlank() }) fields.add("Equipment")
        if (musclesFromSource && sets.any { !it.primaryMuscle.isNullOrBlank() }) fields.add("Muscle groups")
        return fields
    }

    private fun stripEquipmentSuffix(rawName: String, equipment: String?): String {
        val trimmed = rawName.trim()
        if (equipment.isNullOrBlank()) return trimmed
        val paren = "($equipment)"
        if (trimmed.endsWith(paren, ignoreCase = true)) {
            return trimmed.dropLast(paren.length).trim()
        }
        val comma = ", $equipment"
        if (trimmed.endsWith(comma, ignoreCase = true)) {
            return trimmed.dropLast(comma.length).trim()
        }
        return trimmed
    }

    private fun normalizeExerciseKey(name: String): String {
        val eq = LiftingImporter.extractEquipment(name)
        return stripEquipmentSuffix(name, eq).lowercase(Locale.ROOT)
    }

    private fun LiftSetEntity.toChip(): StrengthSetChip = StrengthSetChip(
        weightKg = weightKg,
        reps = reps,
        rpe = rpe,
        setType = setType ?: if (isWarmup) "warmup" else "normal",
        isWarmup = isWarmup,
        targetReps = targetReps,
        targetWeightKg = targetWeightKg,
    )
}

/**
 * RS-12d Strength workout detail screen, routed for sessions that have set data (Hevy / Liftosaur).
 * Falls back transparently to [RidgeWorkoutPage] if no set data exists for [startTs].
 */
@Composable
internal fun StrengthWorkoutDetailScreen(
    vm: AppViewModel,
    startTs: Long,
    onOpenWorkoutDetail: (Long) -> Unit,
    onOpenMuscleMap: () -> Unit,
    onAskSage: () -> Unit,
) {
    val ctx = LocalContext.current
    val back = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val allWorkouts by vm.workouts.collectAsStateWithLifecycle()
    val liftVersion by vm.liftDataVersion.collectAsStateWithLifecycle()

    var loading by remember(startTs) { mutableStateOf(true) }
    var session by remember(startTs) { mutableStateOf<LiftSessionRow?>(null) }
    var sets by remember(startTs) { mutableStateOf<List<LiftSetEntity>>(emptyList()) }
    var workoutRow by remember(startTs) { mutableStateOf<WorkoutRow?>(null) }
    var prevSessions by remember(startTs) { mutableStateOf<List<LiftSessionRow>>(emptyList()) }
    var prevSets by remember(startTs) { mutableStateOf<List<LiftSetEntity>>(emptyList()) }
    var hrSummary by remember(startTs) { mutableStateOf<StrengthHrSummary?>(null) }
    var editing by remember { mutableStateOf<WorkoutRow?>(null) }
    var merging by remember { mutableStateOf<WorkoutRow?>(null) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { vm.loadWorkouts() }
    LaunchedEffect(startTs, liftVersion) {
        loading = true
        val loadedWorkout = runCatching {
            val imported = listOf(LiftingImporter.SOURCE_ID, com.noop.ingest.ActivityFileImporter.SOURCE_ID)
                .flatMap { vm.repo.workouts(it, startTs - 900L, startTs + 900L) }
            WorkoutEditing.dedupCrossSource(vm.repo.workoutsAllSources(vm.deviceId, startTs - 900L, startTs + 900L) + imported)
                .minByOrNull { abs(it.startTs - startTs) }
        }.getOrNull()
        workoutRow = loadedWorkout

        val loadedSession = runCatching { vm.repo.liftSessionNear(startTs, 900L) }.getOrNull()
        session = loadedSession
        val loadedSets = if (loadedSession != null) {
            runCatching { vm.repo.liftSetsForSession(loadedSession.id) }.getOrDefault(emptyList())
        } else emptyList()
        sets = loadedSets

        if (loadedSession != null && loadedSets.isNotEmpty()) {
            val earlier = runCatching { vm.repo.liftSessionsBefore(loadedSession.startTs) }.getOrDefault(emptyList())
            prevSessions = earlier
            prevSets = if (earlier.isNotEmpty()) {
                runCatching { vm.repo.liftSetsForSessions(earlier.take(40).map { it.id }) }.getOrDefault(emptyList())
            } else emptyList()

            val windowEnd = loadedSession.endTs?.takeIf { it > loadedSession.startTs }
                ?: loadedWorkout?.endTs?.takeIf { it > loadedSession.startTs }
                ?: (loadedSession.startTs + 3600L)
            val src = loadedWorkout?.source ?: vm.deviceId
            val dev = loadedWorkout?.deviceId ?: vm.deviceId
            val buckets = runCatching { vm.workoutHrBuckets(loadedSession.startTs, windowEnd, src, dev) }.getOrDefault(emptyList())
            val minutes = (windowEnd - loadedSession.startTs).toDouble() / 60.0
            val importedZones = loadedWorkout?.zonesJSON?.let { parseZonePercents(it) }
                ?.takeIf { minutes > 0.0 }
                ?.map { minutes * it / 100.0 }
            val zoneMinutes = importedZones ?: runCatching { vm.workoutZoneMinutes(loadedSession.startTs, windowEnd, src, dev) }.getOrNull()
            val hasHr = buckets.isNotEmpty() || (zoneMinutes != null && zoneMinutes.sum() > 0.0) || loadedWorkout?.avgHr != null
            hrSummary = if (hasHr) {
                val zoneSet = ProfileStore.from(ctx).hrZoneSet
                StrengthHrSummary(
                    hrValues = buckets.map { it.avgBpm },
                    hrTimestamps = buckets.map { it.bucket },
                    zoneSet = zoneSet,
                    zoneMinutes = zoneMinutes ?: listOf(0.0, 0.0, 0.0, 0.0, 0.0),
                    avgHr = loadedWorkout?.avgHr ?: buckets.takeIf { it.isNotEmpty() }?.map { it.avgBpm }?.average()?.roundToInt(),
                    maxHr = loadedWorkout?.maxHr ?: buckets.maxOfOrNull { it.avgBpm }?.roundToInt(),
                    caloriesKcal = loadedWorkout?.energyKcal?.roundToInt(),
                )
            } else null
        }
        loading = false
    }

    // Fallback to existing workout detail when no set data exists for this session.
    val currentSession = session
    if (!loading && (currentSession == null || sets.isEmpty())) {
        RidgeWorkoutPage(
            vm = vm,
            startTs = startTs,
            onAskSage = onAskSage,
        )
        return
    }

    val effortScale = remember { UnitPrefs.effortScale(ctx) }
    val showDayCycleBackground = remember { NoopPrefs.showDayCycleBackground(ctx) }
    val bodySex = remember { BodySex.fromProfileSex(ProfileStore.from(ctx).sex) }

    val detailState = remember(currentSession, sets, workoutRow, prevSessions, prevSets, hrSummary, effortScale) {
        currentSession?.let { s ->
            StrengthWorkoutDetailBuilder.build(
                session = s,
                sets = sets,
                workoutRow = workoutRow,
                previousSessions = prevSessions,
                previousSets = prevSets,
                hrSummary = hrSummary,
                effortScale = effortScale,
            )
        }
    }

    val mergeCandidate = remember(allWorkouts, workoutRow) {
        workoutRow?.let { mergeNeighbour(allWorkouts, it) }
    }
    val mergeNoneMsg = stringResource(R.string.rs12d_merge_none)
    val savedMsg = stringResource(R.string.rs12d_saved)

    CompositionLocalProvider(LocalGlassCards provides true) {
        LazyScreenScaffold(title = null, topBackground = screenBackdropSlot(showDayCycleBackground, false)) {
            if (detailState != null) {
                item(key = "strength-detail-${detailState.sessionId}") {
                    StrengthWorkoutDetailContent(
                        state = detailState,
                        bodySex = bodySex,
                        statusBanner = statusBanner,
                        onBack = { back?.onBackPressed() },
                        onEdit = {
                            val target = workoutRow ?: WorkoutRow(
                                deviceId = currentSession?.deviceId ?: LiftingImporter.SOURCE_ID,
                                startTs = detailState.startTs,
                                endTs = detailState.endTs ?: detailState.startTs,
                                sport = currentSession?.sport ?: LiftingImporter.SPORT,
                                source = LiftingImporter.SOURCE_ID,
                                durationS = detailState.durationMinutes?.let { it * 60.0 },
                            )
                            editing = target
                        },
                        onMerge = {
                            if (mergeCandidate != null) {
                                merging = mergeCandidate
                            } else {
                                statusBanner = mergeNoneMsg
                            }
                        },
                        onAskSage = onAskSage,
                        onOpenWorkoutDetail = { onOpenWorkoutDetail(detailState.startTs) },
                        onOpenMuscleMap = onOpenMuscleMap,
                        onSaveFeedback = { newRpe, newNote ->
                            vm.saveLiftSessionFeedback(detailState.sessionId, newRpe?.toDouble(), newNote)
                            session = currentSession?.copy(sessionRpe = newRpe?.toDouble(), note = newNote.trim().ifEmpty { null })
                            statusBanner = savedMsg
                        },
                    )
                }
            }
        }
    }

    editing?.let { target ->
        ManualWorkoutDialog(
            vm = vm,
            editing = target,
            onDismiss = { editing = null },
            onSave = { saved, replacing ->
                vm.saveManualWorkout(saved, replacing)
                workoutRow = saved
                editing = null
            },
        )
    }

    val currentWorkout = workoutRow
    val other = merging
    if (currentWorkout != null && other != null) {
        val dateFmt = DateTimeFormatter.ofPattern("EEE d MMM · HH:mm", Locale.getDefault()).withZone(ZoneId.systemDefault())
        AlertDialog(
            onDismissRequest = { merging = null },
            containerColor = Ridge.bg000,
            title = { Text(stringResource(R.string.wkt_v2_merge_title), style = RidgeType.titleSm, color = Ridge.ink) },
            text = {
                Text(
                    stringResource(
                        R.string.wkt_v2_merge_body,
                        WorkoutEditing.displaySport(other.sport),
                        dateFmt.format(Instant.ofEpochSecond(other.startTs)),
                    ),
                    style = RidgeType.bodySm,
                    color = Ridge.inkMuted,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val pair = listOf(currentWorkout, other)
                    vm.mergeWorkouts(pair, WorkoutMerge.resolvedSport(pair) ?: currentWorkout.sport)
                    merging = null
                    back?.onBackPressed()
                }) { Text(stringResource(R.string.wkt_v2_merge), color = Ridge.brand) }
            },
            dismissButton = {
                TextButton(onClick = { merging = null }) { Text(stringResource(R.string.wkt_v2_cancel), color = Ridge.inkMuted) }
            },
        )
    }
}

/**
 * Stateless, board-faithful Strength workout detail content (RS-12d, `StrengthDetail.dc.html`).
 * Renders all 9 blocks in board order and hides any block whose backing data is absent.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun StrengthWorkoutDetailContent(
    state: StrengthWorkoutDetailState,
    bodySex: BodySex = BodySex.MALE,
    statusBanner: String? = null,
    onBack: () -> Unit = {},
    onEdit: () -> Unit = {},
    onMerge: () -> Unit = {},
    onAskSage: () -> Unit = {},
    onOpenWorkoutDetail: () -> Unit = {},
    onOpenMuscleMap: () -> Unit = {},
    onSaveFeedback: (Int?, String) -> Unit = { _, _ -> },
    initialMuscleSheetOpen: Boolean = false,
) {
    val expandedWarmups = remember(state.sessionId) { mutableStateMapOf<Int, Boolean>() }
    var selectedRpe by remember(state.sessionId, state.sessionRpe) { mutableStateOf(state.sessionRpe) }
    var noteDraft by remember(state.sessionId, state.sessionNote) { mutableStateOf(state.sessionNote) }
    var muscleSheetOpen by remember(state.sessionId) { mutableStateOf(initialMuscleSheetOpen) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header: Back, date eyebrow + Playfair title, Edit button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Ridge.space2),
        ) {
            RidgeBackButton(stringResource(R.string.l10n_onboarding_screen_back_b52b36b7), onClick = onBack)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                RidgeEyebrow(state.dateHeader)
                Text(state.title, style = RidgeType.titleLg, color = Ridge.ink)
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Ridge.glassFill)
                    .border(1.dp, Ridge.glassStroke, CircleShape)
                    .clickable(role = Role.Button, onClick = onEdit),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = stringResource(R.string.wkt_v2_edit_a11y),
                    tint = Ridge.ink,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        if (!statusBanner.isNullOrBlank()) {
            Text(
                text = statusBanner,
                style = RidgeType.bodySm,
                color = Ridge.brand,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Ridge.brand.copy(alpha = 0.12f))
                    .border(1.dp, Ridge.brand.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }

        // 1. Workout Effort
        StrengthCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RidgeEyebrow(stringResource(R.string.rs12d_workout_effort), color = Ridge.effort)
                SourcePill(state.sourceLabel)
            }
            Text(
                text = state.effortText ?: "—",
                style = RidgeType.numeralXl.copy(fontSize = 56.sp, lineHeight = 60.sp),
                color = Ridge.effort,
            )
            Text(
                text = buildHeroLead(state),
                style = RidgeType.body,
                color = Ridge.ink,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                HeroStat(
                    value = state.workingSetCount.toString(),
                    label = stringResource(R.string.rs12d_sets),
                )
                HeroStat(
                    value = if (state.volumeLoadKg > 0.0) groupedNumber(state.volumeLoadKg) else "—",
                    label = stringResource(R.string.rs12d_kg_lifted),
                )
                HeroStat(
                    value = state.heaviestKg?.let { if (it <= 0.0) "BW" else formatKg(it) } ?: "—",
                    label = if (state.heaviestKg != null && state.heaviestKg > 0.0) {
                        stringResource(R.string.rs12d_heaviest_kg)
                    } else {
                        stringResource(R.string.rs12d_heaviest)
                    },
                )
                HeroStat(
                    value = state.avgSetRpe?.let { formatOneDecimal(it) } ?: "—",
                    label = stringResource(R.string.rs12d_avg_rpe),
                )
            }
        }

        // 2. Start / End
        StrengthCard {
            Row(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(stringResource(R.string.rs12d_start), style = RidgeType.bodySm, color = Ridge.inkMuted)
                    Text(state.startClock, style = RidgeType.titleSm.copy(fontSize = 22.sp), color = Ridge.ink)
                    Text(state.startProvenance, style = RidgeType.bodySm, color = Ridge.inkMuted)
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(64.dp)
                        .background(Ridge.glassStroke),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(stringResource(R.string.rs12d_end), style = RidgeType.bodySm, color = Ridge.inkMuted)
                    Text(state.endClock ?: "—", style = RidgeType.titleSm.copy(fontSize = 22.sp), color = Ridge.ink)
                    state.endProvenance?.let { prov ->
                        Text(prov, style = RidgeType.bodySm, color = Ridge.inkMuted)
                    }
                }
            }
        }

        // 3. What you lifted
        StrengthCard(spacing = 14.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RidgeEyebrow(stringResource(R.string.rs12d_what_you_lifted))
                if (state.warmupSetCount > 0) {
                    Text(
                        text = if (state.warmupSetCount == 1) {
                            stringResource(R.string.rs12d_warmup_folded)
                        } else {
                            stringResource(R.string.rs12d_warmups_folded, state.warmupSetCount)
                        },
                        style = RidgeType.bodySm,
                        color = Ridge.inkMuted,
                    )
                }
            }
            state.exercises.forEachIndexed { index, ex ->
                val isWarmExpanded = expandedWarmups[index] == true
                // Each exercise sits in its own blue-outlined box, so one reads apart from the next and from the card.
                val box = RoundedCornerShape(16.dp)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(box)
                        .background(Ridge.effort.copy(alpha = 0.07f))
                        .border(1.dp, Ridge.effort.copy(alpha = 0.45f), box)
                        .padding(12.dp),
                ) {
                    ExerciseBlockView(
                        block = ex,
                        warmupsExpanded = isWarmExpanded,
                        onToggleWarmups = { expandedWarmups[index] = !isWarmExpanded },
                    )
                }
            }
        }

        // 4. Compared with last time (hidden when no previous session has any matching exercise)
        if (state.comparisonRows.isNotEmpty() && state.comparisonDateLabel != null) {
            StrengthCard {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    RidgeEyebrow(stringResource(R.string.rs12d_compared_last_time))
                    Text(
                        text = stringResource(R.string.rs12d_against_date, state.comparisonDateLabel),
                        style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                        color = Ridge.ink,
                    )
                    Text(
                        text = buildComparisonSubtitle(state),
                        style = RidgeType.bodySm,
                        color = Ridge.inkMuted,
                    )
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.rs12d_best_set).uppercase(Locale.getDefault()),
                            style = RidgeType.eyebrow,
                            color = Ridge.inkSubtle,
                            modifier = Modifier.weight(1.4f),
                        )
                        Text(
                            stringResource(R.string.rs12d_last).uppercase(Locale.getDefault()),
                            style = RidgeType.eyebrow,
                            color = Ridge.inkSubtle,
                            modifier = Modifier.weight(0.75f),
                        )
                        Text(
                            stringResource(R.string.rs12d_this).uppercase(Locale.getDefault()),
                            style = RidgeType.eyebrow,
                            color = Ridge.inkSubtle,
                            modifier = Modifier.weight(0.75f),
                        )
                        Text(
                            stringResource(R.string.rs12d_change).uppercase(Locale.getDefault()),
                            style = RidgeType.eyebrow,
                            color = Ridge.inkSubtle,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(0.75f),
                        )
                    }
                    state.comparisonRows.forEach { row ->
                        HorizontalDivider(color = Ridge.glassStroke)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                row.exerciseName,
                                style = RidgeType.bodySm,
                                color = Ridge.ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1.4f).padding(end = 6.dp),
                            )
                            Text(
                                formatCompactSet(row.lastWeightKg, row.lastReps),
                                style = RidgeType.bodySm,
                                color = Ridge.inkMuted,
                                modifier = Modifier.weight(0.75f),
                            )
                            Text(
                                formatCompactSet(row.thisWeightKg, row.thisReps),
                                style = RidgeType.bodySm.copy(fontWeight = FontWeight.Bold),
                                color = Ridge.ink,
                                modifier = Modifier.weight(0.75f),
                            )
                            val (deltaText, deltaColor) = formatComparisonDelta(
                                row = row,
                                sameLabel = stringResource(R.string.rs12d_same),
                            )
                            Text(
                                deltaText,
                                style = RidgeType.bodySm.copy(fontWeight = FontWeight.Bold),
                                color = deltaColor,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(0.75f),
                            )
                        }
                    }
                }
            }
        }

        // 5. Muscles worked (hidden when no muscles mapped)
        if (state.muscles.isNotEmpty()) {
            val primaryCount = state.muscles.count { it.directSets > 0 }
            val maxLoad = state.muscles.maxOfOrNull { it.fractionalSets }?.coerceAtLeast(1.0) ?: 1.0
            StrengthCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        RidgeEyebrow(stringResource(R.string.rs12d_muscles_worked))
                        Text(
                            text = if (primaryCount == 1) {
                                stringResource(R.string.rs12d_muscle_groups_one)
                            } else {
                                stringResource(R.string.rs12d_muscle_groups_many, primaryCount)
                            },
                            style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                            color = Ridge.ink,
                        )
                    }
                    Text(
                        text = stringResource(R.string.rs12d_muscle_map_btn),
                        style = RidgeType.label,
                        color = Ridge.brand,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) { muscleSheetOpen = true }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    state.muscles.take(7).forEach { m ->
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(m.displayName, style = RidgeType.bodySm, color = Ridge.ink)
                                Text(formatMuscleSetLabel(m), style = RidgeType.bodySm, color = Ridge.inkMuted)
                            }
                            val directFrac = (m.directSets.toDouble() / maxLoad).toFloat().coerceIn(0f, 1f)
                            val assistFrac = ((m.indirectSets * 0.5) / maxLoad).toFloat().coerceIn(0f, 1f - directFrac)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Ridge.glassStroke.copy(alpha = 0.5f)),
                            ) {
                                if (directFrac > 0f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(directFrac)
                                            .background(Ridge.effort.copy(alpha = 0.85f)),
                                    )
                                }
                                if (assistFrac > 0f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(assistFrac / (1f - directFrac).coerceAtLeast(0.01f))
                                            .background(Ridge.effort.copy(alpha = 0.32f)),
                                    )
                                }
                            }
                        }
                    }
                }
                Text(
                    text = if (state.musclesFromSource) {
                        stringResource(R.string.rs12d_muscles_from_liftosaur)
                    } else {
                        stringResource(R.string.rs12d_muscles_estimated)
                    },
                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                    color = Ridge.inkSubtle,
                )
            }
        }

        // 6. Heart-rate zones (hidden without HR)
        state.hrSummary?.let { hr ->
            StrengthCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RidgeEyebrow(stringResource(R.string.rs12d_hr_zones))
                    Text(
                        text = stringResource(R.string.rs12d_hr_trace_link),
                        style = RidgeType.label,
                        color = Ridge.brand,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button, onClick = onOpenWorkoutDetail)
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
                if (hr.hrValues.size >= 2) {
                    RidgeWorkoutHrChart(
                        values = hr.hrValues,
                        timestamps = hr.hrTimestamps,
                        zones = hr.zoneSet,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                val totalZoneMin = hr.zoneMinutes.sum()
                if (totalZoneMin > 0.0 && hr.zoneMinutes.size >= 5) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(12.dp)
                            .clip(RoundedCornerShape(6.dp)),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        hr.zoneMinutes.take(5).forEachIndexed { idx, mins ->
                            if (mins > 0.0) {
                                Box(
                                    modifier = Modifier
                                        .weight(mins.toFloat())
                                        .fillMaxHeight()
                                        .background(Ridge.hrZone(idx + 1).copy(alpha = 0.78f)),
                                )
                            }
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        hr.zoneSet.zones.take(5).forEachIndexed { idx, z ->
                            val mins = hr.zoneMinutes.getOrNull(idx)?.roundToInt() ?: 0
                            val rangeText = if (idx == 4) {
                                "${z.lower.roundToInt()}+ bpm"
                            } else {
                                "${z.lower.roundToInt()}–${z.upper.roundToInt()} bpm"
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(Ridge.hrZone(idx + 1).copy(alpha = 0.78f)),
                                )
                                Text(
                                    text = stringResource(R.string.rs12d_zone_n, idx + 1),
                                    style = RidgeType.bodySm.copy(fontSize = 14.sp),
                                    color = Ridge.ink,
                                )
                                Text(
                                    text = rangeText,
                                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                                    color = Ridge.inkMuted,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = stringResource(R.string.rs12d_mins_short, mins),
                                    style = RidgeType.bodySm.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                                    color = Ridge.ink,
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = Ridge.glassStroke)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    HrFooterStat(
                        label = stringResource(R.string.rs12d_avg_hr),
                        value = hr.avgHr?.toString() ?: "—",
                        unit = if (hr.avgHr != null) "bpm" else "",
                    )
                    HrFooterStat(
                        label = stringResource(R.string.rs12d_peak_hr),
                        value = hr.maxHr?.toString() ?: "—",
                        unit = if (hr.maxHr != null) "bpm" else "",
                    )
                    HrFooterStat(
                        label = stringResource(R.string.rs12d_calories),
                        value = hr.caloriesKcal?.toString() ?: "—",
                        unit = if (hr.caloriesKcal != null) "kcal" else "",
                    )
                }
            }
        }

        // 7. How hard did it feel?
        val effectiveRpeHighlight = selectedRpe ?: state.avgSetRpe?.roundToInt()?.coerceIn(1, 10)
        StrengthCard {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RidgeEyebrow(stringResource(R.string.rs12d_how_hard))
                Text(
                    text = when {
                        selectedRpe != null -> stringResource(R.string.rs12d_rpe_of_10, selectedRpe!!)
                        state.avgSetRpe != null -> stringResource(R.string.rs12d_avg_rpe_title, formatOneDecimal(state.avgSetRpe))
                        else -> stringResource(R.string.rs12d_not_rated)
                    },
                    style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                    color = Ridge.ink,
                )
                Text(
                    text = if (state.avgSetRpe != null) {
                        stringResource(R.string.rs12d_rpe_sub_sets, formatOneDecimal(state.avgSetRpe))
                    } else {
                        stringResource(R.string.rs12d_rpe_sub_none)
                    },
                    style = RidgeType.bodySm,
                    color = Ridge.inkMuted,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (i in 1..10) {
                    val isSelected = effectiveRpeHighlight == i
                    val desc = stringResource(R.string.rs12d_rpe_prefix, i.toString())
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) Ridge.brand else Color.Transparent)
                            .border(
                                1.dp,
                                if (isSelected) Ridge.brand else Ridge.glassStroke,
                                RoundedCornerShape(12.dp),
                            )
                            .clickable(role = Role.RadioButton) {
                                selectedRpe = i
                                onSaveFeedback(i, noteDraft)
                            }
                            .semantics { contentDescription = desc },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = i.toString(),
                            style = RidgeType.label.copy(fontWeight = FontWeight.Bold),
                            color = if (isSelected) Ridge.bg000 else Ridge.ink,
                        )
                    }
                }
            }
            OutlinedTextField(
                value = noteDraft,
                onValueChange = { noteDraft = it },
                placeholder = {
                    Text(
                        stringResource(R.string.rs12d_notes_placeholder),
                        style = RidgeType.bodySm,
                        color = Ridge.inkSubtle,
                    )
                },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Ridge.brand,
                    unfocusedBorderColor = Ridge.glassStroke,
                    focusedTextColor = Ridge.ink,
                    unfocusedTextColor = Ridge.ink,
                    focusedContainerColor = Ridge.glassFill,
                    unfocusedContainerColor = Ridge.glassFill,
                ),
            )
            if (noteDraft != state.sessionNote) {
                RidgeButton(
                    text = stringResource(R.string.rs12d_save_note),
                    onClick = { onSaveFeedback(selectedRpe, noteDraft) },
                    kind = RidgeButtonKind.Secondary,
                    modifier = Modifier.align(Alignment.End),
                )
            }
            if (state.noteFromImport) {
                Text(
                    text = stringResource(R.string.rs12d_note_imported_from, state.sourceLabel),
                    style = RidgeType.bodySm.copy(fontSize = 11.sp),
                    color = Ridge.inkSubtle,
                )
            }
        }

        // 8. Imported from (only fields the source actually sent)
        if (state.importedFields.isNotEmpty()) {
            StrengthCard {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    RidgeEyebrow(stringResource(R.string.rs12d_imported_from, state.sourceLabel))
                    Text(state.importedSummaryLine, style = RidgeType.bodySm, color = Ridge.inkMuted)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    state.importedFields.forEach { field ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Ridge.brand.copy(alpha = 0.10f))
                                .border(1.dp, Ridge.brand.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = field,
                                style = RidgeType.bodySm.copy(fontSize = 12.sp),
                                color = Ridge.brand,
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.rs12d_imported_omitted_note, state.sourceLabel),
                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                    color = Ridge.inkSubtle,
                )
            }
        }

        // 9. Actions: Edit, Merge, Ask Sage
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompactActionPill(
                text = stringResource(R.string.rs12d_action_edit),
                primary = false,
                onClick = onEdit,
                modifier = Modifier.weight(1f),
            )
            CompactActionPill(
                text = stringResource(R.string.rs12d_action_merge),
                primary = false,
                onClick = onMerge,
                modifier = Modifier.weight(1f),
            )
            CompactActionPill(
                text = stringResource(R.string.rs12d_action_ask_sage),
                primary = true,
                onClick = onAskSage,
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (muscleSheetOpen && state.muscles.isNotEmpty()) {
        // The Effort sheet's own shell: a blue top and a hairline edge, so the card stands clear of the page.
        RidgeOrbBottomSheet(
            eyebrow = null,
            title = null,
            topTint = RidgeShade.c16284A,
            onDismiss = { muscleSheetOpen = false },
        ) {
            SessionMuscleMapSheetContent(
                state = state,
                bodySex = bodySex,
                onOpenFullMuscleMap = {
                    muscleSheetOpen = false
                    onOpenMuscleMap()
                },
                onClose = { muscleSheetOpen = false },
            )
        }
    }
}

@Composable
private fun StrengthCard(
    spacing: androidx.compose.ui.unit.Dp = 10.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

@Composable
private fun SourcePill(label: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Ridge.glassFill)
            .border(1.dp, Ridge.glassStroke, RoundedCornerShape(999.dp))
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Text(label, style = RidgeType.bodySm.copy(fontSize = 12.sp), color = Ridge.inkMuted)
    }
}

@Composable
private fun HeroStat(value: String, label: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = value,
            style = RidgeType.titleSm.copy(fontSize = 20.sp, lineHeight = 24.sp),
            color = Ridge.ink,
            maxLines = 1,
        )
        Text(
            text = label,
            style = RidgeType.bodySm.copy(fontSize = 12.sp),
            color = Ridge.inkMuted,
            maxLines = 1,
        )
    }
}

@Composable
private fun HrFooterStat(label: String, value: String, unit: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = RidgeType.bodySm.copy(fontSize = 12.sp), color = Ridge.inkMuted)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(value, style = RidgeType.titleSm.copy(fontSize = 18.sp), color = Ridge.ink)
            if (unit.isNotEmpty()) {
                Text(unit, style = RidgeType.bodySm.copy(fontSize = 12.sp), color = Ridge.inkMuted)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExerciseBlockView(
    block: StrengthExerciseBlock,
    warmupsExpanded: Boolean,
    onToggleWarmups: () -> Unit,
) {
    val supersetModifier = if (block.supersetLabel != null) {
        Modifier
            .fillMaxWidth()
            .border(0.dp, Color.Transparent)
            .padding(start = 0.dp)
    } else {
        Modifier.fillMaxWidth()
    }

    Row(modifier = supersetModifier) {
        if (block.supersetLabel != null) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(92.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Ridge.dataHrv),
            )
            Spacer(Modifier.width(10.dp))
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = block.displayName,
                        style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                        color = Ridge.ink,
                    )
                    if (!block.equipment.isNullOrBlank()) {
                        Text(
                            text = block.equipment,
                            style = RidgeType.bodySm.copy(fontSize = 12.sp),
                            color = Ridge.inkMuted,
                        )
                    }
                }
                Text(
                    text = if (block.workingSets.size == 1) {
                        stringResource(R.string.rs12d_working_set_one)
                    } else {
                        stringResource(R.string.rs12d_working_sets_many, block.workingSets.size)
                    },
                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                    color = Ridge.inkMuted,
                )
            }

            if (block.supersetLabel != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Ridge.dataHrv.copy(alpha = 0.12f))
                        .border(1.dp, Ridge.dataHrv.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.rs12d_superset_badge, block.supersetLabel),
                        style = RidgeType.eyebrow.copy(fontSize = 11.sp),
                        color = Ridge.dataHrv,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                block.workingSets.forEach { set ->
                    SetChipView(set)
                }
            }

            if (block.warmupSets.isNotEmpty()) {
                val rotation by animateFloatAsState(if (warmupsExpanded) 180f else 0f)
                val warmToggleText = if (block.warmupSets.size == 1) {
                    if (warmupsExpanded) stringResource(R.string.rs12d_warmup_one)
                    else stringResource(R.string.rs12d_warmup_folded_away)
                } else {
                    if (warmupsExpanded) stringResource(R.string.rs12d_warmups_many, block.warmupSets.size)
                    else stringResource(R.string.rs12d_warmups_folded_away, block.warmupSets.size)
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(role = Role.Button, onClick = onToggleWarmups)
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = warmToggleText,
                        style = RidgeType.bodySm.copy(fontSize = 12.sp),
                        color = Ridge.inkSubtle,
                    )
                    Icon(
                        Icons.Filled.KeyboardArrowDown,
                        contentDescription = null,
                        tint = Ridge.inkSubtle,
                        modifier = Modifier.size(16.dp).rotate(rotation),
                    )
                }
                if (warmupsExpanded) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        block.warmupSets.forEach { warm ->
                            SetChipView(warm)
                        }
                    }
                }
            }

            if (block.targetSummary != null && block.targetDeltaReps != null) {
                val df = block.targetDeltaReps
                val resText = when {
                    df == 0 -> stringResource(R.string.rs12d_plan_every_hit)
                    df == 1 -> stringResource(R.string.rs12d_plan_over_one)
                    df > 1 -> stringResource(R.string.rs12d_plan_over_many, df)
                    df == -1 -> stringResource(R.string.rs12d_plan_short_one)
                    else -> stringResource(R.string.rs12d_plan_short_many, -df)
                }
                val resColor = if (df >= 0) Ridge.brand else Ridge.charge
                val targetPrefix = block.targetSummary + " ·"
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(targetPrefix, style = RidgeType.bodySm.copy(fontSize = 12.sp), color = Ridge.inkMuted)
                    Text(resText, style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold), color = resColor)
                }
            }

            if (!block.note.isNullOrBlank()) {
                val quotedNote = "\u201C" + block.note + "\u201D"
                Text(
                    text = quotedNote,
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, fontStyle = FontStyle.Italic),
                    color = Ridge.inkSubtle,
                )
            }
        }
    }
}

@Composable
private fun SetChipView(set: StrengthSetChip) {
    val accent = when (set.setType.lowercase(Locale.ROOT)) {
        "failure" -> Ridge.dataHeart
        "amrap", "drop" -> Ridge.charge
        else -> null
    }
    val borderColor = accent?.copy(alpha = 0.55f) ?: Ridge.glassStroke
    val subColor = accent ?: Ridge.inkSubtle
    val typeTag = when (set.setType.lowercase(Locale.ROOT)) {
        "failure" -> stringResource(R.string.rs12d_type_failure)
        "amrap" -> stringResource(R.string.rs12d_type_amrap)
        "drop" -> stringResource(R.string.rs12d_type_drop)
        else -> null
    }
    val rpeText = set.rpe?.let { formatOneDecimal(it) }
    val subLabel = when {
        typeTag != null && rpeText != null -> "$typeTag · $rpeText"
        typeTag != null -> typeTag
        rpeText != null -> stringResource(R.string.rs12d_rpe_prefix, rpeText)
        set.isWarmup -> stringResource(R.string.rs12d_warmup_label)
        else -> ""
    }
    val weightStr = when {
        set.weightKg == null || set.weightKg <= 0.0 -> "BW"
        else -> "${formatKg(set.weightKg)} kg"
    }
    val repsStr = set.reps?.toString() ?: "—"

    val chipTitle = weightStr + " × " + repsStr
    val chipBg = if (set.isWarmup) Ridge.glassFill.copy(alpha = 0.04f) else Ridge.glassFill
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(chipBg)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Text(
            text = chipTitle,
            style = RidgeType.bodySm.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
            color = if (set.isWarmup) Ridge.inkMuted else Ridge.ink,
        )
        if (subLabel.isNotEmpty()) {
            Text(
                text = subLabel,
                style = RidgeType.eyebrow.copy(fontSize = 10.sp),
                color = subColor,
            )
        }
    }
}

@Composable
internal fun SessionMuscleMapSheetContent(
    state: StrengthWorkoutDetailState,
    bodySex: BodySex,
    onOpenFullMuscleMap: () -> Unit,
    onClose: () -> Unit,
) {
    val directMap = remember(state.muscles) { state.muscles.associate { it.muscle to it.directSets } }
    val indirectMap = remember(state.muscles) { state.muscles.associate { it.muscle to it.indirectSets } }
    val maxDirect = remember(state.muscles) { (state.muscles.maxOfOrNull { it.directSets } ?: 1).coerceAtLeast(1) }

    val colorOverride: (LiftMuscle) -> Color? = remember(directMap, indirectMap, maxDirect) {
        { muscle ->
            val direct = directMap[muscle] ?: 0
            val indirect = indirectMap[muscle] ?: 0
            when {
                direct > 0 -> Ridge.effort.copy(alpha = (0.5f + 0.5f * direct.toFloat() / maxDirect.toFloat()).coerceIn(0.5f, 1f))
                indirect > 0 -> Ridge.effort.copy(alpha = 0.30f)
                else -> MuscleBandColors.silhouetteFill
            }
        }
    }

    val topNames = state.muscles.filter { it.directSets > 0 }.take(3).map { it.displayName.lowercase(Locale.getDefault()) }
    val subtitle = buildString {
        append(state.sessionRelativeDate)
        if (topNames.isNotEmpty()) {
            append(" · Mostly ")
            append(
                when (topNames.size) {
                    1 -> topNames[0]
                    2 -> "${topNames[0]} and ${topNames[1]}"
                    else -> "${topNames[0]}, ${topNames[1]} and ${topNames[2]}"
                },
            )
            append(".")
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RidgeEyebrow(stringResource(R.string.rs12d_from_this_session))
                Text(stringResource(R.string.rs12d_muscle_map_title), style = RidgeType.titleLg, color = Ridge.ink)
                Text(subtitle, style = RidgeType.bodySm, color = Ridge.inkMuted)
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.rs12d_done), tint = Ridge.ink)
            }
        }

        StrengthCard {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    RidgeEyebrow(stringResource(R.string.rs12d_muscle_map_front))
                    Spacer(Modifier.height(6.dp))
                    MuscleFigure(
                        sex = bodySex,
                        side = BodySide.FRONT,
                        statuses = state.muscleSnapshot.muscles,
                        onSelectMuscle = {},
                        colorOverride = colorOverride,
                        modifier = Modifier.width(140.dp).height(260.dp),
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    RidgeEyebrow(stringResource(R.string.rs12d_muscle_map_back))
                    Spacer(Modifier.height(6.dp))
                    MuscleFigure(
                        sex = bodySex,
                        side = BodySide.BACK,
                        statuses = state.muscleSnapshot.muscles,
                        onSelectMuscle = {},
                        colorOverride = colorOverride,
                        modifier = Modifier.width(140.dp).height(260.dp),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
            ) {
                MuscleLegendChip(Ridge.effort, stringResource(R.string.rs12d_muscle_map_main))
                MuscleLegendChip(Ridge.effort.copy(alpha = 0.30f), stringResource(R.string.rs12d_muscle_map_assisting))
                MuscleLegendChip(MuscleBandColors.silhouetteFill, stringResource(R.string.rs12d_muscle_map_not_worked), bordered = true)
            }
        }

        StrengthCard(spacing = 0.dp) {
            state.muscles.forEachIndexed { idx, row ->
                if (idx > 0) HorizontalDivider(color = Ridge.glassStroke)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (row.directSets > 0) Ridge.effort else Ridge.effort.copy(alpha = 0.30f)),
                    )
                    Text(
                        row.displayName,
                        style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                        color = Ridge.ink,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        if (row.directSets > 0) formatMuscleSetLabel(row) else stringResource(R.string.rs12d_muscle_map_assisting),
                        style = RidgeType.bodySm,
                        color = Ridge.inkMuted,
                    )
                }
            }
        }

        Text(
            text = stringResource(R.string.rs12d_muscle_map_footnote),
            style = RidgeType.bodySm.copy(fontSize = 12.sp),
            color = Ridge.inkSubtle,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RidgeButton(
                text = stringResource(R.string.rs12d_full_muscle_map),
                onClick = onOpenFullMuscleMap,
                kind = RidgeButtonKind.Secondary,
                // The longer label gets the wider button, or it loses its last word.
                modifier = Modifier.weight(1.7f),
            )
            RidgeButton(
                text = stringResource(R.string.rs12d_done),
                onClick = onClose,
                kind = RidgeButtonKind.Primary,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MuscleLegendChip(color: Color, label: String, bordered: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color)
                .then(if (bordered) Modifier.border(1.dp, Ridge.glassStroke, RoundedCornerShape(3.dp)) else Modifier),
        )
        Text(label, style = RidgeType.bodySm.copy(fontSize = 11.sp), color = Ridge.inkMuted)
    }
}

@Composable
private fun CompactActionPill(
    text: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (primary) Ridge.brand else Ridge.glassFill
    val border = if (primary) Ridge.brand else Ridge.glassStroke
    val ink = if (primary) Ridge.bg000 else Ridge.ink
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(999.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text.uppercase(Locale.getDefault()),
            style = RidgeType.label.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun buildHeroLead(state: StrengthWorkoutDetailState): String = buildString {
    state.durationMinutes?.let { append("$it minutes. ") }
    when {
        state.comparisonRows.isNotEmpty() && state.comparisonWeightUpCount > 0 ->
            append("Weight went up on ${state.comparisonWeightUpCount} of ${state.comparisonRows.size} lifts since last time.")
        state.comparisonRows.isNotEmpty() && state.comparisonRepsUpCount > 0 ->
            append("Reps went up on ${state.comparisonRepsUpCount} of ${state.comparisonRows.size} lifts since last time.")
        state.comparisonRows.isNotEmpty() ->
            append("No lift got heavier than last time.")
        else ->
            append("${state.exercises.size} exercises · ${state.workingSetCount} working sets.")
    }
}

private fun buildComparisonSubtitle(state: StrengthWorkoutDetailState): String = buildString {
    when {
        state.comparisonWeightUpCount > 0 ->
            append("Weight went up on ${state.comparisonWeightUpCount} of ${state.comparisonRows.size} lifts")
        else ->
            append("No lift got heavier")
    }
    if (state.comparisonRepsUpCount > 0) {
        append(", reps went up on ${state.comparisonRepsUpCount}")
    }
    append(".")
}

private fun formatMuscleSetLabel(row: StrengthMuscleRow): String = when {
    row.directSets > 0 && row.indirectSets > 0 ->
        "${row.directSets} ${if (row.directSets == 1) "set" else "sets"} + assist"
    row.directSets > 0 ->
        "${row.directSets} ${if (row.directSets == 1) "set" else "sets"}"
    else -> "assists"
}

private fun formatCompactSet(weightKg: Double?, reps: Int?): String {
    val w = if (weightKg == null || weightKg <= 0.0) "BW" else formatKg(weightKg)
    return "$w × ${reps ?: "—"}"
}

private fun formatComparisonDelta(row: StrengthComparisonRow, sameLabel: String): Pair<String, Color> {
    val dk = row.deltaKg
    if (dk != null) {
        val sign = if (dk > 0) "+" else "−"
        val color = if (dk > 0) Ridge.brand else Ridge.dataHeart
        return "$sign${formatKg(abs(dk))} kg" to color
    }
    val dr = row.deltaReps ?: 0
    if (dr != 0) {
        val sign = if (dr > 0) "+" else "−"
        val absR = abs(dr)
        val unit = if (absR == 1) "rep" else "reps"
        val color = if (dr > 0) Ridge.brand else Ridge.dataHeart
        return "$sign$absR $unit" to color
    }
    return sameLabel to Ridge.inkSubtle
}

private fun formatKg(value: Double): String {
    val rounded = (value * 10.0).roundToInt() / 10.0
    return if (rounded == rounded.toLong().toDouble()) {
        rounded.toLong().toString()
    } else {
        String.format(Locale.US, "%.1f", rounded)
    }
}

private fun formatOneDecimal(value: Double): String {
    val rounded = (value * 10.0).roundToInt() / 10.0
    return if (rounded == rounded.toLong().toDouble()) {
        rounded.toLong().toString()
    } else {
        String.format(Locale.US, "%.1f", rounded)
    }
}

private fun groupedNumber(value: Double): String =
    NumberFormat.getIntegerInstance(Locale.US).format(value.roundToInt())
