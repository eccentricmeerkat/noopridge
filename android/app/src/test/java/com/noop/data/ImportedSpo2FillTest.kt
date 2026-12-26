package com.noop.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.noop.ui.vitalTileValues
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * RS-5d: a phone import's SpO₂ reaches the merged days on a night the strap also recorded. Health Connect only puts SpO₂
 * on the strap's daily row when the strap has no row that day, so on a worn night the reading was dropped; it is now kept
 * as a "spo2" series and fills the blank.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImportedSpo2FillTest {

    private val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, WhoopDatabase::class.java)
        .allowMainThreadQueries().build()
    private val repo = WhoopRepository(db.whoopDao())

    @After fun close() = db.close()

    private fun series(source: String, day: String, v: Double) = MetricSeriesRow(source, day, WhoopRepository.SPO2_SERIES_KEY, v)

    @Test fun healthConnectFillsAStrapNightWithNoSpo2() {
        val days = listOf(DailyMetric("my-whoop-noop", "2026-12-10", recovery = 60.0))
        val filled = WhoopRepository.fillImportedSpo2(days, mapOf("2026-12-10" to 96.4))
        assertEquals(96.4, filled.single().spo2Pct!!, 0.0)
        assertEquals(60.0, filled.single().recovery!!, 0.0)
    }

    @Test fun aMeasuredValueOnTheRowIsKept() {
        val days = listOf(DailyMetric("my-whoop", "2026-12-10", spo2Pct = 97.0))
        assertEquals(97.0, WhoopRepository.fillImportedSpo2(days, mapOf("2026-12-10" to 94.0)).single().spo2Pct!!, 0.0)
    }

    @Test fun noDayIsInventedAndNoImportLeavesTheListAlone() {
        val days = listOf(DailyMetric("my-whoop-noop", "2026-12-10"))
        assertNull(WhoopRepository.fillImportedSpo2(days, mapOf("2026-12-09" to 95.0)).single().spo2Pct)
        assertEquals(1, WhoopRepository.fillImportedSpo2(days, mapOf("2026-12-09" to 95.0)).size)
        assertSame(days, WhoopRepository.fillImportedSpo2(days, emptyMap()))
    }

    @Test fun appleHealthWinsOverHealthConnectOnTheSameDay() {
        val byDay = WhoopRepository.importedSpo2ByDay(
            apple = listOf(series(WhoopRepository.APPLE_HEALTH_SOURCE, "2026-12-10", 98.0)),
            healthConnect = listOf(
                series(WhoopRepository.HEALTH_CONNECT_SOURCE, "2026-12-10", 95.0),
                series(WhoopRepository.HEALTH_CONNECT_SOURCE, "2026-12-09", 96.0),
            ),
        )
        assertEquals(mapOf("2026-12-10" to 98.0, "2026-12-09" to 96.0), byDay)
    }

    @Test fun theMergedReadsCarryTheImportedReading() = runBlocking {
        repo.upsertDailyMetrics(listOf(DailyMetric("my-whoop-noop", "2026-12-10", recovery = 60.0, totalSleepMin = 420.0)))
        repo.upsertMetricSeries(listOf(series(WhoopRepository.HEALTH_CONNECT_SOURCE, "2026-12-10", 96.4)))
        assertEquals(96.4, repo.daysMerged("my-whoop").single().spo2Pct!!, 0.0)
        assertEquals(96.4, repo.recentDaysMergedFlow("my-whoop").first().single().spo2Pct!!, 0.0)
        assertEquals(96.4, repo.daysMergedFlow("my-whoop").first().single().spo2Pct!!, 0.0)
    }

    @Test fun todayShowsTheImportedReadingNotTheStrapEstimate() {
        val day = WhoopRepository.fillImportedSpo2(
            listOf(DailyMetric("my-whoop-noop", "2026-12-10")), mapOf("2026-12-10" to 96.4),
        ).single()
        val tiles = vitalTileValues(day, null, null, null, mapOf("2026-12-10" to 93.0))
        assertEquals(96.4, tiles.spo2!!, 0.0)
        assertFalse(tiles.spo2IsEstimate)
        assertEquals("2026-12-10", tiles.spo2Day)
    }
}
