package com.noop.ui

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.R
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeBackButton
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind

// The V2 board's interval timer (`Intervals.dc.html`). Presentation only: the engine stays in IntervalsScreen.

/** What the page shows this second. */
internal data class RidgeIntervalsState(
    val phase: String,
    val phaseColor: Color,
    val round: Int,
    val rounds: Int,
    val clock: String,
    val progress: Float,
    val totalSeconds: Int,
    val leftSeconds: Int,
    val workSeconds: Int,
    val restSeconds: Int,
    val running: Boolean,
    val paused: Boolean,
    val canReset: Boolean,
    val bonded: Boolean,
)

@Composable
internal fun RidgeIntervals(
    state: RidgeIntervalsState,
    onWork: (Int) -> Unit,
    onRest: (Int) -> Unit,
    onRounds: (Int) -> Unit,
    onReset: () -> Unit,
    onToggle: () -> Unit,
) {
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Ridge.bg100).drawBehind {
            // A soft light in the phase's colour behind the clock.
            val centre = Offset(size.width / 2f, size.height * 0.35f)
            val reach = size.width * 1.2f
            drawRect(Brush.radialGradient(0f to state.phaseColor.copy(alpha = 0.2f), 0.7f to Color.Transparent, center = centre, radius = reach))
        },
    ) {
        val tall = maxHeight
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = tall)
                .pageStatusBarPadding()
                .navigationBarsPadding()
                .padding(horizontal = Ridge.space5)
                .padding(top = Ridge.space4, bottom = Ridge.space4 + BottomBarStyleStore.barHeightForContent()),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Ridge.space2)) {
                RidgeBackButton(stringResource(R.string.l10n_onboarding_screen_back_b52b36b7), onClick = { back?.onBackPressed() })
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(R.string.l10n_intervals_screen_interval_timer_1d703deb), style = RidgeType.titleLg, color = Ridge.ink,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(stringResource(R.string.intervals_ridge_subtitle), style = RidgeType.bodySm, color = Ridge.inkMuted)
                }
            }
            Clock(state)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                    Column {
                        Stepper(stringResource(R.string.l10n_intervals_screen_work_00040bab), state.workSeconds, "s", 5..600, 5, !state.running, onWork)
                        Hairline()
                        Stepper(stringResource(R.string.l10n_intervals_screen_rest_b79e5f48), state.restSeconds, "s", 5..600, 5, !state.running, onRest)
                        Hairline()
                        Stepper(stringResource(R.string.l10n_intervals_screen_rounds_ceeac4ac), state.rounds, "", 1..30, 1, !state.running, onRounds)
                    }
                }
                val hint = when {
                    state.running -> stringResource(R.string.l10n_intervals_screen_pause_to_change_work_rest_or_f54f9cc5)
                    !state.bonded -> stringResource(R.string.l10n_intervals_screen_bond_your_strap_on_the_live_d799cbc2)
                    else -> null
                }
                if (hint != null) {
                    Text(hint, style = RidgeType.bodySm.copy(fontSize = 12.sp), color = Ridge.inkSubtle, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RidgeButton(
                        stringResource(R.string.l10n_intervals_screen_reset_44c57abd), onReset,
                        Modifier.weight(1f), kind = RidgeButtonKind.Secondary, enabled = state.canReset,
                    )
                    RidgeButton(
                        when {
                            state.running -> stringResource(R.string.workout_action_pause)
                            state.paused -> stringResource(R.string.workout_action_resume)
                            else -> stringResource(R.string.ground_truth_marker_start)
                        },
                        onToggle, Modifier.weight(1.6f), kind = RidgeButtonKind.Primary,
                    )
                }
            }
        }
    }
}

/** The phase and round, the countdown, how far through the session, and what is left. */
@Composable
private fun Clock(state: RidgeIntervalsState) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = Ridge.space5),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                state.phase, style = RidgeType.label.copy(color = Ridge.inkOnLiquid),
                modifier = Modifier.clip(RoundedCornerShape(Ridge.radiusPill)).background(state.phaseColor).padding(horizontal = 14.dp, vertical = 7.dp),
            )
            Text(
                stringResource(R.string.intervals_ridge_round_chip, state.round, state.rounds), style = RidgeType.bodySm, color = Ridge.ink,
                modifier = Modifier.clip(RoundedCornerShape(Ridge.radiusPill)).background(Ridge.glassFill)
                    .border(1.dp, Ridge.glassStroke, RoundedCornerShape(Ridge.radiusPill))
                    .padding(horizontal = Ridge.space3, vertical = Ridge.space2),
            )
        }
        Text(state.clock, style = RidgeType.numeralMd.copy(fontSize = 104.sp, lineHeight = 108.sp), color = Ridge.ink, maxLines = 1)
        Box(Modifier.width(260.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Ridge.glassStroke)) {
            Box(Modifier.fillMaxWidth(state.progress.coerceIn(0f, 1f)).height(6.dp).background(state.phaseColor))
        }
        Text(
            stringResource(R.string.intervals_total_left, state.totalSeconds / 60, state.totalSeconds % 60, intervalClock(state.leftSeconds)),
            style = RidgeType.bodySm.copy(fontWeight = FontWeight.Medium), color = Ridge.inkMuted,
        )
    }
}

@Composable
private fun Stepper(label: String, value: Int, unit: String, range: IntRange, step: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, style = RidgeType.body.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium), color = Ridge.ink, modifier = Modifier.weight(1f))
        RoundStep("−", "$label −", enabled && value > range.first) { onChange((value - step).coerceIn(range.first, range.last)) }
        Text(
            value.toString() + unit, style = RidgeType.titleSm.copy(fontSize = 18.sp, lineHeight = 22.sp), color = Ridge.ink,
            textAlign = TextAlign.Center, modifier = Modifier.widthIn(min = 64.dp),
        )
        RoundStep("+", "$label +", enabled && value < range.last) { onChange((value + step).coerceIn(range.first, range.last)) }
    }
}

@Composable
private fun RoundStep(sign: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).alpha(if (enabled) 1f else 0.45f).clip(CircleShape).background(Ridge.glassFill)
            .border(1.dp, Ridge.glassStroke, CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Text(sign, style = RidgeType.body.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold), color = Ridge.ink) }
}

@Composable
private fun Hairline() = Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
