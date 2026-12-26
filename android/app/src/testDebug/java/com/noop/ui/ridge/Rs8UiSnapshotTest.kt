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
import com.noop.ui.BehaviourProgress
import com.noop.ui.GuideScore
import com.noop.ui.InsightsOutcome
import com.noop.ui.Ridge
import com.noop.ui.RidgeHoursVsNeededCard
import com.noop.ui.RidgeScoringGuideContent
import com.noop.ui.RidgeSleepScoreCard
import com.noop.ui.RidgeWmyProgressEmptyCard
import com.noop.ui.ScoringGuideLink
import com.noop.ui.SleepNeedSplit
import com.noop.ui.SleepScore
import com.noop.ui.SleepScoreReading
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** RS-8 visual snapshots: Sleep Why-last-night RHR + Need breakdown, What moves you progress state, and Vitality guide. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h1500dp-xxhdpi")
class Rs8UiSnapshotTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun sleepWhyLastNightAndNeedBreakdown() {
        val parts = SleepScore.Parts(
            hours = 93.8,
            consistency = 88.0,
            efficiency = 92.0,
            restingHrScore = 60.0,
            rhrEnabled = true,
            sleepingHr = SleepScore.SleepingHrDetail(
                valueBpm = 57,
                baselineBpm = 54.0,
                baselineNights = 30,
                hrScore = 60.0,
                status = SleepScore.RhrStatus.ABOVE,
            ),
        )
        val split = SleepNeedSplit(baseMin = 480.0, effortMin = 3, debtMin = 30)
        compose.setContent {
            Column(Modifier.background(Ridge.bg100).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                RidgeSleepScoreCard(SleepScoreReading(parts.score, parts, rhrEnabled = true), onHow = {})
                RidgeHoursVsNeededCard(
                    sleptMin = 450.0,
                    split = split,
                    baseIsManual = false,
                )
            }
        }
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/rs8_sleep_why_and_need.png")
    }

    @Test
    fun whatMovesYouProgressEmptyState() {
        val progress = listOf(
            BehaviourProgress(
                question = "Did you have caffeine late in the day?",
                label = "Caffeine",
                nWith = 7,
                nWithout = 0,
            ),
            BehaviourProgress(
                question = "Did you drink any alcohol?",
                label = "Alcohol",
                nWith = 3,
                nWithout = 4,
            ),
        )
        compose.setContent {
            Column(Modifier.background(Ridge.bg100).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                RidgeWmyProgressEmptyCard(progress = progress, outcome = InsightsOutcome.Recovery)
            }
        }
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/rs8_wmy_progress.png")
    }

    @Test
    fun guideVitalityPage() {
        ScoringGuideLink.pending = GuideScore.VITALITY
        compose.setContent {
            Column(Modifier.background(Ridge.bg100).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                RidgeScoringGuideContent(initial = null, vm = null)
            }
        }
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/rs8_guide_vitality.png")
    }
}
