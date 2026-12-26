package com.noop.ui

import kotlin.math.roundToInt

// RS-9 (V2 boards `TonightPlan.dc.html` and the Sleep page's Tonight card): one calculation for both, so they
// cannot show different times.

/** A later bedtime that still covers [percent] of tonight's need. */
internal data class BedtimeOption(val percent: Int, val bedMin: Int, val asleepMin: Double)

internal data class TonightPlan(
    val split: SleepNeedSplit,
    val bed: Bedtime,
    /** Time in bed that yields the need at the recent sleep efficiency; equals the need when none is known. */
    val inBedMin: Int,
    val options: List<BedtimeOption>,
)

internal object TonightPlanner {
    val PERCENTS = listOf(100, 85, 75)
    private const val EFFICIENCY_NIGHTS = 14
    private const val EFFICIENCY_FLOOR = 0.7

    /** Mean sleep efficiency (0-1) of the last [EFFICIENCY_NIGHTS] nights that have one, or null. */
    fun recentEfficiency(values: List<Double?>): Double? {
        val recent = values.filterNotNull().map { if (it > 1.0) it / 100.0 else it }.filter { it > 0.0 }.takeLast(EFFICIENCY_NIGHTS)
        if (recent.isEmpty()) return null
        return recent.average().coerceIn(EFFICIENCY_FLOOR, 1.0)
    }

    /**
     * Bedtime = wake target minus the time in bed that gives tonight's whole need (Base + recent Effort + sleep
     * debt). Null without a need, a wake time, or [RecommendedBedtime.MIN_NIGHTS] nights.
     */
    fun plan(split: SleepNeedSplit?, alarmWakeMin: Int?, typicalWakeMin: Int?, nights: Int, efficiency: Double?): TonightPlan? {
        split ?: return null
        fun inBed(asleepMin: Double) = (asleepMin / (efficiency ?: 1.0)).roundToInt()
        fun bedFor(asleepMin: Double) = RecommendedBedtime.compute(
            alarmWakeMin = alarmWakeMin, typicalWakeMin = typicalWakeMin, needHours = inBed(asleepMin) / 60.0,
            nights = nights, paybackOn = false,
        )
        // The debt part is already inside the split; carry it so the card can say how much of the night it is.
        val bed = bedFor(split.totalMin)?.copy(paybackMin = split.debtMin) ?: return null
        val options = PERCENTS.mapNotNull { pct ->
            val asleep = split.totalMin * pct / 100.0
            bedFor(asleep)?.let { BedtimeOption(pct, it.bedMin, asleep) }
        }
        return TonightPlan(split, bed, inBed(split.totalMin), options)
    }
}
