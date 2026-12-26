package com.noop.ui

import android.content.SharedPreferences
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.MindfulnessSessionRecord
import com.noop.analytics.AchievementCatalog
import com.noop.analytics.MindAnalytics
import com.noop.data.AchievementRow
import com.noop.data.GoalEventRow
import com.noop.data.GoalRow
import com.noop.data.MindSessionRow
import com.noop.ingest.HealthConnectImporter
import com.noop.ingest.HealthConnectImporter.ImportCategory
import com.noop.ingest.MindfulnessHealthConnectBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * RS-12p3 regression tests:
 *  - Bug 1: Clearing all notifications drops unread counts to 0 AND dismisses achieved goal/badge
 *    cards persistently across recomputation / restart, while still allowing newly unlocked badges.
 *  - Bug 2: Health Connect mindfulness sessions (e.g. Headspace) survive the RS-11h category split,
 *    import with source app attribution, and flow through Mind, Trends, and Today queries.
 */
class Rs12p3BadgesAndHcMindTest {

    // MARK: - Bug 1: Cleared notifications & badges

    @Test
    fun clearAllClearsUpdatesAndAchievedBadgesAndSurvivesReload() {
        val prefs = InMemorySharedPreferences()
        val store = UpdateStore.createForTest(prefs)

        store.post(
            UpdateItem(
                id = "upd-1",
                kind = UpdateKind.READING,
                title = "New data added",
                message = "2 days added",
                date = 1_766_000_000_000L,
            ),
        )
        store.post(
            UpdateItem(
                id = "upd-2",
                kind = UpdateKind.WHATS_NEW,
                title = "What's new",
                message = "Release notes",
                date = 1_766_000_100_000L,
            ),
        )
        assertEquals(2, store.unreadCount)

        val firstBadgeId = AchievementCatalog.ALL.first().id
        val secondBadgeId = AchievementCatalog.ALL[1].id
        val goal = GoalRow(
            id = "g-1",
            kind = GoalRow.KIND_WEEKLY,
            title = "Weekly mindfulness",
            metricKey = "mindful_minutes",
            comparator = GoalRow.COMP_GTE,
            target = 30.0,
            unit = "min",
            cadence = GoalRow.CADENCE_WEEKLY,
            startDate = "2026-12-01",
            status = GoalRow.STATUS_ACTIVE,
            createdAt = 1_765_000_000L,
            updatedAt = 1_765_000_000L,
        )
        val achieved = buildAchievedNotificationItems(
            achievements = listOf(
                AchievementRow(
                    id = firstBadgeId,
                    tier = AchievementRow.TIER_BRONZE,
                    unlockedAt = 1_766_000_000L,
                    progress = 1.0,
                    updatedAt = 1_766_000_000L,
                ),
            ),
            goals = listOf(goal),
            goalEvents = listOf(
                GoalEventRow(
                    id = "ev-42",
                    goalId = goal.id,
                    type = GoalEventRow.TYPE_REACHED,
                    at = 1_766_000_050L,
                ),
            ),
        )
        assertEquals(2, achieved.size)
        assertEquals(2, store.filterVisibleAchieved(achieved).size)

        // Tap "Clear all"
        store.clearAll(achieved.map { it.id })

        assertTrue(store.items.isEmpty())
        assertEquals(0, store.unreadCount)
        assertTrue(store.filterVisibleAchieved(achieved).isEmpty())

        // Simulate app restart / sheet reopen / recomputation from the same SharedPreferences
        val reloaded = UpdateStore.createForTest(prefs)
        assertTrue(reloaded.items.isEmpty())
        assertEquals(0, reloaded.unreadCount)
        assertTrue(reloaded.filterVisibleAchieved(achieved).isEmpty())

        // A future newly-unlocked badge still appears while previously cleared badges stay dismissed
        val withNewBadge = buildAchievedNotificationItems(
            achievements = listOf(
                AchievementRow(
                    id = firstBadgeId,
                    tier = AchievementRow.TIER_BRONZE,
                    unlockedAt = 1_766_000_000L,
                    progress = 1.0,
                    updatedAt = 1_766_000_000L,
                ),
                AchievementRow(
                    id = secondBadgeId,
                    tier = AchievementRow.TIER_SILVER,
                    unlockedAt = 1_766_010_000L,
                    progress = 1.0,
                    updatedAt = 1_766_010_000L,
                ),
            ),
            goals = listOf(goal),
            goalEvents = listOf(
                GoalEventRow(
                    id = "ev-42",
                    goalId = goal.id,
                    type = GoalEventRow.TYPE_REACHED,
                    at = 1_766_000_050L,
                ),
            ),
        )
        val visibleAfterNew = reloaded.filterVisibleAchieved(withNewBadge)
        assertEquals(1, visibleAfterNew.size)
        assertEquals("ach:$secondBadgeId", visibleAfterNew.single().id)
    }

    @Test
    fun clearAllWithOnlyAchievedBadgesDismissesThemWithoutUpdateItems() {
        val prefs = InMemorySharedPreferences()
        val store = UpdateStore.createForTest(prefs)
        val badgeId = AchievementCatalog.ALL.first().id
        val achieved = buildAchievedNotificationItems(
            achievements = listOf(
                AchievementRow(
                    id = badgeId,
                    tier = AchievementRow.TIER_BRONZE,
                    unlockedAt = 1_766_000_000L,
                    progress = 1.0,
                    updatedAt = 1_766_000_000L,
                ),
            ),
            goals = emptyList(),
            goalEvents = emptyList(),
        )
        assertTrue(store.items.isEmpty())
        assertEquals(1, store.filterVisibleAchieved(achieved).size)

        store.clearAll(achieved.map { it.id })

        assertEquals(0, store.unreadCount)
        assertTrue(store.filterVisibleAchieved(achieved).isEmpty())
        assertTrue(UpdateStore.createForTest(prefs).filterVisibleAchieved(achieved).isEmpty())
    }

    // MARK: - Bug 2: Health Connect Headspace mindfulness sessions

    @Test
    fun mindfulnessSplitMigrationEnablesMindfulnessForExistingRecoveryOrGrantedUsers() {
        val mindfulPerm = HealthPermission.getReadPermission(MindfulnessSessionRecord::class)

        // Existing user who had RECOVERY selected before RS-11h split mindfulness out
        val migratedFromRecovery = HealthConnectImporter.migrateMindfulnessSplit(
            stored = setOf(ImportCategory.RECOVERY, ImportCategory.ACTIVITY),
            granted = emptySet(),
            alreadyMigrated = false,
        )
        assertTrue(ImportCategory.MINDFULNESS in migratedFromRecovery)

        // Existing user who granted READ_MINDFULNESS in Android Health Connect
        val migratedFromGrant = HealthConnectImporter.migrateMindfulnessSplit(
            stored = setOf(ImportCategory.ACTIVITY),
            granted = setOf(mindfulPerm),
            alreadyMigrated = false,
        )
        assertTrue(ImportCategory.MINDFULNESS in migratedFromGrant)
        assertTrue(
            MindfulnessSessionRecord::class in HealthConnectImporter.readableRecordTypes(
                migratedFromGrant,
                setOf(mindfulPerm),
            ),
        )

        // Once migrated, an explicit opt-out is respected
        val respectedOptOut = HealthConnectImporter.migrateMindfulnessSplit(
            stored = setOf(ImportCategory.RECOVERY),
            granted = setOf(mindfulPerm),
            alreadyMigrated = true,
        )
        assertFalse(ImportCategory.MINDFULNESS in respectedOptOut)
    }

    @Test
    fun headspaceMindfulnessRecordImportsWithSourceLabelAndFlowsToMindTrendsAndToday() {
        val offset = ZoneOffset.ofHours(4)
        val start = Instant.parse("2026-12-23T06:00:00Z") // 10:00 local (+04:00) on 2026-12-23
        val end = start.plusSeconds(600) // 10 min

        val headspaceRecord = MindfulnessHealthConnectBridge.ExternalMindfulnessRecord(
            hcRecordId = "hs-rec-001",
            clientRecordId = null,
            startedAtSec = start.epochSecond,
            endedAtSec = end.epochSecond,
            title = "Morning Reset",
            sourcePackage = "com.getsomeheadspace.android",
            startZoneOffset = offset,
            sessionType = MindfulnessSessionRecord.MINDFULNESS_SESSION_TYPE_MEDITATION,
        )

        val plan = MindfulnessHealthConnectBridge.planImport(
            external = listOf(headspaceRecord),
            existing = emptyList(),
            zone = ZoneOffset.UTC,
            nowSec = end.epochSecond,
        )

        assertEquals(1, plan.toInsert.size)
        val row = plan.toInsert.single()
        assertEquals("2026-12-23", row.day)
        assertEquals(600, row.durationSec)
        assertEquals(MindSessionRow.KIND_MEDITATION, row.kind)
        assertEquals(MindSessionRow.SOURCE_HEALTH_CONNECT, row.source)
        assertEquals("Headspace", row.protocolId)
        assertEquals("hs-rec-001", row.hcRecordId)

        // Mind page analytics (weekly rhythm + 14-day chart)
        val today = LocalDate.of(2026, 12, 23)
        val rhythm = MindAnalytics.computeRhythm(plan.toInsert, today = today)
        assertEquals(1, rhythm.daysThisWeek)
        assertEquals(10, rhythm.minutesThisWeek)

        val chart = MindAnalytics.compute14DayBars(plan.toInsert, today = today)
        assertEquals(10, chart.totalMinutes)
        assertEquals(1, chart.totalSessions)
        assertEquals(10, chart.bars.last().importedMinutes)
        assertEquals(0, chart.bars.last().ridgeMinutes)

        // Today mindful widget qualifying minutes
        val todayMindfulMin = MindAnalytics.qualifyingSessions(plan.toInsert)
            .filter { it.day == "2026-12-23" }
            .sumOf { Math.round(it.durationSec / 60.0).toInt().coerceAtLeast(1) }
        assertEquals(10, todayMindfulMin)

        // Re-importing the same Headspace record is idempotent
        val secondPlan = MindfulnessHealthConnectBridge.planImport(
            external = listOf(headspaceRecord),
            existing = plan.toInsert,
            zone = ZoneOffset.UTC,
            nowSec = end.epochSecond + 60,
        )
        assertTrue(secondPlan.toInsert.isEmpty())
        assertEquals(1, secondPlan.skippedDuplicates)
    }

    @Test
    fun mindfulnessSessionTypeAndSourceLabelsMapCleanly() {
        assertEquals(
            MindSessionRow.KIND_BREATHE,
            MindfulnessHealthConnectBridge.kindFor(MindfulnessSessionRecord.MINDFULNESS_SESSION_TYPE_BREATHING),
        )
        assertEquals(
            MindSessionRow.KIND_UNGUIDED,
            MindfulnessHealthConnectBridge.kindFor(MindfulnessSessionRecord.MINDFULNESS_SESSION_TYPE_UNGUIDED),
        )
        assertEquals(
            MindSessionRow.KIND_MEDITATION,
            MindfulnessHealthConnectBridge.kindFor(MindfulnessSessionRecord.MINDFULNESS_SESSION_TYPE_MEDITATION),
        )
        assertEquals("Headspace", MindfulnessHealthConnectBridge.sourceAppLabel("com.getsomeheadspace.android"))
        assertEquals("Calm", MindfulnessHealthConnectBridge.sourceAppLabel("com.calm.android"))
        assertEquals("Insight Timer", MindfulnessHealthConnectBridge.sourceAppLabel("com.spotlightsix.zentimerlite2"))
        assertNull(MindfulnessHealthConnectBridge.sourceAppLabel(null))
        assertNull(MindfulnessHealthConnectBridge.sourceAppLabel("com.example.unknown"))
    }

    /** Lightweight JVM-only [SharedPreferences] fake for pure unit testing [UpdateStore]. */
    private class InMemorySharedPreferences : SharedPreferences {
        private val map = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = HashMap(map)
        override fun getString(key: String?, defValue: String?): String? = map[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (map[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = map[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = map[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = map[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply {
                if (key != null) pending[key] = values?.toSet()
            }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = null }
            override fun clear() = apply { clearAll = true }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clearAll) map.clear()
                for ((k, v) in pending) {
                    if (v == null) map.remove(k) else map[k] = v
                }
            }
        }
    }
}
