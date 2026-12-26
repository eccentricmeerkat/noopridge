package com.noop.data

import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek

/**
 * Pins the Room v44 -> v45 additive schema migration for Ridge-S8 (`goal`, `goalPeriod`, `goalEvent`)
 * and `GoalPrefs.parseWeekStart`.
 */
class GoalMigrationTest {

    @Test
    fun `goal entities default optional columns cleanly`() {
        val goal = GoalRow(
            id = "goal-sleep-7h",
            kind = GoalRow.KIND_WEEKLY,
            title = "Nights of 7 h or more",
            metricKey = "sleep_nights_7h",
            target = 5.0,
            unit = "days",
            cadence = GoalRow.CADENCE_WEEKLY,
            startDate = "2026-12-07",
            createdAt = 1_765_065_600L,
            updatedAt = 1_765_065_600L,
        )
        assertNull(goal.parentGoalId)
        assertNull(goal.mode)
        assertNull(goal.endDate)
        assertEquals(GoalRow.COMP_GTE, goal.comparator)
        assertEquals(GoalRow.STATUS_ACTIVE, goal.status)
        assertEquals(0, goal.sortOrder)

        val period = GoalPeriodRow(
            goalId = goal.id,
            periodStart = "2026-12-07",
            periodEnd = "2026-12-13",
            updatedAt = 1_765_065_600L,
        )
        assertNull(period.value)
        assertFalse(period.met)

        val event = GoalEventRow(
            id = "evt-1",
            goalId = goal.id,
            type = GoalEventRow.TYPE_REACHED,
            at = 1_765_152_000L,
        )
        assertNull(event.metaJson)
    }

    @Test
    fun `migration 44 to 45 is registered and reaches schema version`() {
        assertTrue(WhoopDatabase.SCHEMA_VERSION >= 45)
        assertEquals(44, WhoopDatabase.MIGRATION_44_45.startVersion)
        assertEquals(45, WhoopDatabase.MIGRATION_44_45.endVersion)
        assertTrue(WhoopDatabase.ALL_MIGRATIONS.any { it === WhoopDatabase.MIGRATION_44_45 })
        assertEquals(6, WhoopDatabase.GOALS_MIGRATION_SQL.size)
    }

    @Test
    fun `migration 44 to 45 executes expected additive DDL statements`() {
        val executed = mutableListOf<String>()
        val db = java.lang.reflect.Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executed.add(args[0] as String)
            }
            null
        } as SupportSQLiteDatabase

        WhoopDatabase.MIGRATION_44_45.migrate(db)

        assertEquals(WhoopDatabase.GOALS_MIGRATION_SQL, executed)
        assertTrue(executed[0].startsWith("CREATE TABLE IF NOT EXISTS `goal`"))
        assertTrue(executed[1].startsWith("CREATE TABLE IF NOT EXISTS `goalPeriod`"))
        assertTrue(executed[2].startsWith("CREATE TABLE IF NOT EXISTS `goalEvent`"))
        assertTrue(executed[3].startsWith("CREATE INDEX IF NOT EXISTS `idx_goal_kind_status`"))
        assertTrue(executed[4].startsWith("CREATE INDEX IF NOT EXISTS `idx_goal_parentGoalId`"))
        assertTrue(executed[5].startsWith("CREATE INDEX IF NOT EXISTS `idx_goalEvent_goalId_at`"))
    }

    @Test
    fun `week start preference parses valid days and defaults to Monday`() {
        assertEquals(DayOfWeek.MONDAY, GoalPrefs.parseWeekStart(null))
        assertEquals(DayOfWeek.MONDAY, GoalPrefs.parseWeekStart(""))
        assertEquals(DayOfWeek.MONDAY, GoalPrefs.parseWeekStart("invalid"))
        assertEquals(DayOfWeek.SUNDAY, GoalPrefs.parseWeekStart("sunday"))
        assertEquals(DayOfWeek.SUNDAY, GoalPrefs.parseWeekStart("SUNDAY"))
        assertEquals(DayOfWeek.SATURDAY, GoalPrefs.parseWeekStart(" Saturday "))
    }
}
