package com.noop.ui

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.analytics.MindAnalytics
import com.noop.data.MindPrefs
import com.noop.data.MindSessionRow
import com.noop.ingest.MindfulnessHealthConnectBridge
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeBackButton
import com.noop.ui.ridge.RidgeIcons
import com.noop.ui.ridge.RidgePageBackdrop
import com.noop.ui.ridge.RidgeToggle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Ridge-S5 Mindfulness accent colours (local constants — `RidgeTheme.kt` stays untouched). */
internal val MindAccent = RidgeShade.c5FE6C3
internal val MindAccentBright = RidgeShade.c8CF0D6
/** RS-11b: imported (Health Connect) minutes in the stacked meditation chart. */
internal val MindImportedColor = Palette.metricPurple
internal val MindAccentDeep = RidgeShade.c4FDCB9
internal val MindInkOnAccent = RidgeShade.c08201F

/** The three in-app session kinds matching `Mind.dc.html`. */
internal enum class MindSessionKind(
    val id: String,
    val label: String,
    val description: String,
) {
    RIDGE_BREATH(
        id = MindSessionRow.KIND_RIDGE_BREATH,
        label = "Ridge breath",
        description = "A slow 5-in, 5-out breath. The ring grows mint as you breathe in and shrinks amber as you breathe out, while the ridge draws itself.",
    ),
    BODY_SCAN(
        id = MindSessionRow.KIND_BODY_SCAN,
        label = "Body scan",
        description = "Attention moves from feet to head with a soft chime at each region.",
    ),
    UNGUIDED(
        id = MindSessionRow.KIND_UNGUIDED,
        label = "Unguided",
        description = "Just a timer, the ridge and the bells. Nothing to follow.",
    );

    companion object {
        fun fromId(id: String): MindSessionKind =
            entries.firstOrNull { it.id == id } ?: RIDGE_BREATH

        fun displayName(kind: String): String = when (kind) {
            MindSessionRow.KIND_RIDGE_BREATH -> "Ridge breath"
            MindSessionRow.KIND_BODY_SCAN -> "Body scan"
            MindSessionRow.KIND_UNGUIDED -> "Unguided"
            MindSessionRow.KIND_BREATHE -> "Breathing exercise"
            MindSessionRow.KIND_MEDITATION -> "Mindfulness"
            else -> kind.replace('_', ' ').replaceFirstChar { it.uppercase() }
        }
    }
}

private val MIND_DURATION_OPTIONS = listOf(3, 5, 10, 15, 20)
private const val MIND_DEFAULT_MINUTES = 10
private const val MIND_NUDGE_MINUTES = 5
private val WEEKDAY_HEADERS = listOf("M", "T", "W", "T", "F", "S", "S")

/**
 * Mindfulness board (Ridge-S5, `Mind.dc.html`).
 *
 * Combines in-app guided/unguided sessions, Breathe sessions, and external Health Connect
 * mindfulness sessions into a calm weekly rhythm, 14-day minutes chart, 21-day gated
 * "Does it help you?" correlation card, recent sessions list, morning reminder, and
 * opt-in Health Connect write-back switch (default OFF; hidden when `connect-client` lacks
 * `MindfulnessSessionRecord`).
 */
@Composable
fun MindScreen(
    vm: AppViewModel,
    onStartSession: (kind: String, durationMin: Int) -> Unit = { _, _ -> },
    onOpenBreathe: () -> Unit = {},
    onBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val handleBack: () -> Unit = {
        if (onBack != null) onBack() else backDispatcher?.onBackPressed()
    }

    val sessions by vm.repo.mindSessionsAllFlow().collectAsStateWithLifecycle(initialValue = emptyList())
    val recentDays by vm.recentDays.collectAsStateWithLifecycle()
    val stressNudge by StressNudgeCenter.pending.collectAsStateWithLifecycle()

    var storedStress by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }
    LaunchedEffect(Unit) {
        val rows = runCatching {
            vm.repo.metricSeries("my-whoop", "stress", "0000-01-01", "9999-12-31")
        }.getOrDefault(emptyList())
        storedStress = rows.associate { it.day to it.value.coerceIn(0.0, 3.0) }
    }

    // RS-11b: catch-up write of any session saved while write-back was off or permission pending.
    LaunchedEffect(Unit) { runCatching { MindfulnessHealthConnectBridge.flushWriteback(context, vm.repo) } }

    var selectedKind by remember { mutableStateOf(MindSessionKind.RIDGE_BREATH) }
    var selectedDurationMin by rememberSaveable { mutableIntStateOf(MIND_DEFAULT_MINUTES) }

    val weeklyTarget = remember { MindPrefs.weeklyTargetDays(context) }
    val reminderTime = remember { MindPrefs.reminderTime(context) }
    var reminderEnabled by remember { mutableStateOf(MindPrefs.reminderEnabled(context)) }
    var hcWriteback by remember { mutableStateOf(MindPrefs.hcWritebackEnabled(context)) }
    var hcPaused by remember { mutableStateOf(MindPrefs.hcPermissionPaused(context)) }
    val hcLibrarySupported = remember { MindfulnessHealthConnectBridge.isLibrarySupported }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val writePermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.health.connect.client.PermissionController.createRequestPermissionResultContract(),
    ) { granted ->
        if (MindfulnessHealthConnectBridge.WRITE_MINDFULNESS_PERMISSION in granted) {
            scope.launch { runCatching { MindfulnessHealthConnectBridge.flushWriteback(context, vm.repo) } }
        } else {
            MindfulnessHealthConnectBridge.onPermissionRevoked(context)
            hcWriteback = false
            hcPaused = true
        }
    }

    val today = remember { LocalDate.now() }
    val rhythm = remember(sessions, today, weeklyTarget) {
        MindAnalytics.computeRhythm(sessions, today = today, weeklyTargetDays = weeklyTarget)
    }
    val fourteenDay = remember(sessions, today) {
        MindAnalytics.compute14DayBars(sessions, today = today)
    }
    val effect = remember(sessions, recentDays, storedStress) {
        MindAnalytics.evaluateEffect(
            sessions = sessions,
            dailyMetrics = recentDays,
            storedStressByDay = storedStress,
        )
    }
    val recentSessions = remember(sessions) { sessions.take(5) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(RidgeShade.c123942, RidgeShade.c0D232B, RidgeShade.c0A1A21),
                ),
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .pageStatusBarPadding()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = Ridge.space4)
                .padding(top = Ridge.space4, bottom = 48.dp + BottomBarStyleStore.barHeightForContent()),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // 1. Header with back button, title, weekly summary & rhythm ring
            MindHeader(
                summaryLine = rhythm.summaryLine,
                progressFraction = rhythm.weeklyProgressFraction,
                daysThisWeek = rhythm.daysThisWeek,
                weeklyTarget = rhythm.weeklyTargetDays,
                onBack = handleBack,
            )

            // Optional Stress nudge hook ("Also offered on Stress when it runs high")
            if (stressNudge != null) {
                MindStressNudgeBanner(
                    onStartQuickBreath = {
                        StressNudgeCenter.dismiss()
                        onStartSession(MindSessionKind.RIDGE_BREATH.id, MIND_NUDGE_MINUTES)
                    },
                    onDismiss = { StressNudgeCenter.dismiss() },
                )
            }

            // 2. Start-a-session hero card
            MindStartSessionCard(
                selectedKind = selectedKind,
                onSelectKind = { selectedKind = it },
                selectedDurationMin = selectedDurationMin,
                onSelectDuration = { selectedDurationMin = it },
                onBegin = { onStartSession(selectedKind.id, selectedDurationMin) },
            )

            // 3. Breathing exercises entry card (navigates to BreatheScreen)
            MindBreatheEntryCard(onClick = onOpenBreathe)

            // 4. 3-up KPI tiles (Days in Month / This week / Rhythm)
            MindKpiRow(rhythm = rhythm)

            // 5. Monthly calendar ("a missed day is just a day")
            MindCalendarCard(rhythm = rhythm)

            // 6. 14-day minutes bar chart
            MindFourteenDayChartCard(chart = fourteenDay)

            // 7. "Does it help you?" card (strict 21-day gate)
            MindDoesItHelpCard(effect = effect)

            // 8. Recent sessions
            MindRecentSessionsSection(sessions = recentSessions)

            // 9. Reminder & Health Connect settings card
            MindSettingsCard(
                reminderTime = reminderTime,
                reminderEnabled = reminderEnabled,
                onToggleReminder = { enabled ->
                    reminderEnabled = enabled
                    MindPrefs.setReminderEnabled(context, enabled)
                },
                showHcWriteback = hcLibrarySupported,
                hcWritebackEnabled = hcWriteback,
                hcPermissionPaused = hcPaused,
                onToggleHcWriteback = { enabled ->
                    hcWriteback = enabled
                    MindPrefs.setHcWritebackEnabled(context, enabled)
                    if (enabled) {
                        MindPrefs.setHcPermissionPaused(context, false)
                        // RS-11b: the write permission was never requested, so nothing could be written.
                        writePermissionLauncher.launch(setOf(MindfulnessHealthConnectBridge.WRITE_MINDFULNESS_PERMISSION))
                    }
                },
            )
        }
    }
}

@Composable
internal fun MindHeader(
    summaryLine: String,
    progressFraction: Float,
    daysThisWeek: Int,
    weeklyTarget: Int,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Ridge.space2),
    ) {
        RidgeBackButton(description = "Back to Hub", onClick = onBack)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "Mindfulness",
                style = RidgeType.titleLg,
                color = Ridge.ink,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = summaryLine,
                style = RidgeType.bodySm,
                color = Ridge.inkMuted,
            )
        }
        WeeklyRhythmRing(
            progress = progressFraction,
            daysThisWeek = daysThisWeek,
            weeklyTarget = weeklyTarget,
        )
    }
}

@Composable
private fun WeeklyRhythmRing(
    progress: Float,
    daysThisWeek: Int,
    weeklyTarget: Int,
) {
    val desc = "$daysThisWeek of $weeklyTarget days this week"
    Box(
        modifier = Modifier
            .size(44.dp)
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 3.5.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = RidgeShade.cBEDCEB.copy(alpha = 0.16f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            if (progress > 0f) {
                drawArc(
                    color = MindAccent,
                    startAngle = -90f,
                    sweepAngle = 360f * progress.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        Text(
            text = "$daysThisWeek/$weeklyTarget",
            style = RidgeType.tab.copy(fontWeight = FontWeight.SemiBold),
            color = MindAccent,
        )
    }
}

@Composable
private fun MindStressNudgeBanner(
    onStartQuickBreath: () -> Unit,
    onDismiss: () -> Unit,
) {
    val shape = RoundedCornerShape(Ridge.radiusLg)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Ridge.stateLow.copy(alpha = 0.12f))
            .border(1.dp, Ridge.stateLow.copy(alpha = 0.45f), shape)
            .padding(Ridge.space4),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.mind_stress_nudge, MIND_NUDGE_MINUTES),
            style = RidgeType.body.copy(fontWeight = FontWeight.Medium),
            color = Ridge.ink,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Ridge.space2),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(Ridge.radiusPill))
                    .background(MindAccent)
                    .clickable(role = Role.Button, onClick = onStartQuickBreath),
                contentAlignment = Alignment.Center,
            ) {
                Text("BEGIN 5 MIN", style = RidgeType.button, color = MindInkOnAccent)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(Ridge.radiusPill))
                    .border(1.dp, Ridge.glassStroke, RoundedCornerShape(Ridge.radiusPill))
                    .clickable(role = Role.Button, onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Text("NOT NOW", style = RidgeType.button, color = Ridge.inkMuted)
            }
        }
    }
}

@Composable
internal fun MindStartSessionCard(
    selectedKind: MindSessionKind,
    onSelectKind: (MindSessionKind) -> Unit,
    selectedDurationMin: Int,
    onSelectDuration: (Int) -> Unit,
    onBegin: () -> Unit,
) {
    val shape = RoundedCornerShape(Ridge.radiusLg)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(RidgeShade.c10303A, RidgeShade.c0E2830),
                ),
            )
            .border(1.dp, MindAccent.copy(alpha = 0.40f), shape),
    ) {
        // Misty mountain ridge header visual
        Box(
            modifier = Modifier
                .fillMaxWidth()
                // RS-11b (A2.1): was 132 dp, which cropped the mountain and most of the sky.
                .height(208.dp)
                .clip(RoundedCornerShape(topStart = Ridge.radiusLg, topEnd = Ridge.radiusLg)),
        ) {
            Image(
                painter = painterResource(R.drawable.ridge_mind_hero),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, RidgeShade.c10303A),
                            startY = 300f,
                        ),
                    ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Ridge.space4, end = Ridge.space4, top = 4.dp, bottom = Ridge.space4),
            verticalArrangement = Arrangement.spacedBy(Ridge.space3),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = selectedKind.label,
                    style = RidgeType.numeralMd,
                    color = Ridge.ink,
                )
                Text(
                    text = stringResource(R.string.mind_session_length, selectedDurationMin),
                    style = RidgeType.listTitle,
                    color = MindAccent,
                )
            }

            Text(
                text = selectedKind.description,
                style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = Ridge.ink.copy(alpha = 0.82f),
            )

            // Kind chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MindSessionKind.entries.forEach { kind ->
                    val on = kind == selectedKind
                    val chipShape = RoundedCornerShape(Ridge.radiusPill)
                    Box(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(chipShape)
                            .background(if (on) MindAccent.copy(alpha = 0.16f) else Color.Transparent)
                            .border(
                                1.dp,
                                if (on) MindAccent else RidgeShade.cBEDCEB.copy(alpha = 0.20f),
                                chipShape,
                            )
                            .clickable(role = Role.Tab) { onSelectKind(kind) }
                            .semantics { selected = on }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = kind.label,
                            style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                            color = if (on) MindAccent else Ridge.inkMuted,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Duration segmented pills
            val pillContainerShape = RoundedCornerShape(Ridge.radiusPill)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(pillContainerShape)
                    .background(Ridge.bg000.copy(alpha = 0.45f))
                    .border(1.dp, Ridge.glassStroke, pillContainerShape)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MIND_DURATION_OPTIONS.forEach { mins ->
                    val on = mins == selectedDurationMin
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(pillContainerShape)
                            .background(if (on) MindAccent else Color.Transparent)
                            .clickable(role = Role.Tab) { onSelectDuration(mins) }
                            .semantics { selected = on },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.mind_session_length, mins),
                            style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                            color = if (on) MindInkOnAccent else Ridge.inkMuted,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Primary Begin CTA
            val btnShape = RoundedCornerShape(Ridge.radiusPill)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(btnShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(RidgeShade.c7BF3D3, MindAccentDeep),
                        ),
                    )
                    .clickable(role = Role.Button, onClick = onBegin),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "BEGIN",
                    style = RidgeType.button.copy(letterSpacing = 0.16.sp),
                    color = MindInkOnAccent,
                )
            }
        }
    }
}

@Composable
internal fun MindBreatheEntryCard(onClick: () -> Unit) {
    val shape = RoundedCornerShape(Ridge.radiusLg)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .ridgeGlass(radius = Ridge.radiusLg, tint = MindAccent, tintWash = 0.06f, tintBorder = 0.28f)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(Ridge.space4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MindAccent.copy(alpha = 0.12f))
                .border(1.dp, MindAccent.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = RidgeIcons.wind,
                contentDescription = null,
                tint = Ridge.dataBreath,
                modifier = Modifier.size(26.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = "Breathing exercises",
                style = RidgeType.titleSm.copy(fontSize = 19.sp, lineHeight = 23.sp),
                color = Ridge.ink,
            )
            Text(
                text = "Paced breathing, resonance and timers",
                style = RidgeType.bodySm.copy(fontWeight = FontWeight.Normal),
                color = Ridge.inkMuted,
            )
        }
        Icon(
            imageVector = RidgeIcons.chevronRight,
            contentDescription = null,
            tint = Ridge.inkSubtle,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
internal fun MindKpiRow(rhythm: MindAnalytics.RhythmSummary) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Ridge.space2),
    ) {
        MindKpiTile(
            eyebrow = "DAYS IN ${rhythm.monthShortLabel.uppercase()}",
            value = rhythm.daysInMonth.toString(),
            suffix = null,
            valueColor = MindAccent,
            modifier = Modifier.weight(1f),
        )
        MindKpiTile(
            eyebrow = "THIS WEEK",
            value = rhythm.minutesThisWeek.toString(),
            suffix = " min",
            valueColor = Ridge.ink,
            modifier = Modifier.weight(1f),
        )
        MindKpiTile(
            eyebrow = "RHYTHM",
            value = rhythm.daysThisWeek.toString(),
            suffix = " of ${rhythm.weeklyTargetDays}",
            valueColor = Ridge.ink,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun MindKpiTile(
    eyebrow: String,
    value: String,
    suffix: String?,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    GlassCard(
        modifier = modifier,
        radius = Ridge.radiusMd,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(Ridge.space3),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = eyebrow,
                style = RidgeType.eyebrow.copy(fontSize = 9.sp),
                color = Ridge.inkSubtle,
                maxLines = 1,
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    style = RidgeType.titleSm.copy(fontSize = 24.sp, lineHeight = 28.sp),
                    color = valueColor,
                )
                if (suffix != null) {
                    Text(
                        text = suffix,
                        style = RidgeType.bodySm,
                        color = Ridge.inkMuted,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun MindCalendarCard(rhythm: MindAnalytics.RhythmSummary) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(Ridge.space4),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = rhythm.monthLabel,
                    style = RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 22.sp),
                    color = Ridge.ink,
                )
                Text(
                    text = rhythm.mantra,
                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                    color = Ridge.inkSubtle,
                )
            }

            // Weekday header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                WEEKDAY_HEADERS.forEach { d ->
                    Text(
                        text = d,
                        style = RidgeType.tab.copy(fontSize = 10.sp),
                        color = Ridge.inkSubtle,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Calendar rows (7 columns per week)
            rhythm.calendarCells.chunked(7).forEach { week ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    week.forEach { cell ->
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (cell.dayOfMonth != null) {
                                val hasMins = cell.minutes > 0
                                val fillAlpha = if (hasMins) {
                                    (0.25f + (cell.minutes / 30f)).coerceIn(0.25f, 0.85f)
                                } else {
                                    0f
                                }
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(if (hasMins) MindAccent.copy(alpha = fillAlpha) else Color.Transparent)
                                        .then(
                                            if (cell.isToday) {
                                                Modifier.border(2.dp, Ridge.ink, CircleShape)
                                            } else {
                                                Modifier
                                            },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = cell.dayOfMonth.toString(),
                                        style = RidgeType.bodySm.copy(
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = when {
                                            hasMins -> Ridge.ink
                                            cell.isFuture -> RidgeShade.cBEDCEB.copy(alpha = 0.30f)
                                            else -> Ridge.inkSubtle
                                        },
                                    )
                                }
                            } else {
                                Spacer(Modifier.size(32.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MindLegendDot(color: Color, label: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, style = RidgeType.tab, color = Ridge.inkSubtle)
    }
}

@Composable
internal fun MindFourteenDayChartCard(chart: MindAnalytics.FourteenDayChart) {
    val maxMin = remember(chart) { (chart.bars.maxOfOrNull { it.minutes } ?: 0).coerceAtLeast(15) }
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(Ridge.space4),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = "Minutes · 14 days",
                    style = RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 22.sp),
                    color = Ridge.ink,
                )
                Text(
                    text = chart.summaryLine,
                    style = RidgeType.bodySm.copy(fontSize = 12.sp),
                    color = Ridge.inkSubtle,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(90.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                chart.bars.forEach { bar ->
                    val barHeightDp = if (bar.minutes > 0) {
                        val frac = (bar.minutes.toFloat() / maxMin.toFloat()).coerceIn(0f, 1f)
                        (8f + frac * 82f).dp
                    } else {
                        3.dp
                    }
                    // RS-11b: stacked. Ridge minutes at the base, imported (Health Connect) on top.
                    val ridgeColor = if (bar.isToday) MindAccentBright else MindAccent
                    val barCd = stringResource(R.string.mind_bar_breakdown_cd, bar.dayIso, bar.minutes, bar.ridgeMinutes, bar.importedMinutes)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .height(barHeightDp)
                            .clip(RoundedCornerShape(3.dp))
                            .semantics { contentDescription = barCd },
                    ) {
                        if (bar.minutes == 0) {
                            Box(Modifier.fillMaxSize().background(RidgeShade.cBEDCEB.copy(alpha = 0.16f)))
                        } else {
                            if (bar.importedMinutes > 0) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .weight(bar.importedMinutes.toFloat())
                                        .background(MindImportedColor),
                                )
                            }
                            if (bar.ridgeMinutes > 0) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .weight(bar.ridgeMinutes.toFloat())
                                        .background(ridgeColor),
                                )
                            }
                        }
                    }
                }
            }

            if (chart.bars.any { it.importedMinutes > 0 }) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    MindLegendDot(MindAccent, "Ridge")
                    MindLegendDot(MindImportedColor, "Imported")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(chart.startDateLabel, style = RidgeType.tab, color = Ridge.inkSubtle)
                Text(chart.endDateLabel, style = RidgeType.tab, color = Ridge.inkSubtle)
            }
        }
    }
}

@Composable
private fun MindDoesItHelpCard(effect: MindAnalytics.MindEffectResult) {
    val shape = RoundedCornerShape(Ridge.radiusLg)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(RidgeShade.c144646_a80, RidgeShade.c102026_aBF),
                ),
            )
            .border(1.dp, MindAccent.copy(alpha = 0.35f), shape)
            .padding(Ridge.space4),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "DOES IT HELP YOU?",
            style = RidgeType.eyebrow,
            color = MindAccentBright,
        )

        when (effect) {
            is MindAnalytics.MindEffectResult.InsufficientData -> {
                Text(
                    text = effect.headline,
                    style = RidgeType.titleSm.copy(fontSize = 19.sp, lineHeight = 24.sp),
                    color = Ridge.ink,
                )
                Text(
                    text = "Ridge will compare days after 10+ mindful minutes with days without, on next-morning resting heart rate, Stress and HRV.",
                    style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                    color = Ridge.inkMuted,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(effect.loggedLabel, style = RidgeType.bodySm.copy(fontSize = 12.sp), color = Ridge.inkMuted)
                        Text(effect.remainingLabel, style = RidgeType.bodySm.copy(fontSize = 12.sp), color = Ridge.inkMuted)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(RidgeShade.cBEDCEB.copy(alpha = 0.12f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(effect.progressFraction.coerceIn(0f, 1f))
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(MindAccent),
                        )
                    }
                }
                Text(
                    text = "In trials, regular practice is linked with lower blood pressure and heart rate. Whether it does that for you is what this checks. ${MindAnalytics.ASSOCIATION_CAVEAT}",
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 17.sp),
                    color = Ridge.inkSubtle,
                )
            }

            is MindAnalytics.MindEffectResult.NoClearPattern -> {
                Text(
                    text = "No clear pattern yet",
                    style = RidgeType.titleSm.copy(fontSize = 19.sp, lineHeight = 24.sp),
                    color = Ridge.ink,
                )
                Text(
                    text = "${effect.loggedDays} mindful days logged, but there aren't enough overlapping next-morning readings with both mindful and non-mindful days to compare yet.",
                    style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                    color = Ridge.inkMuted,
                )
                Text(
                    text = effect.caveat,
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                    color = Ridge.inkSubtle,
                )
            }

            is MindAnalytics.MindEffectResult.Ready -> {
                Text(
                    text = "After 10+ mindful minutes",
                    style = RidgeType.titleSm.copy(fontSize = 19.sp, lineHeight = 24.sp),
                    color = Ridge.ink,
                )
                effect.associations.forEachIndexed { idx, a ->
                    if (idx > 0) HorizontalDivider(color = Ridge.glassStroke)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(a.metricName, style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold), color = Ridge.ink)
                            Text(
                                text = "${a.strengthLabel} link (r = ${String.format(Locale.US, "%+.2f", a.r)}, n = ${a.sampleDays}d)",
                                style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                                color = Ridge.inkMuted,
                            )
                        }
                        val sign = if (a.delta > 0) "+" else ""
                        val formatted = if (a.unit.isNotEmpty()) {
                            "$sign${String.format(Locale.US, "%.1f", a.delta)} ${a.unit}"
                        } else {
                            "$sign${String.format(Locale.US, "%.2f", a.delta)}"
                        }
                        Text(
                            text = formatted,
                            style = RidgeType.listTitle,
                            color = MindAccent,
                        )
                    }
                }
                Text(
                    text = effect.caveat,
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                    color = Ridge.inkSubtle,
                )
            }
        }
    }
}

@Composable
private fun MindRecentSessionsSection(sessions: List<MindSessionRow>) {
    Column(verticalArrangement = Arrangement.spacedBy(Ridge.space2)) {
        Text(
            text = "RECENT",
            style = RidgeType.eyebrow,
            color = Ridge.inkSubtle,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Ridge.space4, vertical = 4.dp),
        ) {
            if (sessions.isEmpty()) {
                Text(
                    text = "No sessions recorded yet. Start a session above or try a breathing exercise.",
                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.Normal),
                    color = Ridge.inkMuted,
                    modifier = Modifier.padding(vertical = 14.dp),
                )
            } else {
                Column {
                    sessions.forEachIndexed { idx, s ->
                        if (idx > 0) HorizontalDivider(color = Ridge.glassStroke)
                        MindRecentSessionRow(session = s)
                    }
                }
            }
        }
    }
}

@Composable
private fun MindRecentSessionRow(session: MindSessionRow) {
    val mins = (session.durationSec / 60.0).roundToInt().coerceAtLeast(1)
    val whenLabel = remember(session.startedAt) { formatSessionWhen(session.startedAt) }
    val sourceBadge = when (session.source) {
        MindSessionRow.SOURCE_HEALTH_CONNECT -> session.protocolId?.takeIf { it.isNotBlank() } ?: "Health Connect"
        MindSessionRow.SOURCE_BREATHE -> "Breathe"
        else -> null
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Ridge.space3),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(MindAccent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = mins.toString(),
                style = RidgeType.bodySm.copy(fontWeight = FontWeight.Bold),
                color = MindAccent,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = MindSessionKind.displayName(session.kind),
                style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                color = Ridge.ink,
            )
            Text(
                text = whenLabel,
                style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                color = Ridge.inkMuted,
            )
        }
        if (sourceBadge != null) {
            Text(
                text = sourceBadge,
                style = RidgeType.tab,
                color = MindAccentBright,
            )
        }
    }
}

@Composable
private fun MindSettingsCard(
    reminderTime: String,
    reminderEnabled: Boolean,
    onToggleReminder: (Boolean) -> Unit,
    showHcWriteback: Boolean,
    hcWritebackEnabled: Boolean,
    hcPermissionPaused: Boolean,
    onToggleHcWriteback: (Boolean) -> Unit,
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Ridge.space4, vertical = 4.dp),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Ridge.space3),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Morning reminder · $reminderTime",
                        style = RidgeType.body.copy(fontWeight = FontWeight.Medium),
                        color = Ridge.ink,
                    )
                    Text(
                        text = "Also offered on Stress when it runs high",
                        style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                        color = Ridge.inkMuted,
                    )
                }
                RidgeToggle(
                    checked = reminderEnabled,
                    onCheckedChange = onToggleReminder,
                    contentDescription = "Morning reminder",
                )
            }

            if (showHcWriteback) {
                HorizontalDivider(color = Ridge.glassStroke)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Ridge.space3),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Write to Health Connect",
                            style = RidgeType.body.copy(fontWeight = FontWeight.Medium),
                            color = Ridge.ink,
                        )
                        Text(
                            text = if (hcPermissionPaused) {
                                "Health Connect paused — local sessions are kept"
                            } else {
                                "Sessions saved as mindfulness records"
                            },
                            style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                            color = if (hcPermissionPaused) Ridge.stateLow else Ridge.inkMuted,
                        )
                    }
                    RidgeToggle(
                        checked = hcWritebackEnabled,
                        onCheckedChange = onToggleHcWriteback,
                        contentDescription = "Write to Health Connect",
                    )
                }
            }
        }
    }
}

private fun formatSessionWhen(epochSec: Long): String {
    val zone = ZoneId.systemDefault()
    val zdt = Instant.ofEpochSecond(epochSec).atZone(zone)
    val today = LocalDate.now(zone)
    val dayPart = when (zdt.toLocalDate()) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> zdt.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH))
    }
    val timePart = zdt.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH))
    return "$dayPart · $timePart"
}
