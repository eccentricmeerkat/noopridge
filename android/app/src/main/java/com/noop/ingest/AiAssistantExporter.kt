package com.noop.ingest

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.noop.analytics.AnalyticsEngine
import com.noop.data.DailyMetric
import com.noop.data.JournalEntry
import com.noop.data.SleepSession
import com.noop.data.WhoopRepository
import com.noop.data.WorkoutRow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.round

/**
 * RS-12g: "For your AI assistant" JSON exporter and `Documents/NOOP` file writer/sharer.
 *
 * Produces a single, self-contained JSON document of scores, sleep, workouts, and journal entries
 * for the last 7, 30, or 90 calendar days.
 *
 * Privacy contract (enforced by unit tests):
 * - NEVER reads or includes any API key (Sage / OpenAI / Anthropic / Gemini / self-hosted push).
 * - NEVER includes device identifiers (`deviceId`, `peripheralId`, MAC, serial, strap model).
 * - NEVER includes notification data or Smart Haptics people lists.
 * - Nothing is sent automatically; the user explicitly creates the file in `Documents/NOOP` and
 *   may then choose to share it via the Android share sheet.
 */
object AiAssistantExporter {

    /** Allowed trailing-day window choices offered in the "For your AI assistant" sheet. */
    val ALLOWED_WINDOWS: List<Int> = listOf(7, 30, 90)

    /** Standard output filename for a given day window and local date. */
    fun fileName(windowDays: Int, today: LocalDate = LocalDate.now()): String {
        val clamped = clampWindowDays(windowDays)
        return "noop-days-$clamped-$today.json"
    }

    /** Clamp any requested window to the supported `{7, 30, 90}` choices (default 30). */
    fun clampWindowDays(windowDays: Int): Int =
        if (windowDays in ALLOWED_WINDOWS) windowDays else 30

    /**
     * Inclusive `[start, end]` ISO `yyyy-MM-dd` bounds for the trailing [windowDays] calendar days
     * ending on [today].
     */
    fun dateRange(windowDays: Int, today: LocalDate): Pair<String, String> {
        val days = clampWindowDays(windowDays)
        val start = today.minusDays((days - 1).toLong())
        return start.toString() to today.toString()
    }

    /**
     * Pure JSON serializer — plain-JVM unit-testable with no Android Context or Room database.
     *
     * Filters [daily], [sleeps], [workouts], and [journal] to the inclusive trailing [windowDays]
     * window ending on [today]. Emits strictly health/wellness metrics only — zero credentials,
     * zero device IDs, zero notification or people-list data.
     */
    fun buildJson(
        windowDays: Int,
        today: LocalDate,
        daily: List<DailyMetric>,
        sleeps: List<SleepSession>,
        workouts: List<WorkoutRow>,
        journal: List<JournalEntry>,
        tzOffsetSec: Long = 0L,
    ): String {
        val clamped = clampWindowDays(windowDays)
        val (startDay, endDay) = dateRange(clamped, today)

        val filteredDays = daily
            .filter { it.day in startDay..endDay }
            .sortedBy { it.day }

        val filteredSleeps = sleeps
            .map { s -> AnalyticsEngine.dayString(s.endTs, tzOffsetSec) to s }
            .filter { (day, _) -> day in startDay..endDay }
            .sortedBy { it.second.startTs }

        val filteredWorkouts = workouts
            .map { w -> AnalyticsEngine.dayString(w.startTs, tzOffsetSec) to w }
            .filter { (day, _) -> day in startDay..endDay }
            .sortedBy { it.second.startTs }

        val filteredJournal = journal
            .filter { it.day in startDay..endDay }
            .sortedWith(compareBy({ it.day }, { it.question }))

        val root = JSONObject()
        root.put("format", "noop-ai-export")
        root.put("version", 1)
        root.put("exported_on", today.toString())
        root.put("window_days", clamped)
        root.put(
            "range",
            JSONObject()
                .put("start", startDay)
                .put("end", endDay),
        )

        val daysArr = JSONArray()
        for (d in filteredDays) {
            val o = JSONObject().put("day", d.day)
            d.recovery?.let { o.put("charge", round1(it)) }
            d.strain?.let { o.put("effort", round1(it)) }
            d.avgHrv?.let { o.put("hrv_ms", round1(it)) }
            d.restingHr?.let { o.put("resting_hr_bpm", it) }
            d.totalSleepMin?.let { o.put("sleep_min", round1(it)) }
            d.lightMin?.let { o.put("light_min", round1(it)) }
            d.deepMin?.let { o.put("deep_min", round1(it)) }
            d.remMin?.let { o.put("rem_min", round1(it)) }
            d.efficiency?.let { o.put("sleep_efficiency_pct", round1(it * 100.0)) }
            d.respRateBpm?.let { o.put("resp_rate_rpm", round1(it)) }
            d.spo2Pct?.let { o.put("spo2_pct", round1(it)) }
            d.skinTempDevC?.let { o.put("skin_temp_dev_c", round2(it)) }
            d.exerciseCount?.let { o.put("workouts_count", it) }
            daysArr.put(o)
        }
        root.put("days", daysArr)

        val sleepsArr = JSONArray()
        for ((day, s) in filteredSleeps) {
            val stages = WhoopCsvExporter.stageMinutes(s.stagesJSON)
            val inBedMin = if (s.endTs > s.startTs) (s.endTs - s.startTs) / 60.0 else null
            val o = JSONObject()
                .put("day", day)
                .put("start_utc", WhoopCsvExporter.utc(s.startTs))
                .put("end_utc", WhoopCsvExporter.utc(s.endTs))
            stages.asleep?.let { o.put("asleep_min", round1(it)) }
            inBedMin?.let { o.put("in_bed_min", round1(it)) }
            stages.light?.let { o.put("light_min", round1(it)) }
            stages.deep?.let { o.put("deep_min", round1(it)) }
            stages.rem?.let { o.put("rem_min", round1(it)) }
            stages.awake?.let { o.put("awake_min", round1(it)) }
            s.efficiency?.let { o.put("efficiency_pct", round1(it * 100.0)) }
            sleepsArr.put(o)
        }
        root.put("sleeps", sleepsArr)

        val workoutsArr = JSONArray()
        for ((day, w) in filteredWorkouts) {
            val o = JSONObject()
                .put("day", day)
                .put("start_utc", WhoopCsvExporter.utc(w.startTs))
                .put("end_utc", WhoopCsvExporter.utc(w.endTs))
                .put("sport", w.sport)
            w.strain?.let { o.put("effort", round1(it)) }
            w.energyKcal?.let { o.put("energy_kcal", round1(it)) }
            w.avgHr?.let { o.put("avg_hr_bpm", it) }
            w.maxHr?.let { o.put("max_hr_bpm", it) }
            w.distanceM?.let { o.put("distance_m", round1(it)) }
            WhoopCsvExporter.zonePercents(w.zonesJSON)?.let { zones ->
                val zArr = JSONArray()
                zones.forEach { zArr.put(round1(it)) }
                o.put("hr_zones_pct", zArr)
            }
            workoutsArr.put(o)
        }
        root.put("workouts", workoutsArr)

        val journalArr = JSONArray()
        for (e in filteredJournal) {
            val o = JSONObject()
                .put("day", e.day)
                .put("question", e.question)
                .put("answered_yes", e.answeredYes)
            e.notes?.takeIf { it.isNotBlank() }?.let { o.put("notes", it) }
            journalArr.put(o)
        }
        root.put("journal", journalArr)

        return root.toString(2)
    }

    /**
     * Load the user's merged daily scores, sleep sessions, workouts, and journal entries from [repo]
     * and serialize them to UTF-8 JSON bytes for the last [windowDays] days.
     */
    suspend fun exportJsonBytes(
        repo: WhoopRepository,
        deviceId: String,
        windowDays: Int,
        today: LocalDate = LocalDate.now(),
    ): ByteArray {
        val clamped = clampWindowDays(windowDays)
        val (startDay, endDay) = dateRange(clamped, today)
        val hi = System.currentTimeMillis() / 1000L + 86_400L
        val tzOffsetSec = ZoneId.systemDefault().rules.getOffset(Instant.now()).totalSeconds.toLong()

        val daily = repo.daysMerged(deviceId)
        val sleeps = repo.sleepSessionsMerged(deviceId, 0L, hi)
        val seenWorkouts = HashSet<String>()
        val workouts = (repo.workoutsUnion(deviceId, 0L, hi) + repo.detectedWorkoutsUnion(deviceId, 0L, hi))
            .filter { seenWorkouts.add("${it.startTs}|${it.sport}") }

        val importedIds = repo.importedSourceIds(deviceId)
        val seenJournal = HashSet<String>()
        val journal = importedIds.flatMap { repo.journal(it, startDay, endDay) }
            .filter { seenJournal.add("${it.day}|${it.question}") }

        return buildJson(
            windowDays = clamped,
            today = today,
            daily = daily,
            sleeps = sleeps,
            workouts = workouts,
            journal = journal,
            tzOffsetSec = tzOffsetSec,
        ).toByteArray(Charsets.UTF_8)
    }

    private fun round1(v: Double): Double = round(v * 10.0) / 10.0
    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
}

/** A file written to `Documents/NOOP` by one of the Take data out sheets, ready to share. */
internal data class SavedExportFile(
    val fileName: String,
    val displayLocation: String,
    val shareUri: Uri,
    val mimeType: String,
)

/**
 * Writes Take data out files (Spreadsheet zip, PDF report, AI JSON) into `Documents/NOOP`
 * and returns a shareable content [Uri] without sending anything automatically.
 */
internal object TakeDataOutFiles {

    /**
     * Save [bytes] as `Documents/NOOP/[fileName]` and return a [SavedExportFile] whose [SavedExportFile.shareUri]
     * can be handed directly to [share]. Uses `MediaStore.Files` on Android 10+ (no storage permission
     * needed) with a fallback to the app's external Documents/NOOP directory so unit/emulator environments
     * also succeed cleanly.
     */
    fun saveToDocumentsNoop(
        context: Context,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
    ): SavedExportFile {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOCUMENTS}/NOOP")
            }
            val uri = runCatching {
                resolver.insert(MediaStore.Files.getContentUri("external"), values)
            }.getOrNull()
            if (uri != null) {
                val wrote = runCatching {
                    resolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                        out.flush()
                    } ?: throw IOException("Could not open MediaStore stream")
                }.isSuccess
                if (wrote) {
                    return SavedExportFile(
                        fileName = fileName,
                        displayLocation = "Documents/NOOP",
                        shareUri = uri,
                        mimeType = mimeType,
                    )
                } else {
                    runCatching { resolver.delete(uri, null, null) }
                }
            }
        }
        // Fallback for API < 29 or environments without external MediaStore.
        val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
        val outDir = File(baseDir, "NOOP").apply { mkdirs() }
        val file = File(outDir, fileName)
        file.outputStream().use { it.write(bytes); it.flush() }
        val shareUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return SavedExportFile(
            fileName = fileName,
            displayLocation = "Documents/NOOP",
            shareUri = shareUri,
            mimeType = mimeType,
        )
    }

    /** Open Android's share sheet for [saved]. Never invoked automatically. */
    fun share(context: Context, saved: SavedExportFile, title: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = saved.mimeType
            putExtra(Intent.EXTRA_STREAM, saved.shareUri)
            putExtra(Intent.EXTRA_SUBJECT, saved.fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
