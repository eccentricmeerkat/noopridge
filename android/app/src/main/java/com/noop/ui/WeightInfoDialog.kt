package com.noop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.ui.haptic.Dialog
import androidx.compose.ui.window.DialogProperties
import com.noop.R
import com.noop.data.ResolvedWeight
import com.noop.data.WhoopRepository
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind

/**
 * Pure formatting helpers for the RS-7-03 Profile Weight info dialog so both source labels and
 * dynamic status lines are covered by JVM unit tests without Robolectric.
 */
internal object WeightInfoCopy {

    /** Map an internal imported source id to its user-facing label. */
    fun sourceLabel(
        sourceId: String?,
        healthConnectLabel: String,
        appleHealthLabel: String,
        otherLabel: String,
    ): String = when (sourceId) {
        WhoopRepository.HEALTH_CONNECT_SOURCE -> healthConnectLabel
        WhoopRepository.APPLE_HEALTH_SOURCE -> appleHealthLabel
        else -> otherLabel
    }

    /**
     * Format the dynamic second line of the Weight info dialog using the user's [unitSystem].
     *
     * - When [resolved].isImported is true: formats [importedTemplate] with
     *   `UnitFormatter.massFromKilograms(resolved.kg, unitSystem)` and [sourceLabel].
     * - Otherwise: returns [enteredCopy].
     */
    fun statusLine(
        resolved: ResolvedWeight,
        unitSystem: UnitSystem,
        importedTemplate: String,
        enteredCopy: String,
        sourceLabel: String,
    ): String = if (resolved.isImported) {
        val formattedWeight = UnitFormatter.massFromKilograms(resolved.kg, unitSystem)
        String.format(importedTemplate, formattedWeight, sourceLabel)
    } else {
        enteredCopy
    }
}

/**
 * Small "i" information circle placed next to the Weight label on Profile (RS-7-03).
 *
 * Visual icon is 16 dp; the tappable hit target is 44 dp square with screen-reader label
 * "About weight".
 */
@Composable
internal fun WeightInfoIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cd = stringResource(R.string.profile_weight_info_cd)
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = cd },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = null,
            tint = Ridge.inkMuted,
            modifier = Modifier.size(16.dp),
        )
    }
}

/**
 * Ridge-styled dialog explaining how imported weight overrides typed Profile weight (RS-7-03).
 * Closes on "Got it" tap, system back press, and scrim tap.
 */
@Composable
internal fun WeightInfoDialog(
    resolved: ResolvedWeight,
    unitSystem: UnitSystem,
    onDismiss: () -> Unit,
    trendKg: Double? = null,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        WeightInfoPanel(
            resolved = resolved,
            unitSystem = unitSystem,
            onDismiss = onDismiss,
            trendKg = trendKg,
        )
    }
}

/**
 * The dialog's Ridge surface panel (without the platform [Dialog] window so Roborazzi can capture
 * it directly alongside font-scale variants).
 */
@Composable
internal fun WeightInfoPanel(
    resolved: ResolvedWeight,
    unitSystem: UnitSystem,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    trendKg: Double? = null,
) {
    val shape = RoundedCornerShape(Ridge.radiusXl)
    val sourceLabel = WeightInfoCopy.sourceLabel(
        sourceId = resolved.sourceId,
        healthConnectLabel = stringResource(R.string.data_ridge_src_hc),
        appleHealthLabel = stringResource(R.string.data_ridge_src_apple),
        otherLabel = stringResource(R.string.profile_weight_info_source_other),
    )
    val statusLine = if (resolved.isImported) {
        stringResource(
            R.string.profile_weight_info_using_imported,
            UnitFormatter.massFromKilograms(resolved.kg, unitSystem),
            sourceLabel,
        )
    } else {
        stringResource(R.string.profile_weight_info_using_entered)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(lerp(Ridge.bg000, Ridge.brand, 0.14f), Ridge.sheetBottom, Ridge.bg000),
                ),
                shape,
            )
            .border(1.dp, Ridge.glassStroke, shape)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = stringResource(R.string.profile_weight_info_title),
            style = RidgeType.numeralMd.copy(fontSize = 26.sp, lineHeight = 30.sp),
            color = Ridge.ink,
        )
        Text(
            text = stringResource(R.string.profile_weight_info_body),
            style = WEIGHT_INFO_BODY,
            color = Ridge.inkMuted,
        )
        Text(
            text = statusLine,
            style = WEIGHT_INFO_STATUS,
            color = Ridge.ink,
        )
        if (resolved.isImported && trendKg != null) {
            Text(
                text = stringResource(R.string.profile_weight_info_trend, UnitFormatter.massFromKilograms(trendKg, unitSystem)),
                style = WEIGHT_INFO_BODY,
                color = Ridge.inkMuted,
            )
        }
        RidgeButton(
            text = stringResource(R.string.profile_weight_info_got_it),
            onClick = onDismiss,
            kind = RidgeButtonKind.Primary,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private val WEIGHT_INFO_BODY = TextStyle(
    fontFamily = RidgeType.sans,
    fontSize = 14.sp,
    lineHeight = 21.sp,
    fontWeight = FontWeight.Normal,
)

private val WEIGHT_INFO_STATUS = TextStyle(
    fontFamily = RidgeType.sans,
    fontSize = 14.sp,
    lineHeight = 21.sp,
    fontWeight = FontWeight.Medium,
)
