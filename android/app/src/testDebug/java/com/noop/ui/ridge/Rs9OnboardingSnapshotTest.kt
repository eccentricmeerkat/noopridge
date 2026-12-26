package com.noop.ui.ridge

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.noop.ui.HoursAsleepChart
import com.noop.ui.Ridge
import com.noop.ui.RidgeHoursAsleepCard
import com.noop.ui.RidgeHoursVsNeededCard
import com.noop.ui.SleepNeedSplit
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

import com.noop.ui.HistorySource
import com.noop.ui.RidgeAboutYouStep
import com.noop.ui.RidgeBringHistoryStep
import com.noop.ui.RidgeCoachStep
import com.noop.ui.RidgeFirstNightsStep
import com.noop.ui.RidgeSynthesisStep
import androidx.compose.runtime.Composable

/** RS-9: the V2 first-run steps 5 and 8 to 11 (`Onboarding.dc.html`), on a tall screen so the whole page shows. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h1500dp-xhdpi")
class Rs9OnboardingSnapshotTest {

    @get:Rule val compose = createComposeRule()

    private fun capture(name: String, content: @Composable () -> Unit) {
        compose.setContent { content() }
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/rs9_onboarding_$name.png")
    }

    @Test
    fun plan() = capture("plan") { RidgeSynthesisStep(4, 11, onBack = {}, onNext = {}) }

    @Test
    fun history() = capture("history") {
        RidgeBringHistoryStep(
            7, 11, busy = true, statusText = null, healthConnectAvailable = true,
            working = HistorySource.NUTRITION, done = setOf(HistorySource.WHOOP), onTap = {}, onBack = {}, onNext = {}, onSkip = {},
        )
    }

    @Test
    fun aboutYou() = capture("about_you") { RidgeAboutYouStep(8, 11, onBack = {}, onNext = {}, onSkip = {}) }

    @Test
    fun sage() = capture("sage") { RidgeCoachStep(9, 11, onBack = {}, onNext = {}, onSkip = {}) }

    @Test
    fun firstNights() = capture("first_nights") { RidgeFirstNightsStep(10, 11, onBack = {}, onFinish = {}) }
}
