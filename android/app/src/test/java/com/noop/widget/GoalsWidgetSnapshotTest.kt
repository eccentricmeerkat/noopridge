package com.noop.widget

import com.noop.analytics.GoalEngine
import com.noop.data.GoalRow
import com.noop.ui.UnitSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Unit tests for [GoalsWidgetSnapshotStore] (`R2-S11-04`, `R2-S11-05`). */
class GoalsWidgetSnapshotTest {

    private val period = GoalEngine.PeriodBounds(
        start = LocalDate.of(2026, 12, 7),
        end = LocalDate.of(2026, 12, 13),
    )

    private fun progress(
        id: String,
        title: String,
        metricKey: String,
        kind: String = GoalRow.KIND_WEEKLY,
        value: Double? = 3.0,
        target: Double = 5.0,
        unit: String = "days",
        status: GoalEngine.PaceStatus = GoalEngine.PaceStatus.ON_TRACK,
        goalStatus: String = GoalRow.STATUS_ACTIVE,
        sortOrder: Int = 0,
    ): GoalEngine.GoalProgress {
        val g = GoalRow(
            id = id,
            kind = kind,
            title = title,
            metricKey = metricKey,
            target = target,
            unit = unit,
            cadence = if (kind == GoalRow.KIND_MONTHLY) GoalRow.CADENCE_MONTHLY else GoalRow.CADENCE_WEEKLY,
            startDate = "2026-12-07",
            status = goalStatus,
            sortOrder = sortOrder,
            createdAt = 1_700_000_000L,
            updatedAt = 1_700_000_000L,
        )
        val hasData = value != null
        val frac = if (hasData && target > 0.0) (value!! / target).toFloat().coerceIn(0f, 1f) else 0f
        return GoalEngine.GoalProgress(
            goal = g,
            period = period,
            value = value,
            hasData = hasData,
            met = status == GoalEngine.PaceStatus.REACHED,
            progressFraction = frac,
            paceFraction = 0.5f,
            status = status,
            currentStreak = 2,
            bestStreak = 4,
            daysLeft = 3,
            history = emptyList(),
        )
    }

    @Test
    fun `empty progress list yields clean empty snapshot and round-trips through JSON`() {
        val snap = GoalsWidgetSnapshotStore.fromProgress(emptyList(), paused = false, nowMs = 12345L)
        assertTrue(snap.isEmpty)
        assertEquals(0, snap.activeCount)
        assertEquals(0, snap.items.size)

        val decoded = GoalsWidgetSnapshotStore.decode(GoalsWidgetSnapshotStore.encode(snap))
        assertEquals(snap, decoded)
    }

    @Test
    fun `malformed or null JSON decodes safely to empty snapshot`() {
        assertTrue(GoalsWidgetSnapshotStore.decode(null).isEmpty)
        assertTrue(GoalsWidgetSnapshotStore.decode("").isEmpty)
        assertTrue(GoalsWidgetSnapshotStore.decode("{not-valid-json").isEmpty)
    }

    @Test
    fun `fromProgress prioritizes weekly over monthly caps at 4 items and excludes archived`() {
        val list = listOf(
            progress("m1", "Monthly distance", GoalEngine.METRIC_DISTANCE_KM, kind = GoalRow.KIND_MONTHLY, value = 40.0, target = 80.0, unit = "km"),
            progress("w1", "Workouts", GoalEngine.METRIC_WORKOUTS_COUNT, value = 3.0, target = 3.0, status = GoalEngine.PaceStatus.REACHED),
            progress("w2", "Sleep nights", GoalEngine.METRIC_SLEEP_NIGHTS_7H, value = 4.0, target = 5.0, status = GoalEngine.PaceStatus.ON_TRACK),
            progress("w3", "Active minutes", GoalEngine.METRIC_ACTIVE_MINUTES, value = 90.0, target = 150.0, status = GoalEngine.PaceStatus.CLOSE),
            progress("w4", "Step days", GoalEngine.METRIC_STEPS_DAILY, value = 1.0, target = 5.0, status = GoalEngine.PaceStatus.BEHIND),
            progress("arch", "Archived goal", GoalEngine.METRIC_REST_DAYS, goalStatus = GoalRow.STATUS_ARCHIVED),
        )

        val snap = GoalsWidgetSnapshotStore.fromProgress(
            progressList = list,
            paused = false,
            nowMs = 999_000L,
            bodyUnit = UnitSystem.METRIC,
            distanceUnit = UnitSystem.METRIC,
        )

        assertEquals(5, snap.activeCount)
        assertEquals(4, snap.weeklyCount)
        assertEquals(2, snap.weeklyOnTrack)
        assertEquals(1, snap.monthlyCount)
        assertEquals(1, snap.monthlyOnTrack)
        assertEquals(3, snap.onTrackCount)
        assertEquals(4, snap.items.size)
        // All 4 slots filled by weekly goals before monthly
        assertTrue(snap.items.all { it.kind == GoalRow.KIND_WEEKLY })

        val roundTripped = GoalsWidgetSnapshotStore.decode(GoalsWidgetSnapshotStore.encode(snap))
        assertEquals(snap.activeCount, roundTripped.activeCount)
        assertEquals(snap.onTrackCount, roundTripped.onTrackCount)
        assertEquals(snap.items.size, roundTripped.items.size)
        assertEquals(snap.items[0].title, roundTripped.items[0].title)
        assertEquals(snap.items[0].countLabel, roundTripped.items[0].countLabel)
    }

    @Test
    fun `distance goal formats through UnitSystem for metric and imperial`() {
        val dist = listOf(
            progress(
                id = "d1",
                title = "Distance",
                metricKey = GoalEngine.METRIC_DISTANCE_KM,
                value = 16.09344,
                target = 32.18688,
                unit = "km",
            ),
        )
        val metricSnap = GoalsWidgetSnapshotStore.fromProgress(dist, distanceUnit = UnitSystem.METRIC)
        val imperialSnap = GoalsWidgetSnapshotStore.fromProgress(dist, distanceUnit = UnitSystem.IMPERIAL)

        assertTrue("Expected km in metric label: ${metricSnap.items[0].countLabel}", metricSnap.items[0].countLabel.contains("km"))
        assertTrue("Expected mi in imperial label: ${imperialSnap.items[0].countLabel}", imperialSnap.items[0].countLabel.contains("mi"))
    }

    @Test
    fun `fingerprint ignores updatedAtMs for battery-saver dedup but detects visible changes`() {
        val base = GoalsWidgetSnapshotStore.fromProgress(
            progressList = listOf(progress("w1", "Workouts", GoalEngine.METRIC_WORKOUTS_COUNT, value = 2.0, target = 3.0)),
            paused = false,
            nowMs = 1_000L,
        )
        val laterSameData = base.copy(updatedAtMs = 99_999L)
        assertEquals(GoalsWidgetSnapshotStore.fingerprint(base), GoalsWidgetSnapshotStore.fingerprint(laterSameData))

        val progressed = GoalsWidgetSnapshotStore.fromProgress(
            progressList = listOf(progress("w1", "Workouts", GoalEngine.METRIC_WORKOUTS_COUNT, value = 3.0, target = 3.0, status = GoalEngine.PaceStatus.REACHED)),
            paused = false,
            nowMs = 99_999L,
        )
        assertNotEquals(GoalsWidgetSnapshotStore.fingerprint(base), GoalsWidgetSnapshotStore.fingerprint(progressed))

        val paused = base.copy(paused = true)
        assertNotEquals(GoalsWidgetSnapshotStore.fingerprint(base), GoalsWidgetSnapshotStore.fingerprint(paused))
    }
}
