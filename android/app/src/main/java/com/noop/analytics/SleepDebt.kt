package com.noop.analytics

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/*
 * SleepDebt.kt — an actionable next-night sleep-debt estimate over the last N nights.
 *
 * Faithful Kotlin mirror of StrandAnalytics/SleepDebt.swift. Keep the window cap,
 * the skip-no-data rule, and the debt recurrence byte-identical to
 * Swift — the two clients must report the same balance for the same nights.
 *
 * Pure, deterministic, DB-free. Given a chronological series of per-night total
 * sleep (minutes) and a personal sleep need (hours), it accumulates a running
 * debt from unmet current need across a capped trailing window (14 nights by
 * default) and reports that debt plus the raw per-night deltas behind it.
 *
 * HONEST by construction:
 *   - Debt is 55% of the current unmet need. Meeting need (including carried debt)
 *     clears it; extra sleep never creates a positive bank.
 *   - The window is capped (default 14) so debt never compounds across months of
 *     history — only the recent fortnight is in scope.
 *   - Nights with no usable sleep total are SKIPPED (no zero-fill), so a gap in wear
 *     never reads as a full night of debt.
 *   - The need value is supplied by the caller ([RestScorer.defaultSleepNeedHours] =
 *     8.0 by default; the caller passes any per-user override). Computation here stays
 *     a pure function of (series, need, window).
 */

/**
 * One night's contribution to the ledger: its day key, minutes slept, and the signed
 * delta against need (positive = surplus, negative = deficit). Mirrors Swift
 * `SleepDebtNight`.
 */
data class SleepDebtNight(
    /** "yyyy-MM-dd" day key for the night (as carried on the DailyMetric). */
    val day: String,
    /** Total sleep for the night (minutes). */
    val sleptMin: Double,
    /** Signed delta vs need (minutes): sleptMin − needMin. Positive = surplus. */
    val deltaMin: Double,
)

/**
 * The rolling sleep-debt ledger over the capped trailing window. Mirrors Swift
 * `SleepDebtLedger`.
 */
data class SleepDebtLedger(
    /** Current debt as a negative balance in minutes; never positive. */
    val balanceMin: Double,
    /** Per-night contributions, oldest → newest (skipped nights absent); the per-night bar/spark. */
    val nights: List<SleepDebtNight>,
    /** Personal sleep need (minutes) the ledger was computed against (for labelling). */
    val needMin: Double,
) {
    /** Number of nights that contributed (nights with usable sleep data). */
    val nightCount: Int get() = nights.size

    /** True when the net balance is a debt (under need overall). */
    val isDebt: Boolean get() = balanceMin < 0.0

    /** Magnitude of the balance in minutes, regardless of sign. */
    val magnitudeMin: Double get() = abs(balanceMin)
}

object SleepDebt {

    /** The nights the ledger card lists. The debt itself runs over the whole history. */
    const val DEFAULT_WINDOW_NIGHTS: Int = 14

    /** Debts below this read as balanced on screen; the figure itself is not cleared. */
    const val ON_TARGET_BAND_MIN: Double = 10.0

    /** RS-10b: the share of yesterday's debt carried into today. */
    const val DEBT_CARRY: Double = 0.60
    const val DEBT_CAP_MIN: Double = 360.0
    const val REPAY_CAP_MIN: Double = 90.0

    /** Share of the debt added to a night's sleep need. */
    const val NEED_DEBT_SHARE: Double = 0.25

    const val BASE_WINDOW_DAYS: Long = 90
    const val BASE_MIN_NIGHTS: Int = 7
    const val BASE_DEFAULT_MIN: Double = 480.0
    private val BASE_NIGHT_RANGE = 300.0..600.0

    /**
     * RS-10b: the base sleep need for [day], in minutes: the median main sleep of the 90 days ending on it, counting
     * nights of 5 to 10 hours; 8 hours with fewer than 7 of them. A need the wearer set wins.
     */
    fun baseNeedMin(mainByDay: Map<String, Double?>, day: String, manualNeedMin: Int? = null): Double {
        if (manualNeedMin != null && manualNeedMin > 0) return manualNeedMin.toDouble()
        val end = date(day) ?: return BASE_DEFAULT_MIN
        val nights = (0 until BASE_WINDOW_DAYS)
            .mapNotNull { mainByDay[end.minusDays(it).toString()]?.takeIf { m -> m in BASE_NIGHT_RANGE } }
            .sorted()
        if (nights.size < BASE_MIN_NIGHTS) return BASE_DEFAULT_MIN
        val mid = nights.size / 2
        return if (nights.size % 2 == 1) nights[mid] else (nights[mid - 1] + nights[mid]) / 2.0
    }

    /** Today's debt from yesterday's, last night's main sleep and the naps taken the day before. */
    fun nextDebt(prevDebtMin: Double, asleepMin: Double, baseNeedMin: Double, prevDayNapMin: Double = 0.0): Double {
        val carried = prevDebtMin * DEBT_CARRY
        val short = maxOf(0.0, baseNeedMin - prevDayNapMin) - asleepMin
        return if (short >= 0.0) minOf(DEBT_CAP_MIN, carried + short)
        else maxOf(0.0, carried - minOf(REPAY_CAP_MIN, -short))
    }

    /** Tonight's sleep need: the base, a quarter of the debt, less the naps already taken today. */
    fun needMin(baseNeedMin: Double, debtMin: Double, napMin: Double = 0.0): Double =
        maxOf(0.0, baseNeedMin + NEED_DEBT_SHARE * debtMin - napMin)

    /** Naps on the day before [day]. A nap never changes the debt of the day it was taken. */
    fun napBefore(napMinByDay: Map<String, Double>, day: String): Double {
        val before = date(day)?.minusDays(1) ?: return 0.0
        return (napMinByDay[before.toString()] ?: 0.0).coerceAtLeast(0.0)
    }

    private fun date(day: String): java.time.LocalDate? = runCatching { java.time.LocalDate.parse(day) }.getOrNull()

    /** The computed debt after each night with sleep, oldest first. [series] is main sleep only, chronological. */
    private fun recurrence(
        series: List<Pair<String, Double?>>,
        napMinByDay: Map<String, Double>,
        manualNeedMin: Int?,
    ): LinkedHashMap<String, Double> {
        val byDay = series.toMap()
        val out = LinkedHashMap<String, Double>()
        var debt = 0.0
        for ((day, slept) in series) {
            val asleep = slept?.takeIf { it > 0.0 } ?: continue
            debt = nextDebt(debt, asleep, baseNeedMin(byDay, day, manualNeedMin), napBefore(napMinByDay, day))
            out[day] = debt
        }
        return out
    }

    /**
     * Debt values oldest → newest. An imported value wins verbatim for its day's output, while the local recurrence
     * continues from the sleep. A night with no data is skipped and leaves the debt as it was.
     */
    fun debtSeries(
        series: List<Pair<String, Double?>>,
        napMinByDay: Map<String, Double> = emptyMap(),
        importedDebtMin: Map<String, Double> = emptyMap(),
        manualNeedMin: Int? = null,
    ): List<Pair<String, Double>> {
        val computed = recurrence(series, napMinByDay, manualNeedMin)
        return series.mapNotNull { (day, _) -> (importedDebtMin[day] ?: computed[day]?.let { round1(it) })?.let { day to it } }
    }

    /** The debt and its last [window] nights, each night's difference from that night's base need. */
    fun ledger(
        series: List<Pair<String, Double?>>,
        napMinByDay: Map<String, Double> = emptyMap(),
        manualNeedMin: Int? = null,
        window: Int = DEFAULT_WINDOW_NIGHTS,
    ): SleepDebtLedger {
        val byDay = series.toMap()
        val computed = recurrence(series, napMinByDay, manualNeedMin)
        val usable = series.filter { (it.second ?: 0.0) > 0.0 }
        val nights = usable.takeLast(window.coerceAtLeast(1)).map { (day, slept) ->
            val asleep = slept ?: 0.0
            SleepDebtNight(day, asleep, asleep - baseNeedMin(byDay, day, manualNeedMin))
        }
        val last = usable.lastOrNull()?.first
        val need = last?.let { baseNeedMin(byDay, it, manualNeedMin) } ?: BASE_DEFAULT_MIN
        return SleepDebtLedger(-round1(computed[last] ?: 0.0), nights, need)
    }

    /**
     * Round to 1 decimal place — keeps Σ stable without trailing float noise.
     *
     * Matches Swift `SleepDebt.round1` byte-for-byte: Swift's `Double.rounded()` is
     * `.toNearestOrAwayFromZero` (half-AWAY-from-zero), so a negative half-tie like a
     * −0.05 balance rounds to −0.1, not 0.0. Kotlin's `Double.roundToInt()` rounds half
     * toward +∞ (`floor(x + 0.5)`), which would round that same tie to 0.0 — a real
     * cross-platform divergence on negative half-ties (audit #6). Round each sign away
     * from zero so the two clients report the same balance for the same nights.
     */
    internal fun round1(v: Double): Double {
        val scaled = v * 10.0
        val rounded = if (scaled < 0.0) ceil(scaled - 0.5) else floor(scaled + 0.5)
        return rounded / 10.0
    }
}
