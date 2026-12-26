package com.noop.analytics

import com.noop.analytics.PopulationNorms.AgeBand
import com.noop.analytics.PopulationNorms.NormCohort
import com.noop.analytics.PopulationNorms.NormMetric
import com.noop.analytics.PopulationNorms.NormSex
import com.noop.analytics.PopulationNorms.PersonalPosition
import com.noop.analytics.PopulationNorms.RatingLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for bundled, versioned, checksum-verified population & athlete norms (`R2-S7-02`, `R2-S7-03`, `R2-S7-06`).
 */
class PopulationNormsTest {

    @Test
    fun versionAndChecksumMatchPinnedDigest() {
        assertEquals(2, PopulationNorms.VERSION)
        val computed = PopulationNorms.computeChecksum()
        assertEquals("SHA-256 hex digest must be 64 chars", 64, computed.length)
        assertTrue(
            "Bundled norm checksum mismatch: expected=${PopulationNorms.EXPECTED_CHECKSUM} actual=$computed",
            PopulationNorms.verifyChecksum(),
        )
    }

    @Test
    fun everyMetricAndCohortHasNonBlankCitedSourceAndLicence() {
        for (cohort in NormCohort.entries) {
            for (metric in NormMetric.entries) {
                val src = PopulationNorms.sourceFor(metric, cohort)
                assertTrue("${cohort.name}/${metric.name} shortName must not be blank", src.shortName.isNotBlank())
                assertTrue("${cohort.name}/${metric.name} fullCitation must not be blank", src.fullCitation.isNotBlank())
                assertTrue("${cohort.name}/${metric.name} licence must not be blank", src.licence.isNotBlank())
                assertTrue("${cohort.name}/${metric.name} caveat must not be blank", src.caveat.isNotBlank())
            }
        }
        assertTrue(PopulationNorms.DISCLAIMER_TEXT.contains("not medical advice", ignoreCase = true))
    }

    @Test
    fun missingAgeOrSexGatesAllLookups() {
        for (metric in NormMetric.entries) {
            assertNull("null age must gate ${metric.name}", PopulationNorms.lookup(metric, 55.0, null, NormSex.MALE))
            assertNull("under-18 age must gate ${metric.name}", PopulationNorms.lookup(metric, 55.0, 17, NormSex.MALE))
            assertNull("age 0 must gate ${metric.name}", PopulationNorms.lookup(metric, 55.0, 0, NormSex.FEMALE))
            assertNull("null sex must gate ${metric.name}", PopulationNorms.lookup(metric, 55.0, 35, null as NormSex?))
            assertNull("blank raw sex must gate ${metric.name}", PopulationNorms.lookup(metric, 55.0, 35, ""))
            assertNull("unknown raw sex must gate ${metric.name}", PopulationNorms.lookup(metric, 55.0, 35, "other"))
        }
    }

    @Test
    fun nonFiniteValuesReturnNull() {
        assertNull(PopulationNorms.lookup(NormMetric.VO2_MAX, Double.NaN, 35, NormSex.MALE))
        assertNull(PopulationNorms.lookup(NormMetric.RESTING_HR, Double.POSITIVE_INFINITY, 35, NormSex.FEMALE))
        assertNull(PopulationNorms.lookup(NormMetric.HRV_RMSSD, Double.NEGATIVE_INFINITY, 35, NormSex.MALE))
    }

    @Test
    fun ageBandEdgesMapCleanlyAcrossAllAdultAges() {
        assertNull(AgeBand.forAge(null))
        assertNull(AgeBand.forAge(17))
        assertEquals(AgeBand.AGE_18_29, AgeBand.forAge(18))
        assertEquals(AgeBand.AGE_18_29, AgeBand.forAge(29))
        assertEquals(AgeBand.AGE_30_39, AgeBand.forAge(30))
        assertEquals(AgeBand.AGE_30_39, AgeBand.forAge(39))
        assertEquals(AgeBand.AGE_40_49, AgeBand.forAge(40))
        assertEquals(AgeBand.AGE_40_49, AgeBand.forAge(49))
        assertEquals(AgeBand.AGE_50_59, AgeBand.forAge(50))
        assertEquals(AgeBand.AGE_50_59, AgeBand.forAge(59))
        assertEquals(AgeBand.AGE_60_69, AgeBand.forAge(60))
        assertEquals(AgeBand.AGE_60_69, AgeBand.forAge(69))
        assertEquals(AgeBand.AGE_70_PLUS, AgeBand.forAge(70))
        assertEquals(AgeBand.AGE_70_PLUS, AgeBand.forAge(95))
    }

    @Test
    fun everyCohortMetricAgeAndSexStratumHasOrderedBoundsAndValidFractions() {
        val edgeAges = listOf(18, 29, 30, 39, 40, 49, 50, 59, 60, 64, 65, 69, 70, 85)
        for (cohort in NormCohort.entries) {
            for (metric in NormMetric.entries) {
                for (age in edgeAges) {
                    for (sex in NormSex.entries) {
                        val midProbe = when (metric) {
                            NormMetric.DAILY_STEPS -> 9000.0
                            NormMetric.SLEEP_DURATION -> 450.0
                            NormMetric.ACTIVE_MINUTES -> 200.0
                            NormMetric.RESP_RATE -> 15.0
                            else -> 50.0
                        }
                        val res = PopulationNorms.lookup(metric, midProbe, age, sex, cohort = cohort)
                        assertNotNull("$cohort $metric age=$age sex=$sex", res)
                        val b = res!!.band
                        assertTrue("$cohort $metric age=$age sex=$sex displayMin <= typicalLow", b.displayMin <= b.typicalLow)
                        assertTrue("$cohort $metric age=$age sex=$sex typicalLow < typicalHigh", b.typicalLow < b.typicalHigh)
                        assertTrue("$cohort $metric age=$age sex=$sex typicalHigh <= displayMax", b.typicalHigh <= b.displayMax)
                        assertTrue(res.comparisonGroup.isNotBlank())
                        assertTrue(res.markerFraction in 0f..1f)
                        assertTrue(res.bandStartFraction in 0f..1f)
                        assertTrue(res.bandEndFraction in 0f..1f)
                        assertTrue(
                            "$cohort $metric bandStart (${res.bandStartFraction}) < bandEnd (${res.bandEndFraction})",
                            res.bandStartFraction < res.bandEndFraction,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun restingHrScaleIsInvertedSoLowerFitterValuesSitOnTheRight() {
        // Men 30-39 General: displayMin=40, displayMax=96, typicalLow=63, typicalHigh=78
        val fit = PopulationNorms.lookup(NormMetric.RESTING_HR, 40.0, 35, NormSex.MALE, personalRange = 42.0..48.0)!!
        val high = PopulationNorms.lookup(NormMetric.RESTING_HR, 96.0, 35, NormSex.MALE)!!
        val mid = PopulationNorms.lookup(NormMetric.RESTING_HR, 68.0, 35, NormSex.MALE)!!

        assertTrue("RHR must use inverted scale", fit.isInvertedScale)
        assertEquals(96.0, fit.scaleLeftValue, 1e-6)
        assertEquals(40.0, fit.scaleRightValue, 1e-6)
        assertEquals("40 bpm must sit at far RIGHT (1.0f)", 1.0f, fit.markerFraction, 1e-4f)
        assertEquals("96 bpm must sit at far LEFT (0.0f)", 0.0f, high.markerFraction, 1e-4f)
        assertTrue("40 bpm must be to the right of 68 bpm", fit.markerFraction > mid.markerFraction)
        assertTrue("68 bpm must sit inside inverted middle-half band", mid.markerFraction in mid.bandStartFraction..mid.bandEndFraction)
        assertNotNull(fit.personalStartFraction)
        assertNotNull(fit.personalEndFraction)
        assertTrue(
            "Personal range bracket must stay ordered left-to-right on inverted scale",
            fit.personalStartFraction!! < fit.personalEndFraction!!,
        )

        // Higher-is-better metric (VO2 max) stays non-inverted (left < right)
        val vo2 = PopulationNorms.lookup(NormMetric.VO2_MAX, 56.5, 35, NormSex.MALE)!!
        assertFalse("VO2 max must NOT be inverted", vo2.isInvertedScale)
        assertTrue(vo2.scaleLeftValue < vo2.scaleRightValue)
        assertTrue(vo2.markerFraction > vo2.bandEndFraction)
    }

    @Test
    fun lowRestingHrIsNeverWarningAcrossAllCohortsAgesAndSexes() {
        val lowHrValues = listOf(32.0, 36.0, 40.0, 44.0)
        val ages = listOf(18, 25, 35, 45, 55, 65, 75)
        for (cohort in NormCohort.entries) {
            for (age in ages) {
                for (sex in NormSex.entries) {
                    for (hr in lowHrValues) {
                        val res = PopulationNorms.lookup(NormMetric.RESTING_HR, hr, age, sex, cohort = cohort)!!
                        assertFalse(
                            "Low RHR=$hr ($cohort, age=$age, sex=$sex) must NEVER be a warning",
                            res.populationLabel.isWarning,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun cohortsUpdateReferenceBandsAndRatingsDifferently() {
        // 35yo male with 54 bpm RHR and 47 ml/kg/min VO2 max:
        // - General: RHR 54 <= 57 -> Excellent; VO2 47 in 35.9..49.2 -> Typical
        // - Endurance: RHR 54 in 45..57 -> Typical; VO2 47 < 51 -> Below typical
        val rhrGen = PopulationNorms.lookup(NormMetric.RESTING_HR, 54.0, 35, NormSex.MALE, cohort = NormCohort.GENERAL)!!
        val rhrRec = PopulationNorms.lookup(NormMetric.RESTING_HR, 54.0, 35, NormSex.MALE, cohort = NormCohort.RECREATIONAL)!!
        val rhrEnd = PopulationNorms.lookup(NormMetric.RESTING_HR, 54.0, 35, NormSex.MALE, cohort = NormCohort.ENDURANCE)!!
        val rhrStr = PopulationNorms.lookup(NormMetric.RESTING_HR, 54.0, 35, NormSex.MALE, cohort = NormCohort.STRENGTH)!!

        assertEquals(RatingLabel.EXCELLENT, rhrGen.populationLabel)
        assertEquals(RatingLabel.TYPICAL, rhrRec.populationLabel)
        assertEquals(RatingLabel.TYPICAL, rhrEnd.populationLabel)
        assertEquals(RatingLabel.GOOD, rhrStr.populationLabel)

        val vo2Gen = PopulationNorms.lookup(NormMetric.VO2_MAX, 47.0, 35, NormSex.MALE, cohort = NormCohort.GENERAL)!!
        val vo2End = PopulationNorms.lookup(NormMetric.VO2_MAX, 47.0, 35, NormSex.MALE, cohort = NormCohort.ENDURANCE)!!
        assertEquals(RatingLabel.TYPICAL, vo2Gen.populationLabel)
        assertEquals(RatingLabel.BELOW_TYPICAL, vo2End.populationLabel)
        assertTrue(vo2End.comparisonGroup.contains("Endurance athletes"))
        assertTrue(vo2End.source.shortName.contains("De Pauw"))
    }

    @Test
    fun restingHrClassifiesGoodTypicalAndAboveTypical() {
        // Men 30-39 NHANES: p10=57, p25=63, p75=78
        assertEquals(RatingLabel.EXCELLENT, PopulationNorms.lookup(NormMetric.RESTING_HR, 57.0, 35, NormSex.MALE)!!.populationLabel)
        assertEquals(RatingLabel.GOOD, PopulationNorms.lookup(NormMetric.RESTING_HR, 60.0, 35, NormSex.MALE)!!.populationLabel)
        assertEquals(RatingLabel.TYPICAL, PopulationNorms.lookup(NormMetric.RESTING_HR, 63.0, 35, NormSex.MALE)!!.populationLabel)
        assertEquals(RatingLabel.TYPICAL, PopulationNorms.lookup(NormMetric.RESTING_HR, 78.0, 35, NormSex.MALE)!!.populationLabel)
        assertEquals(RatingLabel.BELOW_TYPICAL, PopulationNorms.lookup(NormMetric.RESTING_HR, 82.0, 35, NormSex.MALE)!!.populationLabel)
    }

    @Test
    fun vo2MaxMatchesFriendTable3AndClassifiesEdges() {
        // Men 30-39 FRIEND Table 3: p25=35.9, p75=49.2, p90=56.5
        val below = PopulationNorms.lookup(NormMetric.VO2_MAX, 35.8, 34, NormSex.MALE)!!
        val typical = PopulationNorms.lookup(NormMetric.VO2_MAX, 42.0, 34, NormSex.MALE)!!
        val good = PopulationNorms.lookup(NormMetric.VO2_MAX, 50.0, 34, NormSex.MALE)!!
        val excellent = PopulationNorms.lookup(NormMetric.VO2_MAX, 56.5, 34, NormSex.MALE)!!

        assertEquals(RatingLabel.BELOW_TYPICAL, below.populationLabel)
        assertEquals(RatingLabel.TYPICAL, typical.populationLabel)
        assertEquals(RatingLabel.GOOD, good.populationLabel)
        assertEquals(RatingLabel.EXCELLENT, excellent.populationLabel)
        assertEquals("Men aged 30–39", typical.comparisonGroup)

        // Women 30-39 FRIEND Table 3: p25=25.3, p75=36.1, p90=41.4
        val wGood = PopulationNorms.lookup(NormMetric.VO2_MAX, 38.0, 34, NormSex.FEMALE)!!
        assertEquals(RatingLabel.GOOD, wGood.populationLabel)
        assertEquals("Women aged 30–39", wGood.comparisonGroup)

        // Non-binary uses combined reference midpoint
        val nb = PopulationNorms.lookup(NormMetric.VO2_MAX, 40.0, 34, NormSex.NON_BINARY)!!
        assertEquals("Adults aged 30–39 (combined reference)", nb.comparisonGroup)
        assertEquals((35.9 + 25.3) / 2.0, nb.band.typicalLow, 1e-6)
        assertEquals((49.2 + 36.1) / 2.0, nb.band.typicalHigh, 1e-6)
    }

    @Test
    fun sleepGuidelineRespectsAge65Cutoff() {
        // Age 64: 7–9 h (420–540 min)
        assertEquals(RatingLabel.IN_GUIDELINE, PopulationNorms.lookup(NormMetric.SLEEP_DURATION, 510.0, 64, NormSex.FEMALE)!!.populationLabel)
        assertEquals(RatingLabel.BELOW_TYPICAL, PopulationNorms.lookup(NormMetric.SLEEP_DURATION, 390.0, 64, NormSex.FEMALE)!!.populationLabel)
        // Age 65: 7–8 h (420–480 min)
        assertEquals(RatingLabel.IN_GUIDELINE, PopulationNorms.lookup(NormMetric.SLEEP_DURATION, 450.0, 65, NormSex.FEMALE)!!.populationLabel)
        assertEquals(RatingLabel.TYPICAL, PopulationNorms.lookup(NormMetric.SLEEP_DURATION, 510.0, 65, NormSex.FEMALE)!!.populationLabel)
        assertFalse(PopulationNorms.lookup(NormMetric.SLEEP_DURATION, 510.0, 65, NormSex.FEMALE)!!.populationLabel.isWarning)
    }

    @Test
    fun activeMinutesAndStepsAndBreathingRate() {
        // WHO active minutes: >= 150 min/week is In the guideline
        assertEquals(RatingLabel.IN_GUIDELINE, PopulationNorms.lookup(NormMetric.ACTIVE_MINUTES, 150.0, 40, NormSex.MALE)!!.populationLabel)
        assertEquals(RatingLabel.IN_GUIDELINE, PopulationNorms.lookup(NormMetric.ACTIVE_MINUTES, 340.0, 40, NormSex.MALE)!!.populationLabel)
        assertEquals(RatingLabel.BELOW_TYPICAL, PopulationNorms.lookup(NormMetric.ACTIVE_MINUTES, 120.0, 40, NormSex.MALE)!!.populationLabel)

        // Steps: 8500 is Typical for under 60 (5000–9000), Excellent for 60+ (>= 8000)
        assertEquals(RatingLabel.TYPICAL, PopulationNorms.lookup(NormMetric.DAILY_STEPS, 8500.0, 59, NormSex.MALE)!!.populationLabel)
        assertEquals(RatingLabel.EXCELLENT, PopulationNorms.lookup(NormMetric.DAILY_STEPS, 8500.0, 60, NormSex.MALE)!!.populationLabel)

        // Breathing rate is neutral (never warning)
        val brIn = PopulationNorms.lookup(NormMetric.RESP_RATE, 14.8, 35, NormSex.MALE)!!
        val brLow = PopulationNorms.lookup(NormMetric.RESP_RATE, 10.5, 35, NormSex.MALE)!!
        val brHigh = PopulationNorms.lookup(NormMetric.RESP_RATE, 20.0, 35, NormSex.MALE)!!
        assertEquals(RatingLabel.USUAL_RANGE, brIn.populationLabel)
        assertFalse(brIn.populationLabel.isWarning)
        assertFalse(brLow.populationLabel.isWarning)
        assertFalse(brHigh.populationLabel.isWarning)
    }

    @Test
    fun dualPositionReportsPersonalRangeAlongsidePopulationLabel() {
        val personal = 52.0..58.0
        val within = PopulationNorms.lookup(NormMetric.RESTING_HR, 54.0, 35, NormSex.MALE, personal)!!
        assertEquals(PersonalPosition.NORMAL, within.personalPosition)
        assertEquals(RatingLabel.EXCELLENT, within.populationLabel)

        val above = PopulationNorms.lookup(NormMetric.RESTING_HR, 60.0, 35, NormSex.MALE, personal)!!
        assertEquals(PersonalPosition.ABOVE, above.personalPosition)
        assertEquals(RatingLabel.GOOD, above.populationLabel)

        val below = PopulationNorms.lookup(NormMetric.RESTING_HR, 50.0, 35, NormSex.MALE, personal)!!
        assertEquals(PersonalPosition.BELOW, below.personalPosition)
        assertEquals(RatingLabel.EXCELLENT, below.populationLabel)

        val learning = PopulationNorms.lookup(NormMetric.RESTING_HR, 54.0, 35, NormSex.MALE, null)!!
        assertEquals(PersonalPosition.LEARNING, learning.personalPosition)
    }
}
