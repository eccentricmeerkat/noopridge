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
import com.noop.analytics.BehaviorEffect
import com.noop.analytics.DoseCurvePoint
import com.noop.analytics.DoseResponse
import com.noop.analytics.DosedBehavior
import com.noop.analytics.RankedEffect
import com.noop.analytics.ScoreConfidence
import com.noop.ui.CompareMetric
import com.noop.ui.CompareRange
import com.noop.ui.CompareSeries
import com.noop.ui.DoseCardData
import com.noop.ui.InsightsOutcome
import com.noop.ui.Ridge
import com.noop.ui.RidgeCompareRangeRow
import com.noop.ui.RidgeDoseResponseCard
import com.noop.ui.RidgeDualAxisCompareCard
import com.noop.ui.RidgeFitCard
import com.noop.ui.RidgeMoverCard
import com.noop.ui.RidgeSignalPickerRow
import com.noop.ui.TemperatureUnit
import com.noop.ui.UnitSystem
import com.noop.ui.computeCompareShiftSummary
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** RS-12p2 visual snapshot: S12-aligned Insights Compare (A/B picker, pill bar, dual-axis chart, fit card) and What moves you (mover & dose-response cards). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h2400dp-xxhdpi")
class Rs12p2InsightsWmySnapshotTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun compareAndWhatMovesYou() {
        val hrv = CompareMetric("hrv", "HRV", "Charge", "ms", "my-whoop", 0)
        val sleep = CompareMetric("sleep_total_min", "Sleep", "Rest", "min", "my-whoop", 0)
        val start = LocalDate.of(2026, 8, 22)
        val rowsA = (0 until 30).map { i ->
            start.plusDays(i.toLong()).toString() to (42.0 + (i % 7) * 2.5 + if (i % 3 == 0) 3.0 else -1.0)
        }
        val rowsB = (0 until 30).map { i ->
            start.plusDays(i.toLong()).toString() to (400.0 + (i % 7) * 14.0 + if (i % 4 == 0) 12.0 else -6.0)
        }
        val seriesA = CompareSeries(hrv, Ridge.dataHrv, rowsA)
        val seriesB = CompareSeries(sleep, Ridge.brand, rowsB)
        val summary = computeCompareShiftSummary(hrv, sleep, rowsA, rowsB, shiftDays = 0)

        val mover = RankedEffect(
            behavior = "Alcohol",
            outcome = "Charge",
            lag = 1,
            effect = BehaviorEffect(
                behavior = "Alcohol",
                outcome = "Charge",
                meanWith = 48.0,
                meanWithout = 57.0,
                delta = -9.0,
                pctChange = -15.8,
                nWith = 18,
                nWithout = 41,
                cohensD = -0.82,
                pApprox = 0.004,
                significant = true,
            ),
            confidence = ScoreConfidence.SOLID,
        )

        val doseCard = DoseCardData(
            behavior = DosedBehavior.ALCOHOL,
            response = DoseResponse(
                behavior = DosedBehavior.ALCOHOL,
                outcome = "Charge",
                perUnit = -4.0,
                userSlope = -4.2,
                priorSlope = -3.8,
                weight = 0.72,
                nUser = 18,
                priorDominated = false,
                contradictsPrior = false,
                confidence = ScoreConfidence.SOLID,
                curve = listOf(
                    DoseCurvePoint(0, 0.0),
                    DoseCurvePoint(1, -3.0),
                    DoseCurvePoint(2, -7.0),
                    DoseCurvePoint(3, -12.0),
                    DoseCurvePoint(4, -16.0),
                ),
            ),
            latestOutcome = 57.0,
        )

        compose.setContent {
            Column(
                Modifier.background(Ridge.bg100).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                RidgeSignalPickerRow(
                    metricA = hrv,
                    colorA = Ridge.dataHrv,
                    metricB = sleep,
                    colorB = Ridge.brand,
                    unitSystem = UnitSystem.METRIC,
                    tempUnit = TemperatureUnit.CELSIUS,
                    onPickA = {},
                    onPickB = {},
                )
                RidgeCompareRangeRow(selected = CompareRange.Month, onSelect = {})
                RidgeDualAxisCompareCard(
                    seriesA = seriesA,
                    seriesB = seriesB,
                    summary = summary,
                    range = CompareRange.Month,
                    anyWidened = false,
                    unitSystem = UnitSystem.METRIC,
                    tempUnit = TemperatureUnit.CELSIUS,
                )
                RidgeFitCard(summary = summary)
                RidgeMoverCard(r = mover, outcome = InsightsOutcome.Recovery)
                RidgeDoseResponseCard(card = doseCard)
            }
        }
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/rs12p2_compare_wmy.png")
    }
}
