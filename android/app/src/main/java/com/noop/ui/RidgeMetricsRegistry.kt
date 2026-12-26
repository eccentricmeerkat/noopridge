package com.noop.ui

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.noop.R
import com.noop.metrics.MetricId

// RS-12h + RS-14 #3: single canonical registry for Ridge Metrics, provenance labels, and "What it means"
// descriptions (including whether higher or lower is better). Today, detail pages, Insights (`RidgeExplore`),
// and Ridge Metrics (`RidgeMetricsScreen`) all read from this registry so labels and explanations never drift.
//
// Matches the 6 groups and 39 metrics on `RidgeMetrics.dc.html`. Vitality stays off this list per RS-12h
// (its guide page `GuideScore.VITALITY` remains reachable from existing links).

/** The six collapsible groups on Ridge Metrics, in board order (Core first). */
internal enum class RidgeMetricGroup(
    val key: String,
    val canonicalTitle: String,
    @StringRes val titleRes: Int,
    val iconPath: String,
    val iconColor: Color,
) {
    CORE(
        key = "core",
        canonicalTitle = "Core Metrics",
        titleRes = R.string.ridge_metrics_group_core,
        iconPath = "M12 3.500a8.500 8.500 0 1 0 0 17 8.500 8.500 0 0 0 0-17zM12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8z",
        iconColor = Ridge.brand,
    ),
    SLEEP(
        key = "sleep",
        canonicalTitle = "Sleep",
        titleRes = R.string.ridge_metrics_group_sleep,
        iconPath = "M19.5 14.5A8 8 0 0 1 9.5 4.5a8 8 0 1 0 10 10z",
        iconColor = Ridge.dataHrv,
    ),
    VITALS(
        key = "vitals",
        canonicalTitle = "Recovery and vitals",
        titleRes = R.string.ridge_metrics_group_vitals,
        iconPath = "M12 20s-7.500-4.600-7.500-10A4.300 4.300 0 0 1 12 7.400 4.300 4.300 0 0 1 19.500 10c0 5.400-7.500 10-7.500 10z",
        iconColor = Ridge.dataHeart,
    ),
    EFFORT(
        key = "effort",
        canonicalTitle = "Effort and training",
        titleRes = R.string.ridge_metrics_group_effort,
        iconPath = "M15 3.500a1.500 1.500 0 1 0 0 3 1.500 1.500 0 0 0 0-3M13 8.500l-3 4 3 2.500-1.500 5M10 12.500l-4 .500M13 8.500l2.500 2.500H19M13 15l3.500 1.500L15 20",
        iconColor = Ridge.effort,
    ),
    BODY(
        key = "body",
        canonicalTitle = "Fitness and age",
        titleRes = R.string.ridge_metrics_group_body,
        iconPath = "M2.500 19 9 8l3.200 5.200L15 9l6.500 10z",
        iconColor = Ridge.brand,
    ),
    FUEL(
        key = "fuel",
        canonicalTitle = "Food, drink and mind",
        titleRes = R.string.ridge_metrics_group_fuel,
        iconPath = "M7 3v8M5 3v5a2 2 0 0 0 4 0V3M7 11v10M16 3c-2 1.500-3 4-3 7h3v11",
        iconColor = Ridge.dataEnergy,
    ),
}

/**
 * One metric in the single Ridge Metrics registry.
 *
 * [whatItMeans] is written once here (RS-14 #3) and always states whether higher, lower, or staying near your
 * baseline is better; Insights (`RidgeExplore`) reads it directly via [RidgeMetricsRegistry.whatItMeansForExploreKey].
 */
internal data class RidgeMetricEntry(
    val key: String,
    val name: String,
    val group: RidgeMetricGroup,
    val tag: MetricDataTag,
    val iconPath: String,
    val iconColor: Color,
    val summary: String,
    val whatItMeans: String,
    val guideScore: GuideScore,
    val searchTerms: String = "",
    val exploreKeys: Set<String> = emptySet(),
    val metricId: MetricId? = null,
)

private val MetricZonesGold = Color(0xFFF2D14B)
private val MetricHydrationBlue = Color(0xFF79C7F5)
private val MetricMindMint = Color(0xFF5FE6C3)

/**
 * Single source of truth for all 39 Ridge Metrics, their provenance tags, their guide pages, and their
 * "What it means" explanations (including higher/lower directionality for RS-14 #3).
 */
internal object RidgeMetricsRegistry {

    /** All 39 metrics on the Ridge Metrics board, in board order. */
    val entries: List<RidgeMetricEntry> = listOf(
        // --- Core Metrics (4) ---
        RidgeMetricEntry(
            key = "readiness",
            name = "Readiness",
            group = RidgeMetricGroup.CORE,
            tag = MetricDataTag.RIDGE_FORMULA,
            iconPath = "M12 3.500a8.500 8.500 0 1 0 0 17 8.500 8.500 0 0 0 0-17zM12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8z",
            iconColor = Ridge.charge,
            summary = "How ready you are for more, right now",
            whatItMeans = "Blends this morning's Charge (80%) and Rest (20%), then steps down as you build Effort through the day. Higher is better: a higher band leaves more room for hard training.",
            guideScore = GuideScore.READINESS,
            searchTerms = "synthesis ready",
            metricId = MetricId.READINESS,
        ),
        RidgeMetricEntry(
            key = "charge",
            name = "Charge",
            group = RidgeMetricGroup.CORE,
            tag = MetricDataTag.RIDGE_FORMULA,
            iconPath = "M13 3L5 13h6l-1 8 8-10h-6z",
            iconColor = Ridge.charge,
            summary = "How recovered your body is this morning",
            whatItMeans = "How recovered your body is this morning, scored from your overnight HRV against your own baseline, then adjusted for resting heart rate, rest quality, breathing rate and skin temperature. Higher is better.",
            guideScore = GuideScore.CHARGE,
            searchTerms = "recovery battery",
            exploreKeys = setOf("recovery", "charge"),
            metricId = MetricId.CHARGE,
        ),
        RidgeMetricEntry(
            key = "effort",
            name = "Effort",
            group = RidgeMetricGroup.CORE,
            tag = MetricDataTag.RIDGE_FORMULA,
            iconPath = "M3 10v4M6 7v10M18 7v10M21 10v4M6 12h12",
            iconColor = Ridge.effort,
            summary = "The load on your heart today",
            whatItMeans = "Cardiovascular load for the day on a 0–100 scale. It climbs with time spent at a raised heart rate and gets harder to push higher. Neither higher nor lower is better on its own: match it to your Charge (higher on a training day, lower on a recovery day).",
            guideScore = GuideScore.EFFORT,
            searchTerms = "strain",
            exploreKeys = setOf("strain", "effort"),
            metricId = MetricId.EFFORT,
        ),
        RidgeMetricEntry(
            key = "rest",
            name = "Rest",
            group = RidgeMetricGroup.CORE,
            tag = MetricDataTag.RIDGE_FORMULA,
            iconPath = "M19.5 14.5A8 8 0 0 1 9.5 4.5a8 8 0 1 0 10 10z",
            iconColor = Ridge.brand,
            summary = "The sleep you got against what you needed",
            whatItMeans = "How full last night's sleep was, on a 0–100 scale combining time asleep, sleep efficiency, and deep plus REM sleep. Higher is better, and Rest also feeds into Charge and Readiness.",
            guideScore = GuideScore.REST,
            searchTerms = "sleep performance",
            exploreKeys = setOf("rest"),
            metricId = MetricId.REST,
        ),

        // --- Sleep (8) ---
        RidgeMetricEntry(
            key = "score",
            name = "Sleep score",
            group = RidgeMetricGroup.SLEEP,
            tag = MetricDataTag.RIDGE_FORMULA,
            iconPath = "M12 3.500l2.600 5.400 5.900.8-4.300 4.100 1 5.900L12 16.900l-5.200 2.800 1-5.900L3.500 9.700l5.900-.8z",
            iconColor = Ridge.brand,
            summary = "How good last night was, in one number",
            whatItMeans = "How well each night went from 0 to 100: time asleep against your personal need, steady bed and wake times, sleep efficiency, and calm sleeping heart rate. Higher is better.",
            guideScore = GuideScore.SLEEP_SCORE,
            searchTerms = "quality",
            exploreKeys = setOf("sleep_score"),
            metricId = MetricId.SLEEP_SCORE,
        ),
        RidgeMetricEntry(
            key = "need",
            name = "Sleep need",
            group = RidgeMetricGroup.SLEEP,
            tag = MetricDataTag.RIDGE_FORMULA,
            iconPath = "M3 18V7M3 13h18v5M21 13a4 4 0 0 0-4-4h-7v4M6.500 8.500a1.500 1.500 0 1 0 0 3 1.500 1.500 0 0 0 0-3",
            iconColor = Ridge.brand,
            summary = "How long you should sleep tonight",
            whatItMeans = "Your nightly sleep target, built from your base sleep need plus extra for high Effort and a share of recent sleep debt, minus today's naps. Neither higher nor lower is better on its own: meeting your target is what counts.",
            guideScore = GuideScore.SLEEP_NEED,
            searchTerms = "target hours",
            exploreKeys = setOf("sleep_need"),
            metricId = MetricId.SLEEP_NEED,
        ),
        RidgeMetricEntry(
            key = "debt",
            name = "Sleep debt",
            group = RidgeMetricGroup.SLEEP,
            tag = MetricDataTag.RIDGE_FORMULA,
            iconPath = "M4 7l6 6 4-4 6 7M20 11v5h-5",
            iconColor = Ridge.stateLow,
            summary = "Sleep you still owe from recent nights",
            whatItMeans = "A running balance of sleep you fell short of over the last 14 tracked nights, carried forward with decay and repaid when you sleep past your base need. Lower is better.",
            guideScore = GuideScore.DEBT,
            searchTerms = "owed catch up",
            exploreKeys = setOf("sleep_debt"),
            metricId = MetricId.SLEEP_DEBT,
        ),
        RidgeMetricEntry(
            key = "hours",
            name = "Time asleep",
            group = RidgeMetricGroup.SLEEP,
            tag = MetricDataTag.DERIVED,
            iconPath = "M12 3.500a8.500 8.500 0 1 0 0 17 8.500 8.500 0 0 0 0-17zM12 7.500V12l3 2",
            iconColor = Ridge.brand,
            summary = "Hours asleep, not hours in bed",
            whatItMeans = "Total time you were actually asleep each night, excluding awake periods in bed. Higher is better up to your sleep need; sleeping well past your need adds little.",
            guideScore = GuideScore.TIME_ASLEEP,
            searchTerms = "duration hours",
            exploreKeys = setOf("sleep"),
            metricId = MetricId.SLEEP_DURATION,
        ),
        RidgeMetricEntry(
            key = "stages",
            name = "Sleep stages",
            group = RidgeMetricGroup.SLEEP,
            tag = MetricDataTag.DERIVED,
            iconPath = "M3 8h4v8h4v-5h4v7h3V6h3",
            iconColor = Ridge.dataHrv,
            summary = "Light, deep, REM and awake time",
            whatItMeans = "Time spent in Light, Deep (slow-wave), REM, and Awake stages overnight, estimated from heart rate, HRV and movement. Higher Deep and REM shares are generally better for physical and cognitive recovery, while lower awake time is better.",
            guideScore = GuideScore.SLEEP_STAGES,
            searchTerms = "rem deep light awake hypnogram",
        ),
        RidgeMetricEntry(
            key = "eff",
            name = "Sleep efficiency",
            group = RidgeMetricGroup.SLEEP,
            tag = MetricDataTag.DERIVED,
            iconPath = "M6 18 18 6M7.500 6a1.500 1.500 0 1 0 0 3 1.500 1.500 0 0 0 0-3M16.500 15a1.500 1.500 0 1 0 0 3 1.500 1.500 0 0 0 0-3",
            iconColor = Ridge.dataBreath,
            summary = "The share of time in bed you were asleep",
            whatItMeans = "The percentage of time in bed that you actually spent asleep rather than awake or restless. Above 85% is typical for good sleepers. Higher is better.",
            guideScore = GuideScore.SLEEP_EFFICIENCY,
            searchTerms = "percent in bed",
            exploreKeys = setOf("efficiency"),
        ),
        RidgeMetricEntry(
            key = "consist",
            name = "Sleep consistency",
            group = RidgeMetricGroup.SLEEP,
            tag = MetricDataTag.DERIVED,
            iconPath = "M4 6h16v14H4zM4 10h16M8 3v4M16 3v4M9 15l2 2 4-4",
            iconColor = Ridge.dataBreath,
            summary = "How steady your bedtime and wake time are",
            whatItMeans = "How closely your bed and wake times line up across recent nights. A steady schedule keeps your circadian rhythm anchored and supports deeper sleep. Higher is better.",
            guideScore = GuideScore.SLEEP_CONSISTENCY,
            searchTerms = "regularity bedtime schedule",
        ),
        RidgeMetricEntry(
            key = "sleephr",
            name = "Sleeping heart rate",
            group = RidgeMetricGroup.SLEEP,
            tag = MetricDataTag.DERIVED,
            iconPath = "M12 20s-7.500-4.600-7.500-10A4.300 4.300 0 0 1 12 7.400 4.300 4.300 0 0 1 19.500 10c0 5.400-7.500 10-7.500 10z",
            iconColor = Ridge.dataHeart,
            summary = "Your average heart rate while asleep",
            whatItMeans = "Your heart rate overnight while asleep. A calm, lower sleeping heart rate points to smooth recovery, while a raised rate often follows late meals, alcohol, stress or hard training. Lower is better, judged against your own baseline.",
            guideScore = GuideScore.SLEEPING_HR,
            searchTerms = "overnight bpm pulse",
        ),

        // --- Recovery and vitals (8) ---
        RidgeMetricEntry(
            key = "hrv",
            name = "HRV",
            group = RidgeMetricGroup.VITALS,
            tag = MetricDataTag.DERIVED,
            iconPath = "M3 12h4l2-5 4 10 2-5h6",
            iconColor = Ridge.dataHrv,
            summary = "The variation between your heartbeats",
            whatItMeans = "Heart-rate variability (overnight rMSSD, in milliseconds) measures the tiny beat-to-beat timing differences driven by your autonomic nervous system. Higher is better, judged against your own baseline: readings above your normal point to strong recovery, while a run of lower nights suggests easing off.",
            guideScore = GuideScore.HRV,
            searchTerms = "heart rate variability rmssd",
            exploreKeys = setOf("hrv"),
            metricId = MetricId.HRV,
        ),
        RidgeMetricEntry(
            key = "rhr",
            name = "Resting heart rate",
            group = RidgeMetricGroup.VITALS,
            tag = MetricDataTag.DERIVED,
            iconPath = "M12 20s-7.500-4.600-7.500-10A4.300 4.300 0 0 1 12 7.400 4.300 4.300 0 0 1 19.500 10c0 5.400-7.500 10-7.500 10z",
            iconColor = Ridge.dataHeart,
            summary = "Your lowest steady heart rate overnight",
            whatItMeans = "Your lowest steady heart rate during sleep (in bpm). Lower is better, judged against your own baseline: fitter hearts pump more efficiently, while a rise of a few beats above your normal often signals stress, poor sleep, alcohol, illness or heavy training.",
            guideScore = GuideScore.RESTING_HR,
            searchTerms = "rhr pulse bpm",
            exploreKeys = setOf("rhr"),
            metricId = MetricId.RESTING_HR,
        ),
        RidgeMetricEntry(
            key = "hr",
            name = "Heart rate",
            group = RidgeMetricGroup.VITALS,
            tag = MetricDataTag.STRAP,
            iconPath = "M12 20s-7.500-4.600-7.500-10A4.300 4.300 0 0 1 12 7.400 4.300 4.300 0 0 1 19.500 10c0 5.400-7.500 10-7.500 10zM6.500 12h3l1.500-2.500 2 4 1.500-1.500h2.500",
            iconColor = Ridge.dataHeart,
            summary = "Beats per minute, live from the strap",
            whatItMeans = "Your live heart rate in beats per minute, read straight from the optical sensor on your wrist. Neither higher nor lower is better on its own: lower is better at rest, while higher is expected during exercise.",
            guideScore = GuideScore.HEART_RATE,
            searchTerms = "bpm pulse live",
            exploreKeys = setOf("avg_hr"),
        ),
        RidgeMetricEntry(
            key = "resp",
            name = "Breathing rate",
            group = RidgeMetricGroup.VITALS,
            tag = MetricDataTag.DERIVED,
            iconPath = "M3 9h11a3 3 0 1 0-3-3M3 15h15a3 3 0 1 1-3 3",
            iconColor = Ridge.dataBreath,
            summary = "Breaths a minute while you sleep",
            whatItMeans = "Respiratory rate is how many breaths you take per minute during sleep, derived from the rhythm of your heartbeats (respiratory sinus arrhythmia). Most healthy adults sit around 12–20 breaths/min and barely vary night to night. Lower or steadier within your own baseline is better; a sudden rise of 1–2 breaths/min can flag illness, altitude, or heavy strain.",
            guideScore = GuideScore.BREATHING_RATE,
            searchTerms = "respiratory rpm",
            exploreKeys = setOf("resp"),
            metricId = MetricId.RESP_RATE,
        ),
        RidgeMetricEntry(
            key = "skin",
            name = "Skin temperature",
            group = RidgeMetricGroup.VITALS,
            tag = MetricDataTag.DERIVED,
            iconPath = "M10 4.500a2 2 0 0 1 4 0v9.200a4 4 0 1 1-4 0zM12 10v6",
            iconColor = Ridge.dataEnergy,
            summary = "How far from your usual you ran overnight",
            whatItMeans = "How far your wrist skin temperature drifted from your own overnight baseline (in °C). Closer to your baseline (0.0 °C) is better: small swings are normal, while a sustained rise can go with illness, hard training, a late meal or menstrual cycle shifts. Not a fever thermometer.",
            guideScore = GuideScore.SKIN_TEMP,
            searchTerms = "temp warm fever",
            exploreKeys = setOf("skin", "skin_temp"),
            metricId = MetricId.SKIN_TEMP_DEV,
        ),
        RidgeMetricEntry(
            key = "spo2",
            name = "Blood oxygen",
            group = RidgeMetricGroup.VITALS,
            tag = MetricDataTag.DERIVED,
            iconPath = "M12 3s6 6.500 6 11a6 6 0 0 1-12 0c0-4.500 6-11 6-11z",
            iconColor = Ridge.effort,
            summary = "Estimated oxygen level during sleep",
            whatItMeans = "Estimated blood oxygen saturation (SpO₂) during sleep from the strap's optical sensor. Higher is better, with 95–100% typical at sea level; lower readings can occur at altitude or with poor strap fit. Not a medical device reading.",
            guideScore = GuideScore.BLOOD_OXYGEN,
            searchTerms = "spo2 saturation",
            exploreKeys = setOf("spo2"),
            metricId = MetricId.SPO2,
        ),
        RidgeMetricEntry(
            key = "stress",
            name = "Stress",
            group = RidgeMetricGroup.VITALS,
            tag = MetricDataTag.RIDGE_FORMULA,
            iconPath = "M2.500 12c1.600-3.500 3.200-3.500 4.800 0s3.200 3.500 4.700 0 3.200-3.500 4.800 0 3.100 3.500 4.700 0",
            iconColor = Ridge.stateModerate,
            summary = "Load on your nervous system while still",
            whatItMeans = "Autonomic load on a 0–3 scale comparing your heart rate and HRV with your own recent 30-day normal while you are still. Lower is better at rest: sustained high readings signal physical or mental load, though they cannot tell the two apart.",
            guideScore = GuideScore.STRESS,
            searchTerms = "autonomic calm",
            exploreKeys = setOf("stress"),
            metricId = MetricId.STRESS,
        ),
        RidgeMetricEntry(
            key = "base",
            name = "Your normal",
            group = RidgeMetricGroup.VITALS,
            tag = MetricDataTag.DERIVED,
            iconPath = "M3 8h18M3 16h18M4 13l4-2 4 2 4-3 4 2",
            iconColor = Ridge.brand,
            summary = "The personal range behind every chart band",
            whatItMeans = "Your personal usual range for HRV, resting heart rate, breathing rate and skin temperature, calculated as the mean ± 1 SD of your last 60 tracked nights (personal from night 14). Staying inside your own normal band is better than chasing population averages.",
            guideScore = GuideScore.BASELINES,
            searchTerms = "baseline calibrating range",
        ),

        // --- Effort and training (9) ---
        RidgeMetricEntry(
            key = "target",
            name = "Effort target",
            group = RidgeMetricGroup.EFFORT,
            tag = MetricDataTag.RIDGE_FORMULA,
            iconPath = "M12 3.500a8.500 8.500 0 1 0 0 17 8.500 8.500 0 0 0 0-17zM12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8z",
            iconColor = Ridge.effort,
            summary = "How much Effort suits you today",
            whatItMeans = "The daily Effort ceiling that fits this morning's Charge: 86 at Charge 67+, 67 from 34–66, and 48 below 34. Neither higher nor lower is better on its own: staying near your target balances fitness gains with recovery.",
            guideScore = GuideScore.EFFORT_TARGET,
            searchTerms = "strain goal",
        ),
        RidgeMetricEntry(
            key = "zones",
            name = "Heart-rate zones",
            group = RidgeMetricGroup.EFFORT,
            tag = MetricDataTag.DERIVED,
            iconPath = "M5 20v-5M9.500 20v-8M14 20V8M18.500 20V4",
            iconColor = MetricZonesGold,
            summary = "Five bands from easy to all out",
            whatItMeans = "Five intensity bands from 50% to 100% of your max heart rate (Zone 1 very light through Zone 5 maximum). Neither higher nor lower is better on its own: Zones 1–2 build aerobic base and aid recovery, while Zones 4–5 build peak speed and fitness.",
            guideScore = GuideScore.HR_ZONES,
            searchTerms = "z1 z2 z3 z4 z5 zone",
        ),
        RidgeMetricEntry(
            key = "maxhr",
            name = "Max heart rate",
            group = RidgeMetricGroup.EFFORT,
            tag = MetricDataTag.DERIVED,
            iconPath = "M12 20V5M6 11l6-6 6 6M5 3h14",
            iconColor = Ridge.dataHeart,
            summary = "The ceiling your zones are set from",
            whatItMeans = "The highest heart rate your zones and Effort calculations are anchored to — estimated from your age using Tanaka's formula (208 − 0.7 × age) unless you set a manual value in Settings. Neither higher nor lower is better; accuracy matters so your zones fit you.",
            guideScore = GuideScore.MAX_HR,
            searchTerms = "maximum bpm",
            exploreKeys = setOf("max_hr"),
            metricId = MetricId.MAX_HR,
        ),
        RidgeMetricEntry(
            key = "load",
            name = "Training load",
            group = RidgeMetricGroup.EFFORT,
            tag = MetricDataTag.DERIVED,
            iconPath = "M4 17l6-6 4 4 6-8M15 7h5v5",
            iconColor = Ridge.effort,
            summary = "This week against your last four",
            whatItMeans = "Compares your recent 7-day training load with your longer 28-to-42-day baseline (ACWR, fitness and fatigue). Neither higher nor lower is better: an acute-to-chronic ratio around 0.8–1.3 is a steady build, while spikes above 1.5 raise injury risk.",
            guideScore = GuideScore.TRAINING_LOAD,
            searchTerms = "acute chronic ratio ramp",
            exploreKeys = setOf("acwr"),
            metricId = MetricId.ACWR,
        ),
        RidgeMetricEntry(
            key = "energy",
            name = "Active energy",
            group = RidgeMetricGroup.EFFORT,
            tag = MetricDataTag.DERIVED,
            iconPath = "M12 3c1 3.500 5 5.500 5 10a5 5 0 0 1-10 0c0-2 1-3.200 2-4.200.2 1.400 1 2.200 1.800 2.400C10.500 8.500 11 5.500 12 3z",
            iconColor = Ridge.dataEnergy,
            summary = "Calories burned by moving",
            whatItMeans = "Estimated calories burned across the day from your heart rate and body profile (with Health Connect or Apple Health as fallback). Neither higher nor lower is better on its own: it reflects how active you were.",
            guideScore = GuideScore.ACTIVE_ENERGY,
            searchTerms = "kcal calories burned",
            exploreKeys = setOf("active_kcal"),
            metricId = MetricId.ACTIVE_KCAL,
        ),
        RidgeMetricEntry(
            key = "steps",
            name = "Steps",
            group = RidgeMetricGroup.EFFORT,
            tag = MetricDataTag.STRAP,
            iconPath = "M8.200 3.500c1.700 0 2.800 2.200 2.800 4.600S9.800 12 8.200 12 5.400 10.400 5.400 8.100 6.500 3.500 8.200 3.500zM16.200 9c1.700 0 2.800 2.200 2.800 4.600s-1.200 3.900-2.800 3.900-2.800-1.600-2.800-3.900S14.500 9 16.200 9z",
            iconColor = Ridge.stateGood,
            summary = "Steps counted by your strap",
            whatItMeans = "Daily step count from your strap, falling back to phone or Health Connect counts when the strap has none. Higher is generally better for everyday cardiovascular and metabolic health.",
            guideScore = GuideScore.STEPS,
            searchTerms = "walking",
            exploreKeys = setOf("steps", "steps_est"),
            metricId = MetricId.STEPS,
        ),
        RidgeMetricEntry(
            key = "hrr",
            name = "Heart-rate recovery",
            group = RidgeMetricGroup.EFFORT,
            tag = MetricDataTag.DERIVED,
            iconPath = "M4 6l6 7 4-3 6 8M20 13v5h-5",
            iconColor = Ridge.dataHeart,
            summary = "How fast your heart slows after hard work",
            whatItMeans = "How many beats per minute your heart rate drops 1, 2 and 5 minutes after a sustained hard workout (≥ 70% max HR for at least 2 minutes). Higher is better: a faster drop reflects stronger parasympathetic reactivation and cardiovascular fitness.",
            guideScore = GuideScore.HRR,
            searchTerms = "hrr drop 60 seconds",
        ),
        RidgeMetricEntry(
            key = "volume",
            name = "Training volume",
            group = RidgeMetricGroup.EFFORT,
            tag = MetricDataTag.DERIVED,
            iconPath = "M3 10v4M6 7v10M18 7v10M21 10v4M6 12h12",
            iconColor = Ridge.effort,
            summary = "Total weight lifted",
            whatItMeans = "Total kilograms lifted across working sets (weight × reps, excluding warm-up sets) from imported strength sessions. Neither higher nor lower is better on a single day; steady progression over weeks builds strength.",
            guideScore = GuideScore.TRAINING_VOLUME,
            searchTerms = "kg lifted sets reps strength hevy liftosaur",
        ),
        RidgeMetricEntry(
            key = "muscles",
            name = "Muscle load",
            group = RidgeMetricGroup.EFFORT,
            tag = MetricDataTag.RIDGE_FORMULA,
            iconPath = "M12 2.500a2 2 0 1 0 0 4 2 2 0 0 0 0-4zM5 9h14M9 9l.500 6L8 21M15 9l-.500 6L16 21M9.500 15h5",
            iconColor = Ridge.stateLow,
            summary = "Which muscles worked harder than usual",
            whatItMeans = "Compares each muscle group's recent working sets and sport load against your own 28-day usual. Neither higher nor lower is better: it shows which muscles were worked harder than usual or left untouched, not clinical soreness.",
            guideScore = GuideScore.MUSCLE_LOAD,
            searchTerms = "muscle map soreness",
        ),

        // --- Fitness and age (4) ---
        RidgeMetricEntry(
            key = "vo2",
            name = "VO₂ max",
            group = RidgeMetricGroup.BODY,
            tag = MetricDataTag.DERIVED,
            iconPath = "M12 4v9M12 13c-1.500 0-2.500-1-3-2M12 13c1.500 0 2.500-1 3-2M8.500 7C5.500 8.500 4 13 4 17c0 2 1 3 2.500 3 2.500 0 3-2 3-5V8M15.500 7c3 1.500 4.500 6 4.500 10 0 2-1 3-2.500 3-2.500 0-3-2-3-5V8",
            iconColor = Ridge.brand,
            summary = "How much oxygen you can use at full effort",
            whatItMeans = "An estimate of the maximum oxygen your body can use during all-out aerobic exercise (ml/kg/min), updated weekly from resting heart rate, age, sex and optional waist and activity. Higher is better for aerobic fitness and longevity.",
            guideScore = GuideScore.VO2,
            searchTerms = "vo2 cardio fitness",
            exploreKeys = setOf("vo2max"),
            metricId = MetricId.VO2_MAX,
        ),
        RidgeMetricEntry(
            key = "fitage",
            name = "Fitness age",
            group = RidgeMetricGroup.BODY,
            tag = MetricDataTag.DERIVED,
            iconPath = "M15 3.500a1.500 1.500 0 1 0 0 3 1.500 1.500 0 0 0 0-3M13 8.500l-3 4 3 2.500-1.500 5M10 12.500l-4 .500M13 8.500l2.500 2.500H19M13 15l3.500 1.500L15 20",
            iconColor = Ridge.brand,
            summary = "The age your VO₂ max is typical for",
            whatItMeans = "The age whose reference aerobic fitness matches your recent resting heart rate and active days (Effort ≥ 30). Lower than your calendar age is better.",
            guideScore = GuideScore.FIT_AGE,
            searchTerms = "cardio age",
            exploreKeys = setOf("fitness_age"),
            metricId = MetricId.FITNESS_AGE,
        ),
        RidgeMetricEntry(
            key = "bodyage",
            name = "Body age",
            group = RidgeMetricGroup.BODY,
            tag = MetricDataTag.RIDGE_FORMULA,
            iconPath = "M2.500 19 9 8l3.200 5.200L15 9l6.500 10z",
            iconColor = Ridge.brand,
            summary = "How old your body behaves",
            whatItMeans = "A weekly wellness estimate of the age your recent resting heart rate, sleep duration, sleep regularity, HRV and daily steps resemble. Lower than your calendar age is better; it is a wellness guide, not a clinical biological age.",
            guideScore = GuideScore.BODY_AGE,
            searchTerms = "biological get younger",
            exploreKeys = setOf("body_age"),
            metricId = MetricId.BODY_AGE,
        ),
        RidgeMetricEntry(
            key = "weight",
            name = "Weight",
            group = RidgeMetricGroup.BODY,
            tag = MetricDataTag.IMPORTED,
            iconPath = "M4 5h16v14H4zM9 10a3 3 0 0 1 6 0M12 10l1.500-2",
            iconColor = Ridge.dataEnergy,
            summary = "From your scale or typed in",
            whatItMeans = "Body weight from Health Connect, a connected scale or manual entry. Neither higher nor lower is better on its own: it depends on your body composition and personal goal.",
            guideScore = GuideScore.WEIGHT,
            searchTerms = "kg mass scale",
            exploreKeys = setOf("weight"),
        ),

        // --- Food, drink and mind (6) ---
        RidgeMetricEntry(
            key = "kcalin",
            name = "Calories eaten",
            group = RidgeMetricGroup.FUEL,
            tag = MetricDataTag.IMPORTED,
            iconPath = "M7 3v8M5 3v5a2 2 0 0 0 4 0V3M7 11v10M16 3c-2 1.500-3 4-3 7h3v11",
            iconColor = Ridge.dataEnergy,
            summary = "From your food app",
            whatItMeans = "Total food energy logged from your meals via Health Connect or nutrition import. Neither higher nor lower is better on its own: it depends on your energy expenditure and goal.",
            guideScore = GuideScore.CALORIES_EATEN,
            searchTerms = "food nutrition intake kcal",
            exploreKeys = setOf("calories_in"),
        ),
        RidgeMetricEntry(
            key = "balance",
            name = "Energy balance",
            group = RidgeMetricGroup.FUEL,
            tag = MetricDataTag.DERIVED,
            iconPath = "M12 4v16M7 20h10M4 8h16M4 8l-2 5h5zM20 8l-3 5h5z",
            iconColor = Ridge.dataEnergy,
            summary = "Calories eaten against calories burned",
            whatItMeans = "The difference between calories eaten and total calories burned in a day (deficit when negative, surplus when positive). Neither higher nor lower is better on its own: match it to whether you are aiming to lose, maintain or gain weight.",
            guideScore = GuideScore.ENERGY_BALANCE,
            searchTerms = "deficit surplus kcal",
        ),
        RidgeMetricEntry(
            key = "water",
            name = "Hydration",
            group = RidgeMetricGroup.FUEL,
            tag = MetricDataTag.IMPORTED,
            iconPath = "M12 3s6 6.500 6 11a6 6 0 0 1-12 0c0-4.500 6-11 6-11z",
            iconColor = MetricHydrationBlue,
            summary = "What you drank against your goal",
            whatItMeans = "Water you logged today compared against your daily fluid goal (based on sex baseline plus an Effort bump). Higher is better up to your daily goal; staying hydrated supports circulation and recovery.",
            guideScore = GuideScore.HYDRATION,
            searchTerms = "water litres drink",
        ),
        RidgeMetricEntry(
            key = "caf",
            name = "Active caffeine",
            group = RidgeMetricGroup.FUEL,
            tag = MetricDataTag.DERIVED,
            iconPath = "M4 9h12v5a5 5 0 0 1-5 5H9a5 5 0 0 1-5-5zM16 10h1.500a2.500 2.500 0 0 1 0 5H16M8 3v2M12 3v2",
            iconColor = Ridge.charge,
            summary = "Caffeine still in your system",
            whatItMeans = "Estimated milligrams of caffeine still active in your body from logged drinks, modelled with a 5.5-hour half-life. Lower is better close to bedtime, as residual caffeine can cut into deep sleep.",
            guideScore = GuideScore.ACTIVE_CAFFEINE,
            searchTerms = "coffee mg half-life",
            exploreKeys = setOf("caffeine_mg"),
        ),
        RidgeMetricEntry(
            key = "mindful",
            name = "Mindful minutes",
            group = RidgeMetricGroup.FUEL,
            tag = MetricDataTag.IMPORTED,
            iconPath = "M12 6.500a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM12 9v5M7 21c1-4 3-5.500 5-5.500s4 1.500 5 5.500M4 14c2.500 0 5-1.500 8-1.500s5.500 1.500 8 1.500",
            iconColor = MetricMindMint,
            summary = "Minutes of breathing and meditation",
            whatItMeans = "Minutes of meditation, guided breathing and mindful sessions from Ridge and Health Connect. Higher is generally better, as far as it fits your routine, and can help settle autonomic stress.",
            guideScore = GuideScore.MINDFUL_MINUTES,
            searchTerms = "meditation breathe",
            exploreKeys = setOf("mindful_min"),
        ),
        RidgeMetricEntry(
            key = "mood",
            name = "Mood",
            group = RidgeMetricGroup.FUEL,
            tag = MetricDataTag.IMPORTED,
            iconPath = "M12 3.500a8.500 8.500 0 1 0 0 17 8.500 8.500 0 0 0 0-17zM8.500 14c1 1.500 2.200 2 3.500 2s2.500-.500 3.500-2M9 9.500h.010M15 9.500h.010",
            iconColor = Ridge.stateGood,
            summary = "Your daily check-in, 1 to 5",
            whatItMeans = "Your self-reported daily mood check-in on a 1 to 5 scale. Higher is better, and tracking it alongside sleep and Charge helps reveal what lifts or drains how you feel.",
            guideScore = GuideScore.MOOD,
            searchTerms = "journal feeling",
            exploreKeys = setOf("mood"),
        ),
    )

    /**
     * RS-14 #3: "What it means" descriptions (with explicit higher/lower directionality) for Insights-only
     * catalog keys that are not top-level rows in the 39-metric Ridge Metrics board.
     */
    val exploreSupplementaryAbout: Map<String, String> = mapOf(
        "workout_kcal" to "Calories burned during saved workouts, summed per day. Part of total calories, not on top of it. Neither higher nor lower is better: it follows how much you trained.",
        "hc_active_kcal" to "Calories burned by movement above resting as reported by Health Connect. Neither higher nor lower is better: it follows how active you were.",
        "exercise_count" to "Number of workouts recorded on a day. Neither higher nor lower is better on a single day; balance hard days with recovery.",
        "ctl" to "Chronic training load (Fitness): your exponentially weighted daily Effort over 42 days. Higher reflects a bigger aerobic and training base built over time.",
        "atl" to "Acute training load (Fatigue): your exponentially weighted daily Effort over the last 7 days. Neither higher nor lower is better on its own: keep it balanced against your 42-day Fitness.",
        "form" to "Training balance (Fitness minus Fatigue). Above zero means fresher; below zero means carrying fatigue. Higher means fresher, though slightly below zero is normal during a build block.",
        "sdnn" to "Standard deviation of normal-to-normal heartbeat intervals (SDNN, in ms) over the measured window. Higher is better, judged against your own baseline. It differs from overnight rMSSD HRV, so do not compare the two directly.",
        "deep_min" to "Minutes of deep (slow-wave) sleep overnight, when physical repair and growth hormone release peak. Higher is generally better.",
        "rem_min" to "Minutes of REM (rapid eye movement) sleep overnight, supporting memory consolidation and emotional regulation. Higher is generally better.",
        "light_min" to "Minutes of light sleep overnight, the transitional stage that makes up roughly half of a typical night. Neither higher nor lower is better on its own; balance with Deep and REM.",
        "disturbances" to "Brief awakenings or restlessness events detected during sleep. Lower is better for uninterrupted, restorative sleep.",
        "hours_vs_needed" to "Time asleep expressed as a percentage of your personal sleep need for that night (100% = met need). Higher is better up to 100%.",
        "vitality" to "Weekly 0–100 wellness score comparing your last 7 days of resting heart rate, sleep, HRV and steps against age-based references. Higher is better.",
        "body_fat" to "Estimated percentage of body mass that is fat tissue, from Health Connect or a smart scale. Neither higher nor lower is better on its own; healthy ranges vary by sex, age and sport.",
        "lean_mass" to "Estimated fat-free body mass (muscle, bone, organs and water), from Health Connect or a smart scale. Higher is generally better for strength and metabolic health.",
        "bmi" to "Body mass index (weight in kg divided by height in metres squared). Neither higher nor lower is better on its own; it does not distinguish muscle from fat.",
        "protein_g" to "Protein from the meals you logged. Higher is better up to your daily target; more than you need adds little.",
        "carbs_g" to "Carbohydrate from the meals you logged. Neither higher nor lower is better: it depends on your training load and goal.",
        "fat_g" to "Dietary fat from the meals you logged. Neither higher nor lower is better: steady intake is more useful than extremes.",
        "fibre_g" to "Dietary fibre from the meals you logged. Higher is better, up to about 30–40 g a day.",
        "sugar_g" to "Total sugars from the meals you logged. Lower is better for added sugars.",
        "sodium_mg" to "Sodium from the meals you logged. Lower is better if you regularly run above about 2,300 mg a day.",
        "mindful_days" to "Days with at least one recorded mindful or breathing session. Higher is better.",
    )

    private val byKey: Map<String, RidgeMetricEntry> = entries.associateBy { it.key }
    private val byExploreKey: Map<String, RidgeMetricEntry> =
        entries.flatMap { e -> (e.exploreKeys + e.key).map { k -> k to e } }.toMap()
    private val byMetricId: Map<MetricId, RidgeMetricEntry> =
        entries.mapNotNull { e -> e.metricId?.let { it to e } }.toMap()
    private val byGuideScore: Map<GuideScore, RidgeMetricEntry> =
        entries.associateBy { it.guideScore }

    /** Look up a registry entry by its canonical key or any Insights/Explore key alias. */
    fun forKey(key: String?): RidgeMetricEntry? = key?.let { byKey[it] ?: byExploreKey[it] }

    /** Look up a registry entry by its [MetricId] (used by Today, detail pages and guides). */
    fun forMetricId(id: MetricId): RidgeMetricEntry? = byMetricId[id]

    /** Look up a registry entry by its [GuideScore]. */
    fun forGuideScore(score: GuideScore): RidgeMetricEntry? = byGuideScore[score]

    /** Look up the shared [MetricDataTag] for any key or Explore key. */
    fun tagForKey(key: String?): MetricDataTag? = forKey(key)?.tag

    /**
     * RS-14 #3: canonical "What it means" text for any Insights (`RidgeExplore`) metric key,
     * reading first from the single [entries] registry and then from [exploreSupplementaryAbout].
     */
    fun whatItMeansForExploreKey(key: String): String? =
        forKey(key)?.whatItMeans ?: exploreSupplementaryAbout[key]

    /** Entries grouped in board order (Core first). */
    fun grouped(): List<Pair<RidgeMetricGroup, List<RidgeMetricEntry>>> =
        RidgeMetricGroup.entries.map { g -> g to entries.filter { it.group == g } }

    /**
     * Search across metric name, summary, description, extra search words, group title and label name.
     * Matches `RidgeMetrics.dc.html`: normalises `₂` -> `2`, case-insensitive, every whitespace-separated word must match.
     */
    fun search(query: String): List<RidgeMetricEntry> {
        val q = normalise(query)
        if (q.isEmpty()) return entries
        val words = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return entries.filter { m ->
            val haystack = normalise("${m.name} ${m.summary} ${m.whatItMeans} ${m.searchTerms} ${m.group.canonicalTitle} ${m.tag.displayName}")
            words.all { w -> haystack.contains(w) }
        }
    }

    private fun normalise(s: String): String = s.trim().lowercase().replace("₂", "2")
}
