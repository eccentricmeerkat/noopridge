package com.noop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Plain-JVM contract tests for Room MIGRATION_42_43 (`mindSession` table, Ridge-S5).
 */
class MindSessionMigrationTest {

    @Test
    fun migrationHasCorrectVersionsAndIsRegistered() {
        val m = WhoopDatabase.MIGRATION_43_44
        assertEquals(43, m.startVersion)
        assertEquals(44, m.endVersion)
        assertTrue(
            "MIGRATION_43_44 must be registered in WhoopDatabase.ALL_MIGRATIONS",
            WhoopDatabase.ALL_MIGRATIONS.any { it.startVersion == 43 && it.endVersion == 44 },
        )
    }

    @Test
    fun createTableSqlMatchesEntityContractAndColumnOrder() {
        val sql = WhoopDatabase.MIND_SESSION_CREATE_SQL
        assertTrue(sql.startsWith("CREATE TABLE IF NOT EXISTS `mindSession`"))
        val expectedColumns = listOf(
            "`id` TEXT NOT NULL",
            "`day` TEXT NOT NULL",
            "`startedAt` INTEGER NOT NULL",
            "`endedAt` INTEGER NOT NULL",
            "`durationSec` INTEGER NOT NULL",
            "`kind` TEXT NOT NULL",
            "`protocolId` TEXT",
            "`source` TEXT NOT NULL",
            "`hcRecordId` TEXT",
            "`clientRecordId` TEXT",
            "`createdAt` INTEGER NOT NULL",
            "PRIMARY KEY(`id`)",
        )
        var cursor = 0
        for (col in expectedColumns) {
            val idx = sql.indexOf(col, startIndex = cursor)
            assertTrue("Expected column fragment '$col' in order in: $sql", idx >= cursor)
            cursor = idx + col.length
        }
    }

    @Test
    fun indexSqlCreatesDayAndHcRecordIdIndices() {
        val indices = WhoopDatabase.MIND_SESSION_INDEX_SQL
        assertEquals(2, indices.size)
        assertTrue(indices.any { it.contains("`idx_mindSession_day`") && it.contains("(`day`)") })
        assertTrue(indices.any { it.contains("`idx_mindSession_hcRecordId`") && it.contains("(`hcRecordId`)") })
    }

    @Test
    fun backupSettingsWhitelistIncludesMindPrefsAndExcludesHcWriteback() {
        assertTrue(MindPrefs.KEY_WEEKLY_TARGET_DAYS in BackupSettingsCodec.WHITELIST)
        assertTrue(MindPrefs.KEY_REMINDER_TIME in BackupSettingsCodec.WHITELIST)
        assertTrue(
            "mind.hcWriteback is device-specific and must NEVER be backed up",
            MindPrefs.KEY_HC_WRITEBACK !in BackupSettingsCodec.WHITELIST,
        )
    }
}
