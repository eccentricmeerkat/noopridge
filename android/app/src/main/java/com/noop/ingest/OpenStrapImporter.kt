package com.noop.ingest

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.noop.data.DailyMetric
import com.noop.data.GravityRow
import com.noop.data.HrRow
import com.noop.data.ImportSummary
import com.noop.data.JournalEntry
import com.noop.data.MetricSeriesRow
import com.noop.data.RrRow
import com.noop.data.SleepSession
import com.noop.data.StreamBatch
import com.noop.data.WhoopRepository
import com.noop.data.WorkoutRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Imports an OpenStrap Edge backup, which is its SQLite database file.
 *
 * The history is added to the strap's own ("my-whoop") data so it shows on every screen. Nothing already on this phone
 * is replaced: a day only gains the fields it was missing, and a sleep or workout that overlaps one here is left out.
 * Importing the same file twice therefore changes nothing.
 *
 * Only the table layout of a real export is relied on; no OpenStrap code is used (it is AGPL-licensed). OpenStrap's
 * own readiness and strain are not Ridge's Charge and Effort, so they are taken as those only for days the file says
 * came from a WHOOP export. The others keep the readiness as a reference series.
 */
object OpenStrapImporter {

    /** Where the import records what it brought in, for the Your data page and for reference values. */
    const val SOURCE_ID = "openstrap-import"
    const val DAY_KEY = "openstrap_day"

    private const val TARGET = "my-whoop"
    private const val LABEL = "OpenStrap"
    private const val NOT_A_BACKUP = "That file is not an OpenStrap Edge backup."
    private const val WHOOP_EXPORT = "whoop_export"
    private const val STRAIN_TO_EFFORT = 100.0 / 21.0
    private const val MAX_BYTES = 2L shl 30
    private const val BATCH = 20_000

    /** 1 Jan 2015: anything earlier is a clock that was never set. */
    private const val MIN_TS = 1_420_070_400L

    suspend fun importExport(context: Context, uri: Uri, repo: WhoopRepository): ImportSummary =
        withContext(Dispatchers.IO) {
            val staged = File.createTempFile("openstrap", ".sqlite", context.cacheDir)
            try {
                val stream = context.contentResolver.openInputStream(uri)
                    ?: return@withContext ImportSummary.failure(LABEL, "Could not open the chosen file.")
                if (!stream.use { copyCapped(it, staged) }) {
                    return@withContext ImportSummary.failure(LABEL, "That file is too large to import.")
                }
                importFile(staged, repo)
            } catch (e: Exception) {
                ImportSummary.failure(LABEL, "Could not read the OpenStrap backup: ${e.message ?: "unknown error"}")
            } finally {
                staged.delete()
            }
        }

    private fun copyCapped(input: InputStream, out: File): Boolean {
        var total = 0L
        out.outputStream().use { sink ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) return true
                total += n
                if (total > MAX_BYTES) return false
                sink.write(buffer, 0, n)
            }
        }
    }

    internal suspend fun importFile(file: File, repo: WhoopRepository): ImportSummary {
        val header = ByteArray(15)
        val isSqlite = file.inputStream().use { it.read(header) } == header.size &&
            String(header, Charsets.US_ASCII) == "SQLite format 3"
        if (!isSqlite) return ImportSummary.failure(LABEL, NOT_A_BACKUP)
        val db = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
        return db.use { read(it, repo) }
    }

    private class Night(val day: String, val session: SleepSession)

    private suspend fun read(db: SQLiteDatabase, repo: WhoopRepository): ImportSummary {
        val tables = db.rows("SELECT name FROM sqlite_master WHERE type = 'table'") { it.getString(0) }.toSet()
        if ("day_result" !in tables && "decoded_onehz" !in tables) return ImportSummary.failure(LABEL, NOT_A_BACKUP)
        val latest = System.currentTimeMillis() / 1000 + 2 * 86_400

        val days = ArrayList<DailyMetric>()
        val nights = ArrayList<Night>()
        val reference = ArrayList<MetricSeriesRow>()
        if ("day_result" in tables) {
            // One row per day and algorithm version; the newest version wins.
            db.rows("SELECT day_id, payload_json, window_json FROM day_result ORDER BY day_id, algo_version") {
                Triple(it.getString(0), it.getString(1), it.getString(2))
            }.associateBy { it.first }.values.forEach { (day, payloadJson, windowJson) ->
                val payload = runCatching { JSONObject(payloadJson) }.getOrNull() ?: return@forEach
                val scalars = payload.optJSONObject("scalars") ?: return@forEach
                val fromWhoop = payload.optString("source") == WHOOP_EXPORT
                val rhr = scalars.number("rhr")?.takeIf { it in 25.0..150.0 }?.roundToInt()
                val hrv = scalars.number("rmssd")?.takeIf { it > 0 && it < 500 }
                val efficiency = com.noop.data.EfficiencyStorage.fraction(scalars.number("efficiency"))
                val readiness = scalars.number("readiness")?.takeIf { it in 0.0..100.0 }
                days += DailyMetric(
                    deviceId = TARGET, day = day,
                    totalSleepMin = scalars.number("tst_min")?.takeIf { it > 0 },
                    efficiency = efficiency,
                    deepMin = scalars.number("deep_min"), remMin = scalars.number("rem_min"),
                    lightMin = scalars.number("light_min"),
                    restingHr = rhr, avgHrv = hrv,
                    recovery = readiness.takeIf { fromWhoop },
                    strain = scalars.number("strain")?.takeIf { fromWhoop && it in 0.0..21.0 }?.times(STRAIN_TO_EFFORT),
                    respRateBpm = scalars.number("resp_rate"),
                    spo2Pct = scalars.number("spo2"),
                )
                reference += MetricSeriesRow(SOURCE_ID, day, DAY_KEY, 1.0)
                if (!fromWhoop && readiness != null) {
                    reference += MetricSeriesRow(SOURCE_ID, day, "ref_readiness_score", readiness)
                }
                val window = runCatching { JSONObject(windowJson) }.getOrNull() ?: return@forEach
                val start = window.optLong("onset_ms") / 1000
                val end = window.optLong("offset_ms") / 1000
                if (start in MIN_TS..latest && end > start && end - start <= 86_400) {
                    nights += Night(day, SleepSession(
                        deviceId = TARGET, startTs = start, endTs = end, efficiency = efficiency,
                        restingHr = rhr, avgHrv = hrv, stagesJSON = stages(payload, scalars),
                    ))
                }
            }
        }

        val workouts = if ("sessions" !in tables) emptyList() else db.rows(
            "SELECT start_ts, end_ts, type, calories, strain, max_hr, avg_hr, steps FROM sessions " +
                "WHERE status = 'done' AND end_ts IS NOT NULL ORDER BY start_ts",
        ) { c ->
            val start = c.getLong(0)
            val end = c.getLong(1)
            if (start !in MIN_TS..latest || end <= start) null else WorkoutRow(
                deviceId = TARGET, startTs = start, endTs = end,
                sport = c.getString(2).orEmpty().ifBlank { "Workout" }.replaceFirstChar { it.uppercase() },
                source = TARGET,
                durationS = (end - start).toDouble(),
                energyKcal = c.double(3),
                avgHr = c.double(6)?.roundToInt(),
                maxHr = c.double(5)?.roundToInt(),
                strain = c.double(4)?.takeIf { it in 0.0..21.0 }?.times(STRAIN_TO_EFFORT),
                steps = c.double(7)?.roundToInt(),
            )
        }.filterNotNull()

        val addedDays = addDays(repo, days)
        val addedNights = addNights(repo, nights.map { it.session })
        val addedWorkouts = addWorkouts(repo, workouts)
        val addedJournal = if ("journal" in tables) addJournal(repo, db) else 0
        val samples = addSamples(repo, db, tables, latest)
        if (reference.isNotEmpty()) repo.upsertMetricSeries(reference)

        if (days.isEmpty() && workouts.isEmpty() && samples == 0 && addedJournal == 0) {
            return ImportSummary.failure(LABEL, "That OpenStrap backup holds no history yet.")
        }
        repo.upsertDevice(TARGET, name = "WHOOP")
        val counts = linkedMapOf(
            "dailyMetric" to addedDays, "sleepSession" to addedNights, "workout" to addedWorkouts,
            "journal" to addedJournal, "samples" to samples,
        )
        val nothingNew = counts.values.all { it == 0 }
        return ImportSummary(
            source = LABEL,
            // The file's own counts when nothing was new, so a repeat import does not read as a failure.
            counts = if (nothingNew) mapOf("alreadyHere" to days.size + workouts.size) else counts,
            firstDay = days.minOfOrNull { it.day },
            lastDay = days.maxOfOrNull { it.day },
            message = if (nothingNew) "Your OpenStrap history is already here."
            else "Imported $addedDays days, $addedNights sleeps and $addedWorkouts workouts from OpenStrap",
        )
    }

    /** Sleep stages as minutes, the shape imported WHOOP nights use. */
    private fun stages(payload: JSONObject, scalars: JSONObject): String? {
        val awake = payload.optJSONObject("sleep")?.optJSONObject("accounting")?.optJSONObject("value")
            ?.number("wake_sec")?.div(60.0)
        val out = JSONArray()
        listOf(
            "light" to scalars.number("light_min"), "deep" to scalars.number("deep_min"),
            "rem" to scalars.number("rem_min"), "awake" to awake,
        ).forEach { (stage, min) -> if (min != null) out.put(JSONObject().put("stage", stage).put("min", min)) }
        return out.toString().takeIf { out.length() > 0 }
    }

    /** Adds new days and fills the gaps in existing ones; returns how many rows changed. */
    private suspend fun addDays(repo: WhoopRepository, days: List<DailyMetric>): Int {
        val here = repo.days(TARGET).associateBy { it.day }
        val changed = days.mapNotNull { new ->
            val old = here[new.day] ?: return@mapNotNull new
            old.copy(
                totalSleepMin = old.totalSleepMin ?: new.totalSleepMin,
                efficiency = old.efficiency ?: new.efficiency,
                deepMin = old.deepMin ?: new.deepMin,
                remMin = old.remMin ?: new.remMin,
                lightMin = old.lightMin ?: new.lightMin,
                restingHr = old.restingHr ?: new.restingHr,
                avgHrv = old.avgHrv ?: new.avgHrv,
                recovery = old.recovery ?: new.recovery,
                strain = old.strain ?: new.strain,
                respRateBpm = old.respRateBpm ?: new.respRateBpm,
                spo2Pct = old.spo2Pct ?: new.spo2Pct,
            ).takeIf { it != old }
        }
        if (changed.isNotEmpty()) repo.upsertDailyMetrics(changed)
        return changed.size
    }

    private suspend fun addNights(repo: WhoopRepository, nights: List<SleepSession>): Int {
        if (nights.isEmpty()) return 0
        val here = repo.sleepSessionsForDevice(
            TARGET, nights.minOf { it.startTs } - 86_400, nights.maxOf { it.endTs } + 86_400, Int.MAX_VALUE,
        )
        val new = nights.filter { n -> here.none { it.startTs < n.endTs && n.startTs < it.endTs } }
        if (new.isNotEmpty()) repo.upsertSleepSessions(new)
        return new.size
    }

    private suspend fun addWorkouts(repo: WhoopRepository, workouts: List<WorkoutRow>): Int {
        if (workouts.isEmpty()) return 0
        val here = repo.workouts(
            TARGET, workouts.minOf { it.startTs } - 86_400, workouts.maxOf { it.endTs } + 86_400, Int.MAX_VALUE,
        )
        val new = workouts.filter { w -> here.none { it.startTs < w.endTs && w.startTs < it.endTs } }
        if (new.isNotEmpty()) repo.upsertWorkouts(new)
        return new.size
    }

    /** Each tag on a day becomes a "yes" answer, unless the day already answers it. */
    private suspend fun addJournal(repo: WhoopRepository, db: SQLiteDatabase): Int {
        val entries = db.rows("SELECT date, tags_json, note FROM journal") { c ->
            val tags = runCatching { JSONArray(c.getString(1)) }.getOrNull()
            (0 until (tags?.length() ?: 0)).mapNotNull { i ->
                tags?.optString(i)?.takeIf { it.isNotBlank() }?.let {
                    JournalEntry(TARGET, c.getString(0), it, answeredYes = true, notes = c.getString(2)?.ifBlank { null })
                }
            }
        }.flatten()
        if (entries.isEmpty()) return 0
        val here = repo.journal(TARGET, entries.minOf { it.day }, entries.maxOf { it.day })
            .map { it.day to it.question }.toSet()
        val new = entries.filter { (it.day to it.question) !in here }
        if (new.isNotEmpty()) repo.upsertJournal(new)
        return new.size
    }

    /** Heart rate, R-R and motion. Inserting is keyed on time, so a sample already stored is skipped. */
    private suspend fun addSamples(repo: WhoopRepository, db: SQLiteDatabase, tables: Set<String>, latest: Long): Int {
        var added = 0
        val from = MIN_TS * 1000
        val to = latest * 1000
        suspend fun <T : Any> batches(sql: String, row: (Cursor) -> T?, batch: (List<T>) -> StreamBatch) {
            var offset = 0
            while (true) {
                var seen = 0
                val rows = db.rows("$sql LIMIT $BATCH OFFSET $offset") { seen++; row(it) }.filterNotNull()
                if (rows.isNotEmpty()) {
                    val counts = repo.insert(batch(rows), TARGET)
                    added += counts.hr + counts.rr + counts.gravity
                }
                if (seen < BATCH) return
                offset += BATCH
            }
        }
        fun hr(c: Cursor): HrRow? = c.getInt(1).takeIf { it in 25..250 }?.let { HrRow(c.getLong(0) / 1000, it) }

        if ("decoded_onehz" in tables) {
            val range = "WHERE ts_ms BETWEEN $from AND $to"
            batches(
                "SELECT ts_ms, hr FROM decoded_onehz $range AND hr IS NOT NULL AND IFNULL(hr_valid, 1) != 0 ORDER BY ts_ms",
                ::hr,
            ) { StreamBatch(hr = it) }
            batches(
                "SELECT ts_ms, ax, ay, az FROM decoded_onehz $range AND ax IS NOT NULL ORDER BY ts_ms",
                { c ->
                    val x = c.getDouble(1)
                    val y = c.getDouble(2)
                    val z = c.getDouble(3)
                    // Kept only when it reads as gravity in g; raw counts would upset sleep detection.
                    if (sqrt(x * x + y * y + z * z) in 0.2..3.0) GravityRow(c.getLong(0) / 1000, x, y, z) else null
                },
            ) { StreamBatch(gravity = it) }
        }
        if ("samples" in tables) {
            batches("SELECT ts_ms, hr FROM samples WHERE ts_ms BETWEEN $from AND $to AND hr IS NOT NULL ORDER BY ts_ms", ::hr) {
                StreamBatch(hr = it)
            }
        }
        if ("decoded_rr" in tables) {
            batches(
                "SELECT rr_ts_ms, rr_ms FROM decoded_rr WHERE rr_ts_ms BETWEEN $from AND $to ORDER BY rr_ts_ms, beat_index",
                { c -> c.getInt(1).takeIf { it in 250..2500 }?.let { RrRow(c.getLong(0) / 1000, it) } },
            ) { StreamBatch(rr = it) }
        }
        return added
    }

    private fun <T> SQLiteDatabase.rows(sql: String, map: (Cursor) -> T): List<T> =
        rawQuery(sql, null).use { c -> buildList { while (c.moveToNext()) add(map(c)) } }

    private fun Cursor.double(i: Int): Double? = if (isNull(i)) null else getDouble(i)

    private fun JSONObject.number(key: String): Double? = optDouble(key).takeIf { it.isFinite() }
}
