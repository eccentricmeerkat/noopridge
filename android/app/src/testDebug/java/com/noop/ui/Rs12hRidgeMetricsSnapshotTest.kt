package com.noop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.noop.R
import com.noop.ui.ridge.RidgeBackButton
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** RS-12h visual verification snapshot for Ridge Metrics (`RidgeMetrics.dc.html`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h1800dp-xhdpi")
class Rs12hRidgeMetricsSnapshotTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun rs12hRidgeMetricsBoard() {
        compose.setContent {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Ridge.bg100)
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RidgeBackButton(onClick = {}, description = stringResource(R.string.nav_hub))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.ridge_metrics_title), style = RidgeType.titleLg, color = Ridge.ink)
                        Text(stringResource(R.string.ridge_metrics_sub), style = RidgeType.bodySm, color = Ridge.inkMuted)
                    }
                }
                RidgeMetricsBody(
                    initialOpenGroups = setOf(RidgeMetricGroup.CORE),
                    initialOpenKinds = true,
                    onOpenMetric = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/rs12h_ridge_metrics.png")
    }
}
