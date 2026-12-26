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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.R
import com.noop.analytics.ActivityCost
import com.noop.analytics.ActivityCostEngine
import com.noop.analytics.ScoreConfidence
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeEyebrow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// RS-9 (V2 board `Journal.dc.html`): the pieces of the Journal page that differ from the shared cards.

/** The board's short name for a built-in question; the stored question is unchanged, and a rename still wins. */
@Composable
internal fun journalShortName(canonical: String): String {
    val res = when (canonical) {
        "Did you drink any alcohol?" -> R.string.jr_q_alcohol
        "Did you have caffeine late in the day?" -> R.string.jr_q_caffeine
        "Did you eat close to bedtime?" -> R.string.jr_q_ate_late
        "Did you take magnesium?" -> R.string.jr_q_magnesium
        "Did you view a screen in bed?" -> R.string.jr_q_screen
        "Did you use a sauna?" -> R.string.jr_q_sauna
        "Did you share your bed?" -> R.string.jr_q_shared_bed
        "Did you read before bed?" -> R.string.jr_q_read
        "Did you feel sick or ill?" -> R.string.jr_q_sick
        "Did you feel stressed?" -> R.string.jr_q_stressed
        else -> null
    }
    return res?.let { stringResource(it) } ?: canonical
}

/** A rounded choice: outlined, tinted mint when picked. */
@Composable
internal fun RidgeChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Ridge.radiusPill)
    Box(
        Modifier.heightIn(min = 48.dp).selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.widthIn(min = 52.dp).heightIn(min = 36.dp).clip(shape)
                .background(if (selected) Ridge.brand.copy(alpha = 0.16f) else Ridge.glassFill)
                .border(1.dp, if (selected) Ridge.brand else Ridge.glassStroke, shape)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold), color = if (selected) Ridge.ink else Ridge.inkMuted)
        }
    }
}

/** One card: what each activity costs the next morning, how long to bounce back, and how many sessions say so. */
@Composable
internal fun RidgeActivityCost(costs: List<ActivityCost>) {
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
            Column {
                RidgeEyebrow(stringResource(R.string.jr_cost_eyebrow))
                Text(stringResource(R.string.jr_cost_title), style = RidgeType.titleSm.copy(fontSize = 22.sp, lineHeight = 26.sp), color = Ridge.ink, modifier = Modifier.semantics { heading() })
            }
            if (costs.isEmpty()) {
                Text(uiString(R.string.l10n_insights_screen_tag_a_few_sessions_of_the_97927401), style = RidgeType.bodySm, color = Ridge.inkMuted)
            }
            costs.forEach { cost ->
                val solid = cost.confidence == ScoreConfidence.SOLID
                val moves = abs(cost.delta) >= ActivityCostEngine.barelyMovesPoints
                // Positive delta means the next morning sat below the rest baseline.
                val signed = (if (cost.delta >= 0) "−" else "+") + abs(cost.delta).roundToInt()
                val tint = if (!moves) Ridge.ink else if (cost.delta > 0) Ridge.stateLow else Ridge.brand
                Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(Ridge.space2)) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.glassStroke))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(cost.sport, style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold), color = Ridge.ink, modifier = Modifier.weight(1f))
                        val pill = if (solid) Ridge.brand else Ridge.dataEnergy
                        Text(
                            stringResource(if (solid) R.string.jr_cost_solid else R.string.jr_cost_building).uppercase(Locale.getDefault()),
                            style = RidgeType.eyebrow, color = pill,
                            modifier = Modifier.border(1.dp, pill.copy(alpha = 0.45f), RoundedCornerShape(Ridge.radiusPill)).padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    Row(Modifier.fillMaxWidth()) {
                        CostCell(uiString(R.string.l10n_insights_screen_next_morning_61d1ea83), stringResource(R.string.jr_cost_charge, signed), tint, Modifier.weight(1f))
                        CostCell(
                            uiString(R.string.l10n_insights_screen_bounce_back_be2d66a4),
                            cost.daysToBaseline?.let { stringResource(R.string.jr_cost_days, it) } ?: "—", Ridge.ink, Modifier.weight(1f),
                        )
                        CostCell(uiString(R.string.l10n_insights_screen_sessions_e11e37a9), "${cost.n}", Ridge.ink, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun CostCell(label: String, value: String, tint: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = RidgeType.bodySm, color = Ridge.inkMuted)
        Text(value, style = RidgeType.titleSm.copy(fontSize = 17.sp, lineHeight = 22.sp), color = tint)
    }
}
