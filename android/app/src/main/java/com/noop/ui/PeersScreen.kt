package com.noop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.NoopApplication
import com.noop.analytics.PopulationNorms
import com.noop.analytics.PopulationNorms.AgeBand
import com.noop.analytics.PopulationNorms.BandLookupResult
import com.noop.analytics.PopulationNorms.NormCohort
import com.noop.analytics.PopulationNorms.NormMetric
import com.noop.analytics.PopulationNorms.NormSex
import com.noop.analytics.PopulationNorms.PersonalPosition
import com.noop.analytics.PopulationNorms.RatingLabel
import com.noop.data.DailyMetric
import com.noop.metrics.DayKey
import com.noop.metrics.MetricId
import com.noop.metrics.NormalRange
import com.noop.metrics.V10MetricInputs
import com.noop.metrics.V10MetricRegistry
import com.noop.metrics.loadV10MetricInputs
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeBackButton
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import com.noop.ui.ridge.RidgeEyebrow
import com.noop.ui.ridge.RidgePageBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Ridge 2.0 "Where you stand" screen (`Peers.dc.html`, `R2-S7-04` & `R2-S7-05`).
 *
 * Shows where the user's own 30-day averages sit against peer-reviewed age-and-sex bands and
 * public-health guidelines ([PopulationNorms]). Local-only, zero network calls, no Ridge community
 * row (D2-08, D2-09). Hidden when age or sex is missing (D2-18). Low resting HR is never a warning.
 */
@Composable
fun PeersScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onOpenBaseline: () -> Unit,
    onOpenProfile: () -> Unit = {},
) {
    val context = LocalContext.current
    var inputs by remember { mutableStateOf<V10MetricInputs?>(null) }
    var hcFallback by remember { mutableStateOf<PeersHealthConnectFallback?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var importedWeight by remember { mutableStateOf<com.noop.data.ImportedWeight?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var yourRangeOnly by rememberSaveable { mutableStateOf(false) }
    var selectedCohort by rememberSaveable { mutableStateOf(NormCohort.GENERAL) }

    LaunchedEffect(refreshTick, vm) {
        val app = context.applicationContext as? NoopApplication
        val loadedInputs = withContext(Dispatchers.IO) {
            if (app != null) runCatching { loadV10MetricInputs(app) }.getOrNull() else null
        }
        val today = loadedInputs?.today ?: logicalDayNow()
        val loadedFallback = withContext(Dispatchers.IO) {
            if (app != null) {
                runCatching { loadPeersHealthConnectFallback(app, today, vm.recentDays.value) }.getOrNull()
            } else {
                null
            }
        }
        inputs = loadedInputs
        hcFallback = loadedFallback
        loaded = true
        importedWeight = runCatching { latestImportedWeight(vm) }.getOrNull()
    }

    val profile = remember(refreshTick) { ProfileStore.from(context) }
    val unitSystem = remember(refreshTick) { UnitPrefs.system(context) }
    val resolvedWeightKg = remember(profile, importedWeight) {
        profile.resolvedWeight(importedWeight).kg
    }

    val state = remember(inputs, hcFallback, loaded, profile, resolvedWeightKg, unitSystem, selectedCohort, refreshTick) {
        buildPeersUiState(
            inputs = inputs,
            knownAge = profile.knownAge,
            knownSex = profile.knownSex,
            weightKg = resolvedWeightKg,
            unitSystem = unitSystem,
            cohort = selectedCohort,
            healthConnectFallback = hcFallback,
            isLoadingOverride = !loaded,
        )
    }

    PeersScreenContent(
        state = state,
        yourRangeOnly = yourRangeOnly,
        onToggleYourRangeOnly = { yourRangeOnly = it },
        selectedCohort = selectedCohort,
        onSelectCohort = { selectedCohort = it },
        onBack = onBack,
        onOpenBaseline = onOpenBaseline,
        onOpenProfile = onOpenProfile,
        onRefresh = { refreshTick++ },
    )
}

/**
 * Additive Health Connect / Apple Health 30-day fallback for Where you stand so Health Connect-only
 * users see RHR, VO₂ max, Sleep, Daily steps, Breathing rate, and HRV without modifying V10MetricRegistry.
 */
internal data class PeersHealthConnectFallback(
    val restingHrAvg30: Double? = null,
    val vo2MaxAvg30: Double? = null,
    val sleepMinAvg30: Double? = null,
    val stepsAvg30: Double? = null,
    val respRateAvg30: Double? = null,
    val hrvAvg30: Double? = null,
)

private suspend fun loadPeersHealthConnectFallback(
    app: NoopApplication,
    today: LocalDate,
    recentDaysFromVm: List<DailyMetric>,
): PeersHealthConnectFallback {
    val repo = app.repository
    val from30 = today.minusDays(29).toString()
    val from90 = today.minusDays(89).toString()
    val to = today.toString()

    val hcApple = runCatching { repo.appleDaily("health-connect", from90, to) }.getOrDefault(emptyList())
    val ahApple = runCatching { repo.appleDaily("apple-health", from90, to) }.getOrDefault(emptyList())
    // Merge AppleDaily by day (health-connect takes precedence when both exist on the same day).
    val appleByDay = linkedMapOf<String, com.noop.data.AppleDaily>()
    for (row in ahApple) appleByDay[row.day] = row
    for (row in hcApple) {
        val prev = appleByDay[row.day]
        appleByDay[row.day] = if (prev == null) {
            row
        } else {
            row.copy(
                steps = row.steps ?: prev.steps,
                vo2max = row.vo2max ?: prev.vo2max,
            )
        }
    }

    val apple30 = appleByDay.values.filter { it.day in from30..to }
    val stepsAvg30 = apple30.mapNotNull { it.steps?.takeIf { s -> s > 0 }?.toDouble() }
        .takeIf { it.isNotEmpty() }?.average()
    val vo2Max30 = apple30.mapNotNull { it.vo2max?.takeIf { v -> v > 0.0 && v.isFinite() } }
        .takeIf { it.isNotEmpty() }?.average()
    val vo2Max90Latest = appleByDay.values
        .sortedBy { it.day }
        .lastOrNull { (it.vo2max ?: 0.0) > 0.0 }
        ?.vo2max
    val vo2MaxAvg = vo2Max30 ?: vo2Max90Latest

    // DailyMetric fallback across health-connect, my-whoop, and vm.recentDays for the 30-day window.
    val hcDays = runCatching { repo.days("health-connect") }.getOrDefault(emptyList())
    val whoopDays = runCatching { repo.days("my-whoop") }.getOrDefault(emptyList())
    val daysByKey = linkedMapOf<String, DailyMetric>()
    for (d in recentDaysFromVm + whoopDays + hcDays) {
        if (d.day !in from30..to) continue
        val prev = daysByKey[d.day]
        daysByKey[d.day] = if (prev == null) {
            d
        } else {
            prev.copy(
                restingHr = prev.restingHr ?: d.restingHr,
                avgHrv = prev.avgHrv ?: d.avgHrv,
                totalSleepMin = prev.totalSleepMin ?: d.totalSleepMin,
                steps = prev.steps ?: d.steps,
                respRateBpm = prev.respRateBpm ?: d.respRateBpm,
            )
        }
    }
    val daily30 = daysByKey.values.toList()

    val rhrAvg = daily30.mapNotNull { it.restingHr?.takeIf { v -> v > 0 }?.toDouble() }
        .takeIf { it.isNotEmpty() }?.average()
    val hrvAvg = daily30.mapNotNull { it.avgHrv?.takeIf { v -> v > 0.0 && v.isFinite() } }
        .takeIf { it.isNotEmpty() }?.average()
    val respAvg = daily30.mapNotNull { it.respRateBpm?.takeIf { v -> v > 0.0 && v.isFinite() } }
        .takeIf { it.isNotEmpty() }?.average()
    val dailyStepsAvg = daily30.mapNotNull { it.steps?.takeIf { v -> v > 0 }?.toDouble() }
        .takeIf { it.isNotEmpty() }?.average()

    var sleepAvg = daily30.mapNotNull { it.totalSleepMin?.takeIf { v -> v > 0.0 && v.isFinite() } }
        .takeIf { it.isNotEmpty() }?.average()
    if (sleepAvg == null) {
        val zone = ZoneId.systemDefault()
        val fromSec = today.minusDays(29).atStartOfDay(zone).toEpochSecond()
        val toSec = today.plusDays(1).atStartOfDay(zone).toEpochSecond()
        val sessions = runCatching { repo.sleepSessionsForDevice("health-connect", fromSec, toSec) }.getOrDefault(emptyList()) +
            runCatching { repo.sleepSessionsForDevice("my-whoop", fromSec, toSec) }.getOrDefault(emptyList())
        val byWakeDay = sessions
            .filter { it.endTs > it.startTs && (it.endTs - it.startTs) >= 3600L }
            .groupBy { Instant.ofEpochSecond(it.endTs).atZone(zone).toLocalDate().toString() }
            .mapValues { (_, list) -> list.maxOf { (it.endTs - it.startTs) / 60.0 } }
        sleepAvg = byWakeDay.values.takeIf { it.isNotEmpty() }?.average()
    }

    return PeersHealthConnectFallback(
        restingHrAvg30 = rhrAvg,
        vo2MaxAvg30 = vo2MaxAvg,
        sleepMinAvg30 = sleepAvg,
        stepsAvg30 = dailyStepsAvg ?: stepsAvg30,
        respRateAvg30 = respAvg,
        hrvAvg30 = hrvAvg,
    )
}

/** Pure UI state for [PeersScreenContent], suitable for unit tests and Roborazzi screenshots. */
internal data class PeersUiState(
    val profileSummary: String,
    val groupBannerText: String?,
    val missingProfile: Boolean,
    val missingProfileReason: String?,
    val cards: List<PeersMetricCardState>,
    val hrvSummary: String?,
    val isLoading: Boolean = false,
    val cohort: NormCohort = NormCohort.GENERAL,
)

/** One metric card on Where you stand. */
internal data class PeersMetricCardState(
    val lookup: BandLookupResult,
    val formattedValue: String,
    val unit: String,
    /** Label rendered at the left edge of the horizontal scale bar (for inverted metrics, this is the higher/less-fit value). */
    val formattedLow: String,
    val formattedBandRange: String,
    /** Label rendered at the right edge of the horizontal scale bar (for inverted metrics, this is the lower/fitter value). */
    val formattedHigh: String,
    val formattedPersonalRange: String?,
    val bandLabelPrefix: String,
    val accentColor: Color,
)

/** Builds [PeersUiState] purely from loaded [V10MetricInputs] (+ optional Health Connect fallback) and profile fields (no sample data, D2-18). */
internal fun buildPeersUiState(
    inputs: V10MetricInputs?,
    knownAge: Int?,
    knownSex: String?,
    weightKg: Double?,
    unitSystem: UnitSystem,
    cohort: NormCohort = NormCohort.GENERAL,
    healthConnectFallback: PeersHealthConnectFallback? = null,
    isLoadingOverride: Boolean? = null,
): PeersUiState {
    val normSex = NormSex.fromProfileSex(knownSex)
    val ageBand = AgeBand.forAge(knownAge)
    val missingProfile = knownAge == null || ageBand == null || normSex == null

    val missingReason = when {
        knownAge == null && normSex == null -> "Add your date of birth and sex in Profile to see age-and-sex reference bands."
        knownAge == null -> "Add your date of birth in Profile to see age-and-sex reference bands."
        ageBand == null -> "Reference bands apply to adults aged 18 and over. Your own usual range is always available on Baseline."
        normSex == null -> "Select your sex in Profile to see age-and-sex reference bands."
        else -> null
    }

    val weightPart = weightKg?.takeIf { it > 0.0 }?.let { UnitFormatter.massFromKilograms(it, unitSystem) }
    val profileSummary = if (missingProfile) {
        "Set age and sex in Profile to compare"
    } else {
        listOfNotNull(
            "${normSex!!.groupNoun}, ${ageBand!!.label}",
            weightPart,
        ).joinToString(" · ")
    }

    val groupBannerText = if (missingProfile) {
        null
    } else {
        val groupDesc = when (normSex!!) {
            NormSex.MALE -> "Men aged ${ageBand!!.label}"
            NormSex.FEMALE -> "Women aged ${ageBand!!.label}"
            NormSex.NON_BINARY -> "Adults aged ${ageBand!!.label} (combined reference)"
        }
        val cohortPrefix = if (cohort == NormCohort.GENERAL) groupDesc else "$groupDesc · ${cohort.displayName}"
        "$cohortPrefix · ${cohort.description} Local only — nothing leaves your device."
    }

    val loading = isLoadingOverride ?: (inputs == null && healthConnectFallback == null)
    if (loading) {
        return PeersUiState(
            profileSummary = profileSummary,
            groupBannerText = groupBannerText,
            missingProfile = missingProfile,
            missingProfileReason = missingReason,
            cards = emptyList(),
            hrvSummary = null,
            isLoading = true,
            cohort = cohort,
        )
    }

    val reg = inputs?.let { V10MetricRegistry(it) }
    val to = inputs?.let { DayKey(it.today) }
    val from = inputs?.let { DayKey(it.today.minusDays(29)) }

    fun avg30(id: MetricId): Double? =
        if (reg != null && from != null && to != null) {
            reg.series(id, from, to).mapNotNull { it.value }.takeIf { it.isNotEmpty() }?.average()
        } else {
            null
        }

    fun personalRange(id: MetricId): ClosedFloatingPointRange<Double>? =
        if (reg != null && to != null) {
            reg.normalRange(id, to)?.takeIf { it.basis == NormalRange.Basis.PERSONAL }?.let { it.low..it.high }
        } else {
            null
        }

    val hrvAvg = avg30(MetricId.HRV) ?: healthConnectFallback?.hrvAvg30
    val hrvPersonal = personalRange(MetricId.HRV)
    val hrvSummary = hrvAvg?.let { v ->
        val avgText = "${v.roundToInt()} ms (30-day avg)"
        val rangeText = hrvPersonal?.let { " · usual ${it.start.roundToInt()}–${it.endInclusive.roundToInt()} ms" }.orEmpty()
        avgText + rangeText
    }

    if (missingProfile) {
        return PeersUiState(
            profileSummary = profileSummary,
            groupBannerText = null,
            missingProfile = true,
            missingProfileReason = missingReason,
            cards = emptyList(),
            hrvSummary = hrvSummary,
            isLoading = false,
            cohort = cohort,
        )
    }

    val cards = buildList {
        fun addMetric(metric: NormMetric, value: Double?, personal: ClosedFloatingPointRange<Double>?) {
            if (value == null || !value.isFinite()) return
            val lookup = PopulationNorms.lookup(metric, value, knownAge, normSex, personal, cohort) ?: return
            add(toCardState(lookup))
        }

        // Order matches Peers.dc.html: RHR, VO2 max, Sleep, Daily steps, Breathing rate.
        // HRV is presented in the dedicated "Your range only" Baseline-link card below (with wrist vs ECG note).
        val rhrVal = avg30(MetricId.RESTING_HR) ?: healthConnectFallback?.restingHrAvg30
        val vo2Val = (if (reg != null && to != null) reg.value(MetricId.VO2_MAX, to).value else null)
            ?: avg30(MetricId.VO2_MAX)
            ?: healthConnectFallback?.vo2MaxAvg30
        val sleepVal = avg30(MetricId.SLEEP_DURATION) ?: healthConnectFallback?.sleepMinAvg30
        val stepsVal = avg30(MetricId.STEPS) ?: healthConnectFallback?.stepsAvg30
        val respVal = avg30(MetricId.RESP_RATE) ?: healthConnectFallback?.respRateAvg30

        addMetric(NormMetric.RESTING_HR, rhrVal, personalRange(MetricId.RESTING_HR))
        addMetric(NormMetric.VO2_MAX, vo2Val, personalRange(MetricId.VO2_MAX))
        addMetric(NormMetric.SLEEP_DURATION, sleepVal, personalRange(MetricId.SLEEP_DURATION))
        addMetric(NormMetric.DAILY_STEPS, stepsVal, personalRange(MetricId.STEPS))
        addMetric(NormMetric.RESP_RATE, respVal, personalRange(MetricId.RESP_RATE))
    }

    return PeersUiState(
        profileSummary = profileSummary,
        groupBannerText = groupBannerText,
        missingProfile = false,
        missingProfileReason = null,
        cards = cards,
        hrvSummary = hrvSummary,
        isLoading = false,
        cohort = cohort,
    )
}

internal fun toCardState(lookup: BandLookupResult): PeersMetricCardState {
    val metric = lookup.metric
    val b = lookup.band
    val fmt: (Double) -> String = { v -> formatMetricValue(metric, v) }
    val fmtScale: (Double) -> String = { v -> formatScaleTick(metric, v) }
    val personalStr = lookup.personalRange?.let { "${fmt(it.start)}–${fmt(it.endInclusive)}" }
    val accent = when (metric) {
        NormMetric.RESTING_HR -> Ridge.dataHeart
        NormMetric.VO2_MAX -> Ridge.effort
        NormMetric.HRV_RMSSD -> Ridge.dataHrv
        NormMetric.SLEEP_DURATION -> Ridge.rest
        NormMetric.ACTIVE_MINUTES -> Ridge.effort
        NormMetric.DAILY_STEPS -> Ridge.stateGood
        NormMetric.RESP_RATE -> Ridge.dataBreath
    }
    return PeersMetricCardState(
        lookup = lookup,
        formattedValue = fmt(lookup.value),
        unit = metric.unitLabel,
        formattedLow = fmtScale(lookup.scaleLeftValue),
        formattedBandRange = "${fmtScale(b.typicalLow)}–${fmtScale(b.typicalHigh)}",
        formattedHigh = fmtScale(lookup.scaleRightValue),
        formattedPersonalRange = personalStr,
        bandLabelPrefix = if (lookup.source.isGuideline) "guideline" else "middle half",
        accentColor = accent,
    )
}

internal fun formatMetricValue(metric: NormMetric, value: Double): String = when (metric) {
    NormMetric.RESTING_HR, NormMetric.HRV_RMSSD, NormMetric.ACTIVE_MINUTES -> value.roundToInt().toString()
    NormMetric.VO2_MAX -> String.format(Locale.US, "%.1f", value)
    NormMetric.RESP_RATE -> String.format(Locale.US, "%.1f", value)
    NormMetric.DAILY_STEPS -> String.format(Locale.US, "%,d", value.roundToInt())
    NormMetric.SLEEP_DURATION -> {
        val total = value.roundToInt().coerceAtLeast(0)
        val h = total / 60
        val m = total % 60
        String.format(Locale.US, "%d:%02d", h, m)
    }
}

private fun formatScaleTick(metric: NormMetric, value: Double): String = when (metric) {
    NormMetric.DAILY_STEPS -> "${(value / 1000.0).roundToInt()}k"
    NormMetric.VO2_MAX -> value.roundToInt().toString()
    NormMetric.RESP_RATE -> value.roundToInt().toString()
    else -> formatMetricValue(metric, value)
}

/** Pure stateless UI content composable for [PeersScreen] (also used directly by Roborazzi snapshot tests). */
@Composable
internal fun PeersScreenContent(
    state: PeersUiState,
    yourRangeOnly: Boolean,
    onToggleYourRangeOnly: (Boolean) -> Unit,
    onBack: () -> Unit,
    onOpenBaseline: () -> Unit,
    onOpenProfile: () -> Unit,
    onRefresh: () -> Unit = {},
    selectedCohort: NormCohort = state.cohort,
    onSelectCohort: (NormCohort) -> Unit = {},
) {
    CompositionLocalProvider(LocalGlassCards provides true) {
        Box(Modifier.fillMaxSize().background(Ridge.bg100)) {
            RidgePageBackdrop()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .pageStatusBarPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Ridge.space4)
                    .padding(top = Ridge.space4, bottom = Ridge.space8 + BottomBarStyleStore.barHeightForContent()),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                // Header (`Peers.dc.html`: back chevron, "Where you stand", profile line, refresh button)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Ridge.space2),
                ) {
                    RidgeBackButton("Back to Hub", onBack)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Where you stand",
                            style = RidgeType.titleLg,
                            color = Ridge.ink,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            text = state.profileSummary,
                            style = RidgeType.bodySm,
                            color = Ridge.inkMuted,
                        )
                    }
                }

                if (state.missingProfile) {
                    MissingProfileCard(
                        reason = state.missingProfileReason
                            ?: "Add your age and sex in Profile to compare against published reference ranges.",
                        onOpenProfile = onOpenProfile,
                        onOpenBaseline = onOpenBaseline,
                    )
                } else {
                    // Cohort tabs (`Peers.dc.html` lines 43–45: General, Recreationally fit, Endurance, Strength)
                    if (!yourRangeOnly) {
                        CohortTabBar(
                            selected = selectedCohort,
                            onSelect = onSelectCohort,
                        )
                    }

                    // "Your range only" toggle (D2-08: age & sex bands or personal range only; no Ridge community row)
                    YourRangeOnlyToggleCard(
                        yourRangeOnly = yourRangeOnly,
                        onToggle = onToggleYourRangeOnly,
                    )

                    if (!yourRangeOnly && state.groupBannerText != null) {
                        GroupBannerCard(state.groupBannerText)
                    }

                    if (state.cards.isEmpty() && !state.isLoading) {
                        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(Ridge.space4)) {
                            Column(verticalArrangement = Arrangement.spacedBy(Ridge.space2)) {
                                Text(
                                    text = "Building your 30-day averages",
                                    style = RidgeType.titleSm,
                                    color = Ridge.ink,
                                )
                                Text(
                                    text = "Wear your strap or sync Health Connect for a few days to see where your resting heart rate, sleep, and fitness metrics sit.",
                                    style = RidgeType.body,
                                    color = Ridge.inkMuted,
                                )
                            }
                        }
                    } else {
                        state.cards.forEach { card ->
                            PeersMetricCard(
                                card = card,
                                yourRangeOnly = yourRangeOnly,
                            )
                        }
                    }
                }


                // Non-medical disclaimer footer (`R2-S7-05`)
                Text(
                    text = "Each card names its comparison group and source. Your numbers are 30-day averages. Wrist resting heart rate runs lower than a seated clinic reading. ${PopulationNorms.DISCLAIMER_TEXT}",
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal),
                    color = Ridge.inkSubtle,
                    modifier = Modifier.padding(horizontal = Ridge.space1),
                )
            }
        }
    }
}

@Composable
private fun CohortTabBar(
    selected: NormCohort,
    onSelect: (NormCohort) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NormCohort.entries.forEach { cohort ->
            val on = cohort == selected
            Box(
                modifier = Modifier
                    .height(36.dp)
                    .clip(RoundedCornerShape(Ridge.radiusPill))
                    .background(if (on) Ridge.brand else RidgeShade.c0C161C_a73)
                    .border(
                        width = 1.dp,
                        color = if (on) Ridge.brand else RidgeShade.cBEDCEB_a47,
                        shape = RoundedCornerShape(Ridge.radiusPill),
                    )
                    .clickable(role = Role.Tab) { onSelect(cohort) }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = cohort.tabLabel,
                    style = RidgeType.bodySm.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
                    color = if (on) Ridge.inkOnLiquid else Ridge.ink,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun YourRangeOnlyToggleCard(
    yourRangeOnly: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Ridge.space3),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Your range only",
                    style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                    color = Ridge.ink,
                )
                Text(
                    text = if (yourRangeOnly) {
                        "Population bands hidden — showing your own 30-day numbers"
                    } else {
                        "Hide population bands and compare only against yourself"
                    },
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
                    color = Ridge.inkMuted,
                )
            }
            Switch(
                checked = yourRangeOnly,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Ridge.inkOnLiquid,
                    checkedTrackColor = Ridge.brand,
                    uncheckedThumbColor = Ridge.ink,
                    uncheckedTrackColor = Ridge.toggleTrackOff,
                ),
            )
        }
    }
}

@Composable
private fun GroupBannerCard(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Ridge.radiusLg))
            .background(RidgeShade.c142830_a8C)
            .border(1.dp, RidgeShade.c78DCC8_a29, RoundedCornerShape(Ridge.radiusLg))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(Ridge.brand),
        )
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(28.dp)
                .background(Ridge.glassStroke),
        )
        Text(
            text = text,
            style = RidgeType.bodySm.copy(fontWeight = FontWeight.Normal, lineHeight = 19.sp),
            color = Ridge.inkMuted,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun MissingProfileCard(
    reason: String,
    onOpenProfile: () -> Unit,
    onOpenBaseline: () -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
            RidgeEyebrow("Profile needed")
            Text(
                text = "Set your age and sex",
                style = RidgeType.titleSm,
                color = Ridge.ink,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = reason,
                style = RidgeType.body,
                color = Ridge.inkMuted,
            )
            RidgeButton(
                text = "Open Profile",
                onClick = onOpenProfile,
                kind = RidgeButtonKind.Primary,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = "Open Baseline ›",
                style = RidgeType.button.copy(letterSpacing = 0.sp),
                color = Ridge.brand,
                modifier = Modifier
                    .clickable(role = Role.Button, onClick = onOpenBaseline)
                    .padding(vertical = 6.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeersMetricCard(
    card: PeersMetricCardState,
    yourRangeOnly: Boolean,
) {
    val lookup = card.lookup
    val popLabel = lookup.populationLabel
    val popColor = ratingColor(popLabel)
    val a11y = buildString {
        append("${lookup.metric.displayName}, ${card.formattedValue} ${card.unit}")
        if (!yourRangeOnly) append(", ${popLabel.displayText} compared with ${lookup.comparisonGroup}")
        append(", personal range ${lookup.personalPosition.displayText}")
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Ridge.radiusLg))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        RidgeShade.c347670_a4D,
                        RidgeShade.c18343C_a8C,
                        RidgeShade.c0E1E26_aB8,
                    ),
                ),
            )
            .border(1.dp, RidgeShade.c78DCC8_a38, RoundedCornerShape(Ridge.radiusLg))
            .padding(16.dp)
            .semantics(mergeDescendants = true) { contentDescription = a11y },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Title + dual labels (population position & personal range)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = lookup.metric.displayName,
                    style = RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 22.sp),
                    color = Ridge.ink,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                if (!yourRangeOnly) {
                    RatingPill(
                        label = popLabel.displayText,
                        color = popColor,
                        showTick = popLabel.isPositive,
                    )
                } else {
                    RatingPill(
                        label = "Your range: ${lookup.personalPosition.displayText}",
                        color = personalPositionColor(lookup.personalPosition),
                        showTick = lookup.personalPosition == PersonalPosition.NORMAL,
                    )
                }
            }

            // Headline 30-day average value + unit
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = card.formattedValue,
                    style = RidgeType.titleLg,
                    color = card.accentColor,
                )
                Text(
                    text = card.unit,
                    style = RidgeType.bodySm,
                    color = Ridge.inkMuted,
                    modifier = Modifier.padding(bottom = 5.dp),
                )
            }

            // Dual personal-range chip when population band is also visible
            if (!yourRangeOnly) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val personalText = if (card.formattedPersonalRange != null) {
                        "Your range (${card.formattedPersonalRange}): ${lookup.personalPosition.displayText}"
                    } else {
                        lookup.personalPosition.displayText
                    }
                    Text(
                        text = personalText,
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp),
                        color = personalPositionColor(lookup.personalPosition),
                    )
                }
            } else if (card.formattedPersonalRange != null) {
                Text(
                    text = "Usual personal range: ${card.formattedPersonalRange} ${card.unit}",
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = Ridge.inkMuted,
                )
            }

            if (!yourRangeOnly) {
                // Visual distribution / range bar (`Peers.dc.html` lines 55–66)
                DistributionRangeBar(
                    bandStart = lookup.bandStartFraction,
                    bandEnd = lookup.bandEndFraction,
                    marker = lookup.markerFraction,
                    accent = card.accentColor,
                    personalStart = lookup.personalStartFraction,
                    personalEnd = lookup.personalEndFraction,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = card.formattedLow,
                        style = RidgeType.tab,
                        color = Ridge.inkSubtle,
                    )
                    Text(
                        text = "${card.bandLabelPrefix} ${card.formattedBandRange}",
                        style = RidgeType.tab,
                        color = Ridge.inkSubtle,
                    )
                    Text(
                        text = card.formattedHigh,
                        style = RidgeType.tab,
                        color = Ridge.inkSubtle,
                    )
                }

                // Comparison group + cited source + measurement caveat
                Text(
                    text = "${lookup.comparisonGroup} · ${lookup.source.shortName}",
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
                    color = Ridge.inkMuted,
                )
                Text(
                    text = lookup.source.caveat,
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal),
                    color = Ridge.inkSubtle,
                )
            }
        }
    }
}

@Composable
private fun RatingPill(
    label: String,
    color: Color,
    showTick: Boolean,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(Ridge.radiusPill))
            .background(color.copy(alpha = 0.09f))
            .border(1.dp, color.copy(alpha = 0.50f), RoundedCornerShape(Ridge.radiusPill))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (showTick) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(12.dp),
            )
        }
        Text(
            text = label,
            style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
            color = color,
            maxLines = 1,
        )
    }
}

@Composable
private fun DistributionRangeBar(
    bandStart: Float,
    bandEnd: Float,
    marker: Float,
    accent: Color,
    personalStart: Float? = null,
    personalEnd: Float? = null,
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp),
    ) {
        val w = size.width
        val baseY = size.height - 8.dp.toPx()
        val topPad = 4.dp.toPx()
        val curveH = baseY - topPad

        val x0 = bandStart.coerceIn(0f, 1f) * w
        val x1 = bandEnd.coerceIn(bandStart, 1f) * w

        // Shaded middle-half / guideline band
        drawRect(
            color = RidgeShade.cC8F0E6_a14,
            topLeft = Offset(x0, topPad),
            size = Size((x1 - x0).coerceAtLeast(2f), curveH),
        )

        // Smooth Gaussian curve centred on the middle-half band (`Peers.dc.html` line 105)
        val center = (x0 + x1) / 2f
        val sigma = ((x1 - x0) / 1.35f).coerceAtLeast(w * 0.08f)
        val steps = 60
        val linePath = Path()
        val areaPath = Path()
        for (i in 0..steps) {
            val px = w * i / steps
            val exponent = -((px - center) / sigma).toDouble().pow(2.0) / 2.0
            val py = baseY - (curveH * 0.90f * exp(exponent)).toFloat()
            if (i == 0) {
                linePath.moveTo(px, py)
                areaPath.moveTo(px, baseY)
                areaPath.lineTo(px, py)
            } else {
                linePath.lineTo(px, py)
                areaPath.lineTo(px, py)
            }
        }
        areaPath.lineTo(w, baseY)
        areaPath.close()

        drawPath(
            path = areaPath,
            brush = Brush.verticalGradient(
                colors = listOf(RidgeShade.c9FE8D6_a42, RidgeShade.c9FE8D6_a05),
                startY = topPad,
                endY = baseY,
            ),
        )
        drawPath(
            path = linePath,
            color = RidgeShade.cCDF2E8_a99,
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
        )

        // Axis baseline
        drawLine(
            color = RidgeShade.cBEDCEB_a4D,
            start = Offset(0f, baseY),
            end = Offset(w, baseY),
            strokeWidth = 1.dp.toPx(),
        )

        // Personal usual-range bracket along the baseline (consistent with both normal & inverted axes)
        if (personalStart != null && personalEnd != null) {
            val px0 = personalStart.coerceIn(0f, 1f) * w
            val px1 = personalEnd.coerceIn(personalStart.coerceIn(0f, 1f), 1f) * w
            val tickH = 4.dp.toPx()
            drawLine(
                color = accent.copy(alpha = 0.70f),
                start = Offset(px0, baseY),
                end = Offset(px1, baseY),
                strokeWidth = 2.5.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawLine(
                color = accent.copy(alpha = 0.70f),
                start = Offset(px0, baseY - tickH),
                end = Offset(px0, baseY + tickH),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawLine(
                color = accent.copy(alpha = 0.70f),
                start = Offset(px1, baseY - tickH),
                end = Offset(px1, baseY + tickH),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }

        // User marker vertical stem + dot
        val mx = (marker.coerceIn(0.02f, 0.98f) * w)
        drawLine(
            brush = Brush.verticalGradient(
                colors = listOf(accent.copy(alpha = 0.2f), accent),
                startY = topPad,
                endY = baseY,
            ),
            start = Offset(mx, topPad),
            end = Offset(mx, baseY),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = accent.copy(alpha = 0.35f),
            radius = 9.dp.toPx(),
            center = Offset(mx, baseY),
        )
        drawCircle(
            color = Ridge.ink,
            radius = 6.dp.toPx(),
            center = Offset(mx, baseY),
        )
        drawCircle(
            color = accent,
            radius = 6.dp.toPx(),
            center = Offset(mx, baseY),
            style = Stroke(width = 2.5.dp.toPx()),
        )
    }
}

@Composable
private fun HrvBaselineLinkCard(
    hrvSummary: String?,
    onOpenBaseline: () -> Unit,
) {
    val radius = Ridge.radiusLg
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(radius))
            .background(RidgeShade.c142830_a73)
            .drawBehind {
                drawRoundRect(
                    color = RidgeShade.c78DCC8_a47,
                    cornerRadius = CornerRadius(radius.toPx()),
                    style = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
                    ),
                )
            }
            .padding(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "HRV",
                    style = RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 22.sp),
                    color = Ridge.ink,
                )
                RatingPill(
                    label = "Your range only",
                    color = Ridge.inkSubtle,
                    showTick = false,
                )
            }
            if (hrvSummary != null) {
                Text(
                    text = hrvSummary,
                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                    color = Ridge.dataHrv,
                )
            }
            Text(
                text = "Published HRV norms come from short resting ECGs (Lifelines cohort) and don't match overnight wrist readings, so Ridge doesn't rank it. Your own usual range is on Baseline.",
                style = RidgeType.bodySm.copy(fontWeight = FontWeight.Normal, lineHeight = 19.sp),
                color = Ridge.inkMuted,
            )
            Text(
                text = "Open Baseline ›",
                style = RidgeType.button.copy(letterSpacing = 0.sp),
                color = Ridge.brand,
                modifier = Modifier
                    .clickable(role = Role.Button, onClick = onOpenBaseline)
                    .padding(vertical = 4.dp),
            )
        }
    }
}

private fun ratingColor(label: RatingLabel): Color = when (label) {
    RatingLabel.EXCELLENT -> Ridge.brand
    RatingLabel.GOOD -> Ridge.stateGood
    RatingLabel.IN_GUIDELINE -> Ridge.brand
    RatingLabel.TYPICAL -> Ridge.inkMuted
    RatingLabel.USUAL_RANGE -> Ridge.inkMuted
    RatingLabel.BELOW_TYPICAL -> Ridge.stateLow
}

private fun personalPositionColor(position: PersonalPosition): Color = when (position) {
    PersonalPosition.NORMAL -> Ridge.brand
    PersonalPosition.ABOVE -> Ridge.effort
    PersonalPosition.BELOW -> Ridge.stateModerate
    PersonalPosition.LEARNING -> Ridge.inkSubtle
}
