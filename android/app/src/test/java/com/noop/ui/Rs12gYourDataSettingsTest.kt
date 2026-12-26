package com.noop.ui

import com.noop.analytics.FusionSource
import com.noop.data.DailyMetric
import com.noop.data.JournalEntry
import com.noop.data.SleepSession
import com.noop.data.WorkoutRow
import com.noop.ingest.AiAssistantExporter
import com.noop.ingest.WhoopCsvExporter
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.zip.ZipInputStream

/**
 * RS-12g unit tests:
 * - AI Assistant JSON export schema, 7/30/90 day filtering, and strict privacy checks
 * - WhoopCsvExporter zip includes journal_entries.csv
 * - Your data & Settings helper/state logic
 */
class Rs12gYourDataSettingsTest {

    private val today = LocalDate.of(2026, 9, 20)

    private fun epochSec(date: LocalDate, hour: Int = 8): Long =
        date.atTime(hour, 0).toEpochSecond(ZoneOffset.UTC)

    private fun sampleDaily(day: LocalDate, deviceId: String = "whoop-AABBCCDD1122") = DailyMetric(
        deviceId = deviceId,
        day = day.toString(),
        recovery = 74.0,
        strain = 52.0,
        avgHrv = 58.0,
        restingHr = 54,
        totalSleepMin = 445.0,
        lightMin = 215.0,
        deepMin = 102.0,
        remMin = 128.0,
        efficiency = 0.92,
        respRateBpm = 14.3,
        spo2Pct = 97.5,
        skinTempDevC = -0.12,
        exerciseCount = 1,
    )

    private fun sampleSleep(day: LocalDate, deviceId: String = "whoop-AABBCCDD1122") = SleepSession(
        deviceId = deviceId,
        startTs = epochSec(day.minusDays(1), 23),
        endTs = epochSec(day, 7),
        stagesJSON = """{"light":215,"deep":102,"rem":128,"awake":35}""",
        efficiency = 0.92,
    )

    private fun sampleWorkout(day: LocalDate, deviceId: String = "whoop-AABBCCDD1122") = WorkoutRow(
        deviceId = deviceId,
        startTs = epochSec(day, 9),
        endTs = epochSec(day, 10),
        sport = "Running",
        strain = 61.5,
        energyKcal = 510.0,
        avgHr = 151,
        maxHr = 178,
        zonesJSON = """{"z1":5,"z2":25,"z3":45,"z4":20,"z5":5}""",
        distanceM = 7200.0,
        source = "import",
    )

    private fun sampleJournal(day: LocalDate, deviceId: String = "whoop-AABBCCDD1122") = JournalEntry(
        deviceId = deviceId,
        day = day.toString(),
        question = "Caffeine",
        answeredYes = true,
        notes = "Morning espresso",
    )

    @Test
    fun `ai json export schema has expected top-level keys and data blocks`() {
        val json = AiAssistantExporter.buildJson(
            windowDays = 30,
            today = today,
            daily = listOf(sampleDaily(today)),
            sleeps = listOf(sampleSleep(today)),
            workouts = listOf(sampleWorkout(today)),
            journal = listOf(sampleJournal(today)),
        )
        val root = JSONObject(json)
        assertEquals("noop-ai-export", root.getString("format"))
        assertEquals(1, root.getInt("version"))
        assertEquals("2026-09-20", root.getString("exported_on"))
        assertEquals(30, root.getInt("window_days"))
        assertEquals("2026-08-22", root.getJSONObject("range").getString("start"))
        assertEquals("2026-09-20", root.getJSONObject("range").getString("end"))

        assertEquals(1, root.getJSONArray("days").length())
        assertEquals(74.0, root.getJSONArray("days").getJSONObject(0).getDouble("charge"), 0.01)
        assertEquals(1, root.getJSONArray("sleeps").length())
        assertEquals(445.0, root.getJSONArray("sleeps").getJSONObject(0).getDouble("asleep_min"), 0.01)
        assertEquals(1, root.getJSONArray("workouts").length())
        assertEquals("Running", root.getJSONArray("workouts").getJSONObject(0).getString("sport"))
        assertEquals(1, root.getJSONArray("journal").length())
        assertEquals("Caffeine", root.getJSONArray("journal").getJSONObject(0).getString("question"))
        assertTrue(root.getJSONArray("journal").getJSONObject(0).getBoolean("answered_yes"))
    }

    @Test
    fun `ai json export filters strictly to 7, 30, and 90 day trailing windows`() {
        val dates = listOf(
            today,                    // day 0 (in 7, 30, 90)
            today.minusDays(6),       // day -6 (in 7, 30, 90)
            today.minusDays(7),       // day -7 (out of 7; in 30, 90)
            today.minusDays(29),      // day -29 (in 30, 90)
            today.minusDays(30),      // day -30 (out of 30; in 90)
            today.minusDays(89),      // day -89 (in 90)
            today.minusDays(90),      // day -90 (out of 90)
        )
        val daily = dates.map { sampleDaily(it) }
        val sleeps = dates.map { sampleSleep(it) }
        val workouts = dates.map { sampleWorkout(it) }
        val journal = dates.map { sampleJournal(it) }

        val j7 = JSONObject(AiAssistantExporter.buildJson(7, today, daily, sleeps, workouts, journal))
        assertEquals(2, j7.getJSONArray("days").length())
        assertEquals(2, j7.getJSONArray("sleeps").length())
        assertEquals(2, j7.getJSONArray("workouts").length())
        assertEquals(2, j7.getJSONArray("journal").length())

        val j30 = JSONObject(AiAssistantExporter.buildJson(30, today, daily, sleeps, workouts, journal))
        assertEquals(4, j30.getJSONArray("days").length())
        assertEquals(4, j30.getJSONArray("sleeps").length())
        assertEquals(4, j30.getJSONArray("workouts").length())
        assertEquals(4, j30.getJSONArray("journal").length())

        val j90 = JSONObject(AiAssistantExporter.buildJson(90, today, daily, sleeps, workouts, journal))
        assertEquals(6, j90.getJSONArray("days").length())
        assertEquals(6, j90.getJSONArray("sleeps").length())
        assertEquals(6, j90.getJSONArray("workouts").length())
        assertEquals(6, j90.getJSONArray("journal").length())

        // Unknown window clamps to 30
        assertEquals(30, AiAssistantExporter.clampWindowDays(14))
        assertEquals("noop-days-30-2026-09-20.json", AiAssistantExporter.fileName(14, today))
        assertEquals("noop-days-7-2026-09-20.json", AiAssistantExporter.fileName(7, today))
        assertEquals("noop-days-90-2026-09-20.json", AiAssistantExporter.fileName(90, today))
    }

    @Test
    fun `ai json export privacy check contains no api key, device identifiers, notifications, or people list`() {
        val sensitiveDeviceId = "whoop-AA:BB:CC:DD:EE:FF-serial9988"
        val json = AiAssistantExporter.buildJson(
            windowDays = 30,
            today = today,
            daily = listOf(sampleDaily(today, deviceId = sensitiveDeviceId)),
            sleeps = listOf(sampleSleep(today, deviceId = sensitiveDeviceId)),
            workouts = listOf(sampleWorkout(today, deviceId = sensitiveDeviceId)),
            journal = listOf(sampleJournal(today, deviceId = sensitiveDeviceId)),
        )
        val lower = json.lowercase()

        // No device identifiers
        assertFalse("Must not leak deviceId value", json.contains(sensitiveDeviceId))
        assertFalse("Must not contain deviceId key", lower.contains("deviceid"))
        assertFalse("Must not contain device_id key", lower.contains("device_id"))
        assertFalse("Must not contain peripheralId", lower.contains("peripheral"))
        assertFalse("Must not contain MAC address", json.contains("AA:BB:CC:DD:EE:FF"))

        // No API key
        assertFalse("Must not contain api_key", lower.contains("api_key"))
        assertFalse("Must not contain apiKey", lower.contains("apikey"))
        assertFalse("Must not contain sage key", lower.contains("sage"))
        assertFalse("Must not contain bearer/secret token", lower.contains("secret"))

        // No notification data
        assertFalse("Must not contain notification data", lower.contains("notification"))
        assertFalse("Must not contain notif key", lower.contains("notif"))

        // No people list
        assertFalse("Must not contain people list", lower.contains("people"))
        assertFalse("Must not contain smart_haptics", lower.contains("haptic"))
        assertFalse("Must not contain contacts", lower.contains("contact"))
    }

    @Test
    fun `whoop csv exporter zip includes journal_entries csv with expected rows`() {
        val journal = listOf(
            sampleJournal(today),
            JournalEntry(
                deviceId = "my-whoop",
                day = today.minusDays(1).toString(),
                question = "Alcohol",
                answeredYes = false,
                notes = "",
            ),
        )
        val zipBytes = WhoopCsvExporter.zipBytes(
            linkedMapOf(
                "physiological_cycles.csv" to WhoopCsvExporter.cyclesCsv(listOf(sampleDaily(today)), emptyMap()).toByteArray(),
                "sleeps.csv" to WhoopCsvExporter.sleepsCsv(listOf(sampleSleep(today)), { "2026-09-20 00:00:00" }).toByteArray(),
                "workouts.csv" to WhoopCsvExporter.workoutsCsv(listOf(sampleWorkout(today))).toByteArray(),
                "journal_entries.csv" to WhoopCsvExporter.journalCsv(journal).toByteArray(),
            ),
        )
        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                entries[e.name] = zis.readBytes().toString(Charsets.UTF_8)
                e = zis.nextEntry
            }
        }
        assertTrue("ZIP must include physiological_cycles.csv", "physiological_cycles.csv" in entries)
        assertTrue("ZIP must include sleeps.csv", "sleeps.csv" in entries)
        assertTrue("ZIP must include workouts.csv", "workouts.csv" in entries)
        assertTrue("ZIP must include journal_entries.csv", "journal_entries.csv" in entries)

        val journalText = entries.getValue("journal_entries.csv")
        assertTrue(journalText.startsWith("Cycle start time,Cycle timezone,Question text,Answered yes/no,Notes"))
        assertTrue(journalText.contains("Caffeine,true,Morning espresso"))
        assertTrue(journalText.contains("Alcohol,false,"))
    }

    @Test
    fun `your data provenance tags and trust levels map cleanly`() {
        assertEquals(MetricDataTag.RIDGE_FORMULA, provenanceTagForMetric("charge", FusionSource.NOOP_COMPUTED))
        assertEquals(MetricDataTag.RIDGE_FORMULA, provenanceTagForMetric("effort", FusionSource.NOOP_COMPUTED))
        assertEquals(MetricDataTag.RIDGE_FORMULA, provenanceTagForMetric("rest", FusionSource.NOOP_COMPUTED))
        assertEquals(MetricDataTag.DERIVED, provenanceTagForMetric("hrv", FusionSource.NOOP_COMPUTED))
        assertEquals(MetricDataTag.DERIVED, provenanceTagForMetric("rhr", FusionSource.NOOP_COMPUTED))
        assertEquals(MetricDataTag.DERIVED, provenanceTagForMetric("sleep", FusionSource.NOOP_COMPUTED))
        assertEquals(MetricDataTag.STRAP, provenanceTagForMetric("steps", FusionSource.NOOP_COMPUTED))
        assertEquals(MetricDataTag.IMPORTED, provenanceTagForMetric("weight", FusionSource.HEALTH_CONNECT))

        assertEquals("High", trustLevelLabel(1))
        assertEquals("Medium", trustLevelLabel(2))
        assertEquals("Low", trustLevelLabel(3))
        assertEquals("Low", trustLevelLabel(5))

        assertEquals("Default", conflictCountSummary(0, "1 differs", "2 differ", "Default"))
        assertEquals("1 differs", conflictCountSummary(1, "1 differs", "2 differ", "Default"))
        assertEquals("2 differ", conflictCountSummary(2, "1 differs", "2 differ", "Default"))
    }

    @Test
    fun `settings storage and automatic backup formatting helpers`() {
        assertEquals("0 B", formatStorageBytes(0L))
        assertEquals("512 B", formatStorageBytes(512L))
        assertEquals("42 KB", formatStorageBytes(42L * 1024L))
        assertEquals("38.5 MB", formatStorageBytes((38.5 * 1024 * 1024).toLong()))
        assertEquals("1.25 GB", formatStorageBytes((1.25 * 1024 * 1024 * 1024).toLong()))

        assertEquals("01:00", formatBackupScheduleTime(60, is24h = true))
        assertEquals("1:00 AM", formatBackupScheduleTime(60, is24h = false))
        assertEquals("12:00 AM", formatBackupScheduleTime(0, is24h = false))
        assertEquals("12:30 PM", formatBackupScheduleTime(12 * 60 + 30, is24h = false))
        assertEquals("23:15", formatBackupScheduleTime(23 * 60 + 15, is24h = true))

        assertEquals("Off", formatAutomaticBackupSummary(false, 60, 7, is24h = true))
        assertEquals("Daily · 01:00 · 7 copies", formatAutomaticBackupSummary(true, 60, 7, is24h = true))
        assertEquals("Daily · 3:00 AM · 14 copies", formatAutomaticBackupSummary(true, 180, 14, is24h = false))

        val snap = SettingsStorageSnapshot(dbBytes = 10_000_000L, streamBytes = 8_000_000L, rawCaptureBytes = 2_000_000L)
        assertEquals(12_000_000L, snap.totalBytes)
    }

    @Test
    fun `import progress state computes step fractions safely`() {
        val state = ImportProgressState(
            title = "Importing your WHOOP export",
            steps = listOf("Reading", "Importing", "Rebuilding", "Finishing"),
            stepIndex = 1,
            detail = "Importing rows",
        )
        assertEquals(4, state.totalSteps)
        assertEquals(0.5f, state.fraction, 0.01f)
        assertEquals(1f, state.copy(done = true).fraction, 0.001f)
    }
}
