package com.noop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.R
import com.noop.ui.ridge.RidgeEyebrow
import com.noop.ui.ridge.RidgeRowDivider

// MARK: 9 · About you (`Onboarding.dc.html`)
//
// The board's card (age, sex, max heart rate), then the body measurements and units v10 asked here, which calories
// and distances still need. Everything writes straight to the profile, as before.

@Composable
internal fun RidgeAboutYouStep(index: Int, total: Int, onBack: () -> Unit, onNext: () -> Unit, onSkip: (() -> Unit)?) {
    val context = LocalContext.current
    val profile = remember { ProfileStore.from(context.applicationContext) }
    var rev by remember { mutableIntStateOf(0) }
    fun change(block: () -> Unit) {
        block()
        rev++
    }
    @Suppress("UNUSED_VARIABLE") val tick = rev
    var unitSystem by remember { mutableStateOf(UnitPrefs.system(context)) }
    var distanceRaw by remember {
        mutableStateOf(NoopPrefs.of(context).getString(NoopPrefs.KEY_DISTANCE_UNIT_SYSTEM, "") ?: "")
    }
    val distance = UnitPrefs.resolveDistance(unitSystem, distanceRaw)

    RidgeWizardShell(
        index = index, total = total,
        eyebrow = stringResource(R.string.onb_ridge_step_of_label, index + 1, total, stringResource(R.string.onb_ridge_label_you)),
        title = stringResource(R.string.onb_you_title), subtitle = stringResource(R.string.onb_you_sub),
        cta = stringResource(R.string.onboarding_cta_continue), onCta = onNext, onBack = onBack, onSkip = onSkip,
    ) {
        NoopCard(padding = 18.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FieldName(stringResource(R.string.onb_you_age_t), stringResource(R.string.onb_you_age_d), Modifier.weight(1f))
                    StepButton("−", stringResource(R.string.onb_you_younger)) { change { profile.setAge(profile.age - 1) } }
                    Text(
                        profile.age.toString(), style = RidgeType.numeralMd.copy(fontSize = 22.sp, lineHeight = 26.sp),
                        color = Ridge.ink, textAlign = TextAlign.Center, modifier = Modifier.widthIn(min = 40.dp),
                    )
                    StepButton("+", stringResource(R.string.onb_you_older)) { change { profile.setAge(profile.age + 1) } }
                }
                RidgeDateOfBirthRow(profile, onChanged = { rev++ })
                RidgeRowDivider()
                FieldName(stringResource(R.string.onboarding_sex), stringResource(R.string.onb_you_sex_d))
                Choices(ONBOARDING_SEX_OPTIONS.map { stringResource(it.labelRes) }, ONBOARDING_SEX_OPTIONS.indexOfFirst { it.tag == profile.sex }) {
                    change { profile.sex = ONBOARDING_SEX_OPTIONS[it].tag }
                }
                RidgeRowDivider()
                FieldName(stringResource(R.string.onb_you_hr_t, profile.hrMax), stringResource(R.string.onb_you_hr_d))
                val known = profile.hrMaxOverride > 0
                Choices(listOf(stringResource(R.string.onb_you_hr_age), stringResource(R.string.onb_you_hr_known)), if (known) 1 else 0) {
                    change { profile.hrMaxOverride = if (it == 1) profile.hrMax else 0 }
                }
                if (known) {
                    val rates = remember { (120..230).toList() }
                    WheelPickerField(
                        value = profile.hrMax.toString(), accessibility = stringResource(R.string.onb_you_hr_t, profile.hrMax),
                        options = rates.map { it.toString() }, selectedIndex = rates.indexOf(profile.hrMax).coerceAtLeast(0),
                        dialogTitle = stringResource(R.string.onb_you_hr_d), onSelected = { change { profile.hrMaxOverride = rates[it] } },
                    )
                }
            }
        }
        RidgeEyebrow(stringResource(R.string.onb_you_body))
        NoopCard(padding = 18.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val weights = remember { generateSequence(30.0) { it + 0.5 }.takeWhile { it <= 250.0001 }.toList() }
                val heights = remember { (120..230).toList() }
                Text(stringResource(R.string.units_body_measurements), style = RidgeType.bodySm, color = Ridge.inkMuted)
                Choices(
                    listOf(stringResource(R.string.onboarding_metric), stringResource(R.string.onboarding_imperial)),
                    if (unitSystem == UnitSystem.METRIC) 0 else 1,
                ) {
                    unitSystem = if (it == 0) UnitSystem.METRIC else UnitSystem.IMPERIAL
                    NoopPrefs.setUnitSystem(context, unitSystem)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val label = stringResource(R.string.l10n_onboarding_screen_weight_69c0b815)
                    Text(label, style = FIELD_TITLE, color = Ridge.ink, modifier = Modifier.weight(1f))
                    WheelPickerField(
                        value = UnitFormatter.massFromKilograms(profile.weightKg, unitSystem), accessibility = label,
                        options = weights.map { UnitFormatter.massFromKilograms(it, unitSystem) },
                        selectedIndex = weights.indices.minByOrNull { kotlin.math.abs(weights[it] - profile.weightKg) } ?: 0,
                        dialogTitle = label, onSelected = { change { profile.weightKg = weights[it] } },
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val label = stringResource(R.string.l10n_onboarding_screen_height_3f608b49)
                    Text(label, style = FIELD_TITLE, color = Ridge.ink, modifier = Modifier.weight(1f))
                    WheelPickerField(
                        value = UnitFormatter.heightFromCentimeters(profile.heightCm, unitSystem), accessibility = label,
                        options = heights.map { UnitFormatter.heightFromCentimeters(it.toDouble(), unitSystem) },
                        selectedIndex = heights.indices.minByOrNull { kotlin.math.abs(heights[it] - profile.heightCm) } ?: 0,
                        dialogTitle = label, onSelected = { change { profile.heightCm = heights[it].toDouble() } },
                    )
                }
                RidgeRowDivider()
                Text(stringResource(R.string.units_exercise_distance_pace), style = RidgeType.bodySm, color = Ridge.inkMuted)
                Choices(
                    listOf(stringResource(R.string.units_kilometres), stringResource(R.string.units_miles)),
                    if (distance == UnitSystem.METRIC) 0 else 1,
                ) {
                    val picked = if (it == 0) UnitSystem.METRIC else UnitSystem.IMPERIAL
                    distanceRaw = picked.raw
                    NoopPrefs.setDistanceUnitSystem(context, picked)
                }
            }
        }
        Text(stringResource(R.string.onb_you_foot), style = RidgeType.bodySm.copy(fontSize = 12.sp), color = Ridge.inkSubtle)
    }
}

private val FIELD_TITLE = RidgeType.listTitle.copy(fontSize = 15.sp, lineHeight = 20.sp)

/** A field's name over the line saying why it is asked. */
@Composable
private fun FieldName(title: String, why: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = FIELD_TITLE, color = Ridge.ink)
        Text(why, style = RidgeType.bodySm, color = Ridge.inkMuted)
    }
}

/** The board's round − / + button. */
@Composable
private fun StepButton(sign: String, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).background(Ridge.glassFill, CircleShape).border(1.dp, Ridge.glassStroke, CircleShape)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Text(sign, style = RidgeType.titleSm, color = Ridge.ink) }
}

/** The board's side-by-side choice boxes. */
@Composable
private fun Choices(labels: List<String>, picked: Int, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { i, label ->
            val on = i == picked
            val shape = RoundedCornerShape(12.dp)
            Box(
                Modifier.weight(1f).height(40.dp)
                    .background(if (on) Ridge.brand.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent, shape)
                    .border(1.dp, if (on) Ridge.brand else Ridge.glassStroke, shape)
                    .semantics { selected = on }.clickable(role = Role.RadioButton) { onPick(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = RidgeType.bodySm.copy(fontWeight = FontWeight.SemiBold), color = if (on) Ridge.brand else Ridge.inkMuted, maxLines = 1)
            }
        }
    }
}
