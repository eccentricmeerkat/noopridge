package com.noop.ui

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.noop.R
import com.noop.notif.CallAlertController
import com.noop.notif.SmartHapticsPrefs
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeToggle

/**
 * RS-12e Wrist alerts sub-page matching the Notifications board:
 * master switch, Notification Access notice, behaviour switches (worn / calls), and app patterns.
 */
@Composable
internal fun RidgeWristAlerts(vm: AppViewModel) {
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

    var master by remember { mutableStateOf(NotifPrefs.getBool(context, NotifPrefs.MASTER, false)) }
    var onlyWorn by remember { mutableStateOf(NotifPrefs.getBool(context, NotifPrefs.WORN, true)) }
    var callsOn by remember { mutableStateOf(NotifPrefs.getBool(context, NotifPrefs.CALLS_MASTER, false)) }

    val appOn = remember {
        mutableStateMapOf<String, Boolean>().apply {
            SmartHapticsPrefs.APP_CATALOG.forEach { put(it.packageName, NotifPrefs.appEnabled(context, it.packageName)) }
        }
    }
    val appPattern = remember {
        mutableStateMapOf<String, BuzzPattern>().apply {
            SmartHapticsPrefs.APP_CATALOG.forEach { spec ->
                val loops = NotifPrefs.appLoops(context, spec.packageName)
                put(spec.packageName, BuzzPattern.entries.firstOrNull { it.loops == loops } ?: BuzzPattern.Double)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(R.string.rs12e_wrist_enable),
                        style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold),
                        color = Ridge.ink,
                    )
                    Text(
                        stringResource(R.string.rs12e_wrist_enable_desc),
                        style = RidgeType.bodySm,
                        color = Ridge.inkMuted,
                    )
                }
                RidgeToggle(
                    checked = master,
                    onCheckedChange = {
                        master = it
                        NotifPrefs.setBool(context, NotifPrefs.MASTER, it)
                    },
                    contentDescription = stringResource(R.string.notif_v2_wrist),
                )
            }
        }

        if (master) {
            if (!hasAccess) {
                NotificationAccessNotice(
                    message = stringResource(R.string.rs12e_notif_access_wrist),
                    onOpen = { openNotificationAccessSettings(context) },
                )
            }

            GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                Column {
                    WristToggleRow(
                        title = stringResource(R.string.rs12e_wrist_only_worn),
                        subtitle = stringResource(R.string.rs12e_wrist_only_worn_desc),
                        checked = onlyWorn,
                        first = true,
                        onChange = {
                            onlyWorn = it
                            NotifPrefs.setBool(context, NotifPrefs.WORN, it)
                        },
                    )
                    WristToggleRow(
                        title = stringResource(R.string.rs12e_wrist_calls),
                        subtitle = stringResource(R.string.rs12e_wrist_calls_desc),
                        checked = callsOn,
                        first = false,
                        onChange = {
                            callsOn = it
                            NotifPrefs.setBool(context, NotifPrefs.CALLS_MASTER, it)
                            NotifPrefs.setBool(context, NotifPrefs.CALLS_VOIP, it)
                            if (!it) CallAlertController.stopAll()
                        },
                    )
                }
            }

            Text(
                stringResource(R.string.rs12e_wrist_apps).uppercase(),
                style = RidgeType.eyebrow,
                color = Ridge.inkMuted,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
            )
            GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                Column {
                    SmartHapticsPrefs.APP_CATALOG.forEachIndexed { idx, app ->
                        val on = appOn[app.packageName] ?: false
                        val pat = appPattern[app.packageName] ?: BuzzPattern.Double
                        if (idx > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(app.name, style = RidgeType.body.copy(fontWeight = FontWeight.Medium), color = Ridge.ink)
                                Text(
                                    stringResource(R.string.rs12e_pattern_chevron, pat.label),
                                    style = RidgeType.bodySm.copy(fontWeight = FontWeight.Medium),
                                    color = Ridge.brand,
                                    modifier = Modifier.clickable(role = Role.Button) {
                                        val entries = BuzzPattern.entries
                                        val next = entries[(entries.indexOf(pat) + 1) % entries.size]
                                        appPattern[app.packageName] = next
                                        NotifPrefs.setAppPattern(context, app.packageName, next)
                                    }.padding(vertical = 2.dp),
                                )
                            }
                            val testDesc = stringResource(R.string.rs12e_test_pattern, app.name)
                            Box(
                                Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, Ridge.glassStroke, CircleShape)
                                    .clickable(role = Role.Button) { vm.buzz(loops = pat.loops) }
                                    .semantics { contentDescription = testDesc },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Filled.Watch, contentDescription = null, tint = Ridge.inkMuted, modifier = Modifier.size(16.dp))
                            }
                            RidgeToggle(
                                checked = on,
                                onCheckedChange = { next ->
                                    appOn[app.packageName] = next
                                    NotifPrefs.setAppEnabled(context, app.packageName, next)
                                },
                                contentDescription = app.name,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WristToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    first: Boolean,
    onChange: (Boolean) -> Unit,
) {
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
            RidgeToggle(checked = checked, onCheckedChange = onChange, contentDescription = title)
        }
    }
}
