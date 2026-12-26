package com.noop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.R
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import com.noop.ui.ridge.RidgeEyebrow

/**
 * Ridge-S3 (`NextPass.dc.html`): placeholder screen for Ridge 2.0 routes that are wired in the Hub and
 * deep-link table ahead of their owning sprint (S4–S12), so there are zero dead taps.
 */
@Composable
fun NextPassScreen(
    featureTitle: String? = null,
    onBackToHub: () -> Unit,
    onGoToToday: () -> Unit,
) {
    ScreenScaffold(title = null, subtitle = null) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Ridge.space4, vertical = Ridge.space8),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Ridge.space4),
        ) {
            Spacer(Modifier.height(Ridge.space6))
            LiquidOrb(
                fraction = 0.30,
                display = " ",
                liquid = RidgeLiquid.REST,
                diameter = 128.dp,
            )
            if (!featureTitle.isNullOrBlank()) {
                RidgeEyebrow(featureTitle)
            }
            Text(
                text = stringResource(R.string.next_pass_title),
                style = RidgeType.titleLg.copy(fontSize = 32.sp, lineHeight = 36.sp),
                color = Ridge.ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.next_pass_body),
                style = RidgeType.body.copy(lineHeight = 23.sp),
                color = Ridge.inkMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 290.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Ridge.space2),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                RidgeButton(
                    text = stringResource(R.string.next_pass_back_hub),
                    onClick = onBackToHub,
                    modifier = Modifier.fillMaxWidth(),
                    kind = RidgeButtonKind.Primary,
                )
                RidgeButton(
                    text = stringResource(R.string.next_pass_go_today),
                    onClick = onGoToToday,
                    modifier = Modifier.fillMaxWidth(),
                    kind = RidgeButtonKind.Secondary,
                )
            }
        }
    }
}
