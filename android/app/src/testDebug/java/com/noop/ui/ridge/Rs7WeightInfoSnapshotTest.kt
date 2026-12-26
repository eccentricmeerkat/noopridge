package com.noop.ui.ridge

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.noop.data.EffectiveWeight
import com.noop.data.ImportedWeight
import com.noop.data.WhoopRepository
import com.noop.ui.PfStep
import com.noop.ui.Ridge
import com.noop.ui.UnitSystem
import com.noop.ui.WeightInfoDialog
import com.noop.ui.WeightInfoIconButton
import com.noop.ui.WeightInfoPanel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * RS-7-03: Roborazzi snapshot & interaction verification for the Profile Weight info circle
 * ("About weight", >= 44 dp hit target) and Ridge-styled Weight info dialog across imported,
 * entered, imperial, and 130% font-scale states.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h2200dp-xxhdpi")
class Rs7WeightInfoSnapshotTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun weightInfoRowAndDialogVariantsSnapshot() {
        val importedHc = EffectiveWeight.resolve(
            typedWeightKg = 75.0,
            imported = ImportedWeight(78.4, "2026-12-15", WhoopRepository.HEALTH_CONNECT_SOURCE),
        )
        val enteredOnly = EffectiveWeight.resolve(typedWeightKg = 75.0, imported = null)

        compose.setContent {
            val baseDensity = LocalDensity.current
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Ridge.bg100)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                ) {
                    PfStep(
                        label = "Weight",
                        value = "75.0",
                        unit = "kg",
                        decDesc = "Decrease weight",
                        incDesc = "Increase weight",
                        onMinus = {},
                        onPlus = {},
                        labelTrailing = { WeightInfoIconButton(onClick = {}) },
                    )
                }
                WeightInfoPanel(
                    resolved = importedHc,
                    unitSystem = UnitSystem.METRIC,
                    onDismiss = {},
                )
                WeightInfoPanel(
                    resolved = enteredOnly,
                    unitSystem = UnitSystem.METRIC,
                    onDismiss = {},
                )
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.3f),
                ) {
                    WeightInfoPanel(
                        resolved = importedHc,
                        unitSystem = UnitSystem.IMPERIAL,
                        onDismiss = {},
                    )
                }
            }
        }

        compose.onNodeWithContentDescription("About weight")
            .assertExists()
            .assertIsDisplayed()
            .assertWidthIsAtLeast(44.dp)
            .assertHeightIsAtLeast(44.dp)

        compose.onNodeWithText(
            "Right now Noop is using your imported weight of 78.4 kg, from Health Connect.",
        ).assertExists().assertIsDisplayed()
        compose.onNodeWithText(
            "Right now Noop is using the weight you entered.",
        ).assertExists().assertIsDisplayed()
        compose.onNodeWithText(
            "Right now Noop is using your imported weight of 172.8 lb, from Health Connect.",
        ).assertExists().assertIsDisplayed()

        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/rs7_03_weight_info_dialog.png")
    }

    @Test
    fun tappingInfoCircleOpensDialogAndGotItClosesIt() {
        val importedHc = EffectiveWeight.resolve(
            typedWeightKg = 75.0,
            imported = ImportedWeight(78.4, "2026-12-15", WhoopRepository.HEALTH_CONNECT_SOURCE),
        )
        compose.setContent {
            var open by remember { mutableStateOf(false) }
            PfStep(
                label = "Weight",
                value = "75.0",
                unit = "kg",
                decDesc = "Decrease weight",
                incDesc = "Increase weight",
                onMinus = {},
                onPlus = {},
                labelTrailing = { WeightInfoIconButton(onClick = { open = true }) },
            )
            if (open) {
                WeightInfoDialog(
                    resolved = importedHc,
                    unitSystem = UnitSystem.METRIC,
                    onDismiss = { open = false },
                )
            }
        }

        compose.onNodeWithText("Got it", ignoreCase = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("About weight").performClick()
        compose.onNodeWithText("Got it", ignoreCase = true).assertExists().assertIsDisplayed()
        compose.onNodeWithText(
            "Right now Noop is using your imported weight of 78.4 kg, from Health Connect.",
        ).assertExists().assertIsDisplayed()
        compose.onNodeWithText("Got it", ignoreCase = true).performClick()
        compose.onNodeWithText("Got it", ignoreCase = true).assertDoesNotExist()
    }
}
