package com.noop.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.noop.R
import com.noop.notif.SmartHapticsPerson
import com.noop.notif.SmartHapticsPrefs
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeToggle

/** Check whether Android Notification Access is granted to NOOP. */
internal fun hasNotificationListenerAccess(context: Context): Boolean =
    runCatching {
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }.getOrDefault(false)

/** Open Android's Notification Access settings page. */
internal fun openNotificationAccessSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/**
 * RS-12e Smart Haptics page: master switch, Notification Access banner, Calls & messages,
 * People (add/remove), Apps, Important-only toggle, and privacy footer.
 *
 * Strength / intensity is intentionally hidden because neither WHOOP 4.0 (`RUN_HAPTICS_PATTERN` 79)
 * nor WHOOP 5.0/MG (`RUN_HAPTIC_PATTERN_MAVERICK` 0x13) exposes a vibration-intensity field.
 */
@Composable
internal fun RidgeSmartHaptics(vm: AppViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasAccess by remember { mutableStateOf(hasNotificationListenerAccess(context)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAccess = hasNotificationListenerAccess(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var master by remember { mutableStateOf(SmartHapticsPrefs.masterEnabled(context)) }
    var callsOn by remember { mutableStateOf(SmartHapticsPrefs.callsEnabled(context)) }
    var callsTaps by remember { mutableStateOf(SmartHapticsPrefs.callsTaps(context)) }
    var msgsOn by remember { mutableStateOf(SmartHapticsPrefs.messagesEnabled(context)) }
    var msgsTaps by remember { mutableStateOf(SmartHapticsPrefs.messagesTaps(context)) }
    var people by remember { mutableStateOf(SmartHapticsPrefs.people(context)) }
    var importantOnly by remember { mutableStateOf(SmartHapticsPrefs.importantOnly(context)) }
    var editingKey by remember { mutableStateOf<String?>(null) }
    var showAddPerson by remember { mutableStateOf(false) }

    val appEnabled = remember {
        mutableStateMapOf<String, Boolean>().apply {
            SmartHapticsPrefs.APP_CATALOG.forEach { put(it.packageName, SmartHapticsPrefs.appEnabled(context, it.packageName)) }
        }
    }
    val appTaps = remember {
        mutableStateMapOf<String, Int>().apply {
            SmartHapticsPrefs.APP_CATALOG.forEach { put(it.packageName, SmartHapticsPrefs.appTaps(context, it.packageName, it.defaultTaps)) }
        }
    }

    val activeAppsCount = appEnabled.values.count { it }

    Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
        // Master card
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(R.string.rs12e_smart_haptics_enable),
                        style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                        color = Ridge.ink,
                    )
                    Text(
                        stringResource(R.string.rs12e_smart_haptics_enable_desc),
                        style = RidgeType.bodySm,
                        color = Ridge.inkMuted,
                    )
                }
                RidgeToggle(
                    checked = master,
                    onCheckedChange = {
                        master = it
                        SmartHapticsPrefs.setMasterEnabled(context, it)
                    },
                    contentDescription = stringResource(R.string.rs12e_smart_haptics),
                )
            }
        }

        if (master) {
            if (!hasAccess) {
                NotificationAccessNotice(
                    message = stringResource(R.string.rs12e_notif_access_smart),
                    onOpen = { openNotificationAccessSettings(context) },
                )
            }

            // Calls and messages
            SmartHapticsEyebrow(stringResource(R.string.rs12e_calls_and_messages))
            GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                Column {
                    SmartHapticsEntryRow(
                        title = stringResource(R.string.rs12e_incoming_calls),
                        subtitle = stringResource(R.string.rs12e_incoming_calls_desc),
                        patternLabel = stringResource(R.string.rs12e_call_pattern),
                        enabled = callsOn,
                        taps = callsTaps,
                        editing = editingKey == "calls",
                        first = true,
                        onToggle = {
                            callsOn = it
                            SmartHapticsPrefs.setCallsEnabled(context, it)
                            if (!it && editingKey == "calls") editingKey = null
                        },
                        onToggleEdit = { editingKey = if (editingKey == "calls") null else "calls" },
                        onTapsChange = {
                            val clamped = SmartHapticsPrefs.clampTaps(it)
                            callsTaps = clamped
                            SmartHapticsPrefs.setCallsTaps(context, clamped)
                        },
                        onTest = { vm.buzz(loops = callsTaps) },
                    )
                    SmartHapticsEntryRow(
                        title = stringResource(R.string.rs12e_messages),
                        subtitle = stringResource(R.string.rs12e_messages_desc),
                        patternLabel = stringResource(R.string.rs12e_message_pattern),
                        enabled = msgsOn,
                        taps = msgsTaps,
                        editing = editingKey == "msgs",
                        first = false,
                        onToggle = {
                            msgsOn = it
                            SmartHapticsPrefs.setMessagesEnabled(context, it)
                            if (!it && editingKey == "msgs") editingKey = null
                        },
                        onToggleEdit = { editingKey = if (editingKey == "msgs") null else "msgs" },
                        onTapsChange = {
                            val clamped = SmartHapticsPrefs.clampTaps(it)
                            msgsTaps = clamped
                            SmartHapticsPrefs.setMessagesTaps(context, clamped)
                        },
                        onTest = { vm.buzz(loops = msgsTaps) },
                    )
                }
            }

            // People
            SmartHapticsEyebrow(stringResource(R.string.rs12e_people))
            GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                Column {
                    people.forEachIndexed { idx, person ->
                        val rowKey = "person:${person.id}"
                        SmartHapticsEntryRow(
                            title = person.name,
                            subtitle = stringResource(R.string.rs12e_people_sub),
                            patternLabel = stringResource(R.string.rs12e_wrist_pattern),
                            enabled = person.enabled,
                            taps = person.taps,
                            editing = editingKey == rowKey,
                            first = idx == 0,
                            onToggle = { on ->
                                people = people.map { if (it.id == person.id) it.copy(enabled = on) else it }
                                SmartHapticsPrefs.setPeople(context, people)
                                if (!on && editingKey == rowKey) editingKey = null
                            },
                            onToggleEdit = { editingKey = if (editingKey == rowKey) null else rowKey },
                            onTapsChange = { nextTaps ->
                                val clamped = SmartHapticsPrefs.clampTaps(nextTaps)
                                people = people.map { if (it.id == person.id) it.copy(taps = clamped) else it }
                                SmartHapticsPrefs.setPeople(context, people)
                            },
                            onTest = { vm.buzz(loops = person.taps) },
                            onRemove = {
                                people = SmartHapticsPrefs.removePerson(people, person.id)
                                SmartHapticsPrefs.setPeople(context, people)
                                if (editingKey == rowKey) editingKey = null
                            },
                        )
                    }
                    if (people.isNotEmpty()) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable(role = Role.Button) { showAddPerson = true }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            Icons.Filled.AddCircleOutline,
                            contentDescription = null,
                            tint = Ridge.brand,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            stringResource(R.string.rs12e_add_person),
                            style = RidgeType.body.copy(fontWeight = FontWeight.Medium),
                            color = Ridge.brand,
                        )
                    }
                }
            }

            // Apps
            SmartHapticsEyebrow(
                if (activeAppsCount == 1) {
                    stringResource(R.string.rs12e_apps_header_one, activeAppsCount)
                } else {
                    stringResource(R.string.rs12e_apps_header_many, activeAppsCount)
                },
            )
            GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                Column {
                    SmartHapticsPrefs.APP_CATALOG.forEachIndexed { idx, app ->
                        val on = appEnabled[app.packageName] ?: false
                        val taps = appTaps[app.packageName] ?: app.defaultTaps
                        val rowKey = "app:${app.packageName}"
                        SmartHapticsEntryRow(
                            title = app.name,
                            subtitle = app.subtitle,
                            patternLabel = stringResource(R.string.rs12e_wrist_pattern),
                            enabled = on,
                            taps = taps,
                            editing = editingKey == rowKey,
                            first = idx == 0,
                            onToggle = { next ->
                                appEnabled[app.packageName] = next
                                SmartHapticsPrefs.setAppEnabled(context, app.packageName, next)
                                if (!next && editingKey == rowKey) editingKey = null
                            },
                            onToggleEdit = { editingKey = if (editingKey == rowKey) null else rowKey },
                            onTapsChange = { nextTaps ->
                                val clamped = SmartHapticsPrefs.clampTaps(nextTaps)
                                appTaps[app.packageName] = clamped
                                SmartHapticsPrefs.setAppTaps(context, app.packageName, clamped)
                            },
                            onTest = { vm.buzz(loops = taps) },
                        )
                    }
                }
            }

            // Important notifications only
            GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            stringResource(R.string.rs12e_important_only),
                            style = RidgeType.body.copy(fontWeight = FontWeight.Medium),
                            color = Ridge.ink,
                        )
                        Text(
                            stringResource(R.string.rs12e_important_only_desc),
                            style = RidgeType.bodySm,
                            color = Ridge.inkMuted,
                        )
                    }
                    RidgeToggle(
                        checked = importantOnly,
                        onCheckedChange = {
                            importantOnly = it
                            SmartHapticsPrefs.setImportantOnly(context, it)
                        },
                        contentDescription = stringResource(R.string.rs12e_important_only),
                    )
                }
            }

            // Privacy footer
            Text(
                stringResource(R.string.rs12e_privacy_footer),
                style = RidgeType.bodySm,
                color = Ridge.inkSubtle,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }

    if (showAddPerson) {
        AddPersonDialog(
            onDismiss = { showAddPerson = false },
            onAdd = { name ->
                people = SmartHapticsPrefs.addPerson(people, name)
                SmartHapticsPrefs.setPeople(context, people)
                showAddPerson = false
            },
        )
    }
}

@Composable
internal fun NotificationAccessNotice(message: String, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .background(Ridge.charge.copy(alpha = 0.08f), shape)
            .border(1.dp, Ridge.charge.copy(alpha = 0.4f), shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(message, style = RidgeType.bodySm, color = Ridge.ink)
        Box(
            Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Ridge.glassFillStrong)
                .border(1.dp, Ridge.glassStroke, RoundedCornerShape(999.dp))
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Text(
                stringResource(R.string.rs12e_open_notif_access),
                style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                color = Ridge.ink,
            )
        }
    }
}

@Composable
private fun SmartHapticsEyebrow(text: String) {
    Text(
        text.uppercase(),
        style = RidgeType.eyebrow,
        color = Ridge.inkMuted,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
    )
}

@Composable
private fun SmartHapticsEntryRow(
    title: String,
    subtitle: String,
    patternLabel: String,
    enabled: Boolean,
    taps: Int,
    editing: Boolean,
    first: Boolean,
    onToggle: (Boolean) -> Unit,
    onToggleEdit: () -> Unit,
    onTapsChange: (Int) -> Unit,
    onTest: () -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    val tapsText = if (taps == 1) {
        stringResource(R.string.rs12e_tap_singular, taps)
    } else {
        stringResource(R.string.rs12e_tap_plural, taps)
    }
    Column {
        if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = RidgeType.body.copy(fontWeight = FontWeight.Medium), color = Ridge.ink)
                Text(subtitle, style = RidgeType.bodySm, color = Ridge.inkMuted)
            }
            RidgeToggle(checked = enabled, onCheckedChange = onToggle, contentDescription = title)
        }
        if (enabled) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(patternLabel, style = RidgeType.bodySm.copy(fontWeight = FontWeight.Medium), color = Ridge.ink)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(taps.coerceIn(SmartHapticsPrefs.MIN_TAPS, SmartHapticsPrefs.MAX_TAPS)) {
                            Box(
                                Modifier
                                    .width(4.dp)
                                    .height(12.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Ridge.ink.copy(alpha = 0.55f)),
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        Text(tapsText, style = RidgeType.bodySm, color = Ridge.inkMuted)
                    }
                }
                val testDesc = stringResource(R.string.rs12e_test_pattern, title)
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .border(1.dp, Ridge.brand.copy(alpha = 0.5f), CircleShape)
                        .clickable(role = Role.Button, onClick = onTest)
                        .semantics { contentDescription = testDesc },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = Ridge.brand, modifier = Modifier.size(16.dp))
                }
                Text(
                    stringResource(if (editing) R.string.rs12e_done else R.string.rs12e_edit),
                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.Medium),
                    color = Ridge.brand,
                    modifier = Modifier
                        .clickable(role = Role.Button, onClick = onToggleEdit)
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                )
            }
            if (editing) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
                Column(
                    Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.rs12e_taps),
                            style = RidgeType.body.copy(fontWeight = FontWeight.Medium),
                            color = Ridge.ink,
                            modifier = Modifier.weight(1f),
                        )
                        RidgeRoundStep("−", stringResource(R.string.rs12e_fewer_taps)) {
                            onTapsChange((taps - 1).coerceAtLeast(SmartHapticsPrefs.MIN_TAPS))
                        }
                        Text(
                            taps.toString(),
                            style = RidgeType.titleSm,
                            color = Ridge.ink,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(40.dp),
                        )
                        RidgeRoundStep("+", stringResource(R.string.rs12e_more_taps)) {
                            onTapsChange((taps + 1).coerceAtMost(SmartHapticsPrefs.MAX_TAPS))
                        }
                    }
                    if (onRemove != null) {
                        Row(
                            Modifier
                                .clickable(role = Role.Button, onClick = onRemove)
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = Ridge.stateDepleted, modifier = Modifier.size(18.dp))
                            Text(
                                stringResource(R.string.rs12e_remove),
                                style = RidgeType.bodySm.copy(fontWeight = FontWeight.Medium),
                                color = Ridge.stateDepleted,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddPersonDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Ridge.bg200,
        titleContentColor = Ridge.ink,
        textContentColor = Ridge.inkMuted,
        title = { Text(stringResource(R.string.rs12e_add_person), style = RidgeType.titleSm, color = Ridge.ink) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.rs12e_add_person_hint), style = RidgeType.bodySm) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.trim().isNotEmpty(),
                onClick = { onAdd(name.trim()) },
            ) {
                Text(stringResource(R.string.rs12e_add), color = Ridge.brand)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.rs12e_cancel), color = Ridge.inkMuted)
            }
        },
    )
}
