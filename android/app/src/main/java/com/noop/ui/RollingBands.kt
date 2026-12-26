package com.noop.ui

import kotlin.math.floor
import kotlin.math.ceil
import com.noop.ui.ridge.chart.Axis
import com.noop.data.DailyMetric
import com.noop.metrics.DayKey
import com.noop.metrics.MetricId
import com.noop.metrics.MetricRegistry
import com.noop.metrics.NormalRange
import com.noop.metrics.V10MetricInputs
import com.noop.metrics.V10MetricRegistry
import com.noop.metrics.normalBand60
import java.time.LocalDate

// MARK: - Moving normal ranges
//
// Each date on a chart gets the range as it stood that day, built only from the nights before it, so the shaded band
// follows the baseline instead of laying today's range across the whole history.

/** The normal range on each of [dates]; [personalOnly] leaves out the general population fallback. */
internal fun rollingNormalRanges(
    registry: MetricRegistry,
    id: MetricId,
    dates: List<LocalDate>,
    personalOnly: Boolean = false,
): List<ClosedFloatingPointRange<Double>?> = dates.map { date ->
    registry.normalRange(id, DayKey(date))
        ?.takeIf { !personalOnly || it.basis == NormalRange.Basis.PERSONAL }
        ?.let { it.low..it.high }
}

/** The pop-up trend cards' ranges for the metric [id] on each of [rows], from the history in [days]. */
internal fun rollingNormalRanges(days: List<DailyMetric>, id: MetricId, rows: List<DailyMetric>): List<ClosedFloatingPointRange<Double>?> =
    rollingNormalRanges(
        V10MetricRegistry(V10MetricInputs(days = days, today = logicalDayNow())), id,
        rows.map { LocalDate.parse(it.day) },
        personalOnly = true,
    )

/** The same 60-night rule for a signal the registry keeps no range for (the Rest pop-up's sleep times). */
internal fun rollingBandsOf(
    days: List<DailyMetric>,
    rows: List<DailyMetric>,
    selector: (DailyMetric) -> Double?,
): List<ClosedFloatingPointRange<Double>?> = rows.map { row ->
    normalBand60(days.filter { it.day < row.day }.map(selector), 0.0)?.let { it.low..it.high }
}

/** The lowest low to the highest high across [bands], for an axis that holds them all. */
internal fun bandSpan(bands: List<ClosedFloatingPointRange<Double>?>): ClosedFloatingPointRange<Double>? {
    val known = bands.filterNotNull()
    if (known.isEmpty()) return null
    return known.minOf { it.start }..known.maxOf { it.endInclusive }
}

/** Each date's range for a score with no registry range (Charge, Effort), by the same 60-night rule. */
internal fun rollingSeriesBands(registry: MetricRegistry, id: MetricId, dates: List<LocalDate>): List<ClosedFloatingPointRange<Double>?> {
    if (dates.isEmpty()) return emptyList()
    val from = dates.first().minusDays(BAND_HISTORY_DAYS)
    val history = registry.series(id, DayKey(from), DayKey(dates.last())).map { it.value }
    val lead = history.size - dates.size
    return dates.indices.map { i -> normalBand60(history.subList(0, lead + i), 0.0)?.let { it.low..it.high } }
}

/** How far back to read for a date's 60 tracked nights. */
private const val BAND_HISTORY_DAYS = 120L

/**
 * A 0 to 100 score's axis fitted to what is drawn (readings, mean and band), so the line uses the plot's height:
 * whole tens with a few points of room, ticks at the foot, middle and top.
 */
internal fun fittedScoreAxis(values: List<Double>, bands: List<ClosedFloatingPointRange<Double>?>): Axis {
    val all = values + listOfNotNull(bandSpan(bands)).flatMap { listOf(it.start, it.endInclusive) }
    if (all.isEmpty()) return Axis(0.0, 100.0, listOf(0.0, 50.0, 100.0))
    val low = (floor((all.min() - 3) / 10) * 10).coerceIn(0.0, 90.0)
    val high = (ceil((all.max() + 3) / 10) * 10).coerceIn(low + 10, 100.0)
    return Axis(low, high, listOf(low, (low + high) / 2, high))
}
