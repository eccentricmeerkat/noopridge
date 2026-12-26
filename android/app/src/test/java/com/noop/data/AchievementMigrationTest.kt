package com.noop.data

import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the Room v45 -> v46 additive schema migration for Ridge-S12 (`achievement`)
 * and verifies [AchievementRow] defaults and tier tokens.
 */
class AchievementMigrationTest {

    @Test
    fun `achievement entity defaults optional columns cleanly`() {
        val row = AchievementRow(
            id = "steps_day_10k",
            tier = AchievementRow.TIER_BLUE,
            updatedAt = 1_765_238_400L,
        )
        assertNull(row.unlockedAt)
        assertFalse(row.isUnlocked)
        assertEquals(0.0, row.progress, 0.0)
        assertNull(row.bestValue)
        assertFalse(row.notified)
        assertEquals(listOf("blue", "bronze", "silver", "gold", "platinum"), AchievementRow.ALL_TIERS)
    }

    @Test
    fun `migration 45 to 46 is registered and reaches schema version`() {
        assertTrue(WhoopDatabase.SCHEMA_VERSION >= 46)
        assertEquals(45, WhoopDatabase.MIGRATION_45_46.startVersion)
        assertEquals(46, WhoopDatabase.MIGRATION_45_46.endVersion)
        assertTrue(WhoopDatabase.ALL_MIGRATIONS.any { it === WhoopDatabase.MIGRATION_45_46 })
        assertEquals(3, WhoopDatabase.ACHIEVEMENT_MIGRATION_SQL.size)
    }

    @Test
    fun `migration 45 to 46 executes expected additive DDL statements`() {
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

        WhoopDatabase.MIGRATION_45_46.migrate(db)

        assertEquals(WhoopDatabase.ACHIEVEMENT_MIGRATION_SQL, executed)
        assertTrue(executed[0].startsWith("CREATE TABLE IF NOT EXISTS `achievement`"))
        assertTrue(executed[0].contains("`id` TEXT NOT NULL"))
        assertTrue(executed[0].contains("`tier` TEXT NOT NULL"))
        assertTrue(executed[0].contains("`unlockedAt` INTEGER"))
        assertTrue(executed[0].contains("`progress` REAL NOT NULL"))
        assertTrue(executed[0].contains("`bestValue` REAL"))
        assertTrue(executed[0].contains("`notified` INTEGER NOT NULL"))
        assertTrue(executed[0].contains("`updatedAt` INTEGER NOT NULL"))
        assertTrue(executed[1].startsWith("CREATE INDEX IF NOT EXISTS `idx_achievement_tier`"))
        assertTrue(executed[2].startsWith("CREATE INDEX IF NOT EXISTS `idx_achievement_unlockedAt`"))
    }
}
