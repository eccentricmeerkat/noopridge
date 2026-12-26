package com.noop.ui

import androidx.compose.ui.res.stringResource
import androidx.compose.animation.core.EaseInOutSine
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.analytics.BreathPacer
import com.noop.analytics.BreathPhase
import com.noop.analytics.MindAnalytics
import com.noop.data.MindPrefs
import com.noop.data.MindSessionRow
import com.noop.ingest.MindfulnessHealthConnectBridge
import com.noop.ui.ridge.RidgeBackButton
import com.noop.ui.ridge.RidgePageBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * In-app Mindful Session screen (Ridge-S5, `MindSession.dc.html`, `R2-S5-07`).
 *
 * Reuses [BreathPacer.schedule] for the 5-in / 5-out Ridge breath cadence, supports reduced motion
 * ([rememberReduceMotion]) and haptics (strap buzz when bonded + phone haptic feedback fallback),
 * and persists the completed or partial qualifying session idempotently (safe across background-kill
 * and navigation exit).
 */
@Composable
fun MindSessionScreen(
    vm: AppViewModel,
    kind: String = MindSessionRow.KIND_RIDGE_BREATH,
    durationMin: Int = 10,
    onBack: (() -> Unit)? = null,
    onSessionSaved: ((MindSessionRow) -> Unit)? = null,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val reduceMotion = rememberReduceMotion()
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val handleBack: () -> Unit = {
        if (onBack != null) onBack() else backDispatcher?.onBackPressed()
    }

    val live by vm.live.collectAsStateWithLifecycle()
    val liveBpm by vm.bpm.collectAsStateWithLifecycle()
    val existingSessions by vm.repo.mindSessionsAllFlow().collectAsStateWithLifecycle(initialValue = emptyList())

    val sessionKind = remember(kind) { MindSessionKind.fromId(kind) }
    val safeDurationMin = durationMin.coerceIn(MIN_SESSION_MINUTES, MAX_SESSION_MINUTES)
    val totalSec = safeDurationMin * 60

    // Reuse BreathPacer for 6 br/min (5s inhale, 5s exhale) when in Ridge Breath mode.
    val pacerSchedule = remember(totalSec, sessionKind) {
        if (sessionKind == MindSessionKind.RIDGE_BREATH) {
            val cycles = (totalSec / 10).coerceAtLeast(1)
            BreathPacer.schedule(bpm = 6.0, inhaleFraction = 0.5, cycles = cycles)
        } else {
            emptyList()
        }
    }

    var running by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    var elapsedSec by remember { mutableIntStateOf(0) }
    var startedAtEpochSec by remember { mutableLongStateOf(0L) }
    var startHr by remember { mutableStateOf<Int?>(null) }
    var latestHr by remember { mutableStateOf<Int?>(null) }

    // Idempotent session ID — guarantees a session is saved at most once even if both End and
    // DisposableEffect fire (e.g. background kill / navigation exit).
    val sessionId = remember { MindfulnessHealthConnectBridge.newSessionId() }
    var savedRow by remember { mutableStateOf<MindSessionRow?>(null) }

    // Session option toggles
    var startBell by remember { mutableStateOf(MindPrefs.sessionStartBell(context)) }
    var intervalBell by remember { mutableStateOf(MindPrefs.sessionIntervalBell(context)) }
    var endBell by remember { mutableStateOf(MindPrefs.sessionEndBell(context)) }
    var hapticsOn by remember { mutableStateOf(MindPrefs.sessionHaptics(context)) }
    var ambient by remember { mutableIntStateOf(MindPrefs.sessionAmbient(context)) }
    val sound = remember { MindSoundPlayer(context) }
    LaunchedEffect(ambient, running, finished) {
        sound.ambient(if (running && !finished) MindAmbient.entries.getOrNull(ambient - 1) else null)
    }
    DisposableEffect(sound) { onDispose { sound.release() } }

    // Ask the strap to stream heart rate while the session screen is up.
    DisposableEffect(Unit) {
        vm.requestRealtimeHr()
        onDispose { vm.releaseRealtimeHr() }
    }

    // Capture live heart rate when available
    LaunchedEffect(liveBpm, running) {
        if (running && liveBpm != null && liveBpm!! > 0) {
            if (startHr == null) startHr = liveBpm
            latestHr = liveBpm
        }
    }

    fun triggerCue(loops: Int) {
        if (!hapticsOn || loops <= 0) return
        // The lightest tick the phone has; the strap is buzzed only where a bell rings (see ring).
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun ring() {
        sound.bell()
        if (hapticsOn && live.bonded) vm.buzz(loops = 1, gate = HapticPrefs.BREATHING)
    }

    fun persistIfQualifying(forceMinZero: Boolean = false) {
        if (savedRow != null) return
        val activeSec = elapsedSec
        val threshold = if (forceMinZero) 1 else MindAnalytics.MIN_SESSION_SEC
        if (activeSec < threshold) return
        val nowSec = System.currentTimeMillis() / 1000L
        val start = if (startedAtEpochSec > 0L) startedAtEpochSec else (nowSec - activeSec)
        val dayIso = Instant.ofEpochSecond(start)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .format(DateTimeFormatter.ISO_LOCAL_DATE)
        val row = MindSessionRow(
            id = sessionId,
            day = dayIso,
            startedAt = start,
            endedAt = nowSec.coerceAtLeast(start + activeSec),
            durationSec = activeSec,
            kind = sessionKind.id,
            protocolId = if (sessionKind == MindSessionKind.RIDGE_BREATH) "ridge_5_5" else null,
            source = MindSessionRow.SOURCE_IN_APP,
            hcRecordId = null,
            clientRecordId = MindSessionRow.clientRecordIdFor(sessionId),
            createdAt = nowSec,
        )
        savedRow = row
        scope.launch {
            runCatching { vm.repo.upsertMindSession(row) }
            runCatching { MindfulnessHealthConnectBridge.flushWriteback(context, vm.repo) }
            onSessionSaved?.invoke(row)
        }
    }

    // 1-second session clock & breath cue trigger
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        if (startedAtEpochSec == 0L) {
            startedAtEpochSec = System.currentTimeMillis() / 1000L
            if (startBell) ring()
        }
        while (running && elapsedSec < totalSec) {
            delay(1_000L)
            elapsedSec += 1
            val elapsedMs = elapsedSec * 1_000

            // BreathPacer phase transition cue
            if (sessionKind == MindSessionKind.RIDGE_BREATH) {
                val cue = pacerSchedule.firstOrNull { it.offsetMs == elapsedMs }
                if (cue != null && cue.loops > 0) {
                    triggerCue(cue.loops)
                }
            }

            // 2-minute interval bell cue
            if (intervalBell && elapsedSec > 0 && elapsedSec < totalSec && elapsedSec % 120 == 0) {
                ring()
            }

            // Body scan: a bell as the attention moves to the next region.
            if (sessionKind == MindSessionKind.BODY_SCAN && elapsedSec < totalSec &&
                bodyScanRegion(elapsedSec.toFloat() / totalSec) != bodyScanRegion((elapsedSec - 1f) / totalSec)
            ) {
                ring()
            }

            if (elapsedSec >= totalSec) {
                running = false
                finished = true
                if (endBell) ring()
                if (live.bonded) vm.stopHaptics()
                persistIfQualifying(forceMinZero = true)
                return@LaunchedEffect
            }
        }
    }

    // Background-kill / exit safety: persist any qualifying elapsed time once on dispose.
    DisposableEffect(Unit) {
        onDispose {
            if (running && live.bonded) vm.stopHaptics()
            if (!finished) persistIfQualifying(forceMinZero = false)
        }
    }

    val frac = (elapsedSec.toFloat() / totalSec.toFloat()).coerceIn(0f, 1f)
    val remainingSec = (totalSec - elapsedSec).coerceAtLeast(0)
    val remMin = remainingSec / 60
    val remS = remainingSec % 60
    val leftLabel = if (finished) "Done" else String.format("%d:%02d left", remMin, remS)

    // Current breath phase (5s inhale, 5s exhale) for Ridge Breath
    val cyclePosSec = elapsedSec % 10
    val isInhale = cyclePosSec < 5
    val breathTargetScale = when {
        finished || !running -> 0.62f
        sessionKind != MindSessionKind.RIDGE_BREATH -> 0.72f
        reduceMotion -> 0.72f
        // One move per half-breath, so the orb glides instead of stepping once a second.
        isInhale -> 1.00f
        else -> 0.50f
    }
    val ringScale by animateFloatAsState(
        targetValue = breathTargetScale,
        animationSpec = when {
            reduceMotion -> snap()
            running && sessionKind == MindSessionKind.RIDGE_BREATH -> tween(durationMillis = 5_000, easing = EaseInOutSine)
            else -> tween(durationMillis = 950)
        },
        label = "mindBreathScale",
    )

    val ringColor = when {
        !running || finished -> MindAccent
        sessionKind != MindSessionKind.RIDGE_BREATH -> MindAccent
        isInhale -> MindAccent
        else -> Ridge.stateLow
    }

    val phaseLabel = when {
        finished -> "Well done"
        !running && elapsedSec > 0 -> "Paused"
        !running -> "Settle in"
        sessionKind == MindSessionKind.BODY_SCAN -> bodyScanRegion(frac)
        sessionKind == MindSessionKind.UNGUIDED -> "Be present"
        isInhale -> "Breathe in"
        else -> "Breathe out"
    }

    val phaseSubLabel = when {
        finished -> ""
        !running && elapsedSec > 0 -> "Tap resume when you are ready"
        !running -> "Sit comfortably. The bell starts the session."
        latestHr != null && startHr != null -> "Heart rate $latestHr bpm · started at $startHr"
        else -> "Follow the rhythm at your own pace."
    }

    val weeklyTarget = remember { MindPrefs.weeklyTargetDays(context) }
    val postRhythm = remember(existingSessions, savedRow, weeklyTarget) {
        val combined = if (savedRow != null) existingSessions + savedRow!! else existingSessions
        MindAnalytics.computeRhythm(combined, today = LocalDate.now(), weeklyTargetDays = weeklyTarget)
    }
    val hcWritebackEnabled = remember {
        MindfulnessHealthConnectBridge.isLibrarySupported && MindPrefs.hcWritebackEnabled(context)
    }

    MindSessionContent(
        sessionKind = sessionKind,
        safeDurationMin = safeDurationMin,
        leftLabel = leftLabel,
        frac = frac,
        running = running,
        finished = finished,
        elapsedSec = elapsedSec,
        isInhale = isInhale,
        ringScale = ringScale,
        ringColor = ringColor,
        phaseLabel = phaseLabel,
        phaseSubLabel = phaseSubLabel,
        startHr = startHr,
        latestHr = latestHr,
        daysThisWeek = postRhythm.daysThisWeek,
        weeklyTarget = postRhythm.weeklyTargetDays,
        hcWritebackEnabled = hcWritebackEnabled,
        startBell = startBell,
        intervalBell = intervalBell,
        endBell = endBell,
        hapticsOn = hapticsOn,
        ambient = ambient,
        onBack = handleBack,
        onToggleStartBell = {
            startBell = !startBell
            MindPrefs.setSessionStartBell(context, startBell)
        },
        onToggleIntervalBell = {
            intervalBell = !intervalBell
            MindPrefs.setSessionIntervalBell(context, intervalBell)
        },
        onToggleEndBell = {
            endBell = !endBell
            MindPrefs.setSessionEndBell(context, endBell)
        },
        onToggleHaptics = {
            hapticsOn = !hapticsOn
            MindPrefs.setSessionHaptics(context, hapticsOn)
        },
        onToggleNoise = {
            ambient = (ambient + 1) % (MindAmbient.entries.size + 1)   // off, noise, deep meditation, off ...
            MindPrefs.setSessionAmbient(context, ambient)
        },
        onToggleRun = {
            running = !running
            if (!running && live.bonded) vm.stopHaptics()
        },
        onEnd = {
            running = false
            if (live.bonded) vm.stopHaptics()
            finished = true
            persistIfQualifying(forceMinZero = true)
        },
    )
}

@Composable
internal fun MindSessionContent(
    sessionKind: MindSessionKind,
    safeDurationMin: Int,
    leftLabel: String,
    frac: Float,
    running: Boolean,
    finished: Boolean,
    elapsedSec: Int,
    isInhale: Boolean,
    ringScale: Float,
    ringColor: Color,
    phaseLabel: String,
    phaseSubLabel: String,
    startHr: Int? = null,
    latestHr: Int? = null,
    daysThisWeek: Int = 3,
    weeklyTarget: Int = 4,
    hcWritebackEnabled: Boolean = false,
    startBell: Boolean = true,
    intervalBell: Boolean = false,
    endBell: Boolean = true,
    hapticsOn: Boolean = true,
    ambient: Int = 0,
    onBack: () -> Unit = {},
    onToggleStartBell: () -> Unit = {},
    onToggleIntervalBell: () -> Unit = {},
    onToggleEndBell: () -> Unit = {},
    onToggleHaptics: () -> Unit = {},
    onToggleNoise: () -> Unit = {},
    onToggleRun: () -> Unit = {},
    onEnd: () -> Unit = {},
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // Full-bleed mountain backdrop that gently brightens as the session progresses
        Image(
            painter = painterResource(R.drawable.ridge_mind_hero),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(RidgeShade.c08121E.copy(alpha = (0.42f * (1f - frac)).coerceIn(0.05f, 0.42f))),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(RidgeShade.c08121A_a99, Color.Transparent),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, RidgeShade.c08121A_aB3),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .pageStatusBarPadding()
                .padding(horizontal = Ridge.space4, vertical = Ridge.space4)
                .padding(bottom = 12.dp + BottomBarStyleStore.barHeightForContent()),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Ridge.space2),
            ) {
                RidgeBackButton(description = "Back to Mindfulness", onClick = onBack)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(sessionKind.label, style = RidgeType.numeralMd, color = Ridge.ink)
                    Text(
                        text = "$safeDurationMin min",
                        style = RidgeType.bodySm,
                        color = Ridge.ink.copy(alpha = 0.78f),
                    )
                }
                Text(
                    text = leftLabel,
                    style = RidgeType.listTitle,
                    color = MindAccent,
                )
            }

            // Center breathing guide ring & phase cue
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                val ringDesc = when {
                    !running -> "Breathing guide, ready"
                    isInhale -> "Breathing guide, breathe in as the ring grows"
                    else -> "Breathing guide, breathe out as the ring shrinks"
                }
                Box(
                    modifier = Modifier
                        .size(176.dp)
                        .semantics { contentDescription = ringDesc },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
                        val stroke = Stroke(width = 1.5.dp.toPx(), pathEffect = dash)
                        drawCircle(color = Ridge.ink.copy(alpha = 0.50f), radius = size.minDimension / 2f, style = stroke)
                        drawCircle(color = Ridge.ink.copy(alpha = 0.22f), radius = size.minDimension / 2f - 22.dp.toPx(), style = stroke)
                        drawCircle(color = Ridge.ink.copy(alpha = 0.22f), radius = size.minDimension / 2f - 44.dp.toPx(), style = stroke)
                    }
                    Box(
                        modifier = Modifier
                            .size(176.dp)
                            .graphicsLayer {
                                scaleX = ringScale
                                scaleY = ringScale
                            }
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        ringColor.copy(alpha = 0.16f),
                                        ringColor.copy(alpha = 0.30f),
                                    ),
                                ),
                            )
                            .border(3.dp, ringColor, CircleShape),
                    )
                }

                Spacer(Modifier.height(36.dp))

                Text(
                    text = phaseLabel,
                    style = RidgeType.titleXl,
                    color = if (running && !finished) {
                        if (isInhale || sessionKind != MindSessionKind.RIDGE_BREATH) MindAccentBright else RidgeShade.cF7B37F
                    } else {
                        Ridge.ink
                    },
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (phaseSubLabel.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = phaseSubLabel,
                        style = RidgeType.body.copy(fontWeight = FontWeight.Medium),
                        color = Ridge.ink.copy(alpha = 0.90f),
                    )
                }
            }

            // Bottom area: either Completion summary card or Progress + Options + Controls
            if (finished) {
                MindSessionSummaryCard(
                    elapsedSec = elapsedSec,
                    startHr = startHr,
                    endHr = latestHr,
                    breaths = if (sessionKind == MindSessionKind.RIDGE_BREATH) elapsedSec / 10 else null,
                    daysThisWeek = daysThisWeek,
                    weeklyTarget = weeklyTarget,
                    hcWritebackEnabled = hcWritebackEnabled,
                    onDone = onBack,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
                    MindSessionProgressBar(
                        progress = frac,
                        durationMin = safeDurationMin,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MindOptionTile("Start bell", startBell, Modifier.weight(1f), onToggle = onToggleStartBell)
                        MindOptionTile("Every 2 min", intervalBell, Modifier.weight(1f), onToggle = onToggleIntervalBell)
                        MindOptionTile("End bell", endBell, Modifier.weight(1f), onToggle = onToggleEndBell)
                        MindOptionTile("Haptics", hapticsOn, Modifier.weight(1f), onToggle = onToggleHaptics)
                        MindOptionTile(
                            stringResource(when (ambient) { 1 -> R.string.mind_white_noise; 2 -> R.string.mind_deep_tone; else -> R.string.mind_sound_off }),
                            ambient != 0, Modifier.weight(1f), onToggle = onToggleNoise,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Ridge.space2),
                    ) {
                        val runLabel = when {
                            running -> "PAUSE"
                            elapsedSec > 0 -> "RESUME"
                            else -> "BEGIN"
                        }
                        val btnShape = RoundedCornerShape(Ridge.radiusPill)
                        Box(
                            modifier = Modifier
                                .weight(1.6f)
                                .height(48.dp)
                                .clip(btnShape)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(RidgeShade.c7BF3D3, MindAccentDeep),
                                    ),
                                )
                                .clickable(role = Role.Button, onClick = onToggleRun),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(runLabel, style = RidgeType.button, color = MindInkOnAccent)
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(btnShape)
                                .background(RidgeShade.c0A1620_a99)
                                .border(1.5.dp, Ridge.inkMuted, btnShape)
                                .clickable(role = Role.Button, onClick = onEnd),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("END", style = RidgeType.button, color = Ridge.ink)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MindSessionProgressBar(
    progress: Float,
    durationMin: Int,
) {
    val marks = remember(durationMin) {
        val step = if (durationMin <= 10) 2 else if (durationMin <= 20) 5 else 10
        val out = mutableListOf(0)
        var m = step
        while (m < durationMin) {
            out.add(m)
            m += step
        }
        out.add(durationMin)
        out
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp),
        ) {
            val cy = size.height / 2f
            val trackH = 6.dp.toPx()
            val radius = trackH / 2f
            drawRoundRect(
                color = Ridge.ink.copy(alpha = 0.22f),
                topLeft = Offset(0f, cy - radius),
                size = androidx.compose.ui.geometry.Size(size.width, trackH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
            )
            val fillW = size.width * progress.coerceIn(0f, 1f)
            if (fillW > 0f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(listOf(MindAccentDeep, RidgeShade.c7BF3D3)),
                    topLeft = Offset(0f, cy - radius),
                    size = androidx.compose.ui.geometry.Size(fillW, trackH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
                )
            }
            // Tick marks
            marks.forEach { m ->
                if (m == 0 || m == durationMin) return@forEach
                val p = m.toFloat() / durationMin.toFloat()
                val x = size.width * p
                val past = progress >= p - 0.001f
                drawLine(
                    color = if (past) MindAccentBright else Ridge.ink.copy(alpha = 0.55f),
                    start = Offset(x, 3.dp.toPx()),
                    end = Offset(x, 15.dp.toPx()),
                    strokeWidth = 2.dp.toPx(),
                )
            }
            if (progress > 0f) {
                drawCircle(color = MindAccent.copy(alpha = 0.40f), radius = 10.dp.toPx(), center = Offset(fillW, cy))
                drawCircle(color = Ridge.ink, radius = 6.dp.toPx(), center = Offset(fillW, cy))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            marks.forEach { m ->
                val past = progress >= (m.toFloat() / durationMin.toFloat()) - 0.001f
                Text(
                    text = "$m:00",
                    style = RidgeType.tab.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                    color = if (past) MindAccentBright else Ridge.ink.copy(alpha = 0.70f),
                )
            }
        }
    }
}

@Composable
private fun MindOptionTile(
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (enabled) RidgeShade.c124646_a73 else RidgeShade.c0A1620_a80)
            .border(
                1.dp,
                if (enabled) MindAccent.copy(alpha = 0.70f) else RidgeShade.cBEDCEB.copy(alpha = 0.20f),
                shape,
            )
            .clickable(role = Role.Switch, onClick = onToggle)
            .semantics { selected = enabled }
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = RidgeType.bodySm.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
            color = Ridge.ink,
            maxLines = 1,
        )
        Text(
            text = if (enabled) "On" else "Off",
            style = RidgeType.tab.copy(fontSize = 10.sp),
            color = Ridge.ink.copy(alpha = 0.80f),
        )
    }
}

@Composable
private fun MindSessionSummaryCard(
    elapsedSec: Int,
    startHr: Int?,
    endHr: Int?,
    breaths: Int?,
    daysThisWeek: Int,
    weeklyTarget: Int,
    hcWritebackEnabled: Boolean,
    onDone: () -> Unit,
) {
    val mins = (elapsedSec / 60.0).roundToInt().coerceAtLeast(1)
    val shape = RoundedCornerShape(Ridge.radiusLg)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(RidgeShade.c0A1620_aD1)
            .border(1.dp, MindAccent.copy(alpha = 0.45f), shape)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("SESSION SAVED", style = RidgeType.eyebrow, color = MindAccentBright)
        Text(
            text = "$mins ${if (mins == 1) "minute" else "minutes"} on the ridge",
            style = RidgeType.titleSm,
            color = Ridge.ink,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Ridge.space2),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val hrText = if (startHr != null && endHr != null) "$startHr → $endHr" else "—"
                Text(hrText, style = RidgeType.titleSm.copy(fontSize = 20.sp), color = Ridge.dataHeart)
                Text("Heart rate", style = RidgeType.tab, color = Ridge.inkMuted)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(breaths?.toString() ?: "—", style = RidgeType.titleSm.copy(fontSize = 20.sp), color = MindAccent)
                Text("Breaths", style = RidgeType.tab, color = Ridge.inkMuted)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("$daysThisWeek of $weeklyTarget", style = RidgeType.titleSm.copy(fontSize = 20.sp), color = Ridge.ink)
                Text("Days this week", style = RidgeType.tab, color = Ridge.inkMuted)
            }
        }
        if (hcWritebackEnabled) {
            Text(
                text = "Queued for Health Connect as a mindfulness session.",
                style = RidgeType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                color = Ridge.inkSubtle,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(Ridge.radiusPill))
                .background(MindAccent)
                .clickable(role = Role.Button, onClick = onDone),
            contentAlignment = Alignment.Center,
        ) {
            Text("DONE", style = RidgeType.button, color = MindInkOnAccent)
        }
    }
}

private const val MIN_SESSION_MINUTES = 3
private const val MAX_SESSION_MINUTES = 60

private fun bodyScanRegion(progress: Float): String = when {
    progress < 0.20f -> "Feet & legs"
    progress < 0.40f -> "Hips & belly"
    progress < 0.60f -> "Chest & back"
    progress < 0.80f -> "Shoulders & hands"
    else -> "Face & crown"
}
