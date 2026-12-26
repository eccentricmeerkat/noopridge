package com.noop.ui

import com.noop.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.ButtonDefaults
import com.noop.ui.haptic.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.analytics.HrZones
import com.noop.analytics.NapCandidate
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.noop.analytics.ClockFormat

/**
 * Automations — turn the strap's physical inputs (double-tap, wrist on/off) and live
 * biometrics into on-device actions and haptic coaching. HR-zone coaching, the smart alarm
 * and the illness watch are real + persisted (ViewModel-backed).
 */
@Composable
fun AutomationsScreen(
    viewModel: AppViewModel,
    onOpenAlarms: () -> Unit = {},
) {
    val openGroup = androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    // The S12 board (`Automations.dc.html`) opens Haptics first, one section open at a time.
    val hapticsTitle = uiString(R.string.haptics_section_title)
    androidx.compose.runtime.LaunchedEffect(Unit) { if (openGroup.value == null) openGroup.value = hapticsTitle }
    androidx.compose.runtime.CompositionLocalProvider(LocalAutomationsOpen provides openGroup) {
    val napDetection by viewModel.napDetectionEnabled.collectAsStateWithLifecycle()
    val live by viewModel.live.collectAsStateWithLifecycle()
    var doubleTapTested by remember { mutableStateOf(false) }

    // Double-tap action (parity since 4.2.8) — real + persisted via the ViewModel (NoopPrefs). The
    // dispatch runs in the ViewModel on a fresh strap DOUBLE_TAP event; this card just edits the choice.
    val doubleTapAction by viewModel.doubleTapAction.collectAsStateWithLifecycle()

    // (#766) The strap firmware wake-alarm state used to be read here; it moved to SmartAlarmScreen with
    // the rest of the alarm UI.
    // Illness watch is real + persisted (opt-OUT — the watch has always run on Android).
    val illnessWatch by viewModel.illnessWatchEnabled.collectAsStateWithLifecycle()
    // Battery alerts are real + persisted (opt-OUT, default ON; #368, thanks @ujix).
    val batteryAlerts by viewModel.batteryAlertsEnabled.collectAsStateWithLifecycle()
    val predictiveBatteryAlerts by viewModel.predictiveBatteryAlertsEnabled.collectAsStateWithLifecycle()
    val ctx = LocalContext.current

    // HR-zone coaching is real + persisted (zone-based, mirrors macOS): the ViewModel owns the toggle +
    // recovery option and buzzes the strap on entering the top zone (and Zone 1 if recovery is on).
    val profile = remember { ProfileStore.from(ctx.applicationContext) }
    val zoneCoaching by viewModel.zoneCoaching.collectAsStateWithLifecycle()
    val zoneCoachRecovery by viewModel.zoneCoachRecovery.collectAsStateWithLifecycle()
    // The Zone 5 entry threshold (≥ 90% of HR-max), from the same HrZones model used everywhere.
    val zone5Bpm = remember(profile.hrMax) {
        profile.hrZoneSet.zones.firstOrNull { it.number == 5 }?.lower?.roundToInt() ?: 0
    }

    // Inactivity reminder (#419) — real + persisted via InactivityPrefs (opt-in, default OFF). Seeded
    // once, written through on change (SharedPreferences isn't reactive). The buzz itself fires from the
    // BLE offload path (WhoopBleClient.maybeBuzzInactivity → the shipped SedentaryDetector engine); this
    // screen only edits the prefs the engine reads.
    var inactivityEnabled by remember { mutableStateOf(InactivityPrefs.enabled(ctx)) }
    var inactivityThreshold by remember { mutableStateOf(InactivityPrefs.thresholdMinutes(ctx)) }
    var inactivityReNudge by remember { mutableStateOf(InactivityPrefs.reNudgeMinutes(ctx)) }
    var inactivityBuzzLoops by remember { mutableStateOf(InactivityPrefs.buzzLoops(ctx)) }
    var inactivityActiveHours by remember { mutableStateOf(InactivityPrefs.activeHoursEnabled(ctx)) }
    var inactivityActiveStart by remember { mutableStateOf(InactivityPrefs.activeStartMinutes(ctx)) }
    var inactivityActiveEnd by remember { mutableStateOf(InactivityPrefs.activeEndMinutes(ctx)) }
    // #haptics (#1115): per-event toggles for NOOP's IN-SESSION strap buzzes. Default ON (opt-out) — these
    // are feedback to a feature you started, so a fresh install buzzes as before and a user turns off any
    // cue they find noisy. Ambient cues (inactivity / calls / notifications) keep their own opt-in sections;
    // double-tap is gated by its action picker, not here. SharedPreferences isn't reactive → read into state.
    var breathingHaptic by remember { mutableStateOf(HapticPrefs.enabled(ctx, HapticPrefs.BREATHING)) }
    var intervalsHaptic by remember { mutableStateOf(HapticPrefs.enabled(ctx, HapticPrefs.INTERVALS)) }
    var liveSessionHaptic by remember { mutableStateOf(HapticPrefs.enabled(ctx, HapticPrefs.LIVE_SESSION)) }
    var workoutHaptic by remember { mutableStateOf(HapticPrefs.enabled(ctx, HapticPrefs.WORKOUT)) }

    // PERF (#707): lazy scaffold — each settings section is an unconditional top-level child, so each
    // becomes one `item { }` in the same order. No standalone Spacers (the eager `spacedBy(20.dp)` is
    // reproduced by the LazyColumn), so spacing is byte-identical; only on-screen sections compose + get
    // accessibility-walked on scroll.
    // RS-2b: every automation section, drawn inside the Automations group box (rows, not cards of their own) on Ridge.
    val automationSections: @Composable () -> Unit = {
        // #haptics (#1115): per-event in-session haptic toggles, default ON (opt-out) — turn off any cue you
        // find noisy; the feature keeps working, just without that wrist buzz.
        run {
        SettingsSection(
            icon = Icons.Filled.Vibration,
            title = uiString(R.string.haptics_section_title),
            blurb = "Choose which in-session cues buzz your wrist during a breathing session, timer, or workout.",
            active = breathingHaptic || intervalsHaptic || liveSessionHaptic || workoutHaptic,
        ) {
            ToggleRow(
                label = uiString(R.string.haptics_breathing_label),
                help = "Buzz each inhale and exhale during a breathing or resonance session.",
                checked = breathingHaptic,
                onChange = { breathingHaptic = it; HapticPrefs.setEnabled(ctx, HapticPrefs.BREATHING, it) },
            )
            RowDivider()
            ToggleRow(
                label = uiString(R.string.haptics_intervals_label),
                help = "Buzz on each interval change.",
                checked = intervalsHaptic,
                onChange = { intervalsHaptic = it; HapticPrefs.setEnabled(ctx, HapticPrefs.INTERVALS, it) },
            )
            RowDivider()
            ToggleRow(
                label = uiString(R.string.haptics_live_session_label),
                help = "Coaching buzzes during a live workout session.",
                checked = liveSessionHaptic,
                onChange = { liveSessionHaptic = it; HapticPrefs.setEnabled(ctx, HapticPrefs.LIVE_SESSION, it) },
            )
            RowDivider()
            ToggleRow(
                label = uiString(R.string.haptics_workout_label),
                help = "A buzz confirms a workout starting and saving.",
                checked = workoutHaptic,
                onChange = { workoutHaptic = it; HapticPrefs.setEnabled(ctx, HapticPrefs.WORKOUT, it) },
            )
        }
        }
        // Double-tap (parity since 4.2.8): a real, persisted action picker bound to the ViewModel, with a
        // Test action button. Mirrors AutomationsView.swift's Picker (Apple-applicable subset only; no
        // lockScreen / runShortcut on Android).
        run {
        SettingsSection(
            icon = Icons.Filled.TouchApp,
            title = uiString(R.string.l10n_automations_screen_double_tap_8d2f1646),
            blurb = "Double-tap the strap to trigger an action on this device. (The strap exposes a single double-tap gesture.)",
            active = doubleTapAction != DoubleTapAction.NONE,
        ) {
            if (ridgeShell) {
                AutomationsRidgeDoubleTapBody(
                    selected = doubleTapAction,
                    tested = doubleTapTested,
                    onSelect = {
                        doubleTapTested = false
                        viewModel.setDoubleTapAction(it)
                    },
                    onTest = {
                        doubleTapTested = true
                        viewModel.testDoubleTapAction()
                    },
                )
            } else {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(uiString(R.string.l10n_automations_screen_when_i_double_tap_a1f1e04d), style = NoopType.body, color = Palette.textPrimary)
                    Spacer(Modifier.weight(1f))
                    DoubleTapActionPicker(
                        selected = doubleTapAction,
                        onSelect = { viewModel.setDoubleTapAction(it) },
                    )
                }
                RowDivider()
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { viewModel.testDoubleTapAction() },
                        enabled = doubleTapAction != DoubleTapAction.NONE,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.accent),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(uiString(R.string.l10n_automations_screen_test_action_266df314), style = NoopType.body)
                    }
                    Spacer(Modifier.weight(1f))
                    StatePill(
                        if (live.bonded) "Strap bonded" else "Not connected",
                        tone = if (live.bonded) StrandTone.Positive else StrandTone.Warning,
                    )
                }
            }
        }
        }

        // Haptic coaching.
        run {
        SettingsSection(
            icon = Icons.Filled.Bolt,
            title = uiString(R.string.l10n_automations_screen_haptic_coaching_e2fab286),
            blurb = "Train by feel. The strap buzzes so you don't have to watch a screen.",
            active = zoneCoaching,
        ) {
            ToggleRow(
                label = uiString(R.string.l10n_automations_screen_hr_zone_coaching_9306e6e1),
                help = "A triple-buzz when you climb into your top zone (Zone 5, ≥ $zone5Bpm bpm), a cue to ease off. Max HR comes from Settings.",
                checked = zoneCoaching,
                onChange = { viewModel.setZoneCoaching(it) },
            )
            if (zoneCoaching) {
                RowDivider()
                ToggleRow(
                    label = uiString(R.string.l10n_automations_screen_recovery_buzz_1abc9a51),
                    help = "Also buzz once when your heart rate drops back to Zone 1, a cue that you've recovered.",
                    checked = zoneCoachRecovery,
                    onChange = { viewModel.setZoneCoachRecovery(it) },
                )
            }
        }
        }

        // #766: the strap's silent wake-alarm card used to sit here, which let users conflate it with the
        // Wake Window + Wind-Down reminder over on the Alarms screen. It's moved to SmartAlarmScreen so
        // every wake/alarm control lives in one place. Automations is just inputs-to-actions now.

        // Inactivity reminder (#419) — real + persisted via InactivityPrefs; opt-in, default OFF.
        run {
        SettingsSection(
            icon = Icons.Filled.Timer,
            title = uiString(R.string.l10n_automations_screen_inactivity_reminder_ca49b1ba),
            blurb = "A gentle wrist buzz when you've been sitting too long, a nudge to get up and move. Inferred from the strap's motion on each history sync, so it lags real time by a sync or two.",
            active = inactivityEnabled,
        ) {
            ToggleRow(
                label = uiString(R.string.l10n_automations_screen_enable_inactivity_reminder_468c3017),
                help = "Buzzes after you've been sitting past your threshold.",
                checked = inactivityEnabled,
                onChange = {
                    inactivityEnabled = it
                    InactivityPrefs.setBool(ctx, InactivityPrefs.ENABLED, it)
                },
            )
            if (inactivityEnabled) {
                if (ridgeShell) {
                    AutomationsRidgeStepperRow(
                        label = uiString(R.string.l10n_automations_screen_sitting_for_e464c472),
                        valueText = "$inactivityThreshold min",
                        canDecrease = inactivityThreshold > 15,
                        canIncrease = inactivityThreshold < 120,
                        onDecrease = {
                            inactivityThreshold = (inactivityThreshold - 5).coerceAtLeast(15)
                            InactivityPrefs.setInt(ctx, InactivityPrefs.THRESHOLD_MIN, inactivityThreshold)
                        },
                        onIncrease = {
                            inactivityThreshold = (inactivityThreshold + 5).coerceAtMost(120)
                            InactivityPrefs.setInt(ctx, InactivityPrefs.THRESHOLD_MIN, inactivityThreshold)
                        },
                    )
                    AutomationsRidgeStepperRow(
                        label = uiString(R.string.l10n_automations_screen_re_nudge_every_646023cd),
                        valueText = "$inactivityReNudge min",
                        canDecrease = inactivityReNudge > 15,
                        canIncrease = inactivityReNudge < 120,
                        onDecrease = {
                            inactivityReNudge = (inactivityReNudge - 15).coerceAtLeast(15)
                            InactivityPrefs.setInt(ctx, InactivityPrefs.RENUDGE_MIN, inactivityReNudge)
                        },
                        onIncrease = {
                            inactivityReNudge = (inactivityReNudge + 15).coerceAtMost(120)
                            InactivityPrefs.setInt(ctx, InactivityPrefs.RENUDGE_MIN, inactivityReNudge)
                        },
                    )
                    AutomationsRidgeStepperRow(
                        label = uiString(R.string.l10n_automations_screen_buzz_strength_e895f99e),
                        valueText = "$inactivityBuzzLoops×",
                        canDecrease = inactivityBuzzLoops > 1,
                        canIncrease = inactivityBuzzLoops < 4,
                        onDecrease = {
                            inactivityBuzzLoops = (inactivityBuzzLoops - 1).coerceAtLeast(1)
                            InactivityPrefs.setInt(ctx, InactivityPrefs.BUZZ_LOOPS, inactivityBuzzLoops)
                        },
                        onIncrease = {
                            inactivityBuzzLoops = (inactivityBuzzLoops + 1).coerceAtMost(4)
                            InactivityPrefs.setInt(ctx, InactivityPrefs.BUZZ_LOOPS, inactivityBuzzLoops)
                        },
                    )
                } else {
                    RowDivider()
                    StepperRow(
                        label = uiString(R.string.l10n_automations_screen_sitting_for_e464c472),
                        help = "Minutes seated before the first nudge.",
                        value = inactivityThreshold, suffix = "min", range = 15..120, step = 15,
                        onChange = {
                            inactivityThreshold = it
                            InactivityPrefs.setInt(ctx, InactivityPrefs.THRESHOLD_MIN, it)
                        },
                    )
                    RowDivider()
                    StepperRow(
                        label = uiString(R.string.l10n_automations_screen_re_nudge_every_646023cd),
                        help = "If you're still seated, buzz again this often.",
                        value = inactivityReNudge, suffix = "min", range = 15..120, step = 15,
                        onChange = {
                            inactivityReNudge = it
                            InactivityPrefs.setInt(ctx, InactivityPrefs.RENUDGE_MIN, it)
                        },
                    )
                    RowDivider()
                    StepperRow(
                        label = uiString(R.string.l10n_automations_screen_buzz_strength_e895f99e),
                        help = "How strong the buzz is.",
                        value = inactivityBuzzLoops, suffix = "×", range = 1..4, step = 1,
                        onChange = {
                            inactivityBuzzLoops = it
                            InactivityPrefs.setInt(ctx, InactivityPrefs.BUZZ_LOOPS, it)
                        },
                    )
                }
                RowDivider()
                ToggleRow(
                    label = uiString(R.string.l10n_automations_screen_only_during_active_hours_29c53fc9),
                    help = "Only nudge during your active hours.",
                    checked = inactivityActiveHours,
                    onChange = {
                        inactivityActiveHours = it
                        InactivityPrefs.setBool(ctx, InactivityPrefs.ACTIVE_HOURS_ENABLED, it)
                    },
                )
                if (inactivityActiveHours) {
                    RowDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (ridgeShell) stringResource(R.string.rs12p1_auto_active_hours)
                            else uiString(R.string.l10n_automations_screen_from_3f66052a),
                            style = if (ridgeShell) TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium) else NoopType.body,
                            color = if (ridgeShell) Ridge.ink else Palette.textPrimary,
                        )
                        Spacer(Modifier.weight(1f))
                        TimeChip(
                            minutes = inactivityActiveStart,
                            accessibilityLabel = "Active hours start",
                            onPicked = {
                                inactivityActiveStart = it
                                InactivityPrefs.setInt(ctx, InactivityPrefs.ACTIVE_START_MIN, it)
                            },
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("–", style = NoopType.body, color = if (ridgeShell) Ridge.inkMuted else Palette.textSecondary)
                        Spacer(Modifier.width(8.dp))
                        TimeChip(
                            minutes = inactivityActiveEnd,
                            accessibilityLabel = "Active hours end",
                            onPicked = {
                                inactivityActiveEnd = it
                                InactivityPrefs.setInt(ctx, InactivityPrefs.ACTIVE_END_MIN, it)
                            },
                        )
                    }
                }
            }
        }
        }

        // On-device short-nap detection (PR #569 reimpl) — opt-in, default OFF. Detected on the offload
        // hook; a confident nap is offered as a review card you accept (it becomes a nap session) or
        // dismiss. NEVER auto-written.

        // Illness early-warning (real + persisted; opt-OUT — the watch has always run on Android).
        run {
        SettingsSection(
            icon = Icons.Filled.MonitorHeart,
            title = uiString(R.string.l10n_automations_screen_illness_early_warning_453ab477),
            blurb = "Watches your resting HR, HRV, skin temperature and respiration against your own 28-day baseline. On-device and approximate: informational only, not a diagnosis.",
            active = illnessWatch,
        ) {
            ToggleRow(
                label = uiString(R.string.l10n_automations_screen_watch_for_early_illness_signs_4c22e127),
                help = "Needs at least 14 days of history. When two or more signals drift together you get an Illness heads-up card on Today and a notification, at most once a day.",
                checked = illnessWatch,
                onChange = { viewModel.setIllnessWatchEnabled(it) },
            )
        }
        }

        // Battery alerts (real + persisted; opt-OUT, default ON — #368, thanks @ujix).
        run {
        SettingsSection(
            icon = Icons.Filled.BatteryStd,
            title = uiString(R.string.l10n_automations_screen_battery_alerts_f3679d60),
            blurb = "A heads-up when the strap battery gets low so you can recharge before bed, and a note when it's finished charging.",
            active = batteryAlerts,
        ) {
            ToggleRow(
                label = uiString(R.string.l10n_automations_screen_notify_on_low_and_full_battery_d1903bb8),
                help = "Sends a notification when the strap drops to 15% or reaches a full charge, at most once per charge cycle.",
                checked = batteryAlerts,
                onChange = { viewModel.setBatteryAlertsEnabled(it) },
            )
            if (batteryAlerts) {
                ToggleRow(
                    label = uiString(R.string.l10n_automations_screen_predictive_runtime_warning_4d85f5a6),
                    help = "An early \"recharge tonight\" heads-up when the strap has about a day of estimated runtime left, at most once per discharge cycle. Turn off to keep only the 15% warning.",
                    checked = predictiveBatteryAlerts,
                    onChange = { viewModel.setPredictiveBatteryAlertsEnabled(it) },
                )
            }
        }
        }
        // Nap detection last, as the board orders it.
        NapDetectionSection(viewModel)
    }
    LazyScreenScaffold(
        title = uiString(R.string.l10n_automations_screen_automations_82542d6d),
        subtitle = if (ridgeShell) stringResource(R.string.rs12p1_auto_subtitle) else "Make the strap do things: tap to act, walk away to lock, train by feel.",
    ) {
        if (ridgeShell) {
            // RS-12p1 (`Automations.dc.html`): 7 top-level GlassCard accordions (Haptics open first, one open at a time)
            // followed by the Alarms link card at the bottom.
            item(key = "automations_cards") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    automationSections()
                }
            }
            item(key = "alarms_link") {
                AutomationsRidgeAlarmsLinkCard(onClick = onOpenAlarms)
            }
        } else {
            item { Column(verticalArrangement = Arrangement.spacedBy(20.dp)) { automationSections() } }
        }
    }
    }
}

/**
 * RS-2b: a group on Automations & Alarms. One glass box: the title, what is on and a chevron, and, when open, the group's
 * sections inside the same box as rows below a divider, so a section reads as part of the group and not as its equal.
 */
@Composable
internal fun AutomationsGroupBox(
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    val rotation by androidx.compose.animation.core.animateFloatAsState(if (expanded) 180f else 0f)
    com.noop.ui.ridge.GlassCard(Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(Ridge.radiusLg)).clickable(onClick = onToggle)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = RidgeType.titleSm, color = Ridge.ink)
                    Text(summary, style = RidgeType.bodySm, color = Ridge.inkMuted)
                }
                Icon(
                    com.noop.ui.ridge.RidgeIcons.chevronDown, contentDescription = null, tint = Ridge.inkMuted,
                    modifier = Modifier.size(20.dp).rotate(rotation),
                )
            }
            if (expanded) {
                // Inside the box: one glass layer only (LocalNestedGlass), and each section is a flat row (LocalAutomationsNested).
                androidx.compose.runtime.CompositionLocalProvider(
                    com.noop.ui.ridge.LocalNestedGlass provides true,
                    LocalAutomationsNested provides true,
                ) {
                    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) { content() }
                }
            }
        }
    }
}

/** RS-2b: true inside an [AutomationsGroupBox]; a section there draws as a row with a divider above, not as its own card. */
internal val LocalAutomationsNested = androidx.compose.runtime.staticCompositionLocalOf { false }

// MARK: - On-device nap detection (PR #569 reimpl under NoopApp)

/**
 * The nap-detection automation: a toggle plus the REVIEW queue. Detection runs on the offload hook
 * (WhoopBleClient.maybeDetectNaps → the pure NapDetector); a confident NAP is queued in NapStore and shown
 * here as a card the user ACCEPTS (→ a manual nap session, the #508 path) or DISMISSES. The engine never
 * auto-writes a session, and an INCONCLUSIVE window queues nothing — honest by construction.
 */
@Composable
private fun NapDetectionSection(viewModel: AppViewModel) {
    val scope = rememberCoroutineScope()
    val enabled by viewModel.napDetectionEnabled.collectAsStateWithLifecycle()
    // The queue isn't a reactive flow (it's written from the BLE layer); re-read it on each toggle/action.
    var pending by remember { mutableStateOf(viewModel.pendingNaps()) }

    SettingsSection(
        icon = Icons.Filled.Bedtime,
        title = uiString(R.string.l10n_automations_screen_nap_detection_ca2dedf5),
        blurb = "Spots a likely daytime nap from the strap's motion and heart rate on each history sync, " +
            "then asks you to confirm it. Inferred and approximate: NOOP never adds a nap to your sleep " +
            "without your OK.",
        active = enabled,
    ) {
        ToggleRow(
            label = uiString(R.string.l10n_automations_screen_detect_short_naps_bbfd136d),
            help = "When a sync shows a quiet, settled stretch in the day, NOOP offers it here for you to keep or skip.",
            checked = enabled,
            onChange = {
                viewModel.setNapDetectionEnabled(it)
                if (it) pending = viewModel.pendingNaps()
            },
        )
        if (enabled) {
            RowDivider()
            if (ridgeShell) {
                Text(
                    stringResource(R.string.rs12p1_auto_review_naps).uppercase(),
                    style = RidgeType.eyebrow,
                    color = Ridge.inkSubtle,
                    modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                )
            }
            if (pending.isEmpty()) {
                Text(
                    uiString(R.string.l10n_automations_screen_no_naps_to_review_detected_naps_2e82e9fc),
                    style = if (ridgeShell) TextStyle(fontSize = 13.sp, lineHeight = 19.sp) else NoopType.footnote,
                    color = if (ridgeShell) Ridge.inkMuted else Palette.textTertiary,
                    modifier = if (ridgeShell) Modifier.padding(vertical = 8.dp) else Modifier,
                )
            } else {
                pending.forEach { nap ->
                    if (!ridgeShell) RowDivider()
                    NapReviewRow(
                        nap = nap,
                        onAccept = { scope.launch { pending = viewModel.acceptDetectedNap(nap) } },
                        onDismiss = { pending = viewModel.dismissDetectedNap(nap) },
                    )
                }
            }
        }
    }
}

/** One pending nap candidate: an honest "HH:mm–HH:mm · ~N min" line (+ mean HR when known) with Keep /
 *  Skip controls. Keep persists it as a nap session; Skip forgets it (and won't re-queue the window). */
@Composable
private fun NapReviewRow(nap: NapCandidate, onAccept: () -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    if (ridgeShell) {
        AutomationsRidgeNapReviewRow(
            label = napWindowLabel(nap, ctx),
            onAccept = onAccept,
            onDismiss = onDismiss,
        )
        return
    }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(napWindowLabel(nap, ctx), style = NoopType.body, color = Palette.textPrimary)
            Text(napDetailLabel(nap), style = NoopType.footnote, color = Palette.textTertiary)
        }
        Spacer(Modifier.width(8.dp))
        NapActionButton(Icons.Filled.Check, "Keep this nap", Palette.statusPositive, onAccept)
        Spacer(Modifier.width(8.dp))
        NapActionButton(Icons.Filled.Close, "Skip this nap", Palette.textTertiary, onDismiss)
    }
}

@Composable
private fun NapActionButton(icon: ImageVector, contentDescription: String, tint: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(Palette.surfaceInset)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(18.dp))
    }
}

/** "HH:mm–HH:mm · ~N min", local time. Pure-ish (reads the device clock format only). */
private fun napWindowLabel(nap: NapCandidate, ctx: android.content.Context): String {
    // #1821: the reader's chosen clock, not the raw device format.
    val fmt = java.text.SimpleDateFormat(
        ClockFormat.hourMinutePattern(ClockPrefs.uses24Hour(ctx)), java.util.Locale.getDefault(),
    )
    val start = fmt.format(java.util.Date(nap.start * 1000L))
    val end = fmt.format(java.util.Date(nap.end * 1000L))
    val mins = nap.durationS / 60
    return "$start-$end · ~$mins min"
}

private fun napDetailLabel(nap: NapCandidate): String =
    if (nap.meanHr != null) "Quiet and settled, mean HR ~${nap.meanHr} bpm." else "Quiet and settled."

// MARK: - Per-weekday wake-time overrides (PR #554 reimpl under NoopApp)

/**
 * Per-weekday wake-time OVERRIDES for the smart alarm (#554). For each day the alarm fires on, shows the
 * effective wake time (the day's override, else the default) as a [TimeChip]; picking a time sets that
 * day's override, and a "Reset" affordance clears it back to the default. Days the alarm doesn't fire on
 * aren't shown (no point overriding a day it won't ring). Empty enabledDays = every day, so all seven show.
 */
// internal (not private) so the consolidated Alarms screen (SmartAlarmScreen, #766) can reuse the
// exact same picker. The strap wake-alarm card moved there but its weekday/override UI is unchanged.
@Composable
internal fun AlarmDayOverridePicker(
    defaultMinutes: Int,
    enabledDays: Set<Int>,
    overrides: Map<Int, Int>,
    onSetOverride: (Int, Int?) -> Unit,
) {
    val fireDays = SMART_ALARM_WEEKDAY_ORDER.filter { smartAlarmWeekdayIsSelected(it, enabledDays) }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(uiString(R.string.l10n_automations_screen_per_day_wake_time_873c81e1), style = NoopType.caption, color = Palette.textTertiary)
        fireDays.forEach { dow ->
            val effective = overrides[dow] ?: defaultMinutes
            val hasOverride = overrides.containsKey(dow)
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(smartAlarmWeekdayName(dow), style = NoopType.body, color = Palette.textPrimary)
                Spacer(Modifier.weight(1f))
                if (hasOverride) {
                    Text(
                        uiString(R.string.l10n_automations_screen_reset_44c57abd),
                        style = NoopType.caption,
                        color = Palette.accent,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onSetOverride(dow, null) }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                TimeChip(
                    minutes = effective,
                    accessibilityLabel = "${smartAlarmWeekdayName(dow)} wake time",
                    onPicked = { onSetOverride(dow, it) },
                )
            }
        }
        Text(
            uiString(R.string.l10n_automations_screen_each_day_uses_the_time_above_f9bc9ce3),
            style = NoopType.footnote, color = Palette.textTertiary,
        )
    }
}

// MARK: - Section + rows (mirror the settings idiom from AutomationsView.swift)

@Composable
private fun SettingsSection(
    icon: ImageVector,
    title: String,
    blurb: String,
    active: Boolean = false,
    content: @Composable () -> Unit,
) {
    if (ridgeShell) {
        // RS-12p1 (`Automations.dc.html`): standalone GlassCard accordion, one open at a time, mint ON chip when active.
        val open = LocalAutomationsOpen.current
        AutomationsRidgeAccordionCard(
            title = title,
            anyOn = active,
            expanded = open.value == title,
            onToggle = { open.value = if (open.value == title) null else title },
        ) {
            content()
        }
        return
    }
    NoopCard(padding = 20.dp, tint = Palette.accent) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Overline("Automation")
                    if (active) Overline("ON", color = Palette.accent)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = if (active) Palette.accent else Palette.textSecondary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(title, style = NoopType.title2, color = Palette.textPrimary)
                }
            }
            Text(blurb, style = NoopType.subhead, color = Palette.textSecondary)
            content()
        }
    }
}

/** B2 Hub5b: which Automations group is open (one at a time); the board opens Haptics first. */
private val LocalAutomationsOpen = androidx.compose.runtime.compositionLocalOf { mutableStateOf<String?>(null) }

/** A compact dropdown that mirrors the iOS double-tap Picker: a tappable label + chevron that opens a
 *  menu of [DoubleTapAction]s. Labels come from [DoubleTapAction.label] so both clients read the same. */
@Composable
private fun DoubleTapActionPicker(
    selected: DoubleTapAction,
    onSelect: (DoubleTapAction) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .clickable { expanded = true }
                .background(Palette.surfaceInset)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(selected.label, style = NoopType.body, color = Palette.textPrimary)
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.Filled.ArrowDropDown,
                contentDescription = uiString(R.string.l10n_automations_screen_choose_double_tap_action_6ac9a313),
                tint = Palette.textSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (action in DoubleTapAction.entries) {
                DropdownMenuItem(
                    text = {
                        Text(
                            action.label,
                            style = NoopType.body,
                            color = if (action == selected) Palette.accent else Palette.textPrimary,
                        )
                    },
                    onClick = { onSelect(action); expanded = false },
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    help: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    if (ridgeShell) {
        AutomationsRidgeToggleRow(label = label, subtitle = help, checked = checked, onChange = onChange)
        return
    }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = NoopType.body, color = Palette.textPrimary)
            Text(help, style = NoopType.footnote, color = Palette.textTertiary)
        }
        Spacer(Modifier.width(16.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Palette.surfaceBase,
                checkedTrackColor = Palette.accent,
                uncheckedThumbColor = Palette.textSecondary,
                uncheckedTrackColor = Palette.surfaceInset,
                uncheckedBorderColor = Palette.hairline,
            ),
        )
    }
}

@Composable
private fun RowDivider() {
    if (ridgeShell) {
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
        return
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .padding(vertical = 4.dp)
            .background(Palette.hairline),
    )
}

// MARK: - RS-12p1 Automations board components (`Automations.dc.html`)

/**
 * RS-12p1 (`Automations.dc.html`): standalone glass accordion card with "AUTOMATION" eyebrow (9sp),
 * Inter 16sp SemiBold title, optional mint `ON` pill chip when active, and 18dp rotating chevron.
 */
@Composable
internal fun AutomationsRidgeAccordionCard(
    title: String,
    anyOn: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    com.noop.ui.ridge.GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(0.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clickable(role = Role.Button, onClick = onToggle)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(R.string.auto_ridge_eyebrow).uppercase(),
                        style = RidgeType.eyebrow.copy(fontSize = 9.sp, lineHeight = 12.sp),
                        color = Ridge.inkSubtle,
                    )
                    Text(
                        title,
                        style = TextStyle(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
                        color = Ridge.ink,
                    )
                }
                if (anyOn) {
                    val chipShape = RoundedCornerShape(Ridge.radiusPill)
                    Box(
                        Modifier
                            .height(24.dp)
                            .clip(chipShape)
                            .background(Ridge.brand.copy(alpha = 0.14f))
                            .border(1.dp, Ridge.brand.copy(alpha = 0.45f), chipShape)
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            stringResource(R.string.auto_ridge_on),
                            style = RidgeType.eyebrow.copy(fontSize = 10.sp, lineHeight = 12.sp),
                            color = Ridge.brand,
                        )
                    }
                }
                Icon(
                    com.noop.ui.ridge.RidgeIcons.chevronDown,
                    contentDescription = null,
                    tint = Ridge.inkSubtle,
                    modifier = Modifier.size(18.dp).rotate(if (expanded) 180f else 0f),
                )
            }
            if (expanded) {
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
                    content()
                }
            }
        }
    }
}

/** RS-12p1 (`Automations.dc.html`): 60dp toggle row with Inter 15sp Medium label, 12sp muted subtitle, and RidgeToggle. */
@Composable
internal fun AutomationsRidgeToggleRow(
    label: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                label,
                style = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
                color = Ridge.ink,
            )
            Text(
                subtitle,
                style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                color = Ridge.inkMuted,
            )
        }
        com.noop.ui.ridge.RidgeToggle(
            checked = checked,
            onCheckedChange = onChange,
            contentDescription = label,
        )
    }
}

/** RS-12p1 (`Automations.dc.html`): wrapped pill-chip picker for Double-tap + Test action button. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AutomationsRidgeDoubleTapBody(
    selected: DoubleTapAction,
    tested: Boolean,
    onSelect: (DoubleTapAction) -> Unit,
    onTest: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            uiString(R.string.l10n_automations_screen_when_i_double_tap_a1f1e04d),
            style = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
            color = Ridge.ink,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DoubleTapAction.entries.forEach { action ->
                val active = action == selected
                val shape = RoundedCornerShape(Ridge.radiusPill)
                Box(
                    Modifier
                        .height(34.dp)
                        .clip(shape)
                        .background(if (active) Ridge.brand.copy(alpha = 0.16f) else Color.Transparent)
                        .border(
                            1.dp,
                            if (active) Ridge.brand else Color(190, 220, 235).copy(alpha = 0.20f),
                            shape,
                        )
                        .clickable(role = Role.Button) { onSelect(action) }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        action.label,
                        style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
                        color = if (active) Ridge.brand else Ridge.inkMuted,
                    )
                }
            }
        }
        com.noop.ui.ridge.RidgeButton(
            text = if (tested) stringResource(R.string.rs12p1_auto_test_sent) else uiString(R.string.l10n_automations_screen_test_action_266df314),
            kind = com.noop.ui.ridge.RidgeButtonKind.Secondary,
            enabled = selected != DoubleTapAction.NONE,
            onClick = onTest,
        )
    }
}

/** RS-12p1 (`Automations.dc.html`): 56dp row with circular 36dp −/+ buttons flanking Playfair 16sp value. */
@Composable
internal fun AutomationsRidgeStepperRow(
    label: String,
    valueText: String,
    canDecrease: Boolean,
    canIncrease: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            label,
            style = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
            color = Ridge.ink,
            modifier = Modifier.weight(1f),
        )
        AutomationsStepCircle("−", stringResource(R.string.rs12p1_auto_less), canDecrease, onDecrease)
        Text(
            valueText,
            style = RidgeType.titleSm.copy(fontSize = 16.sp, lineHeight = 20.sp, fontFeatureSettings = "lnum"),
            color = Ridge.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 58.dp),
        )
        AutomationsStepCircle("+", stringResource(R.string.rs12p1_auto_more), canIncrease, onIncrease)
    }
}

@Composable
private fun AutomationsStepCircle(
    symbol: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(RidgeShade.cAACDDC.copy(alpha = 0.06f))
            .border(1.dp, Color(190, 220, 235).copy(alpha = if (enabled) 0.20f else 0.08f), CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            symbol,
            style = TextStyle(fontSize = 16.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
            color = if (enabled) Ridge.ink else Ridge.inkSubtle,
        )
    }
}

/** RS-12p1 (`Automations.dc.html`): 48dp detected-nap review row with circular mint accept and muted dismiss buttons. */
@Composable
internal fun AutomationsRidgeNapReviewRow(
    label: String,
    onAccept: () -> Unit,
    onDismiss: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            label,
            style = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
            color = Ridge.ink,
            modifier = Modifier.weight(1f),
        )
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .border(1.dp, Ridge.brand.copy(alpha = 0.50f), CircleShape)
                .clickable(role = Role.Button, onClick = onAccept),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Check,
                contentDescription = stringResource(R.string.rs12p1_auto_accept_nap),
                tint = Ridge.brand,
                modifier = Modifier.size(16.dp),
            )
        }
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .border(1.dp, Color(190, 220, 235).copy(alpha = 0.30f), CircleShape)
                .clickable(role = Role.Button, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Close,
                contentDescription = stringResource(R.string.rs12p1_auto_dismiss_nap),
                tint = Ridge.inkMuted,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

/** RS-12p1 (`Automations.dc.html`): Alarms navigation card at the foot of Automations. */
@Composable
internal fun AutomationsRidgeAlarmsLinkCard(onClick: () -> Unit) {
    com.noop.ui.ridge.GlassCard(
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.nav_alarms),
                    style = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
                    color = Ridge.ink,
                )
                Text(
                    stringResource(R.string.auto_ridge_alarms_sub),
                    style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                    color = Ridge.inkMuted,
                )
            }
            Icon(
                com.noop.ui.ridge.RidgeIcons.chevronRight,
                contentDescription = null,
                tint = Ridge.inkSubtle,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * Weekday selector for the smart alarm (#539). One tappable circle per weekday, Monday-first. An empty
 * [selected] set means "every day" (all circles read as on). Mirrors the macOS AutomationsView picker.
 */
// internal (not private) so SmartAlarmScreen (the consolidated Alarms surface, #766) can reuse it.
@Composable
internal fun AlarmWeekdayPicker(selected: Set<Int>, onToggle: (Int) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (dow in SMART_ALARM_WEEKDAY_ORDER) {
                val on = smartAlarmWeekdayIsSelected(dow, selected)
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (on) Palette.accent else Palette.surfaceInset)
                        .clickable { onToggle(dow) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        smartAlarmWeekdayInitial(dow),
                        style = NoopType.caption,
                        color = if (on) Palette.surfaceBase else Palette.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        Text(smartAlarmWeekdaySummary(selected), style = NoopType.caption, color = Palette.textTertiary)
    }
}

/** Calendar.DAY_OF_WEEK numbers laid out Monday-first (Mon…Sun → 2,3,4,5,6,7,1). */
private val SMART_ALARM_WEEKDAY_ORDER = intArrayOf(2, 3, 4, 5, 6, 7, 1)

/** A day reads as "on" when the set is empty (= every day) or explicitly contains it. Pure for tests. */
internal fun smartAlarmWeekdayIsSelected(dow: Int, days: Set<Int>): Boolean =
    days.isEmpty() || days.contains(dow)

/**
 * Toggle one weekday, normalising "every day" at both ends so the empty set always means every day.
 * Pure + side-effect-free for unit tests. Pulling a day out of the implicit "every day" expands to the
 * explicit other six; selecting the seventh collapses back to the empty "every day" set. Mirrors macOS
 * `AutomationsView.toggledWeekday`.
 */
internal fun toggledSmartAlarmWeekday(dow: Int, days: Set<Int>): Set<Int> {
    val next: MutableSet<Int> = when {
        days.isEmpty() -> (1..7).toMutableSet().also { it.remove(dow) }
        days.contains(dow) -> days.toMutableSet().also { it.remove(dow) }
        else -> days.toMutableSet().also { it.add(dow) }
    }
    return if (next.size == 7) emptySet() else next
}

/** Human-readable summary of the selection. Pure for tests. Mirrors macOS `weekdaySummary`. */
internal fun smartAlarmWeekdaySummary(days: Set<Int>): String = when {
    days.isEmpty() || days.size == 7 -> "Every day"
    days == setOf(2, 3, 4, 5, 6) -> "Weekdays"
    days == setOf(1, 7) -> "Weekends"
    else -> SMART_ALARM_WEEKDAY_ORDER.filter { days.contains(it) }
        .joinToString(", ") { smartAlarmWeekdayName(it) }
}

private fun smartAlarmWeekdayInitial(dow: Int): String = when (dow) {
    1 -> "S"; 2 -> "M"; 3 -> "T"; 4 -> "W"; 5 -> "T"; 6 -> "F"; 7 -> "S"; else -> "?"
}

private fun smartAlarmWeekdayName(dow: Int): String = when (dow) {
    1 -> "Sun"; 2 -> "Mon"; 3 -> "Tue"; 4 -> "Wed"; 5 -> "Thu"; 6 -> "Fri"; 7 -> "Sat"; else -> "?"
}

/** A label/help row with a −[value]+ stepper, clamped to [range] and moved by [step]. */
@Composable
private fun StepperRow(
    label: String,
    help: String,
    value: Int,
    suffix: String,
    range: IntRange,
    step: Int,
    onChange: (Int) -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = NoopType.body, color = Palette.textPrimary)
            Text(help, style = NoopType.footnote, color = Palette.textTertiary)
        }
        Spacer(Modifier.width(12.dp))
        StepButton(Icons.Filled.Remove, "Decrease $label", enabled = value > range.first) {
            onChange((value - step).coerceAtLeast(range.first))
        }
        Text(
            uiString(R.string.l10n_automations_screen_value_suffix_26985180, value, suffix),
            style = NoopType.body,
            color = Palette.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp).widthIn(min = 56.dp),
        )
        StepButton(Icons.Filled.Add, "Increase $label", enabled = value < range.last) {
            onChange((value + step).coerceAtMost(range.last))
        }
    }
}

@Composable
private fun StepButton(icon: ImageVector, contentDescription: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(Palette.surfaceInset)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = if (enabled) Palette.accent else Palette.textTertiary,
        )
    }
}
