package com.noop.ui

import com.noop.analytics.BaselineState
import com.noop.analytics.Baselines
import java.time.Instant
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.sqrt

/*
 * RS-3c + RS-8-02: the Sleep score, a measure of how well a night went, beside Rest.
 *
 * Pre-RHR (or while learning the <14-night HR baseline):
 *     Sleep score = 0.50 × Hours vs needed + 0.25 × Consistency + 0.25 × Efficiency        (each 0–100)
 *
 * RS-8-02 (Option A, behind V2Change.SLEEP_SCORE_RHR, once >=14 valid RHR nights exist):
 *     Sleep score = 0.45 × Hours vs needed + 0.20 × Consistency + 0.20 × Efficiency + 0.15 × Sleeping HR
 *
 *  - Hours vs needed: asleep ÷ the need as it stood going into the night, capped at 100.
 *  - Consistency: how close the bed and wake times of this night and the three before are.
 *  - Efficiency: share of time in bed asleep, as stored.
 *  - Sleeping HR (RS-8-02): lowest overnight 5-min HR vs the user's own >=14-night EWMA baseline.
 *    Low HR is never penalised (<= baseline scores 100). Elevated HR reduces the HR component linearly
 *    to 0 at +3σ (capped at 15 pts on the 0–100 score). Missing or poor HR removes the component
 *    and re-weights the remaining three proportionally (0.45/0.85, 0.20/0.85, 0.20/0.85), never zero.
 *
 * RestScorer (which feeds Charge & Readiness) is untouched and never includes RHR.
 */
object SleepScore {
    const val HOURS_WEIGHT = 0.50
    const val CONSISTENCY_WEIGHT = 0.25
    const val EFFICIENCY_WEIGHT = 0.25

    const val RHR_HOURS_WEIGHT = 0.45
    const val RHR_CONSISTENCY_WEIGHT = 0.20
    const val RHR_EFFICIENCY_WEIGHT = 0.20
    const val RHR_WEIGHT = 0.15
    const val RHR_BASELINE_MIN_NIGHTS = Baselines.minNightsTrust
    const val RHR_MAX_PENALTY_Z = 3.0
    const val RHR_MIN_VALID_SAMPLES = 30.0
    const val RHR_MIN_DURATION_SEC = 1800.0

    /** Status pill for the Sleep 'Why last night' Sleeping heart rate row. */
    enum class RhrStatus {
        NORMAL,
        ABOVE,
        BELOW,
        LEARNING_RANGE,
        NOT_ON_STRAP,
        NEEDS_HEALTH_CONNECT,
        MISSING_OR_POOR,
    }

    /** Breakdown details for the 'Sleeping heart rate' row on Sleep's 'Why last night' card. */
    data class SleepingHrDetail(
        val valueBpm: Int?,
        val baselineBpm: Double?,
        val baselineNights: Int,
        val hrScore: Double?,
        val status: RhrStatus,
        val poorCoverage: Boolean = false,
    )

    /** The bed or wake time spread that scores nothing. */
    const val SPREAD_ZERO_MIN = 120.0
    /** Nights before this one that consistency looks at, and how many of them must be tracked. */
    const val PRIOR_NIGHTS = 3
    const val PRIOR_NIGHTS_NEEDED = 2

    data class Parts(
        val hours: Double,
        val consistency: Double,
        val efficiency: Double,
        val restingHrScore: Double? = null,
        val rhrEnabled: Boolean = false,
        val sleepingHr: SleepingHrDetail? = null,
        /** The minutes behind [hours], for the overview row's sentence. */
        val asleepMin: Double = 0.0,
        val needMin: Double = 0.0,
    ) {
        val score: Double
            get() = when {
                !rhrEnabled -> HOURS_WEIGHT * hours + CONSISTENCY_WEIGHT * consistency + EFFICIENCY_WEIGHT * efficiency
                restingHrScore != null ->
                    RHR_HOURS_WEIGHT * hours +
                        RHR_CONSISTENCY_WEIGHT * consistency +
                        RHR_EFFICIENCY_WEIGHT * efficiency +
                        RHR_WEIGHT * restingHrScore
                sleepingHr?.status == RhrStatus.LEARNING_RANGE ->
                    HOURS_WEIGHT * hours + CONSISTENCY_WEIGHT * consistency + EFFICIENCY_WEIGHT * efficiency
                else -> {
                    val active = RHR_HOURS_WEIGHT + RHR_CONSISTENCY_WEIGHT + RHR_EFFICIENCY_WEIGHT
                    (RHR_HOURS_WEIGHT * hours + RHR_CONSISTENCY_WEIGHT * consistency + RHR_EFFICIENCY_WEIGHT * efficiency) / active
                }
            }
    }

    /** One night's local clock times: minutes after noon to bed, minutes after 18:00 to wake, so neither wraps overnight. */
    data class BedWake(val bedMin: Double, val wakeMin: Double)

    fun bedWake(bedTs: Long, wakeTs: Long, zone: ZoneId): BedWake {
        fun after(ts: Long, anchorHour: Int): Double {
            val t = Instant.ofEpochSecond(ts).atZone(zone).toLocalTime()
            return Math.floorMod(t.hour * 60 + t.minute - anchorHour * 60, 1440).toDouble()
        }
        return BedWake(after(bedTs, 12), after(wakeTs, 18))
    }

    private fun spreadScore(minutes: List<Double>): Double {
        val mean = minutes.average()
        val sd = sqrt(minutes.sumOf { (it - mean) * (it - mean) } / minutes.size)
        return (100.0 * (1.0 - sd / SPREAD_ZERO_MIN)).coerceIn(0.0, 100.0)
    }

    /** [tonight] against the [prior] nights that are tracked; null with fewer than [PRIOR_NIGHTS_NEEDED] of them. */
    fun consistency(tonight: BedWake, prior: List<BedWake>): Double? {
        if (prior.size < PRIOR_NIGHTS_NEEDED) return null
        val nights = prior.take(PRIOR_NIGHTS) + tonight
        return (spreadScore(nights.map { it.bedMin }) + spreadScore(nights.map { it.wakeMin })) / 2.0
    }

    /** The three parts, or null when any core input is missing: core parts are never guessed. */
    fun parts(asleepMin: Double?, needMin: Double?, efficiencyPct: Double?, consistency: Double?): Parts? {
        if (asleepMin == null || asleepMin <= 0.0 || needMin == null || needMin <= 0.0 || efficiencyPct == null || consistency == null) return null
        return Parts(
            hours = (asleepMin / needMin * 100.0).coerceIn(0.0, 100.0),
            consistency = consistency.coerceIn(0.0, 100.0),
            efficiency = efficiencyPct.coerceIn(0.0, 100.0),
            asleepMin = asleepMin,
            needMin = needMin,
        )
    }

    /** True when stored HR coverage inputs exist and indicate too little data for a trustworthy overnight floor. */
    fun isPoorHrCoverage(validSamples: Double?, durationSec: Double?): Boolean {
        if (validSamples == null) return false
        if (validSamples < RHR_MIN_VALID_SAMPLES) return true
        if (durationSec != null && durationSec > 0.0 && durationSec < RHR_MIN_DURATION_SEC) return true
        return false
    }

    /**
     * Option A sleeping-HR score (0..100). Low HR (<= baseline) always scores 100 (never penalised).
     * Elevated HR falls linearly to 0 at +[RHR_MAX_PENALTY_Z] SD (capped at 15 pts of total Sleep score).
     */
    fun restingHrScore(rhrBpm: Double, baselineState: BaselineState): Double {
        val sigma = Baselines.sigma(baselineState)
        val excessZ = max(0.0, (rhrBpm - baselineState.baseline) / sigma)
        return 100.0 * (1.0 - (excessZ / RHR_MAX_PENALTY_Z).coerceIn(0.0, 1.0))
    }

    /**
     * RS-8-02 Sleep score parts with sleeping HR vs [rhrBaseline]. Guard rails:
     * - <14 valid nights: HR component off (50/25/25) with status [RhrStatus.LEARNING_RANGE].
     * - Missing/poor/out-of-range HR or explicit strap/Health Connect unavailable: HR removed & re-weighted.
     * - >=14 nights & valid HR: 45/20/20/15 with low HR never penalised.
     */
    fun partsWithRhr(
        asleepMin: Double?,
        needMin: Double?,
        efficiencyPct: Double?,
        consistency: Double?,
        tonightRhrBpm: Int?,
        rhrBaseline: BaselineState,
        poorCoverage: Boolean = false,
        unavailableStatus: RhrStatus? = null,
    ): Parts? {
        val base = parts(asleepMin, needMin, efficiencyPct, consistency) ?: return null
        val cfg = Baselines.restingHRCfg
        val validRhr = tonightRhrBpm?.takeIf { !poorCoverage && it.toDouble() in cfg.minVal..cfg.maxVal }

        if (unavailableStatus == RhrStatus.NOT_ON_STRAP || unavailableStatus == RhrStatus.NEEDS_HEALTH_CONNECT) {
            return base.copy(
                rhrEnabled = true,
                sleepingHr = SleepingHrDetail(
                    valueBpm = null,
                    baselineBpm = rhrBaseline.baseline.takeIf { rhrBaseline.nValid >= RHR_BASELINE_MIN_NIGHTS },
                    baselineNights = rhrBaseline.nValid,
                    hrScore = null,
                    status = unavailableStatus,
                    poorCoverage = poorCoverage,
                ),
            )
        }

        if (rhrBaseline.nValid < RHR_BASELINE_MIN_NIGHTS) {
            return base.copy(
                rhrEnabled = true,
                sleepingHr = SleepingHrDetail(
                    valueBpm = if (poorCoverage) null else validRhr,
                    baselineBpm = null,
                    baselineNights = rhrBaseline.nValid,
                    hrScore = null,
                    status = RhrStatus.LEARNING_RANGE,
                    poorCoverage = poorCoverage,
                ),
            )
        }

        if (validRhr == null) {
            return base.copy(
                rhrEnabled = true,
                sleepingHr = SleepingHrDetail(
                    valueBpm = null,
                    baselineBpm = rhrBaseline.baseline,
                    baselineNights = rhrBaseline.nValid,
                    hrScore = null,
                    status = RhrStatus.MISSING_OR_POOR,
                    poorCoverage = poorCoverage,
                ),
            )
        }

        val dev = Baselines.deviation(validRhr.toDouble(), rhrBaseline)
        val status = when {
            dev.z > 1.0 -> RhrStatus.ABOVE
            dev.z < -1.0 -> RhrStatus.BELOW
            else -> RhrStatus.NORMAL
        }
        val hrScore = restingHrScore(validRhr.toDouble(), rhrBaseline)
        return base.copy(
            restingHrScore = hrScore,
            rhrEnabled = true,
            sleepingHr = SleepingHrDetail(
                valueBpm = validRhr,
                baselineBpm = rhrBaseline.baseline,
                baselineNights = rhrBaseline.nValid,
                hrScore = hrScore,
                status = status,
                poorCoverage = false,
            ),
        )
    }
}
