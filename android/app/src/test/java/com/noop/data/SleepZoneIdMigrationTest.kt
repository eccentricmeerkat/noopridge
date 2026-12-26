package com.noop.data

import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the Room v41 → v42 schema migration for RS-8-06 (`SleepSession.zoneId`).
 */
class SleepZoneIdMigrationTest {

    @Test fun `sleep session defaults zoneId to null`() {
        val s = SleepSession(deviceId = "d", startTs = 1_700_000_000L, endTs = 1_700_028_800L)
        assertNull(s.zoneId)
    }

    @Test fun `migration 41 to 42 adds nullable TEXT zoneId column on sleepSession`() {
        assertTrue(WhoopDatabase.SCHEMA_VERSION >= 42)
        assertEquals(41, WhoopDatabase.MIGRATION_41_42.startVersion)
        assertEquals(42, WhoopDatabase.MIGRATION_41_42.endVersion)
        assertTrue(WhoopDatabase.ALL_MIGRATIONS.any { it === WhoopDatabase.MIGRATION_41_42 })
        assertEquals(
            "ALTER TABLE `sleepSession` ADD COLUMN `zoneId` TEXT",
            WhoopDatabase.SLEEP_ZONE_ID_MIGRATION_SQL,
        )
    }

    @Test fun `migration 41 to 42 runs the expected DDL`() {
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

        WhoopDatabase.MIGRATION_41_42.migrate(db)
        assertEquals(listOf("ALTER TABLE `sleepSession` ADD COLUMN `zoneId` TEXT"), executed)
    }

    @Test fun `migration 41 to 42 is a no-op when zoneId already exists`() {
        val executed = mutableListOf<String>()
        var row = -1
        val cursor = java.lang.reflect.Proxy.newProxyInstance(
            android.database.Cursor::class.java.classLoader,
            arrayOf(android.database.Cursor::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getColumnIndex" -> if (args?.firstOrNull() == "name") 0 else -1
                "moveToNext" -> { row += 1; row == 0 }
                "getString" -> "zoneId"
                "close" -> null
                else -> null
            }
        } as android.database.Cursor

        val db = java.lang.reflect.Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            when (method.name) {
                "query" -> cursor
                "execSQL" -> { if (!args.isNullOrEmpty()) executed.add(args[0] as String); null }
                else -> null
            }
        } as SupportSQLiteDatabase

        WhoopDatabase.MIGRATION_41_42.migrate(db)
        assertTrue(executed.isEmpty())
    }

    @Test fun `upsert policy preserves existing zoneId and backfills only when null`() {
        val existingWithZone = SleepSession(
            deviceId = "d",
            startTs = 1_700_000_000L,
            endTs = 1_700_028_800L,
            stagesJSON = """[{"start":1700000000,"end":1700028800,"stage":"light"}]""",
            zoneId = "Europe/London",
        )
        val candidateDifferentZone = existingWithZone.copy(zoneId = "Asia/Dubai")
        val mergedKeep = SleepSessionUpsertPolicy.merge(existingWithZone, candidateDifferentZone)
        assertEquals("Europe/London", mergedKeep?.zoneId)

        val candidateNullZone = existingWithZone.copy(zoneId = null)
        val mergedKeepOverNull = SleepSessionUpsertPolicy.merge(existingWithZone, candidateNullZone)
        assertEquals("Europe/London", mergedKeepOverNull?.zoneId)

        val existingLegacy = existingWithZone.copy(zoneId = null)
        val mergedBackfill = SleepSessionUpsertPolicy.merge(existingLegacy, candidateDifferentZone)
        assertEquals("Asia/Dubai", mergedBackfill?.zoneId)
    }
}
