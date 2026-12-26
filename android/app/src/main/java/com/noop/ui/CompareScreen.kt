package com.noop.ui

import com.noop.R
import androidx.compose.ui.res.stringResource
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import com.noop.ui.haptic.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.data.DailyMetric
import com.noop.data.MoodStore
import com.noop.ingest.NutritionCsvImporter
import com.noop.ui.ridge.RidgeSheet
import com.noop.ui.ridge.chart.Axis
import com.noop.ui.ridge.chart.FracRow
import com.noop.ui.ridge.chart.PlotGeometry
import com.noop.ui.ridge.chart.calendarLabelSlots
import com.noop.ui.ridge.chart.dailyTrackedIndices
import com.noop.ui.ridge.chart.ridgeDailyTicks
import com.noop.ui.ridge.chart.ridgeGapJoinedLine
import com.noop.ui.ridge.chart.ridgeReadingDots
import com.noop.ui.ridge.chart.slotFrac
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

// MARK: - Compare
//
// The "overlay metrics & draw conclusions" screen, ported from
// Strand/Screens/CompareView.swift. Pick 2–4 metrics from the catalog, choose a time
// window, and read them on a single normalized overlay chart (each metric min–max
// scaled to 0–1 within the window so different units share an axis). Below, every pair
// of selected metrics gets a live Pearson-r correlation read-out with a plain-English
// conclusion.
//
// Data sourcing on Android: macOS reads every metric from the generic `metricSeries`
// long-format store via repo.series(key, source). We mirror that exactly — and, for
// the core daily metrics that also live as columns on the cached `DailyMetric` rows
// (recovery, strain, HRV, RHR, sleep splits, SpO₂, respiration, skin-temp), we fall
// back to deriving the series from repo.days(deviceId) when metricSeries is empty. That
// keeps the screen showing REAL on-device data rather than an empty state when only the
// daily cache (not the generic importer) has populated. Apple-Health body metrics
// (weight/body-fat/etc.) come from metricSeries only — when no importer has run they
// auto-widen to ALL and then show the macOS "no data, widen the range" contract.

// MARK: - Metric catalog (ported from Strand/Data/MetricCatalog.swift)

/** One interrogable metric: how to fetch it (key+source), how to label/format it. */
data class CompareMetric(
    val key: String,
    val title: String,
    val category: String,
    val unit: String,
    val source: String,      // "my-whoop" or "apple-health"
    val decimals: Int,
    // Optional honesty note shown in the metric picker (e.g. BMI is derived from the profile height
    // when it comes from Health Connect, since Health Connect carries no measured BMI record). The
    // parity-locked [title] stays identical to the iOS MetricCatalog; the caveat lives here instead.
    val note: String? = null,
) {
    val id: String get() = "$source:$key"

    fun format(v: Double): String {
        val n = if (decimals == 0) {
            Math.round(v).toString()
        } else {
            java.lang.String.format(Locale.US, "%.${decimals}f", v)
        }
        return if (unit.isEmpty()) n else "$n $unit"
    }

    /** Unit-aware format (D#103): weight/lean_mass (kg) and skin_temp (°C / Δ°C) convert + relabel via
     *  [UnitFormatter] / [SkinTempDisplay]; everything else falls through. */
    fun format(v: Double, system: UnitSystem, temperature: TemperatureUnit): String = when (unit) {
        "kg" -> UnitFormatter.massFromKilograms(v, system)
        "°C" -> if (key == "skin_temp") {
            // #622: absolute vs baseline-deviation share the same key — label Δ°C when deviation.
            com.noop.analytics.SkinTempDisplay.format(
                v,
                fahrenheit = temperature == TemperatureUnit.FAHRENHEIT,
                decimals = decimals,
            )
        } else {
            UnitFormatter.temperatureFromCelsius(v, temperature, decimals)
        }
        else -> format(v)
    }

    /** Like [format] but for a DIFFERENCE: a temperature delta omits the +32 offset. */
    fun formatDelta(v: Double, system: UnitSystem, temperature: TemperatureUnit): String = when (unit) {
        "kg" -> UnitFormatter.massFromKilograms(v, system)
        "°C" -> UnitFormatter.temperatureDeltaFromCelsius(v, temperature, decimals)
        else -> format(v)
    }

    /** Displayed unit LABEL mapped to the active system (kg→lb, °C→°F); others unchanged. */
    fun displayUnit(system: UnitSystem, temperature: TemperatureUnit): String = when (unit) {
        "kg" -> UnitFormatter.massUnit(system)
        "°C" -> UnitFormatter.temperatureUnit(temperature)
        else -> unit
    }
}

/**
 * Canonical catalog — mirrors MetricCatalog.swift. Keys match exactly what the importers
 * write into metricSeries; [dailyPick], when non-null, is the matching column on
 * [DailyMetric] so a my-whoop metric can be derived from the daily cache as a fallback.
 */
private object CompareCatalog {
    val categories = listOf("Heart", "Charge", "Rest", "Effort", "Health", "Nutrition", "Mind")

    val all: List<CompareMetric> = listOf(
        // Heart
        CompareMetric("avg_hr", "Average Heart Rate", "Heart", "bpm", "my-whoop", 0),
        CompareMetric("max_hr", "Max Heart Rate", "Heart", "bpm", "my-whoop", 0),
        CompareMetric("energy_kcal", "Calories", "Heart", "kcal", "my-whoop", 0),
        CompareMetric("vo2max", "VO₂ Max", "Heart", "", "apple-health", 1),
        CompareMetric("fitness_age", "Fitness Age", "Heart", "yrs", "my-whoop", 0),
        CompareMetric("vo2max_est", "VO₂ Max (estimated)", "Heart", "", "my-whoop", 1),
        CompareMetric("vitality", "Vitality", "Heart", "", "my-whoop", 0),
        CompareMetric("body_age", "Body Age", "Heart", "yrs", "my-whoop", 0),
        // Charge (was Recovery)
        CompareMetric("recovery", "Charge", "Charge", "%", "my-whoop", 0),
        CompareMetric("hrv", "Heart Rate Variability", "Charge", "ms", "my-whoop", 0),
        CompareMetric("rhr", "Resting Heart Rate", "Charge", "bpm", "my-whoop", 0),
        CompareMetric("resp_rate", "Respiratory Rate", "Charge", "rpm", "my-whoop", 1),
        CompareMetric("spo2", "Blood Oxygen", "Charge", "%", "my-whoop", 0),
        CompareMetric("skin_temp", "Skin Temperature", "Charge", "°C", "my-whoop", 1),
        // Rest (was Sleep)
        CompareMetric("sleep_performance", "Rest", "Rest", "%", "my-whoop", 0),
        CompareMetric("sleep_total_min", "Asleep Time", "Rest", "min", "my-whoop", 0),
        CompareMetric("sleep_efficiency", "Sleep Efficiency", "Rest", "%", "my-whoop", 0),
        CompareMetric("sleep_deep_min", "Deep (SWS) Sleep", "Rest", "min", "my-whoop", 0),
        CompareMetric("sleep_rem_min", "REM Sleep", "Rest", "min", "my-whoop", 0),
        CompareMetric("sleep_light_min", "Light Sleep", "Rest", "min", "my-whoop", 0),
        // Effort (was Strain)
        CompareMetric("strain", "Effort", "Effort", "/100", "my-whoop", 1),
        CompareMetric("steps", "Steps", "Effort", "", "apple-health", 0),
        // On-device steps ESTIMATE for a WHOOP 4.0 (no real step count over BLE): the strap's daily
        // motion volume scaled by a personal calibration, stored under the computed "-noop" source.
        // Distinct from the real "steps" above — labelled "(estimated)" so it never reads as measured.
        CompareMetric("steps_est", "Steps (estimated)", "Effort", "steps", "my-whoop", 0),
        CompareMetric("active_kcal", "Active Energy", "Effort", "kcal", "health-connect", 0),
        // Health / Body
        CompareMetric("weight", "Weight", "Health", "kg", "apple-health", 1),
        CompareMetric("body_fat", "Body Fat", "Health", "%", "apple-health", 1),
        CompareMetric("lean_mass", "Lean Body Mass", "Health", "kg", "apple-health", 1),
        CompareMetric(
            "bmi", "BMI", "Health", "", "apple-health", 1,
            note = "From Health Connect this is derived from your weight and profile height.",
        ),
        // Nutrition (imported from a food-tracker CSV — calories-in next to calories-out).
        // Mirrors the macOS MetricCatalog entries exactly (same keys + sources, v2.2.0 parity).
        CompareMetric("calories_in", "Calories In", "Nutrition", "kcal", NutritionCsvImporter.SOURCE_ID, 0),
        CompareMetric("protein_g", "Protein", "Nutrition", "g", NutritionCsvImporter.SOURCE_ID, 0),
        CompareMetric("carbs_g", "Carbs", "Nutrition", "g", NutritionCsvImporter.SOURCE_ID, 0),
        CompareMetric("fat_g", "Fat", "Nutrition", "g", NutritionCsvImporter.SOURCE_ID, 0),
        // Mind (daily mood check-in, 1–5; non-clinical self-tracking).
        CompareMetric("mood", "Mood", "Mind", "/5", MoodStore.MOOD_DEVICE_ID, 0),
    )

    fun inCategory(c: String): List<CompareMetric> = all.filter { it.category == c }

    fun byKey(key: String): CompareMetric? = all.firstOrNull { it.key == key }

    fun byId(id: String): CompareMetric? = all.firstOrNull { it.id == id }

    /** Map a my-whoop metric key to the matching DailyMetric column accessor, if any. */
    fun dailyPick(key: String): ((DailyMetric) -> Double?)? = when (key) {
        "recovery" -> { d -> d.recovery }
        "strain" -> { d -> d.strain }
        "hrv" -> { d -> d.avgHrv }
        "rhr" -> { d -> d.restingHr?.toDouble() }
        "resp_rate" -> { d -> d.respRateBpm }
        "spo2" -> { d -> d.spo2Pct }
        "skin_temp" -> { d -> d.skinTempDevC }
        "sleep_total_min" -> { d -> d.totalSleepMin }
        "sleep_efficiency" -> { d -> efficiencyPercent(d.efficiency) }
        "sleep_deep_min" -> { d -> d.deepMin }
        "sleep_rem_min" -> { d -> d.remMin }
        "sleep_light_min" -> { d -> d.lightMin }
        else -> null
    }
}

// MARK: - Range control (shared spec — W / M / 3M / 6M / 1Y / ALL)

/** The canonical Strand range window. [days] == null means ALL of history. */
internal enum class CompareRange(val label: String, val days: Int?, val phrase: String, val ridgePhrase: String) {
    Week("W", 7, "the last 7 days", "the last week"),
    Month("M", 30, "30 days", "the last month"),
    Quarter("3M", 90, "3 months", "the last quarter"),
    Half("6M", 180, "6 months", "the last half-year"),
    Year("1Y", 365, "1 year", "the last year"),
    All("ALL", null, "all history", "all history");

    /** This range plus every LARGER range, ascending — the auto-expand search order. */
    val widening: List<CompareRange>
        get() = entries.subList(ordinal, entries.size)
}

private val defaultCompareMetricKeys = listOf("recovery", "sleep_performance", "weight")

internal fun parseCompareSelection(raw: String?, minSelection: Int, maxSelection: Int): List<CompareMetric>? {
    if (raw == null) return null

    val tokens = raw.split(",")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    val parsed = tokens
        .mapNotNull { CompareCatalog.byId(it) }
        .distinctBy { it.id }
        .take(maxSelection)

    return if (parsed.size == tokens.distinct().size || parsed.size >= minSelection) {
        parsed
    } else {
        null
    }
}

private object ComparePrefs {
    private const val KEY_SELECTED = "compare.selectedMetrics"

    fun readSelection(context: Context, minSelection: Int, maxSelection: Int): List<CompareMetric> {
        val raw = NoopPrefs.of(context).getString(KEY_SELECTED, null)
        parseCompareSelection(raw, minSelection, maxSelection)?.let { return it }

        val picks = defaultCompareMetricKeys.mapNotNull { CompareCatalog.byKey(it) }
        return (if (picks.isEmpty()) CompareCatalog.all.take(2) else picks).take(maxSelection)
    }

    fun writeSelection(context: Context, selected: List<CompareMetric>) {
        NoopPrefs.of(context).edit()
            .putString(KEY_SELECTED, selected.joinToString(",") { it.id })
            .apply()
    }
}

// MARK: - Per-series model

/** Distinct, high-legibility categorical series colors (avoid the recovery/strain ramps). */
private val seriesPalette: List<Color> =
    listOf(Palette.accent, Palette.metricCyan, Palette.metricPurple, Palette.metricAmber)

/** The board's four series colours (Insights.dc.html): lilac, gold, green and pink, so no two lines read alike. */
private val ridgeSeriesPalette: List<Color> get() = listOf(Ridge.dataHrv, Ridge.charge, Ridge.brand, Ridge.dataHeart)

/**
 * Series colour for a metric on Compare. Effort (`strain`) is pinned to Effort blue ([Ridge.effort] in
 * Ridge, [Palette.effortColor] otherwise) across its picker chip, line, end-cap, scrub dot and legend;
 * every other metric keeps its categorical slot colour.
 */
internal fun compareSeriesColor(metric: CompareMetric, index: Int, ridge: Boolean): Color {
    if (metric.key == "strain") return if (ridge) Ridge.effort else Palette.effortColor
    val palette = if (ridge) ridgeSeriesPalette else seriesPalette
    return palette[index % palette.size]
}

/**
 * One selected metric, resolved over the active window: its descriptor, the windowed
 * (day,value) rows, a stable display color, and its real min/max.
 */
internal data class CompareSeries(
    val metric: CompareMetric,
    val color: Color,
    val rows: List<Pair<String, Double>>,
) {
    val id: String get() = metric.id
    val values: List<Double> get() = rows.map { it.second }
    val realMin: Double get() = values.minOrNull() ?: 0.0
    val realMax: Double get() = values.maxOrNull() ?: 0.0

    /** Min–max normalize a value into 0…1 within this series' window. Flat → mid-line. */
    fun normalized(v: Double): Double {
        val lo = realMin
        val hi = realMax
        if (hi <= lo) return 0.5
        return ((v - lo) / (hi - lo)).coerceIn(0.0, 1.0)
    }
}

// MARK: - Day arithmetic (fixed UTC, deterministic — mirrors compareDayParser/slice)

/** "yyyy-MM-dd" → ordinal day count (days since a fixed epoch), or null if unparseable. */
private fun dayOrdinal(day: String): Long? {
    val parts = day.split("-")
    if (parts.size != 3) return null
    val y = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    val d = parts[2].toIntOrNull() ?: return null
    if (m !in 1..12 || d < 1) return null
    // Howard Hinnant's days-from-civil — monotonic proleptic Gregorian day number.
    var yy = y
    var mm = m
    if (mm <= 2) { yy -= 1; mm += 12 }
    val era = (if (yy >= 0) yy else yy - 399) / 400
    val yoe = yy - era * 400
    val doy = (153 * (mm - 3) + 2) / 5 + d - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    return era.toLong() * 146097L + doe - 719468L
}

// MARK: - Correlation engine (ported from StrandAnalytics/CorrelationEngine.swift)

private data class Correlation(val r: Double, val n: Int)

private object CorrelationEngine {
    /** Inner-join two day-keyed series on the day key → (x, y) pairs sorted by day. */
    fun alignByDay(
        a: List<Pair<String, Double>>,
        b: List<Pair<String, Double>>,
    ): List<Pair<Double, Double>> {
        val mapA = HashMap<String, Double>()
        for ((day, v) in a) mapA[day] = v
        val mapB = HashMap<String, Double>()
        for ((day, v) in b) mapB[day] = v
        val common = mapA.keys.filter { mapB.containsKey(it) }.sorted()
        return common.map { mapA[it]!! to mapB[it]!! }
    }

    /** Pearson r over the pairs. Null when <3 pairs or either variable has zero variance. */
    fun pearson(xy: List<Pair<Double, Double>>): Correlation? {
        val n = xy.size
        if (n < 3) return null
        val nD = n.toDouble()
        var sumX = 0.0
        var sumY = 0.0
        for (p in xy) { sumX += p.first; sumY += p.second }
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
        var r = sxy / (sqrt(sxx) * sqrt(syy))
        if (r > 1.0) r = 1.0
        if (r < -1.0) r = -1.0
        return Correlation(r = r, n = n)
    }
}

// MARK: - Root

/**
 * CompareScreen — overlay 2–4 normalized signals and read their pairwise Pearson
 * correlations. Faithful port of CompareView.swift onto the locked Compose components.
 */
@Composable
fun CompareScreen(vm: AppViewModel, ridgeHeader: (@Composable () -> Unit)? = null) {
    val days by vm.recentDays.collectAsStateWithLifecycle()

    // Liquid finish (pilot pattern): the time-of-day sky settles behind the top of the screen, gated on the
    // same day-cycle-background preference the liquid Today honours. Off = the flat dark canvas path.
    val context = LocalContext.current
    val showDayCycleBackground = remember { NoopPrefs.showDayCycleBackground(context) }
    val skyBehindCards = remember { NoopPrefs.skyBehindCards(context) }

    val maxSelection = 4
    val minSelection = 2
    val ridge = ridgeHeader != null

    // Every Insights chart opens at one week; a longer range lasts for the visit.
    var range by remember { mutableStateOf(CompareRange.Week) }
    // Ordered selection (max 4). Drives both the legend order and color mapping.
    val selected = remember {
        mutableStateListOf<CompareMetric>().apply {
            addAll(ComparePrefs.readSelection(context, minSelection, maxSelection))
        }
    }
    // Ridge Compare 2.0 state: lag shift (0 = same day, 1 = +1 day, 2 = +2 days) and active A/B picker sheet slot.
    var shiftDays by remember { mutableStateOf(0) }
    var pickerSlot by remember { mutableStateOf<Int?>(null) }

    // Ensure Ridge Compare always has a valid A and B pair (falling back cleanly if prefs held < 2).
    val ridgeMetricA: CompareMetric = selected.getOrNull(0)
        ?: CompareCatalog.byKey("hrv")
        ?: CompareCatalog.all.first()
    val ridgeMetricB: CompareMetric = selected.getOrNull(1)?.takeIf { it.id != ridgeMetricA.id }
        ?: CompareCatalog.byKey("sleep_total_min")?.takeIf { it.id != ridgeMetricA.id }
        ?: CompareCatalog.byKey("recovery")?.takeIf { it.id != ridgeMetricA.id }
        ?: CompareCatalog.all.first { it.id != ridgeMetricA.id }

    // Full-history series per selected metric id (ascending by day).
    val fullSeries = remember { mutableStateMapOf<String, List<Pair<String, Double>>>() }
    var loadedOnce by remember { mutableStateOf(false) }

    // Load the full history for any selected metric not yet fetched, whenever the
    // selection set or the daily cache changes. Mirrors macOS `.task(id: selectionKey)`.
    val metricsToLoad = if (ridge) listOf(ridgeMetricA, ridgeMetricB) else selected.toList()
    val selectionKey = metricsToLoad.joinToString("|") { it.id }
    LaunchedEffect(selectionKey, days) {
        for (metric in metricsToLoad) {
            // Always (re)load derived-from-daily my-whoop series when the cache grew;
            // metricSeries-only metrics are loaded once.
            val pick = if (metric.source == "my-whoop") CompareCatalog.dailyPick(metric.key) else null
            val needsLoad = !fullSeries.containsKey(metric.id) ||
                (pick != null && fullSeries[metric.id].isNullOrEmpty())
            if (needsLoad) {
                fullSeries[metric.id] = loadFullSeries(vm, metric, days)
            }
        }
        loadedOnce = true
    }

    // ── Windowing (RELATIVE to each series' latest point, per macOS slice()).
    fun slice(full: List<Pair<String, Double>>, r: CompareRange): List<Pair<String, Double>> {
        val n = r.days ?: return full
        val lastDay = full.lastOrNull()?.first ?: return emptyList()
        val lastOrd = dayOrdinal(lastDay) ?: return emptyList()
        val cutoff = lastOrd - (n - 1)
        return full.filter { (day, _) ->
            val o = dayOrdinal(day) ?: return@filter false
            o >= cutoff
        }
    }

    // The range actually used for a series: the SELECTED range when it holds ≥1 point,
    // else the smallest LARGER range that does (so sparse metrics still overlay).
    fun effectiveRange(full: List<Pair<String, Double>>): CompareRange {
        if (full.isEmpty()) return range
        for (r in range.widening) if (slice(full, r).isNotEmpty()) return r
        return CompareRange.All
    }

    // Selected metrics resolved to windowed rows + stable colors, in pick order.
    val activeSeries: List<CompareSeries> = selected.mapIndexed { idx, metric ->
        val full = fullSeries[metric.id] ?: emptyList()
        val rows = slice(full, effectiveRange(full))
        CompareSeries(
            metric = metric,
            color = compareSeriesColor(metric, idx, ridge),
            rows = rows,
        )
    }

    val anyWidened = selected.any { metric ->
        val full = fullSeries[metric.id] ?: emptyList()
        full.isNotEmpty() && effectiveRange(full) != range
    }

    val rangeCaption: String = run {
        val total = activeSeries.sumOf { it.rows.size }
        val unit = if (total == 1) "reading" else "readings"
        val base = "$total $unit across ${activeSeries.size} · ${range.phrase}"
        if (anyWidened) "$base · sparse widened" else base
    }

    // Ridge 2.0 Compare derived state (hoisted above LazyScreenScaffold so remember runs in @Composable scope).
    val unitSystem = UnitPrefs.system(context)
    val tempUnit = UnitPrefs.temperature(context)
    val colA = ridgeSignalColor(ridgeMetricA)
    val colB = ridgeSecondSignalColor(ridgeMetricB, colA)
    val fullA = fullSeries[ridgeMetricA.id] ?: emptyList()
    val fullB = fullSeries[ridgeMetricB.id] ?: emptyList()
    val effRangeA = effectiveRange(fullA)
    val effRangeB = effectiveRange(fullB)
    val rowsA = slice(fullA, effRangeA)
    val rowsB = slice(fullB, effRangeB)
    val pairWidened = (fullA.isNotEmpty() && effRangeA != range) || (fullB.isNotEmpty() && effRangeB != range)
    val seriesA = CompareSeries(ridgeMetricA, colA, rowsA)
    val seriesB = CompareSeries(ridgeMetricB, colB, rowsB)
    val unionDays = remember(rowsA, rowsB) {
        (rowsA.asSequence().map { it.first } + rowsB.asSequence().map { it.first }).toSet().size
    }
    val ridgeSummary = remember(ridgeMetricA.id, ridgeMetricB.id, rowsA, rowsB, shiftDays, unitSystem, tempUnit) {
        computeCompareShiftSummary(
            metricA = ridgeMetricA,
            metricB = ridgeMetricB,
            rowsA = rowsA,
            rowsB = rowsB,
            shiftDays = shiftDays,
            unitSystem = unitSystem,
            tempUnit = tempUnit,
        )
    }

    // R7b-1 (G-02): under the Ridge shell this screen is one mode of the Insights page: the shared header, Ridge
    // glass cards, the page backdrop.
    CompositionLocalProvider(LocalGlassCards provides (ridgeHeader != null)) {
    LazyScreenScaffold(
        title = if (ridgeHeader != null) null else uiString(R.string.l10n_compare_screen_compare_8d105cf4),
        subtitle = if (ridgeHeader != null) null else "Overlay signals, draw conclusions.",
        topPadding = if (ridge) 20.dp else 28.dp,
        rowSpacing = if (ridge) Ridge.space4 else Metrics.screenRowSpacing,
        // Liquid sky backdrop (LiquidScreenSky.kt) in the scaffold's topBackground slot, gated on the
        // day-cycle preference — the same pilot plumbing the liquid Today uses.
        topBackground = screenBackdropSlot(showDayCycleBackground, skyBehindCards),
        // Sky-behind-cards fills the viewport so the transparent cards reveal the sky the whole way
        // down (Today / Trends / Sleep / metric-detail parity - same two prefs, same two behaviours).
        fullBleedBackground = screenBackdropFullBleed(showDayCycleBackground, skyBehindCards),
    ) {
        ridgeHeader?.let { h -> item { h() } }

        if (ridge) {
            // Ridge 2.0 Compare (`Insights.dc.html`): two signals (A and B) on their own scales,
            // range pills, recorded-days readout, lag shift (Same day / +1 day / +2 days),
            // dual-axis 7-day rolling chart with raw dots & scrub tooltip, and relationship readout card.
            item {
                Text(
                    stringResource(R.string.rs12p2_compare_intro),
                    style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                    color = Ridge.inkMuted,
                )
            }
            item {
                RidgeSignalPickerRow(
                    metricA = ridgeMetricA,
                    colorA = colA,
                    metricB = ridgeMetricB,
                    colorB = colB,
                    unitSystem = unitSystem,
                    tempUnit = tempUnit,
                    onPickA = { pickerSlot = 0 },
                    onPickB = { pickerSlot = 1 },
                )
            }
            item {
                RidgeCompareRangeRow(
                    selected = range,
                    onSelect = { range = it },
                )
            }

            if (rowsA.isEmpty() && rowsB.isEmpty()) {
                item {
                    RidgeCompareNote(
                        if (loadedOnce) uiString(R.string.compare_ridge_needs_history)
                        else uiString(R.string.compare_ridge_reading),
                    )
                }
            } else {
                val summary = ridgeSummary

                item {
                    Row(
                        modifier = Modifier.padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            unionDays.toString(),
                            style = RidgeType.titleSm.copy(fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Normal),
                            color = Ridge.ink,
                        )
                        Text(
                            stringResource(R.string.compare_ridge_recorded_days, range.ridgePhrase),
                            style = RidgeType.bodySm,
                            color = Ridge.inkMuted,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        com.noop.ui.ridge.RidgeEyebrow(
                            "Compare ${lowerFirstUnlessAcronym(ridgeMetricB.title)} with ${ridgeMetricA.title}",
                            modifier = Modifier.padding(horizontal = 2.dp),
                        )
                        val shiftLabels = mapOf(
                            0 to stringResource(R.string.compare_ridge_shift_same),
                            1 to stringResource(R.string.compare_ridge_shift_plus1),
                            2 to stringResource(R.string.compare_ridge_shift_plus2),
                        )
                        com.noop.ui.ridge.RidgeSegmentedPills(
                            items = listOf(0, 1, 2),
                            selected = shiftDays,
                            onSelect = { shiftDays = it },
                            label = { shiftLabels.getValue(it) },
                            fill = true,
                            height = 42.dp,
                        )
                    }
                }
                item {
                    RidgeDualAxisCompareCard(
                        seriesA = seriesA,
                        seriesB = seriesB,
                        summary = summary,
                        range = range,
                        anyWidened = pairWidened,
                        unitSystem = unitSystem,
                        tempUnit = tempUnit,
                    )
                }
                item {
                    RidgeFitCard(summary = summary)
                }
            }
            return@LazyScreenScaffold
        }

        // ── Metric picker section (chips + range control)
        item {
        Column(verticalArrangement = Arrangement.spacedBy(Metrics.gap)) {
            SectionHeader("Metrics", overline = "Overlay 2-4 signals")
            NoopCard {
                Column(verticalArrangement = Arrangement.spacedBy(Metrics.gap)) {
                    SegmentedPillControl(
                        items = CompareRange.entries.toList(),
                        selection = range,
                        label = { it.label },
                        onSelect = {
                            range = it
                        },
                    )

                    // #492: this used to share a row with the segmented range picker. On narrow
                    // screens the picker consumed the width and collapsed "Add metric" into a
                    // one-character-wide column. Give the action its own trailing-aligned row so
                    // both controls retain their intended intrinsic width.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        AddMetricMenu(
                            selectedCount = selected.size,
                            maxSelection = maxSelection,
                            isSelected = { m -> selected.any { it.id == m.id } },
                            onToggle = { m ->
                                val existing = selected.firstOrNull { it.id == m.id }
                                if (existing != null) {
                                    selected.remove(existing)
                                } else if (selected.size < maxSelection) {
                                    selected.add(m)
                                }
                                ComparePrefs.writeSelection(context, selected)
                            },
                        )
                    }

                    if (selected.size >= minSelection) {
                        Text(
                            rangeCaption,
                            style = NoopType.footnote,
                            color = if (anyWidened) Palette.statusWarning else Palette.textTertiary,
                        )
                    }

                    if (selected.isEmpty()) {
                        Text(
                            uiString(R.string.l10n_compare_screen_nothing_selected_yet_60968db6),
                            style = NoopType.subhead,
                            color = Palette.textTertiary,
                        )
                    } else {
                        FlowChips(
                            metrics = selected.toList(),
                            colorFor = { m ->
                                val i = selected.indexOfFirst { it.id == m.id }
                                if (i < 0) Palette.textSecondary else compareSeriesColor(m, i, ridge = false)
                            },
                            onRemove = { m ->
                                selected.removeAll { it.id == m.id }
                                ComparePrefs.writeSelection(context, selected)
                            },
                        )
                    }
                }
            }
        }
        }

        if (selected.size < minSelection) {
            item {
                EmptyNote("Pick at least two metrics above to overlay them and read how they move together.")
            }
        } else {
            val nonEmpty = activeSeries.filter { it.rows.isNotEmpty() }
            if (nonEmpty.isEmpty()) {
                if (loadedOnce) {
                    item {
                        DataPendingNote(
                            title = uiString(R.string.l10n_compare_screen_compare_needs_at_least_two_metrics_2bfe1fad),
                            body = "Compare needs at least two metrics with history. Import your " +
                                "WHOOP export in Data Sources first.",
                        )
                    }
                } else {
                    item { EmptyNote("Reading your history…") }
                }
            } else {
                item { OverlaySection(nonEmpty, range, anyWidened) }
                item { CorrelationSection(activeSeries, range) }
            }
        }
    }
    if (ridge && pickerSlot != null) {
        val activeSlot = pickerSlot!!
        RidgeSignalPickerSheet(
            slot = activeSlot,
            currentA = ridgeMetricA,
            currentB = ridgeMetricB,
            unitSystem = UnitPrefs.system(context),
            tempUnit = UnitPrefs.temperature(context),
            onPick = { picked ->
                val nextA = if (activeSlot == 0) picked else if (ridgeMetricA.id == picked.id) ridgeMetricB else ridgeMetricA
                val nextB = if (activeSlot == 1) picked else if (ridgeMetricB.id == picked.id) ridgeMetricA else ridgeMetricB
                val extras = selected.drop(2).filter { it.id != nextA.id && it.id != nextB.id }
                selected.clear()
                selected.add(nextA)
                selected.add(nextB)
                selected.addAll(extras)
                ComparePrefs.writeSelection(context, selected)
                pickerSlot = null
            },
            onDismiss = { pickerSlot = null },
        )
    }
    }
}

// MARK: - Series loading

/**
 * Load the full history for [metric] (ascending by day). Mirrors macOS
 * repo.resolvedSeries(key, source) (PR#196): resolves across compatible sources freshest-wins —
 * imported WHOOP > NOOP-computed > declared-compatible Apple Health — and gap-fills from the
 * DailyMetric columns for the days the long-format metricSeries doesn't carry, so the screen shows
 * real on-device data even when only the daily cache (not the generic importer) has populated.
 */
private suspend fun loadFullSeries(
    vm: AppViewModel,
    metric: CompareMetric,
    @Suppress("UNUSED_PARAMETER") cachedDays: List<DailyMetric>,
): List<Pair<String, Double>> {
    // Wide window covering all of history (the macOS days = 4000 default).
    val to = todayDay(1)
    val from = todayDay(-4000)
    return when (metric.key) {
        // The same figures as Today and Insights: total Calories, and Health Connect's own Active Energy or nothing.
        "energy_kcal" -> loadCaloriesByDay(vm.repo, vm.activeStrapId).toSortedMap().toList()
        "active_kcal" -> CalorieMetrics.hcActiveByDay(vm.repo.appleDaily("health-connect", from, to)).toSortedMap().toList()
        else -> vm.repo.resolvedSeries(metric.key, metric.source, from, to, strapDeviceId = vm.activeStrapId).values
    }
}

/** "yyyy-MM-dd" for today offset by [deltaDays], fixed UTC. */
private fun todayDay(deltaDays: Int): String {
    val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
    cal.add(java.util.Calendar.DAY_OF_YEAR, deltaDays)
    return String.format(
        Locale.US,
        "%04d-%02d-%02d",
        cal.get(java.util.Calendar.YEAR),
        cal.get(java.util.Calendar.MONTH) + 1,
        cal.get(java.util.Calendar.DAY_OF_MONTH),
    )
}

// MARK: - Add-metric menu (grouped by category, ported from CompareView.addMenu)

@Composable
private fun AddMetricMenu(
    selectedCount: Int,
    maxSelection: Int,
    isSelected: (CompareMetric) -> Boolean,
    onToggle: (CompareMetric) -> Unit,
    /** Ridge: draws its own trigger given the open action and whether the list is full. */
    trigger: (@Composable (open: () -> Unit, full: Boolean) -> Unit)? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    val atMax = selectedCount >= maxSelection
    val tint = if (atMax) Palette.textTertiary else Palette.accent

    Box {
        if (trigger != null) trigger({ expanded = true }, atMax) else Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickableNoRippleLocal(enabled = !atMax) { expanded = true }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                Icons.Filled.Add,
                contentDescription = uiString(R.string.l10n_compare_screen_add_a_metric_to_compare_e6a7c9f1),
                tint = tint,
                modifier = Modifier.size(16.dp),
            )
            Text(
                if (atMax) "Max 4" else "Add metric",
                style = NoopType.subhead,
                color = tint,
                maxLines = 1,
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(Palette.surfaceOverlay),
        ) {
            CompareCatalog.categories.forEach { category ->
                val metrics = CompareCatalog.inCategory(category)
                if (metrics.isNotEmpty()) {
                    Text(
                        category.uppercase(),
                        style = NoopType.overline,
                        color = Palette.textTertiary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                    metrics.forEach { metric ->
                        val on = isSelected(metric)
                        val enabled = on || selectedCount < maxSelection
                        DropdownMenuItem(
                            enabled = enabled,
                            onClick = { onToggle(metric) },
                            leadingIcon = {
                                if (on) {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = Palette.accent,
                                        modifier = Modifier.size(16.dp),
                                    )
                                } else {
                                    Spacer(Modifier.size(16.dp))
                                }
                            },
                            text = {
                                Column {
                                    Text(
                                        metric.title,
                                        style = NoopType.body,
                                        color = if (enabled) Palette.textPrimary else Palette.textTertiary,
                                    )
                                    metric.note?.let {
                                        Text(
                                            it,
                                            style = NoopType.footnote,
                                            color = Palette.textTertiary,
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

// MARK: - Selected-metric chips (wrapping flow layout)

/** Removable chips for the active selection, tinted to each series' color. */
@Composable
private fun FlowChips(
    metrics: List<CompareMetric>,
    colorFor: (CompareMetric) -> Color,
    onRemove: (CompareMetric) -> Unit,
) {
    // Two-up rows keep the chips readable on phone widths (mirrors the adaptive grid).
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        metrics.chunked(2).forEach { rowChips ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowChips.forEach { metric ->
                    MetricChip(
                        modifier = Modifier.weight(1f),
                        title = metric.title,
                        color = colorFor(metric),
                        onRemove = { onRemove(metric) },
                    )
                }
                if (rowChips.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MetricChip(
    title: String,
    color: Color,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(50)
    // liquidPress on the whole pick chip, driven by the SAME interactionSource that drives its only tap
    // target (the remove ✕) — so pressing to remove settles the chip inward, the pilot's tappable-card feel.
    // The remove gesture is unchanged (still the ✕ tap → onRemove).
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .clip(shape)
            .liquidPress(interaction)
            .background(Palette.surfaceOverlay)
            .border(1.dp, color.copy(alpha = 0.4f), shape)
            .padding(horizontal = 11.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            title,
            style = NoopType.subhead,
            color = Palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.Filled.Close,
            contentDescription = uiString(R.string.l10n_compare_screen_remove_title_ddb5361c, title),
            tint = Palette.textTertiary,
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = onRemove,
                )
                .padding(3.dp),
        )
    }
}

// MARK: - Overlay chart section

@Composable
private fun OverlaySection(
    series: List<CompareSeries>,
    range: CompareRange,
    anyWidened: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Metrics.gap)) {
        SectionHeader("Overlay", overline = range.phrase, trailing = "${series.size} series")
        // Anchor the overlay card to the brand-green chrome world; each line keeps its own categorical
        // series colour so the overlaid lines stay distinguishable against the wash.
        NoopCard(tint = Palette.accent) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Overline("Normalized overlay")
                Text(
                    if (anyWidened) {
                        "Each line min-max normalized · sparse series widened past ${range.phrase}"
                    } else {
                        "Each line min-max normalized within ${range.phrase}"
                    },
                    style = NoopType.footnote,
                    color = Palette.textTertiary,
                )

                OverlayChart(
                    series = series,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(Metrics.chartHeight),
                )

                // Endpoint axis labels (low / high), mirroring the normalized macOS y-axis.
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text("low", style = NoopType.footnote, color = Palette.textTertiary)
                    Spacer(Modifier.weight(1f))
                    Text("high", style = NoopType.footnote, color = Palette.textTertiary)
                }

                HorizontalDivider(color = Palette.hairline)

                // Legend with real per-series min/max.
                Legend(series)
            }
        }
    }
}

/**
 * Multi-line normalized overlay drawn on a Compose Canvas. Each series is min–max
 * scaled into 0…1 within its own window, then placed on a shared day x-axis spanning
 * the union of all days present, so different units share one chart.
 */
@Composable
private fun OverlayChart(series: List<CompareSeries>, modifier: Modifier) {
    // PERF (#scroll-jank — drawing-bound): the old draw lambda re-parsed every day string (dayOrdinal)
    // and re-normalised every value on EVERY frame, then rebuilt each series' Path. Precompute the
    // expensive, size-INDEPENDENT part once per `series` change: the parsed (ordinal, normalized) pairs
    // and the shared x-domain. The math is byte-identical to the old per-point computation; only its
    // timing moves out of the hot draw loop.
    val prepared = remember(series) {
        // Per series: its rows reduced to (ordinal, norm0to1) pairs, dropping unparseable days exactly
        // as the old `mapNotNull { dayOrdinal(...) }` did — same order, same drop rule, same normalize.
        val perSeries = series.map { s ->
            val points = s.rows.mapNotNull { (day, value) ->
                val ord = dayOrdinal(day) ?: return@mapNotNull null
                OverlayPreparedPoint(
                    day = day,
                    ordinal = ord,
                    normalized = s.normalized(value).toFloat().coerceIn(0f, 1f),
                    value = value,
                )
            }
            OverlayPreparedSeries(color = s.color, points = points, source = s)
        }
        val dayOrdinals = linkedMapOf<String, Long>()
        perSeries.forEach { preparedSeries ->
            preparedSeries.points.forEach { point -> dayOrdinals[point.day] = point.ordinal }
        }
        val dayIndex = dayOrdinals.entries
            .map { it.key to it.value }
            .sortedBy { it.second }
        val allOrds = dayIndex.map { it.second }
        OverlayPrepared(
            minOrd = allOrds.minOrNull(),
            maxOrd = allOrds.maxOrNull(),
            dayIndex = dayIndex,
            perSeries = perSeries,
        )
    }
    var selectedDay by remember(prepared) { mutableStateOf<String?>(null) }

    fun selectDay(x: Float, width: Float) {
        selectedDay = nearestCompareDayForX(
            dayIndex = prepared.dayIndex,
            minOrd = prepared.minOrd,
            maxOrd = prepared.maxOrd,
            width = width,
            x = x,
        )
    }

    val selectionModifier = Modifier
        .pointerInput(prepared.dayIndex) {
            detectTapGestures(onTap = { offset -> selectDay(offset.x, size.width.toFloat()) })
        }
        .pointerInput(prepared.dayIndex) {
            detectHorizontalDragGestures(
                onDragStart = { start -> selectDay(start.x, size.width.toFloat()) },
                onHorizontalDrag = { change, _ ->
                    selectDay(change.position.x, size.width.toFloat())
                    change.consume()
                },
                onDragEnd = { selectedDay = null },
                onDragCancel = { selectedDay = null },
            )
        }

    val totalDays = if (prepared.minOrd != null && prepared.maxOrd != null) {
        (prepared.maxOrd - prepared.minOrd).toInt().coerceAtLeast(0) + 1
    } else 0
    val labelIndices = remember(totalDays) { calendarLabelSlots(totalDays) }
    val labelSet = remember(labelIndices) { labelIndices.toSet() }
    val longSpan = totalDays > 180
    val xLabels = remember(prepared.minOrd, labelIndices, longSpan) {
        val minOrd = prepared.minOrd ?: return@remember emptyList<Pair<Int, String>>()
        val fmt = DateTimeFormatter.ofPattern(if (longSpan) "MMM ''yy" else "d MMM", Locale.getDefault())
        labelIndices.map { idx ->
            idx to LocalDate.ofEpochDay(minOrd + idx).format(fmt)
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Ridge.space1)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .then(selectionModifier),
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawWithCache {
                        val w = size.width
                        val h = size.height
                        val topPad = 6.dp.toPx()
                        val bottomPad = 6.dp.toPx()
                        val minOrd = prepared.minOrd
                        val maxOrd = prepared.maxOrd
                        val normAxis = Axis(0.0, 1.0, listOf(0.0, 0.5, 1.0))

                        val built = if (minOrd != null && maxOrd != null && totalDays > 0) {
                            val g = PlotGeometry(w, topPad, h - bottomPad, totalDays, bars = false, axis = normAxis)
                            val perSeriesValues = prepared.perSeries.map { preparedSeries ->
                                val arr = arrayOfNulls<Double>(totalDays)
                                for (p in preparedSeries.points) {
                                    val idx = (p.ordinal - minOrd).toInt()
                                    if (idx in 0 until totalDays) arr[idx] = p.normalized.toDouble()
                                }
                                preparedSeries.color to arr.toList()
                            }
                            g to perSeriesValues
                        } else {
                            null
                        }

                        val gridColor = RidgeChart.grid
                        val axisColor = RidgeChart.axis
                        val tipCore = Palette.tipCore

                        onDrawBehind {
                            if (w <= 0f || h <= 0f) return@onDrawBehind

                            val topY = topPad
                            val botY = (h - bottomPad).coerceAtLeast(topY + 1f)
                            val midY = (topY + botY) / 2f
                            val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx()))
                            for (y in listOf(topY, midY)) {
                                drawLine(gridColor, Offset(0f, y), Offset(w, y), 1.dp.toPx(), pathEffect = dash)
                            }
                            drawLine(axisColor, Offset(0f, botY), Offset(w, botY), 1.dp.toPx())

                            val (g, perSeriesValues) = built ?: return@onDrawBehind
                            ridgeDailyTicks(g, labelSet)

                            perSeriesValues.forEach { (seriesColor, values) ->
                                val tracked = dailyTrackedIndices(values)
                                if (tracked.isEmpty()) return@forEach
                                ridgeGapJoinedLine(g, values, seriesColor, width = 2.dp)
                                ridgeReadingDots(g, values, seriesColor)
                                if (tracked.size >= 2) {
                                    val lastIdx = tracked.last()
                                    val lastPt = Offset(g.x(lastIdx), g.y(values[lastIdx]!!))
                                    drawCircle(color = seriesColor.copy(alpha = 0.30f), radius = 8f, center = lastPt)
                                    drawCircle(color = seriesColor.copy(alpha = 0.65f), radius = 5f, center = lastPt)
                                    drawCircle(color = tipCore, radius = 2.2f, center = lastPt)
                                }
                            }
                        }
                    },
            )

            val selectedOrdinal = selectedDay?.let { day ->
                prepared.dayIndex.firstOrNull { it.first == day }?.second
            }
            if (selectedDay != null && selectedOrdinal != null && prepared.minOrd != null && prepared.maxOrd != null) {
                val selected = selectedDay!!
                Canvas(modifier = Modifier.matchParentSize()) {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@Canvas
                    val minOrd = prepared.minOrd
                    val maxOrd = prepared.maxOrd
                    val span = (maxOrd - minOrd).coerceAtLeast(1L).toFloat()
                    val x = if (maxOrd > minOrd) {
                        (selectedOrdinal - minOrd).toFloat() / span * w
                    } else {
                        w / 2f
                    }
                    val topPad = 6.dp.toPx()
                    val bottomPad = 6.dp.toPx()
                    val usableH = (h - topPad - bottomPad).coerceAtLeast(1f)

                    drawLine(
                        color = Palette.hairlineStrong,
                        start = Offset(x, 0f),
                        end = Offset(x, h),
                        strokeWidth = 1.dp.toPx(),
                    )
                    prepared.perSeries.forEach { preparedSeries ->
                        preparedSeries.pointsByDay[selected]?.let { point ->
                            val y = topPad + (1f - point.normalized) * usableH
                            drawCircle(
                                color = Palette.surfaceBase,
                                radius = 5.dp.toPx(),
                                center = Offset(x, y),
                            )
                            drawCircle(
                                color = preparedSeries.color,
                                radius = 3.5.dp.toPx(),
                                center = Offset(x, y),
                            )
                        }
                    }
                }

                val selectedFraction = if (prepared.maxOrd > prepared.minOrd) {
                    (selectedOrdinal - prepared.minOrd).toFloat() / (prepared.maxOrd - prepared.minOrd).toFloat()
                } else {
                    0.5f
                }
                CompareChartTooltip(
                    day = selected,
                    series = prepared.perSeries,
                    modifier = Modifier
                        .align(if (selectedFraction < 0.5f) Alignment.TopEnd else Alignment.TopStart)
                        .padding(4.dp),
                )
            }
        }
        if (xLabels.isNotEmpty() && totalDays > 0) {
            FracRow(xLabels.map { slotFrac(it.first, totalDays, bars = false) }) {
                xLabels.forEach { (_, text) ->
                    Text(
                        text,
                        style = RidgeType.bodySm.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Normal),
                        color = Ridge.inkSubtle,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Pre-parsed overlay inputs (size-independent): the shared x-domain + each series' (ordinal, norm) pairs. */
private data class OverlayPrepared(
    val minOrd: Long?,
    val maxOrd: Long?,
    val dayIndex: List<Pair<String, Long>>,
    val perSeries: List<OverlayPreparedSeries>,
)

private data class OverlayPreparedPoint(
    val day: String,
    val ordinal: Long,
    val normalized: Float,
    val value: Double,
)

private data class OverlayPreparedSeries(
    val color: Color,
    val points: List<OverlayPreparedPoint>,
    val source: CompareSeries,
) {
    val pointsByDay: Map<String, OverlayPreparedPoint> = points.associateBy { it.day }
}

/**
 * Maps a chart x-coordinate to the nearest day that has at least one value. The union may be sparse
 * or irregular, so selecting by list index would snap to the wrong date; use the plotted day domain.
 * Ties choose the earlier day, matching the Apple Compare chart.
 */
internal fun nearestCompareDayForX(
    dayIndex: List<Pair<String, Long>>,
    minOrd: Long?,
    maxOrd: Long?,
    width: Float,
    x: Float,
): String? {
    if (dayIndex.isEmpty() || minOrd == null || maxOrd == null || width <= 0f) return null
    if (dayIndex.size == 1 || maxOrd <= minOrd) return dayIndex.first().first

    // Promote before division: Float rounding at an exact midpoint (e.g. 60f / 100f) can land just
    // above the tie and incorrectly select the later day.
    val fraction = (x.toDouble() / width.toDouble()).coerceIn(0.0, 1.0)
    val target = minOrd.toDouble() + fraction * (maxOrd - minOrd).toDouble()
    var low = 0
    var high = dayIndex.size
    while (low < high) {
        val mid = (low + high) / 2
        if (dayIndex[mid].second < target) low = mid + 1 else high = mid
    }
    if (low == 0) return dayIndex.first().first
    if (low == dayIndex.size) return dayIndex.last().first
    val before = dayIndex[low - 1]
    val after = dayIndex[low]
    return if (target - before.second <= after.second - target) before.first else after.first
}

@Composable
private fun CompareChartTooltip(
    day: String,
    series: List<OverlayPreparedSeries>,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val unitSystem = UnitPrefs.system(context)
    val tempUnit = UnitPrefs.temperature(context)
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .width(220.dp)
            .clip(shape)
            .background(Palette.surfaceOverlay)
            .border(1.dp, Palette.hairline, shape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            prettyCompareDay(day),
            style = NoopType.footnote,
            color = Palette.textTertiary,
        )
        series.forEach { preparedSeries ->
            val source = preparedSeries.source
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(preparedSeries.color),
                )
                Text(
                    source.metric.title,
                    style = NoopType.caption,
                    color = Palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    preparedSeries.pointsByDay[day]?.value?.let {
                        source.metric.format(it, unitSystem, tempUnit)
                    } ?: "\u2014",
                    style = NoopType.captionNumber,
                    color = Palette.textPrimary,
                    maxLines = 1,
                )
            }
        }
    }
}

// Device locale so the weekday/month names translate (a non-English user shouldn't see an English
// tooltip date). Same pattern + device locale as the iOS twin, so both localize consistently.
private val compareTooltipDateFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.getDefault())

private fun prettyCompareDay(day: String): String =
    runCatching { LocalDate.parse(day).format(compareTooltipDateFormatter) }.getOrDefault(day)

@Composable
private fun Legend(series: List<CompareSeries>) {
    // Imperial/Metric display preference (D#103). Only weight/lean mass (kg) and skin temp (°C) in the
    // catalog carry a convertible unit; the min–max labels re-label under the toggle. Display-only.
    val context = LocalContext.current
    val unitSystem = UnitPrefs.system(context)
    val tempUnit = UnitPrefs.temperature(context)
    Column {
        series.forEachIndexed { idx, s ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(14.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(s.color),
                )
                Text(
                    s.metric.title,
                    style = NoopType.subhead,
                    color = Palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    uiString(R.string.l10n_compare_screen_s_metric_format_s_realmin_unitsystem_0da2a1f2, s.metric.format(s.realMin, unitSystem, tempUnit)) +
                        s.metric.format(s.realMax, unitSystem, tempUnit),
                    style = NoopType.captionNumber,
                    color = Palette.textSecondary,
                )
            }
            if (idx < series.size - 1) HorizontalDivider(color = Palette.hairline)
        }
    }
}

// MARK: - Pairwise correlation section

private data class PairResult(
    val a: CompareSeries,
    val b: CompareSeries,
    val r: Double,
    val n: Int,
) {
    val id: String get() = "${a.id}~${b.id}"
}

/** The pairwise Pearson scan over the non-empty series — strongest relationships first. */
private fun computePairResults(series: List<CompareSeries>): List<PairResult> {
    val s = series.filter { it.rows.isNotEmpty() }
    if (s.size < 2) return emptyList()
    val out = ArrayList<PairResult>()
    for (i in 0 until s.size - 1) {
        for (j in i + 1 until s.size) {
            val pairs = CorrelationEngine.alignByDay(s[i].rows, s[j].rows)
            if (pairs.size < 3) continue
            val c = CorrelationEngine.pearson(pairs) ?: continue
            out.add(PairResult(a = s[i], b = s[j], r = c.r, n = c.n))
        }
    }
    out.sortByDescending { abs(it.r) }
    return out
}

@Composable
private fun CorrelationSection(series: List<CompareSeries>, range: CompareRange) {
    // A stable fingerprint of the windowed series content; the scan recomputes only when
    // that content changes (selection / range / data updates), never on unrelated recompose.
    val key = series.joinToString("|") { s ->
        "${s.id}:${s.rows.size}:${s.rows.firstOrNull()?.first ?: ""}>${s.rows.lastOrNull()?.first ?: ""}"
    }
    val pairs = remember(key) { computePairResults(series) }

    Column(verticalArrangement = Arrangement.spacedBy(Metrics.gap)) {
        SectionHeader(
            "How They Move Together",
            overline = "Pearson r · ${range.phrase}",
            trailing = if (pairs.isEmpty()) null else "${pairs.size} pairs",
        )

        if (pairs.isEmpty()) {
            NoopCard {
                Text(
                    uiString(R.string.l10n_compare_screen_not_enough_overlapping_days_between_these_44563110, range.phrase),
                    style = NoopType.subhead,
                    color = Palette.textTertiary,
                )
            }
        } else {
            pairs.forEach { PairCard(it) }
        }
    }
}

@Composable
private fun PairCard(p: PairResult) {
    val tint = correlationColor(p.r)
    // Frosted card washed by the relationship's own colour (green positive / rose negative), with a
    // TrendChip surfacing the signed direction at a glance — Today's delta idiom, applied to r.
    NoopCard(tint = tint) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(p.a.color))
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(p.b.color))
                }
                Text(
                    uiString(R.string.l10n_compare_screen_p_a_metric_title_p_b_06c36e56, p.a.metric.title, p.b.metric.title),
                    style = NoopType.headline,
                    color = Palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TrendChip(text = signedR(p.r), color = tint, bold = true)
                // Small liquid vessel accent for the headline single value: |r| fills the vessel in the
                // relationship's own tint, with the signed r rolled up over it (white, tabular, hit-
                // transparent so a tap falls through). Same r, same tint, same signedR formatting the plain
                // "r = …" readout used — just visualised as a headline vessel. STATIC (animated = false):
                // up to six of these render in a scrolling list, so they pose once (the pilot's small-gauge
                // static-raster rule) rather than each running a live clock.
                Box(modifier = Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                    LiquidVessel(
                        value = abs(p.r).coerceIn(0.0, 1.0),
                        tint = tint,
                        animated = false,
                        modifier = Modifier.size(38.dp),
                    )
                    CountUpText(
                        value = p.r,
                        format = { signedR(it) },
                        style = NoopType.number(12f, weight = FontWeight.Bold),
                        color = Color.White,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }

            Text(insightSentence(p), style = NoopType.subhead, color = Palette.textSecondary)

            Text(
                uiString(R.string.l10n_compare_screen_p_n_overlapping_days_strengthword_p_8a8f56c7, p.n, strengthWord(p.r), directionWord(p.r))
                    .replace("  ", " "),
                style = NoopType.footnote,
                color = Palette.textTertiary,
            )
        }
    }
}

// MARK: - Insight language (ported from CompareView)

private fun insightSentence(p: PairResult): String {
    val head = ("${p.a.metric.title} ↔ ${p.b.metric.title}: r = ${signedR(p.r)} " +
        "(${strengthWord(p.r)} ${directionWord(p.r)}) over ${p.n} shared days.")
        .replace("  ", " ").replace(" )", ")")
    if (abs(p.r) < 0.3) {
        return "$head No clear relationship - they move largely independently."
    }
    val aT = p.a.metric.title.lowercase()
    val bT = p.b.metric.title.lowercase()
    val verb = if (p.r < 0) "tends to fall" else "tends to rise"
    return "$head When $aT rises, $bT $verb - a ${strengthWord(p.r)} ${directionWord(p.r)} link."
}

private fun signedR(r: Double): String {
    val sign = if (r >= 0) "+" else "−"
    return sign + java.lang.String.format(Locale.US, "%.2f", abs(r))
}

private fun strengthWord(r: Double): String {
    val a = abs(r)
    return when {
        a < 0.1 -> "negligible"
        a < 0.3 -> "weak"
        a < 0.5 -> "moderate"
        a < 0.7 -> "strong"
        else -> "very strong"
    }
}

private fun directionWord(r: Double): String {
    if (abs(r) < 0.1) return ""
    return if (r >= 0) "positive" else "negative"
}

private fun correlationColor(r: Double): Color {
    val base = if (r >= 0) Palette.statusPositive else Palette.statusCritical
    return base.copy(alpha = 0.55f + 0.45f * abs(r).coerceAtMost(1.0).toFloat())
}

// MARK: - Empty-state note (replaces the macOS ComingSoon placeholder inline)

@Composable
private fun EmptyNote(text: String) {
    NoopCard {
        Text(
            text,
            style = NoopType.subhead,
            color = Palette.textTertiary,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// MARK: - Local interaction helper (clickable without ripple, optionally disabled)

@Composable
private fun Modifier.clickableNoRippleLocal(enabled: Boolean, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    return this.then(
        Modifier.clickable(
            enabled = enabled,
            indication = null,
            interactionSource = interaction,
            onClick = onClick,
        ),
    )
}


// MARK: - Ridge 2.0 Compare (`Insights.dc.html`)

/** Semantic signal colour for Ridge Compare (matches `Insights.dc.html` MET table). */
internal fun ridgeSignalColor(metric: CompareMetric): Color = when (metric.key) {
    "recovery" -> Ridge.charge
    "strain", "spo2", "steps", "steps_est" -> Ridge.effort
    "hrv", "weight", "body_fat", "lean_mass", "bmi" -> Ridge.dataHrv
    "rhr", "avg_hr", "max_hr" -> Ridge.dataHeart
    "resp_rate" -> Ridge.dataBreath
    "skin_temp", "energy_kcal", "active_kcal", "calories_in", "protein_g", "carbs_g", "fat_g" -> Ridge.dataEnergy
    "mood" -> Ridge.stateGood
    else -> Ridge.brand
}

/** Ensures Signal B never renders in the exact same colour as Signal A (`Insights.dc.html` line 277). */
internal fun ridgeSecondSignalColor(metricB: CompareMetric, colorA: Color): Color {
    val raw = ridgeSignalColor(metricB)
    return if (raw == colorA) {
        if (colorA == Ridge.dataBreath) Ridge.charge else Ridge.dataBreath
    } else {
        raw
    }
}

/** Lowercases a signal name for mid-sentence prose while preserving acronyms like "HRV", "REM", "VO₂", "BMI". */
internal fun lowerFirstUnlessAcronym(name: String): String {
    if (name.length < 2) return name
    return if (name[0].isUpperCase() && name[1].isLowerCase()) {
        name[0].lowercaseChar() + name.substring(1)
    } else {
        name
    }
}

/**
 * 7-calendar-day trailing rolling average for day-keyed series (`day -> value`), sorted ascending by day.
 * Averages all observations within `[ord - 6, ord]` so missing days never distort the window.
 */
internal fun rolling7DayAverage(rows: List<Pair<String, Double>>): List<Pair<String, Double>> {
    if (rows.isEmpty()) return emptyList()
    val parsed = rows.mapNotNull { (day, v) -> dayOrdinal(day)?.let { Triple(day, it, v) } }
        .sortedBy { it.second }
    return parsed.mapIndexed { idx, (day, ord, _) ->
        var sum = 0.0
        var count = 0
        var j = idx
        while (j >= 0 && ord - parsed[j].second <= 6L) {
            sum += parsed[j].third
            count++
            j--
        }
        day to (sum / max(1, count))
    }
}

/**
 * Pairs `A(day)` with `B(day + shiftDays)` using proleptic Gregorian day ordinals.
 * `shiftDays == 0` is same-day pairing; `+1` compares A with B the next day; `+2` two days later.
 */
internal fun alignByDayWithShift(
    a: List<Pair<String, Double>>,
    b: List<Pair<String, Double>>,
    shiftDays: Int,
): List<Pair<Double, Double>> {
    if (a.isEmpty() || b.isEmpty()) return emptyList()
    val mapB = HashMap<Long, Double>(b.size)
    for ((day, v) in b) {
        dayOrdinal(day)?.let { mapB[it] = v }
    }
    val orderedA = a.mapNotNull { (day, v) -> dayOrdinal(day)?.let { it to v } }
        .sortedBy { it.first }
    val out = ArrayList<Pair<Double, Double>>()
    for ((ordA, valA) in orderedA) {
        val valB = mapB[ordA + shiftDays.toLong()] ?: continue
        out.add(valA to valB)
    }
    return out
}

/** Padded `[min, max]` y-domain (8% pad each side, or ±1.0 when flat), matching `Insights.dc.html`. */
internal fun paddedDomain(values: List<Double>): Pair<Double, Double> {
    if (values.isEmpty()) return 0.0 to 1.0
    val lo = values.min()
    val hi = values.max()
    val pad = if (hi > lo) (hi - lo) * 0.08 else 1.0
    return (lo - pad) to (hi + pad)
}

internal data class CompareShiftSummary(
    val pairedDays: Int,
    val r: Double?,
    val headline: String,
    val fitTitle: String,
    val rDisplay: String,
    val fitBody: String,
    val hasFit: Boolean,
)

/**
 * Pure computation of the Ridge 2.0 Compare headline and relationship readout for a `(metricA, metricB, shiftDays)` tuple.
 */
internal fun computeCompareShiftSummary(
    metricA: CompareMetric,
    metricB: CompareMetric,
    rowsA: List<Pair<String, Double>>,
    rowsB: List<Pair<String, Double>>,
    shiftDays: Int,
    unitSystem: UnitSystem = UnitSystem.METRIC,
    tempUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
): CompareShiftSummary {
    val pairs = alignByDayWithShift(rowsA, rowsB, shiftDays)
    val n = pairs.size
    val shiftPhrase = when (shiftDays) {
        1 -> "the next day"
        2 -> "two days later"
        else -> "the same day"
    }
    val aName = lowerFirstUnlessAcronym(metricA.title)
    val bName = lowerFirstUnlessAcronym(metricB.title)

    if (n < 3) {
        return CompareShiftSummary(
            pairedDays = n,
            r = null,
            headline = "Not enough paired days in this window to compare $aName and $bName $shiftPhrase.",
            fitTitle = "No fit drawn",
            rDisplay = "—",
            fitBody = "At least 3 overlapping days are needed before Ridge checks how closely the two track each other.",
            hasFit = false,
        )
    }

    val corr = CorrelationEngine.pearson(pairs)
    val r = corr?.r ?: 0.0
    val ar = abs(r)

    val valsA = pairs.map { it.first }
    val valsB = pairs.map { it.second }
    val medA = valsA.sorted()[valsA.size / 2]
    val medB = valsB.sorted()[valsB.size / 2]

    val hiB = ArrayList<Double>()
    val loB = ArrayList<Double>()
    var agree = 0
    for ((va, vb) in pairs) {
        if (va > medA) {
            hiB.add(vb)
            if (vb > medB) agree++
        } else {
            loB.add(vb)
        }
    }

    val headline = if (hiB.isEmpty() || loB.isEmpty()) {
        "On days with higher $aName, $bName $shiftPhrase stayed flat across these $n paired days."
    } else {
        val diff = hiB.average() - loB.average()
        val up = diff >= 0.0
        val agreeCount = if (up) agree else hiB.size - agree
        val rawUnit = metricB.displayUnit(unitSystem, tempUnit)
        val unitWord = when (rawUnit) {
            "/100", "of 3", "/5", "%" -> "points"
            else -> rawUnit
        }
        val dTxt = if (metricB.unit == "kg" || metricB.unit == "°C") {
            metricB.formatDelta(abs(diff), unitSystem, tempUnit)
        } else {
            val dec = max(1, metricB.decimals)
            val num = java.lang.String.format(Locale.US, "%.${dec}f", abs(diff)).removeSuffix(".0")
            if (unitWord.isEmpty()) num else "$num $unitWord"
        }
        "On days with higher $aName, $bName $shiftPhrase was about $dTxt ${if (up) "higher" else "lower"} ($agreeCount of ${hiB.size} times)."
    }

    val fitTitle = when {
        ar >= 0.5 -> "A clear link"
        ar >= 0.3 -> "A loose link"
        else -> "No fit drawn"
    }
    val hasFit = ar >= 0.3
    val rDisplay = (if (r < 0.0) "−" else "+") + java.lang.String.format(Locale.US, "%.2f", ar)
    val fitBody = if (hasFit) {
        "When $aName is higher, $bName $shiftPhrase tends to be ${if (r > 0.0) "higher" else "lower"} too. Each signal uses its own scale, so line height compares patterns, not equal units. A link is not proof that one causes the other."
    } else {
        "Each signal uses its own scale; line height compares patterns, not equal units. At this length and this shift the two do not track each other closely enough to draw a line through. Ridge leaves it off rather than drawing something faint and letting you read meaning into it."
    }

    return CompareShiftSummary(
        pairedDays = n,
        r = r,
        headline = headline,
        fitTitle = fitTitle,
        rDisplay = rDisplay,
        fitBody = fitBody,
        hasFit = hasFit,
    )
}

/** Dual A / B signal picker cards (`Insights.dc.html` lines 53–55 & 211). */
@Composable
internal fun RidgeSignalPickerRow(
    metricA: CompareMetric,
    colorA: Color,
    metricB: CompareMetric,
    colorB: Color,
    unitSystem: UnitSystem,
    tempUnit: TemperatureUnit,
    onPickA: () -> Unit,
    onPickB: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RidgeSignalPickerCard(
            slot = "A",
            metric = metricA,
            color = colorA,
            unitLabel = metricA.displayUnit(unitSystem, tempUnit).ifEmpty { "count" },
            onClick = onPickA,
            modifier = Modifier.weight(1f),
        )
        RidgeSignalPickerCard(
            slot = "B",
            metric = metricB,
            color = colorB,
            unitLabel = metricB.displayUnit(unitSystem, tempUnit).ifEmpty { "count" },
            onClick = onPickB,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Compare keys that the Explore catalogue lists under another name. */
private val compareIconKeys = mapOf(
    "energy_kcal" to "active_kcal", "vo2max_est" to "vo2max", "resp_rate" to "resp", "sleep_performance" to "sleep",
    "sleep_total_min" to "sleep", "sleep_efficiency" to "efficiency", "sleep_deep_min" to "deep_min",
    "sleep_rem_min" to "rem_min", "sleep_light_min" to "light_min",
)

/** The icon Explore's metric picker shows for [metric], or its dot when the catalogue has none. */
@Composable
private fun RidgeSignalGlyph(metric: CompareMetric, tint: Color, size: androidx.compose.ui.unit.Dp) {
    val icon = MetricCatalog.forKey(compareIconKeys[metric.key] ?: metric.key)?.icon
    if (icon != null) Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size))
    else Box(Modifier.size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(tint))
}

@Composable
private fun RidgeSignalPickerCard(
    slot: String,
    metric: CompareMetric,
    color: Color,
    unitLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pickLabel = stringResource(R.string.compare_v2_signal, slot, metric.title)
    val shape = RoundedCornerShape(Ridge.radiusMd)
    Row(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(color.copy(alpha = 0.10f), RidgeShade.cAACCDC_a0A),
                ),
            )
            .border(1.dp, color.copy(alpha = 0.33f), shape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = pickLabel }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // S12 board (`Insights.dc.html`): solid colour 30 dp rounded-square A / B badge.
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(color),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                slot,
                style = RidgeType.body.copy(fontSize = 15.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold),
                color = Ridge.inkOnLiquid,
                maxLines = 1,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                metric.title,
                style = RidgeType.body.copy(fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
                color = Ridge.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                unitLabel,
                style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
                color = Ridge.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = Ridge.inkSubtle,
            modifier = Modifier.size(14.dp),
        )
    }
}

/** Unified glass range pill bar (`W`, `M`, `3M`, `6M`, `1Y`, `ALL`) matching `Insights.dc.html` line 58. */
@Composable
internal fun RidgeCompareRangeRow(
    selected: CompareRange,
    onSelect: (CompareRange) -> Unit,
) {
    val barShape = RoundedCornerShape(Ridge.radiusPill)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(barShape)
            .background(Ridge.glassFill)
            .border(1.dp, Ridge.glassStroke, barShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        CompareRange.entries.forEach { r ->
            val on = r == selected
            val shape = RoundedCornerShape(Ridge.radiusPill)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp)
                    .clip(shape)
                    .background(if (on) Ridge.brand else Color.Transparent)
                    .clickable { onSelect(r) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    r.label,
                    style = RidgeType.label.copy(fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp),
                    color = if (on) Ridge.inkOnLiquid else Ridge.inkMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Bottom-sheet metric picker for Signal A or Signal B (`Insights.dc.html` lines 165–176). */
@Composable
private fun RidgeSignalPickerSheet(
    slot: Int,
    currentA: CompareMetric,
    currentB: CompareMetric,
    unitSystem: UnitSystem,
    tempUnit: TemperatureUnit,
    onPick: (CompareMetric) -> Unit,
    onDismiss: () -> Unit,
) {
    val activeMetric = if (slot == 0) currentA else currentB
    RidgeSheet(onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CompareCatalog.categories.forEach { category ->
                val items = CompareCatalog.inCategory(category)
                if (items.isNotEmpty()) {
                    com.noop.ui.ridge.RidgeEyebrow(
                        category,
                        color = Ridge.brand,
                        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                    )
                    items.forEach { metric ->
                        val isCurrent = metric.id == activeMetric.id
                        val shape = RoundedCornerShape(12.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(shape)
                                .background(if (isCurrent) Ridge.brand.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable { onPick(metric) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Box(Modifier.width(30.dp), contentAlignment = Alignment.CenterStart) {
                                RidgeSignalGlyph(metric, ridgeSignalColor(metric), 20.dp)
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    metric.title,
                                    style = RidgeType.body.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
                                    color = Ridge.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                metric.note?.let { note ->
                                    Text(
                                        note,
                                        style = RidgeType.bodySm.copy(fontSize = 11.sp, lineHeight = 14.sp),
                                        color = Ridge.inkSubtle,
                                    )
                                }
                            }
                            Text(
                                metric.displayUnit(unitSystem, tempUnit),
                                style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp),
                                color = Ridge.inkSubtle,
                                modifier = Modifier.padding(start = 12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RidgeCompareNote(text: String) {
    com.noop.ui.ridge.GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(24.dp)) {
        Text(text, style = RidgeType.bodySm, color = Ridge.inkMuted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

/**
 * Dual-axis comparison glass card (`Insights.dc.html` lines 106–118):
 * plain-English headline, 170 dp dual-axis chart (left Y ticks for A, right Y ticks for B,
 * 7-day rolling lines + gradient fill under A + single-day raw dots + scrub tooltip),
 * X-axis date labels, 2-column scale legend, and honest footnote.
 */
@Composable
internal fun RidgeDualAxisCompareCard(
    seriesA: CompareSeries,
    seriesB: CompareSeries,
    summary: CompareShiftSummary,
    range: CompareRange,
    anyWidened: Boolean,
    unitSystem: UnitSystem,
    tempUnit: TemperatureUnit,
) {
    val rollA = remember(seriesA.rows) { rolling7DayAverage(seriesA.rows) }
    val rollB = remember(seriesB.rows) { rolling7DayAverage(seriesB.rows) }
    val domainA = remember(seriesA.rows) { paddedDomain(seriesA.rows.map { it.second }) }
    val domainB = remember(seriesB.rows) { paddedDomain(seriesB.rows.map { it.second }) }

    val dayIndex = remember(seriesA.rows, seriesB.rows) {
        val map = linkedMapOf<String, Long>()
        seriesA.rows.forEach { (d, _) -> dayOrdinal(d)?.let { map[d] = it } }
        seriesB.rows.forEach { (d, _) -> dayOrdinal(d)?.let { map[d] = it } }
        map.entries.map { it.key to it.value }.sortedBy { it.second }
    }
    val minOrd = dayIndex.firstOrNull()?.second
    val maxOrd = dayIndex.lastOrNull()?.second
    val rawMapA = remember(seriesA.rows) { seriesA.rows.toMap() }
    val rawMapB = remember(seriesB.rows) { seriesB.rows.toMap() }

    val xDateLabels = remember(minOrd, maxOrd) {
        if (minOrd == null || maxOrd == null) return@remember emptyList<String>()
        val span = (maxOrd - minOrd).coerceAtLeast(0L)
        val fmt = DateTimeFormatter.ofPattern(if (span > 180L) "MMM ''yy" else "d MMM", Locale.getDefault())
        if (span == 0L) {
            listOf(LocalDate.ofEpochDay(minOrd).format(fmt))
        } else {
            listOf(0.0, 1.0 / 3.0, 2.0 / 3.0, 1.0).map { frac ->
                LocalDate.ofEpochDay(minOrd + Math.round(span * frac)).format(fmt)
            }
        }
    }

    var scrubbedDay by remember(dayIndex) { mutableStateOf<String?>(null) }

    fun formatTick(metric: CompareMetric, value: Double): String {
        val v = when (metric.unit) {
            "kg" -> if (unitSystem == UnitSystem.IMPERIAL) value * 2.2046226218 else value
            "°C" -> if (tempUnit == TemperatureUnit.FAHRENHEIT) {
                if (metric.key == "skin_temp") value * 9.0 / 5.0 else value * 9.0 / 5.0 + 32.0
            } else value
            else -> value
        }
        val sign = if (metric.key == "skin_temp" && v > 0.0) "+" else ""
        return if (metric.decimals == 0) {
            sign + Math.round(v).toString()
        } else {
            sign + java.lang.String.format(Locale.US, "%.${metric.decimals}f", v)
        }
    }

    com.noop.ui.ridge.GlassCard(
        Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(top = 18.dp, bottom = 14.dp, start = 14.dp, end = 14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                summary.headline,
                style = RidgeType.body.copy(fontSize = 17.sp, lineHeight = 25.sp, fontWeight = FontWeight.Medium),
                color = Ridge.ink,
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Left Y-axis ticks (Signal A)
                Column(
                    modifier = Modifier
                        .width(34.dp)
                        .fillMaxHeight()
                        .padding(vertical = 6.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End,
                ) {
                    val ticksA = listOf(domainA.second, (domainA.first + domainA.second) / 2.0, domainA.first)
                    ticksA.forEach { v ->
                        Text(
                            if (seriesA.rows.isNotEmpty()) formatTick(seriesA.metric, v) else "—",
                            style = RidgeType.bodySm.copy(fontSize = 11.sp, lineHeight = 14.sp),
                            color = seriesA.color,
                            maxLines = 1,
                        )
                    }
                }

                // Plot canvas + interactive scrub
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .pointerInput(dayIndex) {
                            detectTapGestures(
                                onTap = { offset ->
                                    scrubbedDay = nearestCompareDayForX(dayIndex, minOrd, maxOrd, size.width.toFloat(), offset.x)
                                },
                            )
                        }
                        .pointerInput(dayIndex) {
                            detectHorizontalDragGestures(
                                onDragStart = { start ->
                                    scrubbedDay = nearestCompareDayForX(dayIndex, minOrd, maxOrd, size.width.toFloat(), start.x)
                                },
                                onHorizontalDrag = { change, _ ->
                                    scrubbedDay = nearestCompareDayForX(dayIndex, minOrd, maxOrd, size.width.toFloat(), change.position.x)
                                    change.consume()
                                },
                                onDragEnd = { scrubbedDay = null },
                                onDragCancel = { scrubbedDay = null },
                            )
                        },
                ) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val w = size.width
                        val h = size.height
                        if (w <= 0f || h <= 0f) return@Canvas
                        val topY = 12.dp.toPx()
                        val botY = (h - 12.dp.toPx()).coerceAtLeast(topY + 1f)
                        val midY = (topY + botY) / 2f
                        val gridColor = RidgeShade.cBEDCEB_a1F

                        drawLine(gridColor, Offset(0f, topY), Offset(w, topY), 1.dp.toPx())
                        drawLine(gridColor, Offset(0f, midY), Offset(w, midY), 1.dp.toPx())
                        drawLine(gridColor, Offset(0f, botY), Offset(w, botY), 1.dp.toPx())

                        if (minOrd == null || maxOrd == null) return@Canvas
                        val span = (maxOrd - minOrd).coerceAtLeast(1L).toFloat()
                        fun xForOrd(ord: Long): Float =
                            if (maxOrd > minOrd) ((ord - minOrd).toFloat() / span) * w else w / 2f

                        fun yForVal(v: Double, dom: Pair<Double, Double>): Float {
                            val dSpan = (dom.second - dom.first).takeIf { it > 0.0 } ?: 1.0
                            val frac = ((v - dom.first) / dSpan).coerceIn(0.0, 1.0).toFloat()
                            return botY - frac * (botY - topY)
                        }

                        // Signal A 7-day rolling line + vertical gradient area fill
                        val rollPtsA = rollA.mapNotNull { (day, v) ->
                            dayOrdinal(day)?.let { Offset(xForOrd(it), yForVal(v, domainA)) }
                        }
                        if (rollPtsA.size >= 2) {
                            val linePathA = Path().apply {
                                moveTo(rollPtsA.first().x, rollPtsA.first().y)
                                for (i in 1 until rollPtsA.size) lineTo(rollPtsA[i].x, rollPtsA[i].y)
                            }
                            val areaPathA = Path().apply {
                                addPath(linePathA)
                                lineTo(rollPtsA.last().x, botY)
                                lineTo(rollPtsA.first().x, botY)
                                close()
                            }
                            drawPath(
                                path = areaPathA,
                                brush = Brush.verticalGradient(
                                    colors = listOf(seriesA.color.copy(alpha = 0.28f), Color.Transparent),
                                    startY = topY,
                                    endY = botY,
                                ),
                            )
                            drawPath(
                                path = linePathA,
                                color = seriesA.color,
                                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )
                        }

                        // Signal B 7-day rolling line
                        val rollPtsB = rollB.mapNotNull { (day, v) ->
                            dayOrdinal(day)?.let { Offset(xForOrd(it), yForVal(v, domainB)) }
                        }
                        if (rollPtsB.size >= 2) {
                            val linePathB = Path().apply {
                                moveTo(rollPtsB.first().x, rollPtsB.first().y)
                                for (i in 1 until rollPtsB.size) lineTo(rollPtsB[i].x, rollPtsB[i].y)
                            }
                            drawPath(
                                path = linePathB,
                                color = seriesB.color,
                                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )
                        }

                        // Single-day raw reading dots (thinned for dense windows)
                        val dotRadius = 2.5.dp.toPx()
                        val stepA = max(1, ceil(seriesA.rows.size / 45.0).toInt())
                        for (i in seriesA.rows.indices step stepA) {
                            val (day, v) = seriesA.rows[i]
                            dayOrdinal(day)?.let { ord ->
                                drawCircle(
                                    color = seriesA.color.copy(alpha = 0.50f),
                                    radius = dotRadius,
                                    center = Offset(xForOrd(ord), yForVal(v, domainA)),
                                )
                            }
                        }
                        val stepB = max(1, ceil(seriesB.rows.size / 45.0).toInt())
                        for (i in seriesB.rows.indices step stepB) {
                            val (day, v) = seriesB.rows[i]
                            dayOrdinal(day)?.let { ord ->
                                drawCircle(
                                    color = seriesB.color.copy(alpha = 0.50f),
                                    radius = dotRadius,
                                    center = Offset(xForOrd(ord), yForVal(v, domainB)),
                                )
                            }
                        }

                        // Scrubbing vertical hairline
                        scrubbedDay?.let { sDay ->
                            dayOrdinal(sDay)?.let { ord ->
                                val x = xForOrd(ord)
                                drawLine(
                                    color = Ridge.ink.copy(alpha = 0.55f),
                                    start = Offset(x, 0f),
                                    end = Offset(x, h),
                                    strokeWidth = 1.5.dp.toPx(),
                                )
                            }
                        }
                    }

                    // Floating scrub tooltip
                    scrubbedDay?.let { sDay ->
                        val sOrd = dayOrdinal(sDay)
                        val frac = if (sOrd != null && minOrd != null && maxOrd != null && maxOrd > minOrd) {
                            (sOrd - minOrd).toFloat() / (maxOrd - minOrd).toFloat()
                        } else 0.5f
                        val valAText = rawMapA[sDay]?.let { seriesA.metric.format(it, unitSystem, tempUnit) } ?: "—"
                        val valBText = rawMapB[sDay]?.let { seriesB.metric.format(it, unitSystem, tempUnit) } ?: "—"
                        val tipShape = RoundedCornerShape(10.dp)
                        Column(
                            modifier = Modifier
                                .align(if (frac < 0.5f) Alignment.TopEnd else Alignment.TopStart)
                                .padding(4.dp)
                                .clip(tipShape)
                                .background(RidgeShade.c0C161C_aF0)
                                .border(1.dp, Ridge.glassStroke, tipShape)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                "${seriesA.metric.title} $valAText · ${seriesB.metric.title} $valBText",
                                style = RidgeType.titleSm.copy(fontSize = 13.sp, lineHeight = 16.sp),
                                color = Ridge.ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                prettyCompareDay(sDay),
                                style = RidgeType.bodySm.copy(fontSize = 11.sp, lineHeight = 14.sp),
                                color = Ridge.inkSubtle,
                            )
                        }
                    }
                }

                // Right Y-axis ticks (Signal B)
                Column(
                    modifier = Modifier
                        .width(34.dp)
                        .fillMaxHeight()
                        .padding(vertical = 6.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.Start,
                ) {
                    val ticksB = listOf(domainB.second, (domainB.first + domainB.second) / 2.0, domainB.first)
                    ticksB.forEach { v ->
                        Text(
                            if (seriesB.rows.isNotEmpty()) formatTick(seriesB.metric, v) else "—",
                            style = RidgeType.bodySm.copy(fontSize = 11.sp, lineHeight = 14.sp),
                            color = seriesB.color,
                            maxLines = 1,
                        )
                    }
                }
            }

            // X-axis date labels
            if (xDateLabels.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 40.dp, end = 40.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    xDateLabels.forEach { label ->
                        Text(
                            label,
                            style = RidgeType.bodySm.copy(fontSize = 11.sp, lineHeight = 14.sp),
                            color = Ridge.inkSubtle,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Two-signal legend with left/right scale cues
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                RidgeCompareLegendItem(
                    name = seriesA.metric.title,
                    scaleLabel = stringResource(R.string.compare_ridge_left_scale),
                    color = seriesA.color,
                    modifier = Modifier.weight(1f),
                )
                RidgeCompareLegendItem(
                    name = seriesB.metric.title,
                    scaleLabel = stringResource(R.string.compare_ridge_right_scale),
                    color = seriesB.color,
                    modifier = Modifier.weight(1f),
                )
            }

            Text(
                stringResource(R.string.compare_ridge_chart_footnote),
                style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal),
                color = Ridge.inkSubtle,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            if (anyWidened) {
                Text(
                    stringResource(R.string.compare_ridge_widened, range.phrase),
                    style = TRN_LEGEND,
                    color = Ridge.stateLow,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun RidgeCompareLegendItem(
    name: String,
    scaleLabel: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .padding(top = 7.dp)
                .width(18.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(color),
        )
        Column {
            Text(
                name,
                style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
                color = Ridge.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                scaleLabel,
                style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
                color = Ridge.inkMuted,
            )
        }
    }
}

/** Correlation / relationship readout card (`Insights.dc.html` lines 105–109). */
@Composable
internal fun RidgeFitCard(summary: CompareShiftSummary) {
    com.noop.ui.ridge.GlassCard(
        Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    summary.fitTitle,
                    style = RidgeType.titleSm.copy(fontSize = 20.sp, lineHeight = 24.sp),
                    color = Ridge.ink,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(R.string.compare_ridge_days_with_both, summary.pairedDays),
                    style = RidgeType.bodySm,
                    color = Ridge.inkMuted,
                )
            }
            Text(
                summary.rDisplay,
                style = RidgeType.numeralLg.copy(fontSize = 44.sp, lineHeight = 48.sp, fontWeight = FontWeight.Normal),
                color = if (summary.hasFit) Ridge.brand else Ridge.ink,
            )
            Text(
                summary.fitBody,
                style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 21.sp),
                color = Ridge.inkMuted,
            )
        }
    }
}
