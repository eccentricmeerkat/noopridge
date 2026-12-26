package com.noop.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.notif.SmartHapticsPrefs
import com.noop.notif.StrapBuzz
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeToggle

// RS-12e (`Notifications.dc.html`): Manage notifications (each with independent switch + strap icon),
// Haptics (Smart Haptics page), Quiet hours (with midnight wrap + health exceptions breakthrough),
// Wrist alerts, and Power saving.

/** Stateless model for [RidgeNotificationsListContent], enabling clean Roborazzi snapshot tests. */
internal data class NotificationsListModel(
    val health: Boolean,
    val strap: Boolean,
    val charge: Boolean,
    val workout: Boolean,
    val target: Boolean,
    val move: Boolean,
    val buzzByAlert: Map<StrapBuzz.Alert, Boolean>,
    val wristOn: Boolean,
    val powerOn: Boolean,
    val smartHapticsOn: Boolean,
    val quietOn: Boolean,
    val quietStartMinutes: Int,
    val quietEndMinutes: Int,
    val healthExceptionsBreakThrough: Boolean,
    val is24h: Boolean,
    val onHealth: (Boolean) -> Unit,
    val onStrap: (Boolean) -> Unit,
    val onCharge: (Boolean) -> Unit,
    val onWorkout: (Boolean) -> Unit,
    val onTarget: (Boolean) -> Unit,
    val onMove: (Boolean) -> Unit,
    val onBuzz: (StrapBuzz.Alert, Boolean) -> Unit,
    val onOpenWrist: () -> Unit,
    val onOpenPower: () -> Unit,
    val onOpenSmartHaptics: () -> Unit,
    val onQuiet: (Boolean) -> Unit,
    val onQuietStart: (Int) -> Unit,
    val onQuietEnd: (Int) -> Unit,
    val onHealthExceptionsBreakThrough: (Boolean) -> Unit,
)

/** The list page's content; [onSmartHaptics], [onWrist], and [onPower] open the three sub-pages. */
@Composable
internal fun RidgeNotificationsList(
    vm: AppViewModel,
    onSmartHaptics: () -> Unit,
    onWrist: () -> Unit,
    onPower: () -> Unit,
) {
    val context = LocalContext.current
    val health by vm.illnessWatchEnabled.collectAsStateWithLifecycle()
    val strap by vm.batteryAlertsEnabled.collectAsStateWithLifecycle()
    var charge by remember { mutableStateOf(NoopPrefs.morningReportEnabled(context)) }
    var workout by remember { mutableStateOf(NoopPrefs.postWorkoutReportEnabled(context)) }
    var target by remember { mutableStateOf(NoopPrefs.strainTargetEnabled(context)) }
    var move by remember { mutableStateOf(InactivityPrefs.enabled(context)) }
    var quiet by remember { mutableStateOf(NotifPrefs.getBool(context, NotifPrefs.QUIET, false)) }
    var start by remember { mutableStateOf(NotifPrefs.getInt(context, NotifPrefs.QUIET_START, 22 * 60)) }
    var end by remember { mutableStateOf(NotifPrefs.getInt(context, NotifPrefs.QUIET_END, 7 * 60)) }
    var healthExceptions by remember { mutableStateOf(NotifPrefs.healthExceptionsBreakThrough(context)) }
    var buzzState by remember {
        mutableStateOf(StrapBuzz.Alert.entries.associateWith { StrapBuzz.enabled(context, it) })
    }
    val wristOn = NotifPrefs.getBool(context, NotifPrefs.MASTER, false)
    val powerOn = NoopPrefs.powerSaving(context)
    val smartOn = SmartHapticsPrefs.masterEnabled(context)
    val is24h = ClockPrefs.uses24Hour(context)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun ask(on: Boolean) {
        if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !com.noop.notif.BatteryAlertNotifier.hasNotificationPermission(context)
        ) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val model = NotificationsListModel(
        health = health,
        strap = strap,
        charge = charge,
        workout = workout,
        target = target,
        move = move,
        buzzByAlert = buzzState,
        wristOn = wristOn,
        powerOn = powerOn,
        smartHapticsOn = smartOn,
        quietOn = quiet,
        quietStartMinutes = start,
        quietEndMinutes = end,
        healthExceptionsBreakThrough = healthExceptions,
        is24h = is24h,
        onHealth = { ask(it); vm.setIllnessWatchEnabled(it) },
        onStrap = { ask(it); vm.setBatteryAlertsEnabled(it) },
        onCharge = { ask(it); charge = it; NoopPrefs.setMorningReportEnabled(context, it) },
        onWorkout = { ask(it); workout = it; NoopPrefs.setPostWorkoutReportEnabled(context, it) },
        onTarget = { ask(it); target = it; NoopPrefs.setStrainTargetEnabled(context, it) },
        onMove = { ask(it); move = it; InactivityPrefs.setBool(context, InactivityPrefs.ENABLED, it) },
        onBuzz = { alert, on ->
            buzzState = buzzState + (alert to on)
            StrapBuzz.setEnabled(context, alert, on)
        },
        onOpenWrist = onWrist,
        onOpenPower = onPower,
        onOpenSmartHaptics = onSmartHaptics,
        onQuiet = { quiet = it; NotifPrefs.setBool(context, NotifPrefs.QUIET, it) },
        onQuietStart = { start = it; NotifPrefs.setInt(context, NotifPrefs.QUIET_START, it) },
        onQuietEnd = { end = it; NotifPrefs.setInt(context, NotifPrefs.QUIET_END, it) },
        onHealthExceptionsBreakThrough = {
            healthExceptions = it
            NotifPrefs.setHealthExceptionsBreakThrough(context, it)
        },
    )
    RidgeNotificationsListContent(model)
}

/** Pure rendering of the RS-12e Notifications list screen from [model]. */
@Composable
internal fun RidgeNotificationsListContent(model: NotificationsListModel) {
    val onText = stringResource(R.string.notif_v2_on)
    val offText = stringResource(R.string.notif_v2_off)

    Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
        SectionTitle(stringResource(R.string.notif_v2_manage))
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp)) {
            Column {
                SwitchRow(
                    Icons.Filled.MonitorHeart, Ridge.dataHeart, R.string.notif_v2_health, R.string.notif_v2_health_sub,
                    model.health, alert = StrapBuzz.Alert.HEALTH, buzzOn = model.buzzByAlert[StrapBuzz.Alert.HEALTH] ?: true,
                    onBuzzChange = { model.onBuzz(StrapBuzz.Alert.HEALTH, it) }, first = true, onChange = model.onHealth,
                )
                SwitchRow(
                    Icons.Filled.BatteryAlert, Ridge.stateLow, R.string.notif_v2_strap, R.string.notif_v2_strap_sub,
                    model.strap, alert = StrapBuzz.Alert.STRAP, buzzOn = model.buzzByAlert[StrapBuzz.Alert.STRAP] ?: true,
                    onBuzzChange = { model.onBuzz(StrapBuzz.Alert.STRAP, it) }, onChange = model.onStrap,
                )
                SwitchRow(
                    Icons.Filled.WbSunny, Ridge.brand, R.string.notif_v2_charge, R.string.notif_v2_charge_sub,
                    model.charge, alert = StrapBuzz.Alert.CHARGE, buzzOn = model.buzzByAlert[StrapBuzz.Alert.CHARGE] ?: false,
                    onBuzzChange = { model.onBuzz(StrapBuzz.Alert.CHARGE, it) }, onChange = model.onCharge,
                )
                SwitchRow(
                    Icons.Filled.FitnessCenter, Ridge.effort, R.string.notif_v2_workout, R.string.notif_v2_workout_sub,
                    model.workout, alert = StrapBuzz.Alert.WORKOUT, buzzOn = model.buzzByAlert[StrapBuzz.Alert.WORKOUT] ?: false,
                    onBuzzChange = { model.onBuzz(StrapBuzz.Alert.WORKOUT, it) }, onChange = model.onWorkout,
                )
                SwitchRow(
                    Icons.Filled.TrackChanges, Ridge.effort, R.string.notif_v2_target, R.string.notif_v2_target_sub,
                    model.target, alert = StrapBuzz.Alert.TARGET, buzzOn = model.buzzByAlert[StrapBuzz.Alert.TARGET] ?: false,
                    onBuzzChange = { model.onBuzz(StrapBuzz.Alert.TARGET, it) }, onChange = model.onTarget,
                )
                SwitchRow(
                    Icons.Filled.DirectionsWalk, Ridge.stateLow, R.string.notif_v2_move, R.string.notif_v2_move_sub,
                    model.move, alert = StrapBuzz.Alert.MOVE, buzzOn = model.buzzByAlert[StrapBuzz.Alert.MOVE] ?: true,
                    onBuzzChange = { model.onBuzz(StrapBuzz.Alert.MOVE, it) }, onChange = model.onMove,
                )
                NavRow(
                    Icons.Filled.NotificationsActive, Ridge.effort, R.string.notif_v2_wrist, R.string.notif_v2_wrist_sub,
                    if (model.wristOn) onText else offText, first = false, onClick = model.onOpenWrist,
                )
                NavRow(
                    Icons.Filled.BatteryStd, Ridge.brand, R.string.power_saving, R.string.notif_v2_power_sub,
                    if (model.powerOn) onText else offText, first = false, onClick = model.onOpenPower,
                )
            }
        }

        Text(
            stringResource(R.string.notif_v2_buzz_note),
            style = RidgeType.bodySm,
            color = Ridge.inkMuted,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        // Haptics section (Smart Haptics)
        SectionTitle(stringResource(R.string.rs12e_haptics_section))
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp)) {
            NavRow(
                Icons.Filled.GraphicEq, Ridge.brand, R.string.rs12e_smart_haptics, R.string.rs12e_smart_haptics_sub,
                if (model.smartHapticsOn) onText else offText, first = true, onClick = model.onOpenSmartHaptics,
            )
        }

        // Quiet hours section
        SectionTitle(stringResource(R.string.notif_v2_quiet))
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp)) {
            Column {
                SwitchRow(
                    Icons.Filled.Bedtime, Ridge.dataHrv, R.string.notif_v2_quiet, R.string.notif_v2_quiet_sub,
                    model.quietOn, first = true, onChange = model.onQuiet,
                )
                TimeStepper(
                    label = R.string.notif_v2_starts,
                    minutes = model.quietStartMinutes,
                    is24h = model.is24h,
                    dimmed = !model.quietOn,
                    onChange = model.onQuietStart,
                )
                TimeStepper(
                    label = R.string.notif_v2_ends,
                    minutes = model.quietEndMinutes,
                    is24h = model.is24h,
                    dimmed = !model.quietOn,
                    onChange = model.onQuietEnd,
                )
                SwitchRow(
                    Icons.Filled.WarningAmber, Ridge.dataHeart,
                    R.string.rs12e_quiet_health_exceptions, R.string.rs12e_quiet_health_exceptions_desc,
                    model.healthExceptionsBreakThrough, first = false, onChange = model.onHealthExceptionsBreakThrough,
                )
            }
        }
    }
}

/** The list, Smart Haptics, Wrist alerts, and Power saving under one route. */
@Composable
internal fun RidgeNotificationsHub(vm: AppViewModel) {
    var page by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(NotifPage.LIST) }
    BackHandler(enabled = page != NotifPage.LIST) { page = NotifPage.LIST }
    val title = stringResource(
        when (page) {
            NotifPage.LIST -> R.string.np_ridge_tab_notifications
            NotifPage.SMART_HAPTICS -> R.string.rs12e_smart_haptics
            NotifPage.WRIST -> R.string.notif_v2_wrist
            NotifPage.POWER -> R.string.power_saving
        },
    )
    val sub = stringResource(
        when (page) {
            NotifPage.LIST -> R.string.notif_v2_sub_list
            NotifPage.SMART_HAPTICS -> R.string.rs12e_smart_haptics_header_sub
            NotifPage.WRIST -> R.string.notif_v2_sub_wrist
            NotifPage.POWER -> R.string.notif_v2_sub_power
        },
    )
    val under: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(Ridge.space1)) {
            Text(sub, style = RidgeType.bodySm, color = Ridge.inkMuted)
            if (page != NotifPage.LIST) {
                Text(
                    "‹ " + stringResource(R.string.np_ridge_tab_notifications),
                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold), color = Ridge.brand,
                    modifier = Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { page = NotifPage.LIST }.padding(top = 14.dp),
                )
            }
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalRidgeTitleOverride provides title, LocalRidgeUnderTitle provides under) {
        when (page) {
            NotifPage.LIST -> ScreenScaffold(title = title) {
                RidgeNotificationsList(
                    vm = vm,
                    onSmartHaptics = { page = NotifPage.SMART_HAPTICS },
                    onWrist = { page = NotifPage.WRIST },
                    onPower = { page = NotifPage.POWER },
                )
            }
            NotifPage.SMART_HAPTICS -> ScreenScaffold(title = title) {
                RidgeSmartHaptics(vm)
            }
            NotifPage.WRIST -> ScreenScaffold(title = title) {
                RidgeWristAlerts(vm)
            }
            NotifPage.POWER -> PowerSavingScreen(vm)
        }
    }
}

internal enum class NotifPage { LIST, SMART_HAPTICS, WRIST, POWER }

/** The next half-hour step from [minutes], wrapping round midnight. */
internal fun stepHalfHour(minutes: Int, by: Int): Int = Math.floorMod(minutes + by * 30, 24 * 60)

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = RidgeType.titleLg.copy(fontSize = 24.sp, lineHeight = 30.sp),
        color = Ridge.ink,
        modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() },
    )
}

@Composable
private fun RowDividerLine() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
}

@Composable
private fun IconTile(icon: ImageVector, tint: Color) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier.size(44.dp).background(tint.copy(alpha = 0.13f), shape).border(1.dp, tint.copy(alpha = 0.2f), shape),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp)) }
}

@Composable
private fun RowShell(
    icon: ImageVector,
    tint: Color,
    title: Int,
    sub: Int,
    first: Boolean,
    modifier: Modifier = Modifier,
    end: @Composable () -> Unit,
) {
    Column {
        if (!first) RowDividerLine()
        Row(
            modifier.fillMaxWidth().heightIn(min = 80.dp).padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            IconTile(icon, tint)
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), style = RidgeType.body.copy(fontWeight = FontWeight.Medium), color = Ridge.ink)
                Text(stringResource(sub), style = RidgeType.bodySm, color = Ridge.inkMuted)
            }
            end()
        }
    }
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    tint: Color,
    title: Int,
    sub: Int,
    on: Boolean,
    first: Boolean = false,
    alert: StrapBuzz.Alert? = null,
    buzzOn: Boolean = false,
    onBuzzChange: ((Boolean) -> Unit)? = null,
    onChange: (Boolean) -> Unit,
) {
    val name = stringResource(title)
    RowShell(icon, tint, title, sub, first) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RidgeToggle(on, onChange, contentDescription = name)
            if (alert != null && onBuzzChange != null) {
                StrapIcon(name = name, buzzOn = buzzOn, rowOn = on, onToggle = onBuzzChange)
            }
        }
    }
}

/**
 * The strap mark beside a switch: green when the alert also buzzes the strap, grey when phone only.
 * Independent of the row's on/off switch (dimmed visually when the row is off, still toggleable).
 */
@Composable
private fun StrapIcon(name: String, buzzOn: Boolean, rowOn: Boolean, onToggle: (Boolean) -> Unit) {
    val label = stringResource(R.string.notif_v2_buzz_label, name)
    val tint = if (buzzOn) Ridge.brand else Ridge.inkSubtle
    Box(
        Modifier.size(48.dp).alpha(if (rowOn) 1f else 0.5f)
            .toggleable(value = buzzOn, enabled = true, role = Role.Switch, onValueChange = onToggle)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(12.dp)
        Box(
            Modifier.size(width = 36.dp, height = 24.dp)
                .background(tint.copy(alpha = 0.14f), shape).border(1.dp, tint.copy(alpha = 0.5f), shape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.Watch, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp)) }
    }
}

@Composable
private fun NavRow(
    icon: ImageVector,
    tint: Color,
    title: Int,
    sub: Int,
    state: String,
    first: Boolean = false,
    onClick: () -> Unit,
) {
    RowShell(icon, tint, title, sub, first = first, modifier = Modifier.clickable(role = Role.Button, onClick = onClick)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(state, style = RidgeType.bodySm, color = Ridge.inkMuted)
            Text("›", style = RidgeType.bodySm, color = Ridge.inkMuted)
        }
    }
}

@Composable
private fun TimeStepper(label: Int, minutes: Int, is24h: Boolean, dimmed: Boolean, onChange: (Int) -> Unit) {
    val name = stringResource(label)
    Column(Modifier.alpha(if (dimmed) 0.5f else 1f)) {
        RowDividerLine()
        Row(Modifier.fillMaxWidth().heightIn(min = 76.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = RidgeType.body.copy(fontWeight = FontWeight.Medium), color = Ridge.ink, modifier = Modifier.weight(1f))
            RidgeRoundStep("−", stringResource(R.string.notif_v2_earlier, name)) { onChange(stepHalfHour(minutes, -1)) }
            Text(
                clockOfMinutes(minutes, is24h),
                style = RidgeType.titleSm,
                color = Ridge.ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 10.dp),
            )
            RidgeRoundStep("+", stringResource(R.string.notif_v2_later, name)) { onChange(stepHalfHour(minutes, 1)) }
        }
    }
}

/** The board's round − / + button, with a 48 dp target. */
@Composable
internal fun RidgeRoundStep(glyph: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(36.dp).border(1.dp, Ridge.glassStroke, CircleShape), contentAlignment = Alignment.Center) {
            Text(glyph, style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold), color = Ridge.ink)
        }
    }
}
