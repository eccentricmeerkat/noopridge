package com.noop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeToggle
import kotlin.math.roundToInt

// RS-9 (V2 board `Notifications.dc.html`, Power saving view): the strap's battery orb over the same four controls
// [PowerSavingScreen] has, with the same range (10 to 35% in steps of 5) and the same wiring.

@Composable
internal fun RidgePowerSaving(vm: AppViewModel) {
    val context = LocalContext.current
    val live by vm.live.collectAsStateWithLifecycle()
    var on by remember { mutableStateOf(NoopPrefs.powerSaving(context)) }
    var pct by remember { mutableStateOf(NoopPrefs.powerSavingBatteryPct(context)) }
    var pauseHrv by remember { mutableStateOf(NoopPrefs.pauseHrvOnPowerSave(context)) }
    var low by remember { mutableStateOf(NoopPrefs.lowRefresh(context)) }
    val battery = live.batteryPct?.roundToInt()

    Column(verticalArrangement = Arrangement.spacedBy(Ridge.space4)) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LiquidOrb(
                fraction = (battery ?: 0) / 100.0, display = battery?.let { "$it%" } ?: "—",
                liquid = RidgeLiquid.BATTERY, diameter = 84.dp, glow = false,
            )
            Text(
                if (battery != null) {
                    stringResource(R.string.rs12e_power_strap_at, battery)
                } else {
                    stringResource(R.string.rs12e_power_strap_unknown)
                },
                style = RidgeType.bodySm,
                color = Ridge.inkMuted,
                modifier = Modifier.weight(1f),
            )
        }
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            Column {
                PowerRow(stringResource(R.string.power_saving_mode), stringResource(R.string.power_saving_mode_desc), on, first = true) {
                    on = it; vm.setPowerSaving(it)
                }
                if (on) {
                    fun step(by: Int) {
                        pct = (pct + by).coerceIn(10, 35)
                        vm.setPowerSavingBatteryPct(pct)
                    }
                    val label = stringResource(R.string.power_saving_kick_in)
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
                    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, style = RidgeType.body.copy(fontWeight = FontWeight.Medium), color = Ridge.ink, modifier = Modifier.weight(1f))
                        RidgeRoundStep("−", stringResource(R.string.notif_v2_lower, label)) { step(-5) }
                        Text(stringResource(R.string.power_saving_pct, pct), style = RidgeType.titleSm, color = Ridge.brand, modifier = Modifier.padding(horizontal = 8.dp))
                        RidgeRoundStep("+", stringResource(R.string.notif_v2_higher, label)) { step(5) }
                    }
                    PowerRow(stringResource(R.string.power_saving_hrv_pause), stringResource(R.string.power_saving_hrv_pause_desc), pauseHrv) {
                        pauseHrv = it; vm.setPauseHrvOnPowerSave(it)
                    }
                    PowerRow(stringResource(R.string.power_saving_low_refresh), stringResource(R.string.power_saving_low_refresh_desc), low) {
                        low = it; vm.setLowRefresh(it)
                    }
                }
            }
        }
    }
}

@Composable
private fun PowerRow(title: String, note: String, checked: Boolean, first: Boolean = false, onChange: (Boolean) -> Unit) {
    Column {
        if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, style = RidgeType.body.copy(fontWeight = FontWeight.Medium), color = Ridge.ink)
                Text(note, style = RidgeType.bodySm, color = Ridge.inkMuted)
            }
            RidgeToggle(checked, onChange, contentDescription = title)
        }
    }
}
