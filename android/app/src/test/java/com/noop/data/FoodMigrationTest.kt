package com.noop.data

import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the Room v42 -> v43 additive schema migration for Ridge-S4 (`foodEntry` + `foodDay`).
 */
class FoodMigrationTest {

    @Test
    fun `foodEntry defaults optional nutrient fields to null`() {
        val entry = FoodEntry(
            hcRecordId = "rec-1",
            day = "2026-12-09",
            startTs = 1_765_265_400L,
            endTs = 1_765_267_200L,
            sourcePackage = "com.cronometer.android",
            updatedAt = 1_765_267_200L,
        )
        assertEquals(0, entry.mealType)
        assertNull(entry.name)
        assertNull(entry.energyKcal)
        assertNull(entry.micronutrientsJson)
    }

    @Test
    fun `migration 42 to 43 is registered and matches schema version`() {
        assertTrue(WhoopDatabase.SCHEMA_VERSION >= 43)
        assertEquals(42, WhoopDatabase.MIGRATION_42_43.startVersion)
        assertEquals(43, WhoopDatabase.MIGRATION_42_43.endVersion)
        assertTrue(WhoopDatabase.ALL_MIGRATIONS.any { it === WhoopDatabase.MIGRATION_42_43 })
        assertEquals(3, WhoopDatabase.FOOD_MIGRATION_SQL.size)
    }

    @Test
    fun `migration 42 to 43 executes expected additive DDL statements`() {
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

        WhoopDatabase.MIGRATION_42_43.migrate(db)

        assertEquals(WhoopDatabase.FOOD_MIGRATION_SQL, executed)
        assertTrue(executed[0].startsWith("CREATE TABLE IF NOT EXISTS `foodEntry`"))
        assertTrue(executed[1].startsWith("CREATE INDEX IF NOT EXISTS `idx_foodEntry_day`"))
        assertTrue(executed[2].startsWith("CREATE TABLE IF NOT EXISTS `foodDay`"))
    }
}
