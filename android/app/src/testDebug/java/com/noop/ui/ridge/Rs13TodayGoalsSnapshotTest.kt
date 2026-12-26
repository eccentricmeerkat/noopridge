package com.noop.ui.ridge

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.noop.ui.DataPendingNote
import com.noop.ui.FrostedCalibratingCard
import com.noop.ui.LocalGlassCards
import com.noop.ui.Ridge
import com.noop.ui.ScoreState
import com.noop.ui.ScoreStateNote
import com.noop.ui.TodayAlertCards
import com.noop.ui.TodayAlertsState
import com.noop.ui.WeeklyReviewHeroCard
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * RS-13 (#2, #3, #4): shrunk weekly review calendar icon set to report date (20 Dec),
 * frosted-blur calibrating cards while a new strap is syncing, and frosted-blur + amber-glow vitals warning.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h1600dp-xxhdpi")
class Rs13TodayGoalsSnapshotTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun rs13TodayGoalsPolish() {
        compose.setContent {
            CompositionLocalProvider(LocalGlassCards provides true) {
                Column(
                    modifier = Modifier
                        .background(Ridge.bg100)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // RS-13 #2: Goals Weekly Review hero card with 30% smaller calendar icon on report date (20 Dec)
                    WeeklyReviewHeroCard(
                        onTrackCount = 3,
                        totalCount = 4,
                        daysLeft = 4,
                        paused = false,
                        reportDate = LocalDate.of(2026, 12, 20),
                        onClick = {},
                    )

                    // RS-13 #3: Two calibrating cards on Today with frosted blur while a new strap is syncing
                    FrostedCalibratingCard(frosted = true) {
                        ScoreStateNote(ScoreState.Calibrating(nightsRemaining = 3))
                    }
                    FrostedCalibratingCard(frosted = true) {
                        DataPendingNote(
                            title = "Live now — your scores are building",
                            body = "Wear the strap through your first few nights to establish your personal baseline.",
                        )
                    }

                    // RS-13 #4: Vitals warning cards with frosted blur and Ridge amber (#e8b84f) gradient glow
                    TodayAlertCards(
                        state = TodayAlertsState(listOf("Resp Rate", "Skin Temp"), null),
                        onOpenVitals = {},
                    )
                    TodayAlertCards(
                        state = TodayAlertsState(listOf("Resp Rate", "Skin Temp"), "Resting HR +6 bpm, HRV −24%"),
                        onOpenVitals = {},
                    )
                }
            }
        }
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/rs13_today_goals.png")
    }
}
