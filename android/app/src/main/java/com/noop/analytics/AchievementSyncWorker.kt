package com.noop.analytics

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.noop.data.DailyMetric
import com.noop.data.AppleDaily
import com.noop.data.AchievementPrefs
import com.noop.data.WhoopDatabase
import com.noop.data.WhoopRepository
import java.time.ZoneId

/**
 * Background worker & event-hook runner that evaluates [AchievementEngine] against the local
 * Room store (Ridge-S12 / R2-S12-03).
 *
 * Safe to trigger after any workout save, sleep import, goal period close, or Health Connect sync:
 *  - Uses `ExistingWorkPolicy.KEEP` so bursts of sync events coalesce cleanly.
 *  - First run executes as a silent history backfill (`isBackfill = true`, `notified = true`)
 *    and sets [AchievementPrefs.KEY_BACKFILL_COMPLETED]; later runs emit `notified = false` for
 *    freshly unlocked badges.
 */
class AchievementSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = runCatching {
        evaluateAndPersist(applicationContext)
        Result.success()
    }.getOrElse {
        Result.retry()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "noop_achievement_eval"

        /** Enqueue an idempotent background evaluation pass. */
        fun enqueue(context: Context) {
            val req = OneTimeWorkRequestBuilder<AchievementSyncWorker>().build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, req)
        }

        /**
         * Direct suspend entry point for callers (e.g. `AchievementsScreen` on first open or tests)
         * that want the latest evaluation immediately.
         */
        suspend fun evaluateAndPersist(
            context: Context,
            repo: WhoopRepository = WhoopRepository(WhoopDatabase.get(context)),
            nowEpochSec: Long = System.currentTimeMillis() / 1000L,
            zoneId: ZoneId = ZoneId.systemDefault(),
        ): AchievementEngine.EvaluationResult {
            val isBackfill = !AchievementPrefs.backfillCompleted(context)
            // RS-11d (B11.3): tenure badges earned from imported history were wrong. Clear them once and let the
            // corrected rule (days since install) earn them back honestly. Silent: no pop-up for the clearing.
            val existing = repo.achievementsAll().let { rows ->
                if (AchievementPrefs.tenureFixApplied(context)) rows else {
                    val cleared = rows.map {
                        if (it.id.startsWith("time_on_ridge")) it.copy(unlockedAt = null, progress = 0.0, bestValue = null, notified = true) else it
                    }
                    if (cleared != rows) repo.upsertAchievements(cleared)
                    AchievementPrefs.setTenureFixApplied(context, true)
                    cleared
                }
            }
            // RS-11d (B11.2): the "Welcome to the ridge" rule reads this flag, but nothing ever set it, so the badge
            // could not be earned. It is the same flag the app shell uses to skip onboarding.
            val installed = runCatching {
                val ms = context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime
                java.time.Instant.ofEpochMilli(ms).atZone(zoneId).toLocalDate()
            }.getOrNull()
            val onboarded = com.noop.ui.NoopPrefs.of(context).getBoolean(com.noop.ui.NoopPrefs.KEY_ONBOARDED, false)
            val input = loadInput(repo, onboardingCompleted = onboarded, ridgeSinceDay = installed)
            val result = AchievementEngine.evaluate(
                input = input,
                existingRows = existing,
                nowEpochSec = nowEpochSec,
                isBackfill = isBackfill,
                zoneId = zoneId,
            )
            repo.upsertAchievements(result.rows)
            if (isBackfill) {
                AchievementPrefs.setBackfillCompleted(context, true)
            }
            return result
        }

        /**
         * [daily] with each day that has no strap step count filled from the largest imported one, as the Steps tile
         * does, and a row added for a day only an import knows about.
         */
        internal fun withImportedSteps(
            daily: List<DailyMetric>,
            imported: List<AppleDaily>,
            deviceId: String,
        ): List<DailyMetric> {
            val byDay = imported.filter { (it.steps ?: 0) > 0 }
                .groupBy { it.day }
                .mapValues { (_, rows) -> rows.maxOf { it.steps ?: 0 } }
            val days = daily.mapTo(HashSet()) { it.day }
            val filled = daily.map { if ((it.steps ?: 0) > 0) it else it.copy(steps = byDay[it.day] ?: it.steps) }
            return filled + byDay.filterKeys { it !in days }
                .map { (day, steps) -> DailyMetric(deviceId = deviceId, day = day, steps = steps) }
        }

        /** Load the local Room snapshot needed for [AchievementEngine]. */
        suspend fun loadInput(
            repo: WhoopRepository,
            deviceId: String = "my-whoop",
            onboardingCompleted: Boolean = false,
            ridgeSinceDay: java.time.LocalDate? = null,
        ): AchievementEngine.EvaluationInput {
            // Steps from Health Connect and Apple Health are kept beside the daily rows, not in them.
            val imported = runCatching {
                repo.appleDaily("apple-health", "0000-01-01", "9999-12-31") +
                    repo.appleDaily("health-connect", "0000-01-01", "9999-12-31")
            }.getOrDefault(emptyList())
            val daily = withImportedSteps(repo.daysMerged(deviceId), imported, deviceId)
            val sleeps = repo.sleepSessionsMerged(deviceId, 0L, Long.MAX_VALUE / 2, limit = 10_000)
            val workouts = repo.workoutsUnion(deviceId, 0L, Long.MAX_VALUE / 2, limit = 10_000)
            val mind = repo.mindSessionsAll()
            val goals = repo.goalsAll()
            val goalPeriods = repo.goalPeriodsAll()
            val foodDays = runCatching { repo.foodDaysInRange("0000-01-01", "9999-12-31") }.getOrDefault(emptyList())
            val foodEntries = runCatching { repo.foodEntriesInRange("0000-01-01", "9999-12-31") }.getOrDefault(emptyList())
            val liftSessions = runCatching { repo.liftSessionsSince(0L) }.getOrDefault(emptyList())
            val liftSets = if (liftSessions.isNotEmpty()) {
                runCatching { repo.liftSetsForSessions(liftSessions.map { it.id }) }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            val journal = runCatching { repo.journal(deviceId, "0000-01-01", "9999-12-31") }.getOrDefault(emptyList())
            val hydrationMlByDay = runCatching {
                val manual = repo.metricSeries(HydrationStore.SOURCE_ID, HydrationStore.KEY, "0000-01-01", "9999-12-31")
                val imported = repo.metricSeries(HydrationStore.SOURCE_ID, HydrationStore.KEY_IMPORTED, "0000-01-01", "9999-12-31")
                val map = LinkedHashMap<String, Double>()
                manual.forEach { map[it.day] = (map[it.day] ?: 0.0) + it.value }
                imported.forEach { map[it.day] = (map[it.day] ?: 0.0) + it.value }
                map
            }.getOrDefault(emptyMap())
            val vo2MaxSeries = runCatching {
                repo.metricSeriesComputedUnion(deviceId, "vo2Max", "0000-01-01", "9999-12-31")
                    .map { it.day to it.value }
            }.getOrDefault(emptyList())
            val bodyAgeSeries = runCatching {
                repo.metricSeriesComputedUnion(deviceId, "bodyAge", "0000-01-01", "9999-12-31")
                    .map { it.day to it.value }
            }.getOrDefault(emptyList())
            val climbMByDay = runCatching {
                repo.metricSeriesComputedUnion(deviceId, "elevationGainM", "0000-01-01", "9999-12-31")
                    .associate { it.day to it.value }
            }.getOrDefault(emptyMap())
            val pairedDeviceCount = runCatching { repo.pairedDevices().size }.getOrDefault(0)
            return AchievementEngine.EvaluationInput(
                dailyMetrics = daily,
                sleepSessions = sleeps,
                workouts = workouts,
                mindSessions = mind,
                goals = goals,
                goalPeriods = goalPeriods,
                foodDays = foodDays,
                foodEntries = foodEntries,
                liftSessions = liftSessions,
                liftSets = liftSets,
                journalEntries = journal,
                hydrationMlByDay = hydrationMlByDay,
                climbMByDay = climbMByDay,
                bodyAgeSeries = bodyAgeSeries,
                vo2MaxSeries = vo2MaxSeries,
                pairedDeviceCount = pairedDeviceCount,
                onboardingCompleted = onboardingCompleted,
                ridgeSinceDay = ridgeSinceDay,
            )
        }
    }
}
