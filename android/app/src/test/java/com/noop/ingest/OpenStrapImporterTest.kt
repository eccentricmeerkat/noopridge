package com.noop.ingest

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import com.noop.data.DailyMetric
import com.noop.data.WhoopDatabase
import com.noop.data.WhoopRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class OpenStrapImporterTest {

    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val file = File(ctx.cacheDir, "openstrap-test.sqlite")

    @Before fun clean() { WhoopDatabase.close(); ctx.deleteDatabase(WhoopDatabase.DB_NAME); file.delete() }
    @After fun tidy() = clean()

    private fun repo() = WhoopRepository(WhoopDatabase.get(ctx))

    /** Two days (one from a WHOOP export, one OpenStrap's own), one workout, a journal tag and two samples. */
    private fun backup(): File {
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE day_result (day_id TEXT, algo_version INTEGER, payload_json TEXT, window_json TEXT)")
            db.execSQL(
                "CREATE TABLE sessions (start_ts INTEGER, end_ts INTEGER, type TEXT, status TEXT, calories REAL, " +
                    "strain REAL, max_hr INTEGER, avg_hr INTEGER, steps INTEGER)",
            )
            db.execSQL("CREATE TABLE journal (date TEXT, tags_json TEXT, note TEXT)")
            db.execSQL("CREATE TABLE decoded_onehz (ts_ms INTEGER, hr INTEGER, ax REAL, ay REAL, az REAL, hr_valid INTEGER)")
            fun day(id: String, source: String, onset: Long) = db.execSQL(
                "INSERT INTO day_result VALUES (?, 113, ?, ?)",
                arrayOf(
                    id,
                    """{"source":"$source","scalars":{"rhr":52,"rmssd":60.5,"readiness":70,"strain":10.5,
                       "tst_min":420,"efficiency":90,"deep_min":90,"rem_min":100,"light_min":230}}""",
                    """{"onset_ms":${onset * 1000},"offset_ms":${(onset + 28_000) * 1000}}""",
                ),
            )
            day("2026-03-01", "whoop_export", 1_772_323_200)
            day("2026-03-02", "openstrap", 1_772_409_600)
            db.execSQL("INSERT INTO sessions VALUES (1772380000, 1772383600, 'padel', 'done', 500, 10.5, 170, 140, NULL)")
            db.execSQL("""INSERT INTO journal VALUES ('2026-03-01', '["caffeine"]', '')""")
            db.execSQL("INSERT INTO decoded_onehz VALUES (1772330000000, 55, 0.0, 0.0, 1.0, 1)")
            db.execSQL("INSERT INTO decoded_onehz VALUES (1772330001000, 56, 900.0, 0.0, 0.0, 1)")
        }
        return file
    }

    @Test fun importsDaysSleepsWorkoutsJournalAndSamples() = runBlocking {
        val summary = OpenStrapImporter.importFile(backup(), repo())
        assertEquals(2, summary.counts["dailyMetric"])
        assertEquals(2, summary.counts["sleepSession"])
        assertEquals(1, summary.counts["workout"])
        assertEquals(1, summary.counts["journal"])
        // Two heart-rate samples and one gravity sample: the second vector is raw counts, not g.
        assertEquals(3, summary.counts["samples"])
        val days = repo().days("my-whoop").associateBy { it.day }
        assertEquals(0.9, days.getValue("2026-03-01").efficiency!!, 1e-9)
        assertEquals(50.0, days.getValue("2026-03-01").strain!!, 1e-9)
        assertEquals(70.0, days.getValue("2026-03-01").recovery!!, 1e-9)
        // OpenStrap's own scores are not Ridge's.
        assertNull(days.getValue("2026-03-02").recovery)
        assertNull(days.getValue("2026-03-02").strain)
        assertEquals(2, repo().metricSeriesKeyCount(OpenStrapImporter.SOURCE_ID, OpenStrapImporter.DAY_KEY))
    }

    @Test fun whatIsAlreadyHereIsKeptAndASecondImportAddsNothing() = runBlocking {
        repo().upsertDailyMetrics(listOf(DailyMetric("my-whoop", "2026-03-01", restingHr = 48)))
        OpenStrapImporter.importFile(backup(), repo())
        val day = repo().days("my-whoop").first { it.day == "2026-03-01" }
        assertEquals(48, day.restingHr)
        assertEquals(60.5, day.avgHrv!!, 1e-9)
        val again = OpenStrapImporter.importFile(file, repo())
        assertEquals("Your OpenStrap history is already here.", again.message)
        assertEquals(1, repo().workouts("my-whoop", 0, Long.MAX_VALUE, 100).size)
    }

    @Test fun anotherFileIsRefused() = runBlocking {
        file.writeText("not a database")
        val summary = OpenStrapImporter.importFile(file, repo())
        assertTrue(summary.counts.isEmpty())
        assertEquals("That file is not an OpenStrap Edge backup.", summary.message)
    }

    /** A real or generated export, never committed: point `NOOP_OPENSTRAP_FIXTURE` at it. */
    @Test fun aSuppliedExportImports() = runBlocking {
        val path = System.getenv("NOOP_OPENSTRAP_FIXTURE")
        assumeTrue("NOOP_OPENSTRAP_FIXTURE not set", path != null)
        val summary = OpenStrapImporter.importFile(File(path!!), repo())
        println("OPENSTRAP ${File(path).name}: ${summary.message} ${summary.counts} ${summary.firstDay}..${summary.lastDay}")
        assertTrue(summary.totalRows > 0)
    }
}
