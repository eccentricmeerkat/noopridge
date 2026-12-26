package com.noop.ingest

import android.content.Context
import android.net.Uri
import com.noop.data.ImportSummary
import com.noop.data.LiftSessionRow
import com.noop.data.LiftSetEntity
import com.noop.data.WhoopRepository
import com.noop.data.WorkoutRow
import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Imports strength-training history from a lifting tracker into the local Room store, as one
 * "Strength Training" [WorkoutRow] per workout (source "lifting").
 *
 * Kotlin mirror of the macOS/iOS source of truth
 *   Packages/StrandImport/Sources/StrandImport/LiftingImporter.swift
 * so the same formats, the same volume-load arithmetic and the same honest labelling apply on
 * every platform:
 *
 *   • Hevy CSV export        — one row per set; grouped into a session by (title + start_time).
 *   • Hevy Web API response  — `GET /v1/workouts`, already grouped into `workouts[]
 *                              .exercises[].sets[]`. Parsing only ([parseHevyAPI]); no client yet.
 *   • Liftosaur JSON export  — a `history` array of records with `startTime`/`endTime` (ms) and
 *                              nested `entries[].sets[]`.
 *
 * The headline figure is a TRANSPARENT volume load — Σ(weight × reps) across the working sets —
 * surfaced as a training-VOLUME estimate, never a measured cardiovascular strain: the rows carry no
 * `strain`, so imported lifting never feeds the HR-based Effort score. Weights normalise to
 * kilograms (Hevy `weight_kg` is kg; lb columns and Liftosaur's `lb` unit convert). Tolerant
 * throughout: a malformed set / record is skipped and counted, never fatal. Parsing is pure
 * ([parseHevy] / [parseHevyAPI] / [parseLiftosaur]) so it is JVM unit-testable (LiftingImporterTest).
 */
object LiftingImporter {

    /** Room deviceId / workout source for everything this importer writes — identical to the Swift lane. */
    const val SOURCE_ID = "lifting"

    /** Sport name every imported lifting session is filed under (maps to the dumbbell icon). */
    const val SPORT = "Strength Training"

    private const val SOURCE_LABEL = "Lifting"

    /** Pounds → kilograms (exact avoirdupois definition). */
    internal const val LB_TO_KG = 0.45359237

    /** Input ceiling — a lifting export is small; 64 MB is already generous. */
    private const val MAX_BYTES = 64L shl 20

    enum class Format { HEVY_CSV, LIFTOSAUR_JSON }

    // MARK: - One parsed session (mirrors Swift LiftingSession)

    data class Session(
        val startTs: Long,        // unix seconds, UTC
        val endTs: Long,          // unix seconds, UTC (== startTs when no end)
        val volumeLoadKg: Double, // Σ(weight_kg × reps) over counted sets
        val setCount: Int,
        val exerciseCount: Int,
        val totalReps: Int,
        val topSetKg: Double?,
        val title: String?,
        /** RS-11: every set in the order logged, warm-ups included and flagged, so the muscle map can credit them. */
        val sets: List<SetRow> = emptyList(),
        /** RS-12d: session-level note (Hevy `description`, or Liftosaur `Program · Day Name`). */
        val note: String? = null,
        /** RS-12d: session-level RPE if explicitly sent by the source (null unless provided). */
        val sessionRpe: Double? = null,
    ) {
        /** Duration in seconds, or null when start == end. */
        val durationS: Double? get() = (endTs - startTs).takeIf { it > 0 }?.toDouble()

        /**
         * The honest one-line note stored on the workout row, e.g.
         * "Strength · volume load 12,400 kg · 18 sets · 5 exercises". Explicitly a training-VOLUME
         * estimate, not a strain — the row carries no `strain`, so it never feeds Effort.
         */
        fun volumeLoadNote(): String {
            val parts = ArrayList<String>(3)
            if (volumeLoadKg > 0) parts.add("volume load ${groupedKg(volumeLoadKg)} kg")
            parts.add("$setCount set${if (setCount == 1) "" else "s"}")
            if (exerciseCount > 0) parts.add("$exerciseCount exercise${if (exerciseCount == 1) "" else "s"}")
            val body = "Strength · " + parts.joinToString(" · ")
            return if (!title.isNullOrEmpty()) "$title: $body" else body
        }
    }

    /** One logged set, as the file or API gave it. */
    data class SetRow(
        val exercise: String,
        val weightKg: Double?,
        val reps: Int?,
        val isWarmup: Boolean,
        /** Muscles the export itself named (Liftosaur's CSV does), as LiftMuscle tokens; they win over the name table. */
        val primaryMuscle: String? = null,
        val secondaryMuscles: List<String> = emptyList(),
        /** RS-12d: per-set RPE (1–10) where provided. */
        val rpe: Double? = null,
        /** RS-12d: per-exercise or per-set note where provided. */
        val note: String? = null,
        /** RS-12d: normalized set type (`normal`, `warmup`, `drop`, `failure`, `amrap`). */
        val setType: String? = null,
        /** RS-12d: superset group id from source (e.g. Hevy `superset_id`). */
        val supersetId: String? = null,
        /** RS-12d: planned/target reps (e.g. Liftosaur `Required Reps`). */
        val targetReps: Int? = null,
        /** RS-12d: planned/target weight in kg (e.g. Liftosaur `Required Weight Value`). */
        val targetWeightKg: Double? = null,
        /** RS-12d: equipment parsed from source exercise name (e.g. `Machine`, `Barbell`). */
        val equipment: String? = null,
    )

    /** Normalize source set type strings to canonical tokens (`normal`, `warmup`, `drop`, `failure`, `amrap`). */
    internal fun normalizeSetType(raw: String?, isWarmup: Boolean = false, isAmrap: Boolean = false): String {
        val t = raw?.trim()?.lowercase().orEmpty()
        return when {
            isWarmup || t == "warmup" || t == "warm_up" || t == "warm-up" -> "warmup"
            isAmrap || t == "amrap" -> "amrap"
            t == "drop" || t == "dropset" || t == "drop_set" || t == "drop-set" -> "drop"
            t == "failure" -> "failure"
            else -> "normal"
        }
    }

    private val PAREN_EQUIPMENT_REGEX = Regex("""^(.+?)\s*\(([^()]+)\)\s*$""")

    /**
     * Extract equipment from exercise names formatted as `"Hack Squat (Machine)"` (Hevy) or
     * `"Bench Press, Barbell"` / `"Leg Press, Leverage Machine"` (Liftosaur).
     */
    internal fun extractEquipment(exerciseName: String): String? {
        val trimmed = exerciseName.trim()
        if (trimmed.isEmpty()) return null
        PAREN_EQUIPMENT_REGEX.matchEntire(trimmed)?.let { m ->
            val eq = m.groupValues[2].trim()
            if (eq.isNotEmpty()) return eq
        }
        val commaIdx = trimmed.lastIndexOf(", ")
        if (commaIdx > 0 && commaIdx + 2 < trimmed.length) {
            val eq = trimmed.substring(commaIdx + 2).trim()
            if (eq.isNotEmpty()) return eq
        }
        return null
    }

    data class Result(
        val sessions: List<Session>,
        val skipped: Int,
        val firstDay: String?,
        val lastDay: String?,
    )

    // MARK: - Public entry point (UI calls this)

    /**
     * Read the SAF [uri], auto-detect Hevy CSV vs Liftosaur JSON, parse it, upsert one workout per
     * session under [deviceId] (defaults to "lifting"), and return an [ImportSummary].
     */
    suspend fun importExport(
        context: Context,
        uri: Uri,
        repo: WhoopRepository,
        deviceId: String = SOURCE_ID,
    ): ImportSummary {
        val bytes: ByteArray = try {
            context.contentResolver.openInputStream(uri)?.use { it.readCapped(MAX_BYTES) }
                ?: return ImportSummary.failure(SOURCE_LABEL, "Could not open the selected file.")
        } catch (e: Exception) {
            return ImportSummary.failure(SOURCE_LABEL, "Could not read the file: ${e.message ?: "unknown error"}")
        }

        val result = parse(bytes)
        if (result.sessions.isEmpty()) {
            return ImportSummary.failure(
                SOURCE_LABEL,
                "No workouts found - point at a Hevy CSV export or a Liftosaur JSON export.",
            )
        }

        val rows = result.sessions.map { s ->
            WorkoutRow(
                deviceId = deviceId,
                startTs = s.startTs,
                endTs = s.endTs,
                sport = SPORT,
                source = SOURCE_ID,
                durationS = s.durationS,
                energyKcal = null,
                avgHr = null,
                maxHr = null,
                strain = null,             // never a fabricated cardiovascular strain
                distanceM = null,
                zonesJSON = null,
                notes = s.volumeLoadNote(),
            )
        }

        repo.upsertDevice(deviceId, name = "Lifting log")
        repo.upsertWorkouts(rows)
        // RS-11: the sets too, with the muscles each exercise works, so Workouts' muscle groups and the muscle map count them.
        val (liftSessions, liftSets) = liftLog(result.sessions, deviceId)
        if (liftSessions.isNotEmpty()) repo.replaceLiftLog(liftSessions, liftSets)

        val totalVolume = result.sessions.sumOf { it.volumeLoadKg }
        return ImportSummary(
            source = SOURCE_LABEL,
            counts = linkedMapOf("workouts" to rows.size),
            firstDay = result.firstDay,
            lastDay = result.lastDay,
            message = buildString {
                append("Imported ${rows.size} workout")
                if (rows.size != 1) append("s")
                if (totalVolume > 0) append(" (${groupedKg(totalVolume)} kg total volume)")
                if (result.firstDay != null && result.lastDay != null && result.firstDay != result.lastDay) {
                    append(" from ${result.firstDay} to ${result.lastDay}")
                }
                if (result.skipped > 0) append(", ${result.skipped} skipped")
                append(".")
            },
        )
    }

    /**
     * RS-11: the lift-log rows for parsed [sessions]. Muscles come from the exercise name through
     * [com.noop.analytics.SportMuscleCatalog] (a name it does not know is stored with no muscle, never a guess). Ids come from the
     * session start and the set's position, so a second import of the same file replaces the first.
     */
    internal fun liftLog(sessions: List<Session>, deviceId: String): Pair<List<LiftSessionRow>, List<LiftSetEntity>> {
        val outSessions = ArrayList<LiftSessionRow>()
        val outSets = ArrayList<LiftSetEntity>()
        for (s in sessions) {
            if (s.sets.isEmpty()) continue
            val sid = "$deviceId-${s.startTs}"
            outSessions.add(
                LiftSessionRow(
                    id = sid, deviceId = deviceId, startTs = s.startTs, endTs = s.endTs.takeIf { it > s.startTs },
                    sport = SPORT, programName = s.title, sessionRpe = s.sessionRpe, note = s.note,
                ),
            )
            val perExercise = HashMap<String, Int>()
            s.sets.forEachIndexed { i, set ->
                val named = set.primaryMuscle?.let { com.noop.data.LiftMuscle.fromRaw(it) }
                val m = if (named != null) {
                    com.noop.analytics.SportMuscleCatalog.ExerciseMuscleMapping(
                        named, set.secondaryMuscles.mapNotNull { com.noop.data.LiftMuscle.fromRaw(it) },
                    )
                } else com.noop.analytics.SportMuscleCatalog.exerciseMuscles(set.exercise)
                val idx = (perExercise[set.exercise] ?: 0)
                perExercise[set.exercise] = idx + 1
                outSets.add(
                    LiftSetEntity(
                        id = "$sid-$i", deviceId = deviceId, sessionId = sid, ord = i, exercise = set.exercise,
                        primaryMuscle = m?.primary?.name,
                        secondaryMuscles = m?.let { com.noop.data.LiftMuscle.encodeList(it.secondary, it.primary) },
                        setIndex = idx, weightKg = set.weightKg, reps = set.reps, rpe = set.rpe,
                        isWarmup = set.isWarmup, note = set.note,
                        setType = set.setType ?: if (set.isWarmup) "warmup" else "normal",
                        supersetId = set.supersetId, targetReps = set.targetReps,
                        targetWeightKg = set.targetWeightKg,
                        equipment = set.equipment ?: extractEquipment(set.exercise),
                    ),
                )
            }
        }
        return outSessions to outSets
    }

    // MARK: - Detection + dispatch

    /**
     * Best-effort format sniff: a leading `{`/`[` (after whitespace / BOM) reads as JSON (Liftosaur);
     * otherwise it's a Hevy CSV.
     */
    internal fun detectFormat(data: ByteArray): Format {
        for (b in data.take(64)) {
            when (b.toInt() and 0xFF) {
                0x20, 0x09, 0x0A, 0x0D, 0xEF, 0xBB, 0xBF -> continue // whitespace / UTF-8 BOM
                '{'.code, '['.code -> return Format.LIFTOSAUR_JSON
                else -> return Format.HEVY_CSV
            }
        }
        return Format.HEVY_CSV
    }

    /**
     * Parse raw bytes, auto-detecting the format.
     *
     * [zone] interprets Hevy's zoneless local wall-clock timestamps (#649); defaults to the device
     * timezone. Liftosaur stamps are absolute epoch ms and ignore it.
     */
    internal fun parse(data: ByteArray, zone: ZoneId = ZoneId.systemDefault()): Result =
        when (detectFormat(data)) {
            Format.HEVY_CSV -> CsvTable.fromData(data).let { t ->
                if (isLiftosaurCsv(t)) parseLiftosaurCsv(t) else parseHevy(t, zone)
            }
            Format.LIFTOSAUR_JSON ->
                parseLiftosaur(Bom.stripString(String(Bom.stripUtf8(data), Charsets.UTF_8)))
        }

    // MARK: - Liftosaur CSV

    /** Liftosaur's CSV export: one row per set, with "Workout DateTime", "Exercise" and "Completed Reps" columns. */
    internal fun isLiftosaurCsv(table: CsvTable): Boolean =
        table.rows.firstOrNull()?.cell("Workout DateTime", "workout_datetime", "workout datetime") != null

    /** A Liftosaur muscle name ("Upper Back", "Quadriceps", "Hip Flexors") as a LiftMuscle token, or null when it has no match. */
    internal fun liftosaurMuscle(name: String): String? = when (name.trim().lowercase()) {
        "chest", "pectorals" -> "chest"
        "shoulders", "deltoids", "front delts" -> "frontDelts"
        "side delts" -> "sideDelts"
        "rear delts" -> "rearDelts"
        "triceps" -> "triceps"
        "biceps" -> "biceps"
        "forearms" -> "forearms"
        "lats" -> "lats"
        "upper back", "back" -> "upperBack"
        "traps", "trapezius" -> "traps"
        "lower back" -> "lowerBack"
        "abs", "abdominals" -> "abs"
        "obliques" -> "obliques"
        "quadriceps", "quads" -> "quads"
        "hamstrings" -> "hamstrings"
        "glutes" -> "glutes"
        "calves" -> "calves"
        "adductors" -> "adductors"
        "abductors" -> "abductors"
        "neck" -> "neck"
        else -> null // "Hip Flexors" and others have no token in this build: left out, never guessed
    }

    internal fun parseLiftosaurCsv(table: CsvTable, zone: ZoneId = ZoneId.systemDefault()): Result {
        val order = ArrayList<String>()
        val byKey = LinkedHashMap<String, HevyAcc>()
        var skipped = 0
        for (row in table.rows) {
            val startRaw = row.cell("Workout DateTime", "workout_datetime", "workout datetime")
            val start = startRaw?.let { parseEpochSeconds(it, zone) }
            if (startRaw == null || start == null) { skipped++; continue }
            val exercise = row.cell("Exercise", "exercise") ?: ""
            val warm = row.cell("Is Warmup Set?", "is_warmup_set")?.let { it == "1" || it.equals("true", true) } ?: false
            val amrap = row.cell("Is AMRAP?", "is_amrap")?.let { it == "1" || it.equals("true", true) } ?: false
            val reps = boundedReps(row.double("Completed Reps", "completed_reps"))
            if (reps == null || reps <= 0) continue // a planned set that was not done
            val unit = row.cell("Completed Weight Unit", "completed_weight_unit")?.lowercase()
            val w = row.double("Completed Weight Value", "completed_weight_value")?.takeIf { it.isFinite() }
                ?.let { if (unit == "lb" || unit == "lbs") it * LB_TO_KG else it }
            val reqUnit = row.cell("Required Weight Unit", "required_weight_unit")?.lowercase() ?: unit
            val targetWeightKg = row.double("Required Weight Value", "required_weight_value")?.takeIf { it.isFinite() && it > 0.0 }
                ?.let { if (reqUnit == "lb" || reqUnit == "lbs") it * LB_TO_KG else it }
            val targetReps = boundedReps(row.double("Required Reps", "required_reps"))?.takeIf { it > 0 }
            val rpe = row.double("Completed RPE", "completed_rpe")?.takeIf { it.isFinite() && it in 1.0..10.0 }
            val targets = (row.cell("Target Muscles", "target_muscles") ?: "").split(",").mapNotNull { liftosaurMuscle(it) }
            val synergists = (row.cell("Synergist Muscles", "synergist_muscles") ?: "").split(",").mapNotNull { liftosaurMuscle(it) }
            val program = row.cell("Program", "program")?.trim()?.ifEmpty { null }
            val dayName = row.cell("Day Name", "day_name")?.trim()?.ifEmpty { null }
            val title = dayName ?: program
            val sessionNote = if (program != null && dayName != null && !program.equals(dayName, ignoreCase = true)) {
                "$program · $dayName"
            } else null
            val key = "${title ?: ""}|$startRaw"
            val acc = byKey.getOrPut(key) { order.add(key); HevyAcc(start, title, zone) }
            if (acc.note == null && sessionNote != null) acc.note = sessionNote
            val setType = normalizeSetType(null, isWarmup = warm, isAmrap = amrap)
            acc.add(
                exercise = exercise,
                setType = setType,
                weightKg = w,
                reps = reps,
                rpe = rpe,
                targetReps = targetReps,
                targetWeightKg = targetWeightKg,
                equipment = extractEquipment(exercise),
            )
            if (exercise.isNotEmpty() && acc.setRows.isNotEmpty()) {
                acc.setRows[acc.setRows.lastIndex] = acc.setRows.last().copy(
                    primaryMuscle = targets.firstOrNull(),
                    secondaryMuscles = targets.drop(1) + synergists,
                )
            }
        }
        return finishHevy(order.mapNotNull { byKey[it] }, skipped)
    }

    // MARK: - Hevy CSV

    /**
     * Parse a Hevy CSV (one row per set) into one session per workout.
     *
     * Hevy writes zoneless **local wall-clock** timestamps (e.g. "12 Jun 2026, 18:30"), so a session
     * logged at 18:30 must land at 18:30 in [zone], not 18:30 UTC (#649). The export carries no
     * offset, so the device timezone is the honest interpretation; defaults to [ZoneId.systemDefault]
     * and is injectable for deterministic tests.
     */
    internal fun parseHevy(table: CsvTable, zone: ZoneId = ZoneId.systemDefault()): Result {
        // Grouped by (title, start_time); the start_time string alone is a stable key, title
        // disambiguates the rare same-second back-to-back log.
        val order = ArrayList<String>()
        val byKey = LinkedHashMap<String, HevyAcc>()
        var skipped = 0

        for (row in table.rows) {
            val startRaw = row.cell("start_time", "start", "date")
            val start = startRaw?.let { parseEpochSeconds(it, zone) }
            if (startRaw == null || start == null) { skipped++; continue }

            val title = row.cell("title", "workout_name", "name")
            val description = row.cell("description", "workout_notes", "session_notes")?.trim()?.ifEmpty { null }
            val exercise = row.cell("exercise_title", "exercise_name", "exercise") ?: ""
            val setType = normalizeSetType(row.cell("set_type", "type"))
            val supersetId = row.cell("superset_id")?.trim()?.ifEmpty { null }
            val exerciseNote = row.cell("exercise_notes", "notes")?.trim()?.ifEmpty { null }
            val rpe = row.double("rpe")?.takeIf { it.isFinite() && it in 1.0..10.0 }

            val weightKg: Double? = (row.double("weight_kg", "weight", "weight_kgs")
                ?: row.double("weight_lb", "weight_lbs", "weight_lbf")?.let { it * LB_TO_KG })
                ?.takeIf { it.isFinite() }
            // Crafted-import guard (parity with Swift): Kotlin's Double.toInt() SATURATES a
            // non-finite/out-of-range value (NaN→0, +inf→MAX) and would store garbage rather than
            // crash; bound reps to a sane finite range and drop-and-skip otherwise so both platforms
            // reject the same hostile CSV (e.g. reps "1e9999" → +inf).
            val reps = boundedReps(row.double("reps", "rep_count"))

            val key = "${title ?: ""}|$startRaw"
            val acc = byKey.getOrPut(key) { order.add(key); HevyAcc(start, title, zone) }
            row.cell("end_time", "end")?.let { acc.endRaw = it }
            if (acc.note == null && description != null) acc.note = description
            acc.add(
                exercise = exercise,
                setType = setType,
                weightKg = weightKg,
                reps = reps,
                rpe = rpe,
                note = exerciseNote,
                supersetId = supersetId,
                equipment = extractEquipment(exercise),
            )
        }

        return finishHevy(order.mapNotNull { byKey[it] }, skipped)
    }

    /**
     * Parse a Hevy Web API `GET /v1/workouts` response body into one session per workout.
     *
     * The envelope is verified against Hevy's published OpenAPI spec: `{ page, page_count,
     * workouts[] }`, a workout carrying `start_time` / `end_time` / `title` and
     * `exercises[].sets[]` with `type`, `weight_kg` and `reps`. A bare array is also accepted so a
     * caller that has already unwrapped a page can hand the list straight over.
     *
     * Folds through the same [HevyAcc] as the CSV lane, so the two cannot disagree about what counts
     * as work. `type` is one of `normal`, `warmup`, `dropset` and `failure`; only `warmup` is
     * excluded, because a dropset and a set taken to failure are work and dropping them would
     * under-report a hard session.
     *
     * Kotlin mirror of `LiftingImporter.parseHevyAPI` in the Swift source of truth. Pure, so it is
     * JVM-testable without a network client — which is deliberate: there is no client yet, and the
     * transport question (where an API key lives in an offline-first app) is unanswered.
     */
    internal fun parseHevyAPI(data: ByteArray, zone: ZoneId = ZoneId.systemDefault()): Result {
        val text = Bom.stripString(String(Bom.stripUtf8(data), Charsets.UTF_8)).trim()
        val workouts: JSONArray = (
            if (text.startsWith("[")) runCatching { JSONArray(text) }.getOrNull()
            else runCatching { JSONObject(text) }.getOrNull()?.optJSONArray("workouts")
            ) ?: return Result(emptyList(), 0, null, null)

        val accs = ArrayList<HevyAcc>(workouts.length())
        var skipped = 0
        for (i in 0 until workouts.length()) {
            val acc = workouts.optJSONObject(i)?.let { hevyAccumulator(it, zone) }
            if (acc == null) { skipped++; continue }
            accs.add(acc)
        }
        return finishHevy(accs, skipped)
    }

    /**
     * Fold ONE workout object from the Hevy API into an accumulator, or null when it carries no
     * usable start (no start means no window to attach a session to).
     *
     * Shared by [parseHevyAPI] and the workout-events lane, which receives the SAME workout shape
     * wrapped in an `updated` event. Factored out so an edit arriving over events cannot fold
     * differently from the same workout arriving over a page.
     */
    internal fun hevyAccumulator(w: JSONObject, zone: ZoneId): HevyAcc? {
        val start = w.optString("start_time").ifEmpty { null }?.let { parseEpochSeconds(it, zone) }
            ?: return null
        val acc = HevyAcc(start, w.optString("title").trim().ifEmpty { null }, zone)
        // Resolved through the same parseEpochSeconds the CSV lane uses, so the API and CSV paths
        // cannot disagree about an end time.
        acc.endRaw = w.optString("end_time").ifEmpty { null }
        acc.note = w.optString("description").trim().ifEmpty { null }
        acc.sessionRpe = jsonDouble(w.opt("rpe"))?.takeIf { it in 1.0..10.0 }

        val exercises = w.optJSONArray("exercises") ?: JSONArray()
        for (e in 0 until exercises.length()) {
            val ex = exercises.optJSONObject(e) ?: continue
            val exTitle = ex.optString("title")
            val exNote = ex.optString("notes").trim().ifEmpty { null }
            val supersetId = ex.opt("superset_id")?.takeIf { it != JSONObject.NULL }?.toString()?.trim()?.ifEmpty { null }
            val equipment = extractEquipment(exTitle)
            val sets = ex.optJSONArray("sets") ?: JSONArray()
            for (si in 0 until sets.length()) {
                val set = sets.optJSONObject(si) ?: continue
                acc.add(
                    exercise = exTitle,
                    setType = normalizeSetType(set.optString("type", "normal")),
                    weightKg = jsonDouble(set.opt("weight_kg")),
                    reps = boundedReps(jsonDouble(set.opt("reps"))),
                    rpe = jsonDouble(set.opt("rpe"))?.takeIf { it in 1.0..10.0 },
                    note = exNote,
                    supersetId = supersetId,
                    equipment = equipment,
                )
            }
        }
        return acc
    }

    /** Mutable per-session tally while folding Hevy set rows. */
    internal class HevyAcc(val start: Long, val title: String?, val zone: ZoneId) {
        var endRaw: String? = null
        var note: String? = null
        var sessionRpe: Double? = null
        var volume = 0.0
        var sets = 0
        var reps = 0
        var top: Double? = null
        val exercises = HashSet<String>()
        val setRows = ArrayList<SetRow>()

        /**
         * Count a set. Warm-up sets are excluded from the working-volume figure (Hevy marks them
         * `set_type = "warmup"`); a completed bodyweight/duration set still counts toward set/rep
         * context but adds no volume.
         */
        fun add(
            exercise: String,
            setType: String,
            weightKg: Double?,
            reps: Int?,
            rpe: Double? = null,
            note: String? = null,
            supersetId: String? = null,
            targetReps: Int? = null,
            targetWeightKg: Double? = null,
            equipment: String? = null,
        ) {
            if (exercise.isNotEmpty()) exercises.add(exercise.lowercase())
            val normType = normalizeSetType(setType)
            val warm = normType == "warmup"
            if (exercise.isNotEmpty()) {
                setRows.add(
                    SetRow(
                        exercise = exercise,
                        weightKg = weightKg,
                        reps = reps,
                        isWarmup = warm,
                        rpe = rpe,
                        note = note,
                        setType = normType,
                        supersetId = supersetId,
                        targetReps = targetReps,
                        targetWeightKg = targetWeightKg,
                        equipment = equipment,
                    ),
                )
            }
            if (warm) return
            sets++
            if (reps != null && reps > 0) this.reps += reps
            if (weightKg != null && weightKg > 0) {
                top = maxOf(top ?: 0.0, weightKg)
                if (reps != null && reps > 0) volume += weightKg * reps
            }
        }

        fun toSession(): Session? {
            if (sets == 0) return null
            val end = endRaw?.let { parseEpochSeconds(it, zone) } ?: start
            return Session(
                startTs = start,
                endTs = if (end >= start) end else start,
                volumeLoadKg = volume,
                setCount = sets,
                exerciseCount = exercises.size,
                totalReps = reps,
                topSetKg = top,
                title = title,
                sets = setRows.toList(),
                note = note,
                sessionRpe = sessionRpe,
            )
        }
    }

    // MARK: - Liftosaur JSON

    /** Parse a Liftosaur JSON export into one session per history record. */
    internal fun parseLiftosaur(text: String): Result {
        val history: JSONArray = locateHistory(text) ?: return Result(emptyList(), 0, null, null)
        val sessions = ArrayList<Session>(history.length())
        var skipped = 0
        for (i in 0 until history.length()) {
            val record = history.optJSONObject(i)
            if (record == null) { skipped++; continue }
            val s = liftosaurSession(record)
            if (s != null) sessions.add(s) else skipped++
        }
        return finish(sessions, skipped)
    }

    /** Dig the `history` array out of a Liftosaur export, tolerating a couple of wrapper shapes. */
    private fun locateHistory(text: String): JSONArray? {
        val trimmed = text.trim()
        if (trimmed.startsWith("[")) return runCatching { JSONArray(trimmed) }.getOrNull()
        val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return null
        obj.optJSONArray("history")?.let { return it }
        obj.optJSONArray("progress")?.let { return it } // Liftosaur's current export names the logged workouts "progress"
        obj.optJSONObject("storage")?.optJSONArray("history")?.let { return it }
        return null
    }

    private fun liftosaurSession(record: JSONObject): Session? {
        val start = liftosaurDate(record.opt("startTime") ?: record.opt("date") ?: record.opt("ts"))
            ?: return null
        val end = liftosaurDate(record.opt("endTime")) ?: start

        var volume = 0.0
        var sets = 0
        var reps = 0
        var top: Double? = null
        var exercises = 0
        val setRows = ArrayList<SetRow>()

        val entries = record.optJSONArray("entries") ?: JSONArray()
        for (e in 0 until entries.length()) {
            val entry = entries.optJSONObject(e) ?: continue
            exercises++
            val entryUnit = entry.optString("unit", "").lowercase().ifEmpty { null }
            val exName = liftosaurExerciseName(entry)
            val entryNote = entry.optString("note", "").trim().ifEmpty { null }
            val equipment = extractEquipment(exName)
            // The current export keeps warm-ups apart in "warmupSets"; older ones only have "sets".
            for ((listName, warm) in listOf("warmupSets" to true, "sets" to false)) {
                val setList = entry.optJSONArray(listName) ?: continue
                for (s in 0 until setList.length()) {
                    val set = setList.optJSONObject(s) ?: continue
                    // A logged set has completed reps; templates with only planned `reps` are skipped.
                    val r = if (set.has("completedReps")) liftosaurInt(set.opt("completedReps")) else null
                    if (r == null || r <= 0) continue
                    val w = liftosaurWeightKg(set, entryUnit)
                    val targetR = if (set.has("reps")) liftosaurInt(set.opt("reps"))?.takeIf { it > 0 } else null
                    val targetW = if (set.has("completedWeight") && set.has("weight")) {
                        liftosaurRawWeightKg(set.opt("weight"), entryUnit)
                    } else null
                    val rpe = (jsonDouble(set.opt("completedRPE")) ?: jsonDouble(set.opt("rpe")))
                        ?.takeIf { it in 1.0..10.0 }
                    val amrap = set.optBoolean("isAmrap", false)
                    val setType = normalizeSetType(null, isWarmup = warm, isAmrap = amrap)
                    if (exName.isNotEmpty()) {
                        setRows.add(
                            SetRow(
                                exercise = exName,
                                weightKg = w,
                                reps = r,
                                isWarmup = warm,
                                rpe = rpe,
                                note = entryNote,
                                setType = setType,
                                targetReps = targetR,
                                targetWeightKg = targetW,
                                equipment = equipment,
                            ),
                        )
                    }
                    if (warm) continue
                    sets++
                    reps += r
                    if (w != null && w > 0) {
                        top = maxOf(top ?: 0.0, w)
                        volume += w * r
                    }
                }
            }
        }

        if (sets == 0) return null
        val programName = record.optString("programName", "").trim().ifEmpty { null }
        val dayName = record.optString("dayName", "").trim().ifEmpty { null }
        val sessionNote = if (programName != null && dayName != null && !programName.equals(dayName, ignoreCase = true)) {
            "$programName · $dayName"
        } else null
        return Session(
            startTs = start,
            endTs = if (end >= start) end else start,
            volumeLoadKg = volume,
            setCount = sets,
            exerciseCount = exercises,
            totalReps = reps,
            topSetKg = top,
            title = programName ?: dayName,
            sets = setRows,
            note = sessionNote,
        )
    }

    /**
     * The exercise's name: an entry's own "name", else its id split on capitals plus the equipment
     * ("legPress" + "leverageMachine" -> "Leg Press, Leverage Machine"), the shape the muscle table matches on.
     */
    internal fun liftosaurExerciseName(entry: JSONObject): String {
        val ex = entry.optJSONObject("exercise") ?: return ""
        fun words(id: String) = id.replace(Regex("([a-z0-9])([A-Z])"), "$1 $2").replaceFirstChar { it.uppercase() }
        ex.optString("name", "").trim().takeIf { it.isNotEmpty() }?.let { return it }
        val base = words(ex.optString("id", "")).ifEmpty { return "" }
        val equipment = ex.optString("equipment", "").takeIf { it.isNotEmpty() && it != "bodyweight" }
        return if (equipment != null) "$base, ${words(equipment)}" else base
    }

    /**
     * Resolve a Liftosaur set's weight to kilograms. The weight may be a bare number or an object
     * `{ "value": 100, "unit": "lb" }`; `lb` converts, everything else (kg / blank) is taken as kg.
     */
    private fun liftosaurWeightKg(set: JSONObject, entryUnit: String?): Double? {
        val raw = when {
            set.has("completedWeight") -> set.opt("completedWeight") // what was lifted, not what was planned
            set.has("weight") -> set.opt("weight")
            else -> set.opt("weightValue")
        }
        return liftosaurRawWeightKg(raw, entryUnit)
    }

    private fun liftosaurRawWeightKg(raw: Any?, entryUnit: String?): Double? {
        if (raw is JSONObject) {
            val v = jsonDouble(raw.opt("value")) ?: return null
            val unit = raw.optString("unit", "").lowercase().ifEmpty { entryUnit }
            return if (unit == "lb" || unit == "lbs") v * LB_TO_KG else v
        }
        val v = jsonDouble(raw) ?: return null
        return if (entryUnit == "lb" || entryUnit == "lbs") v * LB_TO_KG else v
    }

    // MARK: - JSON scalar coercion

    /**
     * A JSON number arrives as a [Number] or a quoted string depending on the encoder. Accept both
     * and reject anything else, so a nulled weight stays absent rather than becoming zero volume.
     * Shared by the Liftosaur, Hevy CSV and Hevy API lanes.
     */
    internal fun jsonDouble(any: Any?): Double? = when (any) {
        is Number -> any.toDouble()
        is String -> any.toDoubleOrNull()
        else -> null
    }?.takeIf { it.isFinite() }   // reject NaN/inf (e.g. "1e9999") rather than carry garbage downstream

    private fun liftosaurInt(any: Any?): Int? = when (any) {
        is Number -> safeInt(any.toDouble())
        is String -> any.toIntOrNull() ?: any.toDoubleOrNull()?.let { safeInt(it) }
        else -> null
    }

    /**
     * Finite + Int-range checked Double→Int conversion (parity with Swift's `safeInt`). Kotlin's
     * `Double.toInt()` SATURATES non-finite/out-of-range values (NaN→0, +inf→Int.MAX_VALUE) and so
     * would silently store garbage from a crafted import; return null instead so the set is dropped
     * and skipped, agreeing with the Swift importer's drop-and-skip.
     */
    private fun safeInt(d: Double): Int? =
        if (d.isFinite() && d >= -9e18 && d <= 9e18) d.toInt() else null

    /**
     * Liftosaur timestamps are epoch milliseconds (number or numeric string); a plain ISO string is
     * tolerated as a fallback. A 13-digit value is ms, a 10-digit value is seconds.
     */
    private fun liftosaurDate(any: Any?): Long? {
        val ms = jsonDouble(any)
        if (ms != null && ms > 0) {
            return if (ms > 1_000_000_000_000.0) (ms / 1000).toLong() else ms.toLong()
        }
        // Rare ISO-string fallback: an embedded offset wins; a zoneless string falls back to the
        // device zone (Liftosaur's primary path is absolute epoch ms, so this is an edge case).
        if (any is String) return parseEpochSeconds(any, ZoneId.systemDefault())
        return null
    }

    // MARK: - Shared helpers

    private val HEVY_FORMATTERS: List<DateTimeFormatter> = listOf(
        // Hevy exports an English "d MMM yyyy, HH:mm" form (e.g. "12 Jun 2026, 18:30").
        DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("MM/dd/yyyy HH:mm:ss", Locale.ENGLISH),
    )

    /**
     * Parse a lifting date string into UTC epoch seconds, interpreting it in [zone].
     *
     * A timestamp carrying its own ISO-8601 offset ("…Z" / "…+01:00") is authoritative and ignores
     * [zone]. Everything else — Hevy's English "d MMM yyyy, HH:mm" and plain "yyyy-MM-dd HH:mm:ss"
     * forms — is **zoneless local wall-clock**, so it is resolved against [zone] (the device timezone),
     * not UTC (#649). `atZone` is DST-correct, unlike a fixed offset.
     */
    internal fun parseEpochSeconds(raw: String, zone: ZoneId): Long? {
        val t = raw.trim()
        if (t.isEmpty()) return null
        // ISO-8601 with an embedded offset wins and is NOT shifted by the device zone.
        WhoopTime.parseIsoWithOffsetEpochSeconds(t)?.let { return it }
        // Zoneless wall-clock → interpret in the device timezone.
        for (fmt in HEVY_FORMATTERS) {
            runCatching {
                return java.time.LocalDateTime.parse(t, fmt).atZone(zone).toEpochSecond()
            }
        }
        return null
    }

    /**
     * Bound a rep count before narrowing to Int. Kotlin's `Double.toInt()` SATURATES a non-finite or
     * out-of-range value (NaN to 0, +inf to MAX_VALUE) and would store garbage; Swift's `Int(_:)`
     * traps outright. Both Hevy lanes route through this so they cannot drift apart, and so a
     * `{"reps": 1e9999}` in a response body is skipped on both platforms.
     */
    private fun boundedReps(d: Double?): Int? =
        if (d != null && d.isFinite() && d >= 0 && d < 1e6) d.toInt() else null

    /**
     * Finish a Hevy parse from its accumulators. A workout whose sets all folded away (an all
     * warm-up session) yields no [Session] and counts as SKIPPED, matching the Swift lane, which is
     * why this takes accumulators rather than the sessions they produce.
     */
    private fun finishHevy(accs: List<HevyAcc>, skipped: Int): Result {
        val sessions = accs.mapNotNull { it.toSession() }
        return finish(sessions, skipped + (accs.size - sessions.size))
    }

    /** Build the result: sort sessions oldest-first and compute the day span. */
    private fun finish(sessions: List<Session>, skipped: Int): Result {
        val sorted = sessions.sortedBy { it.startTs }
        fun day(ts: Long): String =
            Instant.ofEpochSecond(ts).atOffset(ZoneOffset.UTC).toLocalDate().toString()
        return Result(
            sessions = sorted,
            skipped = skipped,
            firstDay = sorted.firstOrNull()?.let { day(it.startTs) },
            lastDay = sorted.lastOrNull()?.let { day(it.startTs) },
        )
    }

    /** Group an integer-kg figure with thousands separators (e.g. 12400 → "12,400"). */
    internal fun groupedKg(kg: Double): String =
        NumberFormat.getIntegerInstance(Locale.US).format(Math.round(kg))
}

// MARK: - Stream helper (file-private; the twin in NutritionCsvImporter.kt is not visible here)

