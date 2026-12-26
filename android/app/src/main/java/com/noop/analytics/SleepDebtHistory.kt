package com.noop.analytics

import com.noop.data.DailyMetric
import com.noop.data.MetricSeriesRow
import com.noop.data.WhoopRepository

/**
 * RS-10b: the sleep history one scoring pass reads Charge's debt and streak from, as the Sleep page reads it (an
 * imported night wins over the computed one), with naps and imported debt. Kept out of [IntelligenceEngine] so its
 * scoring method stays inside the instrumented size budget.
 */
internal class SleepDebtHistory private constructor(
    private val sleepByDay: HashMap<String, Double?>,
    private val importedDays: Set<String>,
    private val napByDay: Map<String, Double>,
    private val importedDebtMin: Map<String, Double>,
    private val hrvByDay: HashMap<String, Double?>,
    private val profile: UserProfile,
    private val computedId: String,
) {
    /** What [score] last read, for the diagnostic trace. */
    var last: SleepDebtCharge.Parts? = null
        private set

    /** The parts for [night]; also banked into [rows] for the breakdown page. */
    fun score(night: DailyMetric, rows: MutableList<MetricSeriesRow>): SleepDebtCharge.Parts? {
        val day = night.day
        last = null
        if (day !in importedDays) sleepByDay[day] = night.totalSleepMin
        if (day !in importedDays) hrvByDay[day] = night.avgHrv
        val parts = SleepDebtCharge.parts(
            day, sleepByDay, napByDay, importedDebtMin,
            manualNeedMin = profile.sleepNeedOverrideMin, hrvByDay = hrvByDay,
        ) ?: return null
        last = parts
        rows.add(MetricSeriesRow(computedId, day, SleepDebtCharge.KEY_PCT, parts.sleepPct))
        rows.add(MetricSeriesRow(computedId, day, SleepDebtCharge.KEY_DEBT_MIN, parts.debtMin))
        rows.add(MetricSeriesRow(computedId, day, SleepDebtCharge.KEY_HRV_GUARD, parts.hrvGuard.toDouble()))
        return parts
    }

    companion object {
        suspend fun load(
            repo: WhoopRepository,
            importedDeviceId: String,
            computedId: String,
            scored: List<DayResult>,
            importedDays: Set<String>,
            clock: LocalClock?,
            profile: UserProfile,
        ): SleepDebtHistory {
            val sleepByDay = HashMap<String, Double?>()
            val hrvByDay = HashMap<String, Double?>()
            repo.daysMerged(importedDeviceId).forEach {
                sleepByDay[it.day] = it.totalSleepMin
                hrvByDay[it.day] = it.avgHrv
            }
            scored.map { it.daily }.filter { it.day !in importedDays }.forEach {
                sleepByDay[it.day] = it.totalSleepMin
                hrvByDay[it.day] = it.avgHrv
            }
            val naps = runCatching {
                com.noop.ui.napSleepMinutesByDay(
                    com.noop.ui.loadSleepTabSessions(repo, importedDeviceId),
                    repo.habitualMidsleepSec(importedDeviceId),
                    clock,
                )
            }.getOrDefault(emptyMap())
            val debt = repo.metricSeries("my-whoop", "sleep_debt_min", "0000-00-00", "9999-99-99")
                .associate { it.day to it.value }
            return SleepDebtHistory(sleepByDay, importedDays, naps, debt, hrvByDay, profile, computedId)
        }
    }
}
