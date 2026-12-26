package com.noop.analytics

import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * RS-10b: what sleep adds to or takes from Charge, in points. It replaces Charge's Rest-composite term with Hours vs
 * needed and a penalty for sleep debt, and damps a one-night HRV rebound. Android only; the Swift scorer still uses
 * the Rest term.
 */
object SleepDebtCharge {

    const val KEY_PCT = "sleep_charge_pct"
    const val KEY_DEBT_MIN = "sleep_charge_debt_min"
    const val KEY_HRV_GUARD = "sleep_charge_hrv_guard"

    private const val BASELINE_PCT = 85.0
    private const val POINTS_PER_PCT = 0.25
    private const val PENALTY_PER_HOUR_SQUARED = 5.2
    private const val PENALTY_CAP = 50.0
    private const val MIN_DELTA = -55.0
    private const val MAX_DELTA = 10.0

    private const val HRV_POINTS = 95.0
    private const val HRV_TODAY_SHARE = 0.60
    private const val HRV_WEEK_DAYS = 7L
    private const val HRV_MIN_DAYS = 3

    data class Parts(val sleepPct: Double, val debtMin: Double, val hrvGuard: Int = 0) {
        val nightly: Double get() = (sleepPct - BASELINE_PCT) * POINTS_PER_PCT
        val penalty: Double get() = -minOf(PENALTY_CAP, PENALTY_PER_HOUR_SQUARED * (debtMin / 60.0).pow(2.0))
        val delta: Int get() = (nightly + penalty).coerceIn(MIN_DELTA, MAX_DELTA).roundToInt()
    }

    /** Points (never above zero) that pull a night's HRV 40% of the way back to the week's, when it is above it. */
    fun hrvGuard(hrvToday: Double?, hrvWeekMean: Double?): Int {
        if (hrvToday == null || hrvWeekMean == null || hrvToday <= 0.0 || hrvWeekMean <= 0.0) return 0
        val effective = minOf(hrvToday, HRV_TODAY_SHARE * hrvToday + (1.0 - HRV_TODAY_SHARE) * hrvWeekMean)
        return (HRV_POINTS * ln(effective / hrvToday)).roundToInt()
    }

    /** The mean HRV of the 7 days before [day]; null with fewer than 3 of them. */
    fun hrvWeekMean(hrvByDay: Map<String, Double?>, day: String): Double? {
        val date = runCatching { java.time.LocalDate.parse(day) }.getOrNull() ?: return null
        val week = (1..HRV_WEEK_DAYS).mapNotNull { hrvByDay[date.minusDays(it).toString()]?.takeIf { v -> v > 0.0 } }
        return if (week.size < HRV_MIN_DAYS) null else week.average()
    }

    /**
     * The parts for the night ending on [day], or null when that night has no sleep. [asleepMinByDay] is main sleep
     * only. Naps count from the day before, so nothing logged during [day] changes its figures.
     */
    fun parts(
        day: String,
        asleepMinByDay: Map<String, Double?>,
        napMinByDay: Map<String, Double> = emptyMap(),
        importedDebtMin: Map<String, Double> = emptyMap(),
        manualNeedMin: Int? = null,
        hrvByDay: Map<String, Double?> = emptyMap(),
    ): Parts? {
        val asleep = asleepMinByDay[day]?.takeIf { it > 0.0 } ?: return null
        val series = asleepMinByDay.keys.filter { it <= day }.sorted().map { it to asleepMinByDay[it] }
        val debt = SleepDebt.debtSeries(series, napMinByDay, importedDebtMin, manualNeedMin)
            .lastOrNull { it.first == day }?.second ?: 0.0
        val base = SleepDebt.baseNeedMin(asleepMinByDay, day, manualNeedMin)
        val need = SleepDebt.needMin(base, debt, SleepDebt.napBefore(napMinByDay, day))
        return Parts(
            sleepPct = if (need > 0.0) minOf(100.0, asleep / need * 100.0) else 100.0,
            debtMin = debt,
            hrvGuard = hrvGuard(hrvByDay[day], hrvWeekMean(hrvByDay, day)),
        )
    }
}
