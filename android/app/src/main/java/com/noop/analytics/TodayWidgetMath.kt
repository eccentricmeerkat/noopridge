package com.noop.analytics

import com.noop.data.LiftSessionRow
import com.noop.data.LiftSetEntity
import com.noop.data.StepSample
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

// RS-12a: the maths behind the Today widgets. Pure, so each rule is tested without a screen or a database.

/** A running total at a moment: [value] is everything counted up to [ts] (unix seconds). */
data class BurnPoint(val ts: Long, val value: Double)

/** Progress through the day against an even line from zero at wake to the target at bedtime. */
object BurnUp {
    /** Where the actual line sits against the even one, as a share of the target. */
    enum class Pace { ON_PACE, CLOSE, BEHIND }

    /** [points] run 0..1 across the waking day; empty when the metric has a total but no times behind it. */
    data class Model(
        val points: List<Pair<Float, Double>>,
        val nowFraction: Float,
        val now: Double?,
        val target: Double?,
        val wakeTs: Long,
        val bedTs: Long,
    ) {
        /** Ahead (positive) or behind (negative) the even line, in the metric's own unit. */
        val gap: Double? get() = if (now == null || target == null) null else now - target * nowFraction
        val pace: Pace? get() = target?.takeIf { it > 0 }?.let { t -> gap?.let { paceOf(it / t) } }

        /** The pace colour at a point on the line. */
        fun paceAt(fraction: Float, value: Double): Pace =
            target?.takeIf { it > 0 }?.let { paceOf((value - it * fraction) / it) } ?: Pace.ON_PACE
    }

    fun paceOf(gapShare: Double): Pace = when {
        gapShare >= -0.005 -> Pace.ON_PACE
        gapShare > -0.12 -> Pace.CLOSE
        else -> Pace.BEHIND
    }

    /**
     * Running totals from separate events (a drink, a meal, a session). A removal is a negative event; never below zero.
     * [stepped] adds the total just before each one, so a drink is a step up and not a slope from the last.
     */
    fun cumulative(events: List<Pair<Long, Double>>, stepped: Boolean = true): List<BurnPoint> {
        var sum = 0.0
        return events.sortedBy { it.first }.flatMap { (ts, v) ->
            val before = BurnPoint(ts, sum)
            sum = (sum + v).coerceAtLeast(0.0)
            if (stepped) listOf(before, BurnPoint(ts, sum)) else listOf(BurnPoint(ts, sum))
        }
    }

    /**
     * Makes the line end on [total], the figure every other card shows, keeping its shape. A line that never left zero has
     * no shape to keep and is dropped, so a total without times is shown as a number alone.
     */
    fun fitTo(points: List<BurnPoint>, total: Double?): List<BurnPoint> {
        val last = points.lastOrNull()?.value ?: return emptyList()
        if (total == null || total <= 0.0 || last <= 0.0) return emptyList()
        val k = total / last
        return points.map { it.copy(value = it.value * k) }
    }

    fun model(points: List<BurnPoint>, now: Double?, target: Double?, wakeTs: Long, bedTs: Long, nowTs: Long): Model {
        val end = if (bedTs > wakeTs) bedTs else wakeTs + 86_400L
        val span = (end - wakeTs).toDouble()
        fun frac(ts: Long) = ((ts - wakeTs) / span).coerceIn(0.0, 1.0).toFloat()
        val nowF = frac(nowTs)
        val past = points.filter { it.ts <= nowTs }
        val line = if (past.isEmpty() || now == null) emptyList() else {
            buildList {
                add(0f to 0.0)
                past.forEach { add(frac(it.ts) to it.value) }
                add(nowF to now)
            }
        }
        return Model(line, nowF, now, target, wakeTs, end)
    }
}

/** A day's strap steps as a running total, by the same rules as the day's own count ([StepsCounter]). */
fun cumulativeSteps(samples: List<StepSample>, bucketSec: Long = 300L): List<BurnPoint> {
    val sorted = samples.sortedBy { it.ts }
    if (sorted.size < 2) return emptyList()
    val classed = StepsCounter.hasActivityClasses(sorted)
    val out = ArrayList<BurnPoint>()
    var total = 0
    for (i in 1 until sorted.size) {
        val delta = (sorted[i].counter - sorted[i - 1].counter) and 0xFFFF
        if (!StepsCounter.shouldCountDelta(sorted[i].activityClass, classed)) continue
        if (!StepsCounter.isPlausibleDelta(sorted[i - 1].ts, sorted[i].ts, delta)) continue
        total += delta
        val bucket = sorted[i].ts / bucketSec
        if (out.isNotEmpty() && out.last().ts / bucketSec == bucket) out[out.lastIndex] = BurnPoint(sorted[i].ts, total.toDouble())
        else out.add(BurnPoint(sorted[i].ts, total.toDouble()))
    }
    return out
}

/** Daily maximums a widget can watch. [key] is the board's own and is stored in the layout. */
enum class WidgetLimit(val key: String, val defaultMax: Double, val step: Double) {
    CAFFEINE("caf", 400.0, 50.0),
    CALORIES("kcal", 2500.0, 50.0),
    SUGAR("sug", 30.0, 5.0),
    SODIUM("sod", 2300.0, 100.0),
    SATURATED_FAT("sat", 20.0, 1.0);

    enum class State { UNDER, NEAR, OVER }

    companion object {
        const val NEAR_SHARE = 0.85

        fun fromKey(key: String?): WidgetLimit = entries.firstOrNull { it.key == key } ?: CAFFEINE

        fun state(now: Double, max: Double): State = when {
            max <= 0.0 -> State.UNDER
            now > max -> State.OVER
            now >= max * NEAR_SHARE -> State.NEAR
            else -> State.UNDER
        }

        /** Only the limits the user changed, as `caf=300,sug=25`; anything unreadable is dropped. */
        fun decode(raw: String?): Map<WidgetLimit, Double> = raw.orEmpty().split(",").mapNotNull { part ->
            val (k, v) = part.split("=").takeIf { it.size == 2 } ?: return@mapNotNull null
            val limit = entries.firstOrNull { it.key == k.trim() } ?: return@mapNotNull null
            v.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }?.let { limit to it }
        }.toMap()

        fun encode(limits: Map<WidgetLimit, Double>): String =
            limits.entries.sortedBy { it.key.ordinal }.joinToString(",") { "${it.key.key}=${it.value}" }
    }
}

/** Days given up something, counted from the start day on their own (owner, 23 Dec 2026). */
enum class DetoxKind(val key: String) {
    CAFFEINE("caf"), ALCOHOL("alc"), SUGAR("sug"), NICOTINE("nic"), SOCIAL_MEDIA("soc"), TAKEAWAYS("tak");

    companion object {
        val LENGTHS = listOf(7, 14, 30, 60, 90)
        const val DEFAULT_LENGTH = 30

        /** Decaf and chocolate carry a little caffeine; a food entry this small does not end a run. */
        const val FOOD_CAFFEINE_BREAK_MG = 20.0

        fun fromKey(key: String?): DetoxKind = entries.firstOrNull { it.key == key } ?: CAFFEINE
    }
}

data class DetoxProgress(val length: Int, val done: Int, val start: LocalDate) {
    val left: Int get() = length - done
    val complete: Boolean get() = left == 0
    val end: LocalDate get() = start.plusDays(length.toLong())

    companion object {
        /** [lastBreak] is the latest day the thing given up was logged; the run starts again the day after. */
        fun of(start: LocalDate, length: Int, today: LocalDate, lastBreak: LocalDate? = null): DetoxProgress {
            val len = length.coerceAtLeast(1)
            // A run that finished before the break stays finished.
            val finishedFirst = lastBreak != null && !lastBreak.isBefore(start.plusDays(len.toLong()))
            val from = if (lastBreak == null || lastBreak.isBefore(start) || finishedFirst) start else lastBreak.plusDays(1)
            val done = ChronoUnit.DAYS.between(from, today).coerceIn(0L, len.toLong()).toInt()
            return DetoxProgress(len, done, from)
        }
    }
}

/** Kilograms lifted (weight × reps, working sets only) in each of the last [weeks] weeks, the current one last. */
fun weeklyKgLifted(
    sessions: List<LiftSessionRow>,
    sets: List<LiftSetEntity>,
    today: LocalDate,
    weekStart: DayOfWeek,
    zone: ZoneId,
    weeks: Int = 4,
): List<Double> {
    val thisWeek = today.with(TemporalAdjusters.previousOrSame(weekStart))
    val weekBySession = sessions.associate { s ->
        val day = Instant.ofEpochSecond(s.startTs).atZone(zone).toLocalDate()
        s.id to ChronoUnit.WEEKS.between(day.with(TemporalAdjusters.previousOrSame(weekStart)), thisWeek).toInt()
    }
    val out = DoubleArray(weeks)
    for (set in sets) {
        if (set.isWarmup) continue
        val ago = weekBySession[set.sessionId] ?: continue
        if (ago !in 0 until weeks) continue
        out[weeks - 1 - ago] += (set.weightKg ?: 0.0) * (set.reps ?: 0)
    }
    return out.toList()
}
