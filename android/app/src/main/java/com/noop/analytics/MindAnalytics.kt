package com.noop.analytics

import com.noop.data.DailyMetric
import com.noop.data.MindSessionRow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure analytics for Ridge-S5 Mindfulness (`R2-S5-04`, `R2-S5-05`):
 *  - Weekly rhythm & non-punishing consistency ("3 of 5 days this week · 38 min",
 *    "a missed day is just a day").
 *  - Monthly calendar grid & 14-day minutes series.
 *  - "Does it help you?" correlation helper with a strict 21-day minimum threshold and
 *    "association, not cause" framing.
 *
 * Plain-JVM, zero Android/Compose dependencies.
 */
object MindAnalytics {

    /** Minimum active duration (seconds) for a session to count toward rhythm/analytics. */
    const val MIN_SESSION_SEC = 60

    /** Default weekly rhythm target (days per ISO week). */
    const val DEFAULT_WEEKLY_TARGET_DAYS = 5

    /** Strict minimum distinct days with logged mindfulness before showing any correlation. */
    const val CORRELATION_MIN_DAYS = 21

    /** Threshold (minutes/day) used to compare "mindful days" (10+ min) vs days without. */
    const val CORRELATION_MINDFUL_THRESHOLD_MIN = 10

    const val RHYTHM_MANTRA = "a missed day is just a day"
    const val ASSOCIATION_CAVEAT = "Association, not cause."

    private val ISO_DAY = DateTimeFormatter.ISO_LOCAL_DATE
    private val SHORT_DATE = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

    // MARK: - Weekly rhythm & calendar

    data class CalendarCell(
        val dayOfMonth: Int?,
        val dateIso: String?,
        val minutes: Int,
        val isToday: Boolean,
        val isFuture: Boolean,
    )

    data class RhythmSummary(
        val daysThisWeek: Int,
        val weeklyTargetDays: Int,
        val minutesThisWeek: Int,
        val daysInMonth: Int,
        val monthLabel: String,
        val monthShortLabel: String,
        val calendarCells: List<CalendarCell>,
        /** Gentle consecutive-week / current-run count without punishing wording. */
        val activeDaysTotal: Int,
        val summaryLine: String,
        val mantra: String = RHYTHM_MANTRA,
    ) {
        val weeklyProgressFraction: Float
            get() = if (weeklyTargetDays <= 0) 0f
            else (daysThisWeek.toFloat() / weeklyTargetDays.toFloat()).coerceIn(0f, 1f)
    }

    /**
     * Filter sessions to qualifying ones (`durationSec >= minSessionSec`), deduped by `id`.
     */
    fun qualifyingSessions(
        sessions: List<MindSessionRow>,
        minSessionSec: Int = MIN_SESSION_SEC,
    ): List<MindSessionRow> = sessions
        .distinctBy { it.id }
        .filter { it.durationSec >= minSessionSec }

    /**
     * Compute weekly rhythm (ISO week Mon–Sun containing [today]), monthly totals, and a
     * Monday-aligned calendar grid for [today]'s month.
     */
    fun computeRhythm(
        sessions: List<MindSessionRow>,
        today: LocalDate = LocalDate.now(),
        weeklyTargetDays: Int = DEFAULT_WEEKLY_TARGET_DAYS,
        minSessionSec: Int = MIN_SESSION_SEC,
    ): RhythmSummary {
        val target = weeklyTargetDays.coerceIn(1, 7)
        val valid = qualifyingSessions(sessions, minSessionSec)

        // Aggregate total minutes per ISO day string.
        val minutesByDay = HashMap<String, Int>()
        for (s in valid) {
            val mins = (s.durationSec / 60.0).roundToInt().coerceAtLeast(1)
            minutesByDay[s.day] = (minutesByDay[s.day] ?: 0) + mins
        }

        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekEnd = weekStart.plusDays(6)
        var daysThisWeek = 0
        var minutesThisWeek = 0
        var d = weekStart
        while (!d.isAfter(weekEnd)) {
            val m = minutesByDay[d.format(ISO_DAY)] ?: 0
            if (m > 0) {
                daysThisWeek++
                minutesThisWeek += m
            }
            d = d.plusDays(1)
        }

        val firstOfMonth = today.withDayOfMonth(1)
        val lengthOfMonth = today.lengthOfMonth()
        val leadingBlanks = firstOfMonth.dayOfWeek.value - 1 // Monday=1 -> 0 blanks
        val totalCells = ((leadingBlanks + lengthOfMonth + 6) / 7) * 7
        val cells = ArrayList<CalendarCell>(totalCells)
        var daysInMonth = 0
        for (i in 0 until totalCells) {
            val dom = i - leadingBlanks + 1
            if (dom < 1 || dom > lengthOfMonth) {
                cells.add(CalendarCell(null, null, 0, isToday = false, isFuture = false))
            } else {
                val cellDate = firstOfMonth.withDayOfMonth(dom)
                val iso = cellDate.format(ISO_DAY)
                val mins = minutesByDay[iso] ?: 0
                if (mins > 0) daysInMonth++
                cells.add(
                    CalendarCell(
                        dayOfMonth = dom,
                        dateIso = iso,
                        minutes = mins,
                        isToday = cellDate == today,
                        isFuture = cellDate.isAfter(today),
                    ),
                )
            }
        }

        val monthLabel = today.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        val monthShortLabel = today.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
        val summaryLine = "$daysThisWeek of $target days this week · $minutesThisWeek min"

        return RhythmSummary(
            daysThisWeek = daysThisWeek,
            weeklyTargetDays = target,
            minutesThisWeek = minutesThisWeek,
            daysInMonth = daysInMonth,
            monthLabel = monthLabel,
            monthShortLabel = monthShortLabel,
            calendarCells = cells,
            activeDaysTotal = minutesByDay.size,
            summaryLine = summaryLine,
        )
    }

    // MARK: - 14-day minutes chart

    data class DayMinutesBar(
        val dayIso: String,
        val minutes: Int,
        val sessionCount: Int,
        val isToday: Boolean,
        /** RS-11b: part of [minutes] that came from Health Connect (Headspace etc.), not Ridge. */
        val importedMinutes: Int = 0,
    ) {
        /** Minutes from sessions run in Ridge (in-app and Breathe). */
        val ridgeMinutes: Int get() = (minutes - importedMinutes).coerceAtLeast(0)
    }

    data class FourteenDayChart(
        val bars: List<DayMinutesBar>,
        val totalMinutes: Int,
        val totalSessions: Int,
        val startDateLabel: String,
        val endDateLabel: String = "Today",
    ) {
        val summaryLine: String
            get() {
                val noun = if (totalSessions == 1) "session" else "sessions"
                return "$totalMinutes min · $totalSessions $noun"
            }
    }

    fun compute14DayBars(
        sessions: List<MindSessionRow>,
        today: LocalDate = LocalDate.now(),
        minSessionSec: Int = MIN_SESSION_SEC,
    ): FourteenDayChart {
        val valid = qualifyingSessions(sessions, minSessionSec)
        val minsByDay = HashMap<String, Int>()
        val countByDay = HashMap<String, Int>()
        val importedByDay = HashMap<String, Int>()
        for (s in valid) {
            val mins = (s.durationSec / 60.0).roundToInt().coerceAtLeast(1)
            minsByDay[s.day] = (minsByDay[s.day] ?: 0) + mins
            if (s.source == MindSessionRow.SOURCE_HEALTH_CONNECT) {
                importedByDay[s.day] = (importedByDay[s.day] ?: 0) + mins
            }
            countByDay[s.day] = (countByDay[s.day] ?: 0) + 1
        }

        val startDay = today.minusDays(13)
        val bars = ArrayList<DayMinutesBar>(14)
        var totalMins = 0
        var totalSessions = 0
        for (offset in 0..13) {
            val date = startDay.plusDays(offset.toLong())
            val iso = date.format(ISO_DAY)
            val m = minsByDay[iso] ?: 0
            val c = countByDay[iso] ?: 0
            totalMins += m
            totalSessions += c
            bars.add(
                DayMinutesBar(
                    dayIso = iso,
                    minutes = m,
                    sessionCount = c,
                    isToday = date == today,
                    importedMinutes = importedByDay[iso] ?: 0,
                ),
            )
        }
        return FourteenDayChart(
            bars = bars,
            totalMinutes = totalMins,
            totalSessions = totalSessions,
            startDateLabel = startDay.format(SHORT_DATE),
        )
    }

    // MARK: - "Does it help you?" correlation helper (21-day minimum gate)

    data class MetricAssociation(
        val metricName: String,
        val unit: String,
        /** Mean next-morning value after days with 10+ mindful minutes. */
        val mindfulMean: Double,
        /** Mean next-morning value after days without 10+ mindful minutes. */
        val baselineMean: Double,
        /** mindfulMean - baselineMean */
        val delta: Double,
        /** Pearson r between daily mindful minutes and next-morning outcome. */
        val r: Double,
        /** Number of paired days included. */
        val sampleDays: Int,
        val strengthLabel: String,
    )

    sealed class MindEffectResult {
        /** Below 21 logged mindfulness days — NEVER emit a correlation. */
        data class InsufficientData(
            val loggedDays: Int,
            val requiredDays: Int = CORRELATION_MIN_DAYS,
            val remainingDays: Int = (requiredDays - loggedDays).coerceAtLeast(0),
            val progressFraction: Float = (loggedDays.toFloat() / requiredDays.toFloat()).coerceIn(0f, 1f),
        ) : MindEffectResult() {
            val headline: String = "Too few days to call yet"
            val loggedLabel: String = "$loggedDays of $requiredDays days logged"
            val remainingLabel: String =
                "about $remainingDays more ${if (remainingDays == 1) "day" else "days"}"
        }

        /** ≥ 21 logged days, but no metric meets the no-fit correlation/variance gate yet. */
        data class NoClearPattern(
            val loggedDays: Int,
            val caveat: String = ASSOCIATION_CAVEAT,
        ) : MindEffectResult()

        /** ≥ 21 logged days with at least one computable next-morning association. */
        data class Ready(
            val loggedDays: Int,
            val associations: List<MetricAssociation>,
            val caveat: String = ASSOCIATION_CAVEAT,
        ) : MindEffectResult()
    }

    /**
     * Evaluate "Does it help you?" by comparing next-morning resting HR, HRV, and Stress on days
     * following 10+ mindful minutes versus days without.
     *
     * Enforces [minDays] (default 21): strictly returns [MindEffectResult.InsufficientData] below
     * the threshold and never computes or exposes a correlation.
     */
    fun evaluateEffect(
        sessions: List<MindSessionRow>,
        dailyMetrics: List<DailyMetric>,
        storedStressByDay: Map<String, Double> = emptyMap(),
        minDays: Int = CORRELATION_MIN_DAYS,
        minSessionSec: Int = MIN_SESSION_SEC,
        mindfulThresholdMin: Int = CORRELATION_MINDFUL_THRESHOLD_MIN,
    ): MindEffectResult {
        val valid = qualifyingSessions(sessions, minSessionSec)
        val minutesByDay = HashMap<String, Int>()
        for (s in valid) {
            val mins = (s.durationSec / 60.0).roundToInt().coerceAtLeast(1)
            minutesByDay[s.day] = (minutesByDay[s.day] ?: 0) + mins
        }

        val loggedDays = minutesByDay.size
        if (loggedDays < minDays) {
            return MindEffectResult.InsufficientData(
                loggedDays = loggedDays,
                requiredDays = minDays,
                remainingDays = (minDays - loggedDays).coerceAtLeast(0),
            )
        }

        // Index next-morning metrics by the PREVIOUS day (the day mindfulness happened).
        val metricByDay = dailyMetrics.associateBy { it.day }
        val allMetricDays = dailyMetrics.mapNotNull { runCatching { LocalDate.parse(it.day) }.getOrNull() }
            .sorted()

        fun buildAssociation(
            metricName: String,
            unit: String,
            extractNextDay: (String) -> Double?,
        ): MetricAssociation? {
            val pairs = ArrayList<Pair<Double, Double>>()
            val withMind = ArrayList<Double>()
            val withoutMind = ArrayList<Double>()

            for (dayDate in allMetricDays) {
                val prevIso = dayDate.minusDays(1).format(ISO_DAY)
                val nextIso = dayDate.format(ISO_DAY)
                val outcome = extractNextDay(nextIso) ?: continue
                val mins = (minutesByDay[prevIso] ?: 0).toDouble()
                pairs.add(mins to outcome)
                if (mins >= mindfulThresholdMin) {
                    withMind.add(outcome)
                } else {
                    withoutMind.add(outcome)
                }
            }

            // Same no-fit rule as Compare: need >= 3 pairs, non-zero variance, and both groups present.
            if (withMind.size < 3 || withoutMind.size < 3) return null
            val r = pearson(pairs) ?: return null
            val mMean = withMind.average()
            val bMean = withoutMind.average()
            return MetricAssociation(
                metricName = metricName,
                unit = unit,
                mindfulMean = mMean,
                baselineMean = bMean,
                delta = mMean - bMean,
                r = r,
                sampleDays = pairs.size,
                strengthLabel = strengthWord(r),
            )
        }

        val associations = listOfNotNull(
            buildAssociation("Resting HR", "bpm") { day -> metricByDay[day]?.restingHr?.toDouble() },
            buildAssociation("HRV", "ms") { day -> metricByDay[day]?.avgHrv },
            buildAssociation("Stress", "") { day -> storedStressByDay[day] },
        )

        return if (associations.isEmpty()) {
            MindEffectResult.NoClearPattern(loggedDays = loggedDays)
        } else {
            MindEffectResult.Ready(loggedDays = loggedDays, associations = associations)
        }
    }

    /** Pearson r matching Compare / MindSection's exact no-fit rule (null if < 3 pairs or 0 variance). */
    internal fun pearson(xy: List<Pair<Double, Double>>): Double? {
        val n = xy.size
        if (n < 3) return null
        val nD = n.toDouble()
        var sumX = 0.0
        var sumY = 0.0
        for (p in xy) {
            sumX += p.first
            sumY += p.second
        }
        val meanX = sumX / nD
        val meanY = sumY / nD
        var sxx = 0.0
        var syy = 0.0
        var sxy = 0.0
        for (p in xy) {
            val dx = p.first - meanX
            val dy = p.second - meanY
            sxx += dx * dx
            syy += dy * dy
            sxy += dx * dy
        }
        if (sxx <= 0.0 || syy <= 0.0) return null
        return (sxy / (sqrt(sxx) * sqrt(syy))).coerceIn(-1.0, 1.0)
    }

    private fun strengthWord(r: Double): String {
        val m = abs(r)
        return when {
            m < 0.1 -> "No clear"
            m < 0.3 -> "Weak"
            m < 0.5 -> "Moderate"
            m < 0.7 -> "Strong"
            else -> "Very strong"
        }
    }
}
