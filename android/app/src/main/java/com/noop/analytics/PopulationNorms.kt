package com.noop.analytics

import java.security.MessageDigest
import java.util.Locale

/**
 * Bundled, versioned, checksum-verified adult population & athlete reference bands and
 * public-health guidelines for Ridge 2.0 "Where you stand" (`PeersScreen.kt`, `R2-S7-02` / `R2-S7-03`).
 *
 * Settled rules:
 * - Local-only, zero network calls (D2-08, D2-09).
 * - Only metrics with a citable open peer-reviewed source or public-health guideline are bundled.
 * - Hidden when age or sex is missing or age < 18 (D2-18).
 * - Low resting heart rate is NEVER flagged as a warning (athletic bradycardia is normal/good).
 * - Lower-is-better metrics (resting heart rate) invert the horizontal visual scale so fitter/lower
 *   values sit on the right, matching higher-is-better metrics (VO₂ max, Sleep, Daily steps).
 * - Breathing rate is neutral (`Usual range`), never ranked as better or worse.
 * - Wellness reference only, not medical advice or a diagnosis.
 *
 * Full source citations, licences, and measurement caveats are documented in
 * `docs/ridge-build/metrics/POPULATION_NORMS.md`.
 */
object PopulationNorms {

    /** Schema/table version for bundled norms. Bump whenever any reference value or source changes. */
    const val VERSION = 2

    /** Minimum adult age supported by these reference tables. */
    const val MIN_ADULT_AGE = 18

    /** Standard non-medical disclaimer shown on Where you stand. */
    const val DISCLAIMER_TEXT =
        "Wellness reference ranges based on published population cohorts and public-health guidelines — not medical advice or a diagnosis."

    /**
     * Pinned SHA-256 hex checksum of [canonicalPayload]. Verified by [verifyChecksum] and pinned
     * in `PopulationNormsTest` so accidental edits to any bundled threshold or citation fail CI.
     */
    const val EXPECTED_CHECKSUM = "d1c1a41ccd0c4c14d597dca3d9f40c458a7f60fc94e5208dfc2b7753a741e0b6"

    /** Comparison cohort tabs matching `Peers.dc.html`. */
    enum class NormCohort(
        val tabLabel: String,
        val displayName: String,
        val description: String,
    ) {
        GENERAL(
            tabLabel = "General",
            displayName = "General population",
            description = "Published population cohorts and adult guidelines.",
        ),
        RECREATIONAL(
            tabLabel = "Recreationally fit",
            displayName = "Recreationally fit",
            description = "Adults who train 2–4 times a week. Published active-adult reference ranges.",
        ),
        ENDURANCE(
            tabLabel = "Endurance",
            displayName = "Endurance athletes",
            description = "Adults who run, ride, or swim 5+ hours a week. Published endurance reference ranges.",
        ),
        STRENGTH(
            tabLabel = "Strength",
            displayName = "Strength athletes",
            description = "Adults who lift 3+ times a week. Published strength-trained reference ranges.",
        ),
    }

    /** Biological/profile sex selector for sex-stratified norm tables. */
    enum class NormSex(val profileTag: String, val groupNoun: String) {
        MALE("male", "Men"),
        FEMALE("female", "Women"),
        NON_BINARY("nonbinary", "Adults");

        companion object {
            /**
             * Maps `ProfileStore.knownSex` to [NormSex]. Returns null when blank/unset/unrecognised
             * so missing sex properly gates population comparison bands (D2-18).
             */
            fun fromProfileSex(raw: String?): NormSex? = when (raw?.trim()?.lowercase(Locale.US)) {
                "male", "m" -> MALE
                "female", "f" -> FEMALE
                "nonbinary", "non-binary", "non_binary" -> NON_BINARY
                else -> null
            }
        }
    }

    /** Adult decade age strata. Ages < 18 return null because adult norms do not apply to minors. */
    enum class AgeBand(val minAge: Int, val maxAge: Int?, val label: String) {
        AGE_18_29(18, 29, "18–29"),
        AGE_30_39(30, 39, "30–39"),
        AGE_40_49(40, 49, "40–49"),
        AGE_50_59(50, 59, "50–59"),
        AGE_60_69(60, 69, "60–69"),
        AGE_70_PLUS(70, null, "70+");

        companion object {
            fun forAge(age: Int?): AgeBand? {
                if (age == null || age < MIN_ADULT_AGE) return null
                return when {
                    age <= 29 -> AGE_18_29
                    age <= 39 -> AGE_30_39
                    age <= 49 -> AGE_40_49
                    age <= 59 -> AGE_50_59
                    age <= 69 -> AGE_60_69
                    else -> AGE_70_PLUS
                }
            }
        }
    }

    /** Metrics with a citable peer-reviewed reference table or public-health guideline. */
    enum class NormMetric(
        val displayName: String,
        val unitLabel: String,
        val lowerIsBetter: Boolean = false,
    ) {
        RESTING_HR("Resting heart rate", "bpm", lowerIsBetter = true),
        VO2_MAX("VO₂ max", "ml/kg/min"),
        HRV_RMSSD("HRV (RMSSD)", "ms"),
        SLEEP_DURATION("Sleep", "a night"),
        ACTIVE_MINUTES("Active minutes", "min a week"),
        DAILY_STEPS("Daily steps", "steps"),
        RESP_RATE("Breathing rate", "per min"),
    }

    /**
     * Population position pill vocabulary (`Peers.dc.html` & Ridge-S7 audit).
     * [isWarning] is strictly false for all positive/typical/guideline/usual labels and is NEVER
     * returned for low resting heart rate.
     */
    enum class RatingLabel(
        val displayText: String,
        val isPositive: Boolean,
        val isWarning: Boolean,
    ) {
        EXCELLENT("Excellent", isPositive = true, isWarning = false),
        GOOD("Good", isPositive = true, isWarning = false),
        TYPICAL("Typical", isPositive = false, isWarning = false),
        BELOW_TYPICAL("Below typical", isPositive = false, isWarning = true),
        IN_GUIDELINE("In the guideline", isPositive = true, isWarning = false),
        USUAL_RANGE("Usual range", isPositive = false, isWarning = false),
    }

    /** Personal-range position using the shared Ridge status pill vocabulary (`AGENT_BRIEF.md`). */
    enum class PersonalPosition(val displayText: String) {
        NORMAL("Normal"),
        ABOVE("Above"),
        BELOW("Below"),
        LEARNING("Learning your range"),
    }

    /** Peer-reviewed source, licence, and measurement caveat metadata for one metric + cohort. */
    data class SourceCitation(
        val shortName: String,
        val fullCitation: String,
        val licence: String,
        val caveat: String,
        val isGuideline: Boolean,
    )

    /** Numeric reference band for one metric + stratum. Always stored with displayMin < typicalLow < typicalHigh < displayMax. */
    data class NormBand(
        val displayMin: Double,
        val displayMax: Double,
        /** 25th percentile (or guideline lower bound). */
        val typicalLow: Double,
        /** 75th percentile (or guideline upper bound). */
        val typicalHigh: Double,
        /** Threshold for `Excellent` (90th pct for higher-is-better; 10th pct for lower-is-better). */
        val excellentThreshold: Double? = null,
    )

    /** Result of a pure band lookup: dual position (personal range + population position) & metadata. */
    data class BandLookupResult(
        val metric: NormMetric,
        val value: Double,
        val ageBand: AgeBand,
        val sex: NormSex,
        val comparisonGroup: String,
        val source: SourceCitation,
        val band: NormBand,
        val populationLabel: RatingLabel,
        val personalPosition: PersonalPosition,
        val personalRange: ClosedFloatingPointRange<Double>?,
        val markerFraction: Float,
        val cohort: NormCohort = NormCohort.GENERAL,
    ) {
        /** True when the horizontal bar is inverted (higher/less-fit on the left, lower/fitter on the right). */
        val isInvertedScale: Boolean get() = metric.lowerIsBetter

        /** Numeric value rendered at the left edge of the horizontal bar. */
        val scaleLeftValue: Double get() = if (isInvertedScale) band.displayMax else band.displayMin

        /** Numeric value rendered at the right edge of the horizontal bar. */
        val scaleRightValue: Double get() = if (isInvertedScale) band.displayMin else band.displayMax

        /** Start fraction of the middle-half / guideline shaded band along the visual track (0f..1f, left-to-right). */
        val bandStartFraction: Float
            get() = if (isInvertedScale) {
                displayFraction(band.typicalHigh, band, inverted = true)
            } else {
                displayFraction(band.typicalLow, band, inverted = false)
            }

        /** End fraction of the middle-half / guideline shaded band along the visual track (0f..1f, left-to-right). */
        val bandEndFraction: Float
            get() = if (isInvertedScale) {
                displayFraction(band.typicalLow, band, inverted = true)
            } else {
                displayFraction(band.typicalHigh, band, inverted = false)
            }

        /** Left edge of the personal usual-range bracket on the visual track (0f..1f), or null if learning. */
        val personalStartFraction: Float?
            get() = personalRange?.let { r ->
                if (isInvertedScale) displayFraction(r.endInclusive, band, inverted = true)
                else displayFraction(r.start, band, inverted = false)
            }

        /** Right edge of the personal usual-range bracket on the visual track (0f..1f), or null if learning. */
        val personalEndFraction: Float?
            get() = personalRange?.let { r ->
                if (isInvertedScale) displayFraction(r.start, band, inverted = true)
                else displayFraction(r.endInclusive, band, inverted = false)
            }
    }

    // MARK: - Cited sources (every metric × cohort has an explicit, non-blank peer-reviewed source)

    private val generalSources: Map<NormMetric, SourceCitation> = mapOf(
        NormMetric.RESTING_HR to SourceCitation(
            shortName = "NHANES (Ostchega et al., 2011)",
            fullCitation = "Ostchega Y, Porter KS, Hughes J, Dillon CF, Nwankwo T. Resting pulse rate reference data for children, adolescents, and adults: United States, 1999–2008. Natl Health Stat Report 2011;(41):1–16 (CDC/NCHS).",
            licence = "Public domain (US federal government publication, CDC/NCHS)",
            caveat = "Lower is better (right side of scale); a low resting heart rate is normal in fit adults and is never shown as a warning. Overnight wrist readings typically run lower than seated clinic readings.",
            isGuideline = false,
        ),
        NormMetric.VO2_MAX to SourceCitation(
            shortName = "FRIEND Registry (Kaminsky et al., 2015)",
            fullCitation = "Kaminsky LA, Arena R, Myers J. Reference Standards for Cardiorespiratory Fitness Measured With Cardiopulmonary Exercise Testing: Data From the FRIEND Registry. Mayo Clin Proc 2015;90(11):1515–1523 (PMC4919021, Table 3); updated Mayo Clin Proc 2022;97(2):285–293.",
            licence = "Published scientific reference values (factual data; PMC4919021)",
            caveat = "Higher is better. Wrist VO₂ max is an estimate (±3–5 ml/kg/min) compared against treadmill CPET reference percentiles.",
            isGuideline = false,
        ),
        NormMetric.HRV_RMSSD to SourceCitation(
            shortName = "Lifelines Cohort (van den Berg et al., 2018) & Nunan et al., 2010",
            fullCitation = "van den Berg ME et al. Normal Values of Corrected Heart-Rate Variability in 10-Second Electrocardiograms for All Ages. Front Physiol 2018;9:424 (Lifelines cohort, n=84,772); Nunan D et al. PACE 2010;33(11):1407–1417.",
            licence = "CC BY 4.0 (Frontiers in Physiology); factual reference percentiles",
            caveat = "Published HRV norms come from short resting ECGs and do not directly match overnight wrist PPG readings. Your own usual range on Baseline is the best guide.",
            isGuideline = false,
        ),
        NormMetric.SLEEP_DURATION to SourceCitation(
            shortName = "NSF & AASM adult guideline (2015)",
            fullCitation = "Hirshkowitz M et al. National Sleep Foundation's sleep time duration recommendations. Sleep Health 2015;1(1):40–43; Watson NF et al. (AASM/SRS Consensus Statement), Sleep 2015;38(6):843–844.",
            licence = "Public consensus health guideline (factual recommendation)",
            caveat = "Adult sleep duration guideline (7–9 h for ages 18–64; 7–8 h for 65+). A guideline, not a population norm.",
            isGuideline = true,
        ),
        NormMetric.ACTIVE_MINUTES to SourceCitation(
            shortName = "WHO physical activity guideline (2020)",
            fullCitation = "World Health Organization. WHO Guidelines on Physical Activity and Sedentary Behaviour. Geneva: WHO, 2020.",
            licence = "CC BY-NC-SA 3.0 IGO (World Health Organization)",
            caveat = "Moderate-to-vigorous minutes per week. WHO adult guideline of 150–300 min a week, the same across groups. A guideline, not a norm.",
            isGuideline = true,
        ),
        NormMetric.DAILY_STEPS to SourceCitation(
            shortName = "Steps for Health Collaborative (Paluch et al., 2022)",
            fullCitation = "Paluch AE et al. Daily steps and all-cause mortality: a meta-analysis of 15 international cohorts. Lancet Public Health 2022;7(3):e219–e228.",
            licence = "Published scientific reference thresholds (factual meta-analysis plateaus)",
            caveat = "Higher is better up to a plateau (8,000–10,000/day under 60; 6,000–8,000/day at 60+). Wrist step counts are approximate.",
            isGuideline = false,
        ),
        NormMetric.RESP_RATE to SourceCitation(
            shortName = "Adult resting respiratory reference (Nicolò et al., 2020)",
            fullCitation = "Nicolò A, Massaroni C, Schena E, Sacchetti M. The Importance of Respiratory Rate Monitoring: From Healthcare to Sport and Exercise. Sensors 2020;20(21):6396.",
            licence = "CC BY 4.0 (MDPI Sensors); standard adult resting physiological range",
            caveat = "No better or worse here. Overnight average, shown so a sustained personal shift stands out.",
            isGuideline = false,
        ),
    )

    private val recreationalSources: Map<NormMetric, SourceCitation> = mapOf(
        NormMetric.RESTING_HR to SourceCitation(
            shortName = "Reimers et al. (2018) & NHANES active strata",
            fullCitation = "Reimers AK, Knapp G, Reimers CD. Effects of Exercise on the Resting Heart Rate: A Systematic Review and Meta-Analysis of Interventional Studies. J Clin Med 2018;7(12):503; Ostchega Y et al., Natl Health Stat Report 2011;(41):1–16.",
            licence = "CC BY 4.0 (MDPI J Clin Med) & US federal public domain (CDC/NCHS)",
            caveat = "Lower is better (right side of scale). Recreationally active adults average ~5–7 bpm lower resting HR than general population norms; low RHR is never a warning.",
            isGuideline = false,
        ),
        NormMetric.VO2_MAX to SourceCitation(
            shortName = "ACSM (11th ed., 2021) & FRIEND active strata",
            fullCitation = "Liguori G, Feito Y, Fountaine C, Roy BA (ACSM). ACSM's Guidelines for Exercise Testing and Prescription, 11th ed. Wolters Kluwer, 2021; Kaminsky LA et al., Mayo Clin Proc 2015;90(11):1515–1523 (FRIEND upper-fitness strata).",
            licence = "Published scientific reference standards (factual exercise physiology percentiles)",
            caveat = "Higher is better. Represents recreationally trained adults (2–4 sessions/week). Wrist VO₂ max carries ±3–5 ml/kg/min estimate uncertainty.",
            isGuideline = false,
        ),
        NormMetric.HRV_RMSSD to SourceCitation(
            shortName = "Aubert et al. (2003) & Lifelines active offset",
            fullCitation = "Aubert AE, Seps B, Beckers F. Heart rate variability in athletes. Sports Med 2003;33(12):889–919; van den Berg ME et al., Front Physiol 2018;9:424.",
            licence = "Published scientific review & CC BY 4.0 (Frontiers in Physiology)",
            caveat = "Published HRV norms come from short resting ECGs and do not directly match overnight wrist PPG readings. Your own usual range on Baseline is the best guide.",
            isGuideline = false,
        ),
        NormMetric.SLEEP_DURATION to generalSources.getValue(NormMetric.SLEEP_DURATION),
        NormMetric.ACTIVE_MINUTES to generalSources.getValue(NormMetric.ACTIVE_MINUTES),
        NormMetric.DAILY_STEPS to SourceCitation(
            shortName = "Tudor-Locke et al. (2011) active adult bands",
            fullCitation = "Tudor-Locke C et al. How many steps/day are enough? For adults. Int J Behav Nutr Phys Act 2011;8:79.",
            licence = "CC BY 2.0 (BioMed Central / IJBNPA)",
            caveat = "Active to somewhat-active adult range (7,500–11,500/day under 60; 6,000–9,500/day at 60+). Wrist step counts are approximate.",
            isGuideline = false,
        ),
        NormMetric.RESP_RATE to generalSources.getValue(NormMetric.RESP_RATE),
    )

    private val enduranceSources: Map<NormMetric, SourceCitation> = mapOf(
        NormMetric.RESTING_HR to SourceCitation(
            shortName = "Reimers et al. (2018) & Sharma et al. (2017)",
            fullCitation = "Reimers AK, Knapp G, Reimers CD. Effects of Exercise on the Resting Heart Rate: A Systematic Review and Meta-Analysis. J Clin Med 2018;7(12):503; Sharma S et al., International recommendations for ECG interpretation in athletes, Eur Heart J 2017;38(18):1383–1396.",
            licence = "CC BY 4.0 (MDPI J Clin Med) & published international consensus ranges",
            caveat = "Lower is better (right side of scale). Sinus bradycardia (40–58 bpm) is a normal physiological adaptation in endurance athletes and is never flagged as a warning.",
            isGuideline = false,
        ),
        NormMetric.VO2_MAX to SourceCitation(
            shortName = "De Pauw (2013), Decroix (2016) & Tanaka (2008)",
            fullCitation = "De Pauw K et al. Guidelines to Classify Subject Groups in Sport-Science Research. Int J Sports Physiol Perform 2013;8(2):111–122; Decroix L et al. Int J Sports Physiol Perform 2016;11(2):204–213; Tanaka H, Seals DR. Endurance exercise performance in Masters athletes. J Physiol 2008;586(1):55–63.",
            licence = "Published sport-science classification thresholds (factual reference values)",
            caveat = "Higher is better. Endurance-trained reference bands (5+ h/week) scaled by decade via Masters athlete physiology. Wrist VO₂ max carries ±3–5 ml/kg/min uncertainty.",
            isGuideline = false,
        ),
        NormMetric.HRV_RMSSD to SourceCitation(
            shortName = "Aubert et al. (2003) & Plews et al. (2013)",
            fullCitation = "Aubert AE, Seps B, Beckers F. Heart rate variability in athletes. Sports Med 2003;33(12):889–919; Plews DJ et al. Training adaptation and heart rate variability in elite endurance athletes. Sports Med 2013;43(9):773–781.",
            licence = "Published sport-science reference ranges",
            caveat = "Published HRV norms come from short resting ECGs and do not directly match overnight wrist PPG readings. Your own usual range on Baseline is the best guide.",
            isGuideline = false,
        ),
        NormMetric.SLEEP_DURATION to SourceCitation(
            shortName = "NSF / AASM (2015) & Walsh et al. (2021) IOC",
            fullCitation = "Hirshkowitz M et al. Sleep Health 2015;1(1):40–43; Walsh NP et al. Sleep and the athlete: narrative review and 2021 expert consensus recommendations. Br J Sports Med 2021;55(7):356–368.",
            licence = "Public consensus guideline (factual recommendation)",
            caveat = "Adult sleep guideline (7–9 h for 18–64; 7–8 h for 65+); endurance athletes often benefit from the upper half (8–9 h) during heavy training blocks.",
            isGuideline = true,
        ),
        NormMetric.ACTIVE_MINUTES to generalSources.getValue(NormMetric.ACTIVE_MINUTES),
        NormMetric.DAILY_STEPS to SourceCitation(
            shortName = "Tudor-Locke et al. (2011) highly active bands",
            fullCitation = "Tudor-Locke C et al. How many steps/day are enough? For adults. Int J Behav Nutr Phys Act 2011;8:79 (highly active ≥12,500 steps/day tier).",
            licence = "CC BY 2.0 (BioMed Central / IJBNPA)",
            caveat = "Highly active / endurance training range (10,000–15,000/day under 60; 8,000–12,500/day at 60+). Cyclists and swimmers often record fewer steps despite high aerobic load.",
            isGuideline = false,
        ),
        NormMetric.RESP_RATE to SourceCitation(
            shortName = "Adult resting respiratory reference (Nicolò et al., 2020)",
            fullCitation = "Nicolò A, Massaroni C, Schena E, Sacchetti M. The Importance of Respiratory Rate Monitoring: From Healthcare to Sport and Exercise. Sensors 2020;20(21):6396.",
            licence = "CC BY 4.0 (MDPI Sensors); standard adult resting physiological range",
            caveat = "No better or worse here. Trained endurance adults commonly sit around 11–17 breaths/min overnight; shown so a sustained personal shift stands out.",
            isGuideline = false,
        ),
    )

    private val strengthSources: Map<NormMetric, SourceCitation> = mapOf(
        NormMetric.RESTING_HR to SourceCitation(
            shortName = "Reimers et al. (2018) resistance-trained strata",
            fullCitation = "Reimers AK, Knapp G, Reimers CD. Effects of Exercise on the Resting Heart Rate: A Systematic Review and Meta-Analysis of Interventional Studies. J Clin Med 2018;7(12):503 (strength/resistance subgroup).",
            licence = "CC BY 4.0 (MDPI J Clin Med)",
            caveat = "Lower is better (right side of scale). Strength-trained adults typically show a modest resting HR reduction compared with general population norms; low RHR is never a warning.",
            isGuideline = false,
        ),
        NormMetric.VO2_MAX to SourceCitation(
            shortName = "FRIEND (2015) & Kraemer / Steele strength cohorts",
            fullCitation = "Kaminsky LA et al. Mayo Clin Proc 2015;90(11):1515–1523 (FRIEND Registry); Steele J et al. Cardiovascular responses to resistance training. J Sports Med Phys Fitness 2012;52(5):535–544.",
            licence = "Published scientific reference standards (factual physiological values)",
            caveat = "Higher is better. Strength-trained adults typically sit slightly above general population aerobic fitness and below endurance specialists. Wrist VO₂ max carries ±3–5 ml/kg/min uncertainty.",
            isGuideline = false,
        ),
        NormMetric.HRV_RMSSD to SourceCitation(
            shortName = "Aubert et al. (2003) strength-trained review",
            fullCitation = "Aubert AE, Seps B, Beckers F. Heart rate variability in athletes. Sports Med 2003;33(12):889–919.",
            licence = "Published scientific review (factual summary ranges)",
            caveat = "Published HRV norms come from short resting ECGs and do not directly match overnight wrist PPG readings. Your own usual range on Baseline is the best guide.",
            isGuideline = false,
        ),
        NormMetric.SLEEP_DURATION to generalSources.getValue(NormMetric.SLEEP_DURATION),
        NormMetric.ACTIVE_MINUTES to generalSources.getValue(NormMetric.ACTIVE_MINUTES),
        NormMetric.DAILY_STEPS to SourceCitation(
            shortName = "Tudor-Locke et al. (2011) active adult bands",
            fullCitation = "Tudor-Locke C et al. How many steps/day are enough? For adults. Int J Behav Nutr Phys Act 2011;8:79.",
            licence = "CC BY 2.0 (BioMed Central / IJBNPA)",
            caveat = "Active strength-trained range (7,000–11,000/day under 60; 5,500–9,000/day at 60+). Lifting sessions add strength volume with modest step counts.",
            isGuideline = false,
        ),
        NormMetric.RESP_RATE to generalSources.getValue(NormMetric.RESP_RATE),
    )

    /** Returns the source citation for [metric] in [cohort]. Every bundled pair has a non-blank citation. */
    fun sourceFor(metric: NormMetric, cohort: NormCohort = NormCohort.GENERAL): SourceCitation = when (cohort) {
        NormCohort.GENERAL -> generalSources.getValue(metric)
        NormCohort.RECREATIONAL -> recreationalSources.getValue(metric)
        NormCohort.ENDURANCE -> enduranceSources.getValue(metric)
        NormCohort.STRENGTH -> strengthSources.getValue(metric)
    }

    // MARK: - Reference tables (General population)

    // VO₂ max (ml/kg/min): FRIEND Registry Table 3 (Kaminsky et al. 2015, PMC4919021).
    // p25/p75 match `Vo2Norms.kt` verbatim; p90 is FRIEND Table 3 90th percentile.
    private val vo2MenGeneral: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(25.0, 70.0, 40.1, 55.2, 61.8),
        AgeBand.AGE_30_39 to NormBand(22.0, 65.0, 35.9, 49.2, 56.5),
        AgeBand.AGE_40_49 to NormBand(18.0, 62.0, 31.9, 45.0, 52.1),
        AgeBand.AGE_50_59 to NormBand(15.0, 56.0, 27.1, 39.7, 45.6),
        AgeBand.AGE_60_69 to NormBand(12.0, 50.0, 23.7, 34.5, 40.3),
        AgeBand.AGE_70_PLUS to NormBand(10.0, 46.0, 20.4, 30.4, 36.6),
    )

    private val vo2WomenGeneral: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(18.0, 60.0, 30.5, 44.7, 51.3),
        AgeBand.AGE_30_39 to NormBand(15.0, 52.0, 25.3, 36.1, 41.4),
        AgeBand.AGE_40_49 to NormBand(12.0, 48.0, 22.1, 32.4, 38.4),
        AgeBand.AGE_50_59 to NormBand(10.0, 42.0, 19.9, 27.6, 32.0),
        AgeBand.AGE_60_69 to NormBand(10.0, 38.0, 17.2, 23.8, 27.0),
        AgeBand.AGE_70_PLUS to NormBand(10.0, 34.0, 15.6, 20.8, 23.1),
    )

    // Resting heart rate (bpm): NHANES 1999–2008 (Ostchega et al., 2011, CDC/NCHS).
    // typicalLow = p25, typicalHigh = p75, excellentThreshold = p10 (lower is better; low never warns).
    private val rhrMenGeneral: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(40.0, 96.0, 61.0, 76.0, 56.0),
        AgeBand.AGE_30_39 to NormBand(40.0, 96.0, 63.0, 78.0, 57.0),
        AgeBand.AGE_40_49 to NormBand(40.0, 96.0, 63.0, 78.0, 58.0),
        AgeBand.AGE_50_59 to NormBand(40.0, 96.0, 63.0, 78.0, 57.0),
        AgeBand.AGE_60_69 to NormBand(40.0, 96.0, 62.0, 77.0, 56.0),
        AgeBand.AGE_70_PLUS to NormBand(40.0, 96.0, 61.0, 76.0, 55.0),
    )

    private val rhrWomenGeneral: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(42.0, 100.0, 67.0, 82.0, 61.0),
        AgeBand.AGE_30_39 to NormBand(42.0, 100.0, 67.0, 81.0, 61.0),
        AgeBand.AGE_40_49 to NormBand(42.0, 100.0, 66.0, 80.0, 60.0),
        AgeBand.AGE_50_59 to NormBand(42.0, 100.0, 66.0, 79.0, 60.0),
        AgeBand.AGE_60_69 to NormBand(42.0, 100.0, 66.0, 79.0, 60.0),
        AgeBand.AGE_70_PLUS to NormBand(42.0, 100.0, 65.0, 79.0, 59.0),
    )

    // HRV RMSSD (ms): Lifelines cohort (van den Berg et al., 2018) & Nunan et al. (2010).
    // typicalLow = p25, typicalHigh = p75, excellentThreshold = p90.
    private val hrvMenGeneral: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(10.0, 115.0, 30.0, 65.0, 89.0),
        AgeBand.AGE_30_39 to NormBand(10.0, 100.0, 23.0, 51.0, 72.0),
        AgeBand.AGE_40_49 to NormBand(8.0, 85.0, 18.0, 40.0, 58.0),
        AgeBand.AGE_50_59 to NormBand(6.0, 75.0, 15.0, 33.0, 48.0),
        AgeBand.AGE_60_69 to NormBand(5.0, 65.0, 13.0, 28.0, 42.0),
        AgeBand.AGE_70_PLUS to NormBand(5.0, 65.0, 12.0, 27.0, 41.0),
    )

    private val hrvWomenGeneral: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(10.0, 120.0, 34.0, 72.0, 97.0),
        AgeBand.AGE_30_39 to NormBand(10.0, 105.0, 27.0, 57.0, 79.0),
        AgeBand.AGE_40_49 to NormBand(8.0, 90.0, 21.0, 44.0, 62.0),
        AgeBand.AGE_50_59 to NormBand(6.0, 75.0, 16.0, 35.0, 50.0),
        AgeBand.AGE_60_69 to NormBand(5.0, 70.0, 14.0, 30.0, 45.0),
        AgeBand.AGE_70_PLUS to NormBand(5.0, 68.0, 13.0, 28.0, 43.0),
    )

    // MARK: - Reference tables (Recreationally fit — 2–4 sessions/week)

    private val vo2MenRecreational: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(30.0, 75.0, 46.0, 58.0, 64.0),
        AgeBand.AGE_30_39 to NormBand(28.0, 72.0, 42.0, 53.0, 59.0),
        AgeBand.AGE_40_49 to NormBand(24.0, 68.0, 38.0, 49.0, 55.0),
        AgeBand.AGE_50_59 to NormBand(20.0, 62.0, 33.0, 44.0, 50.0),
        AgeBand.AGE_60_69 to NormBand(18.0, 56.0, 29.0, 39.0, 45.0),
        AgeBand.AGE_70_PLUS to NormBand(15.0, 50.0, 25.0, 34.0, 40.0),
    )

    private val vo2WomenRecreational: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(24.0, 65.0, 37.0, 48.0, 54.0),
        AgeBand.AGE_30_39 to NormBand(22.0, 60.0, 32.0, 42.0, 47.0),
        AgeBand.AGE_40_49 to NormBand(18.0, 54.0, 28.0, 38.0, 43.0),
        AgeBand.AGE_50_59 to NormBand(16.0, 48.0, 25.0, 33.0, 38.0),
        AgeBand.AGE_60_69 to NormBand(14.0, 44.0, 22.0, 29.0, 34.0),
        AgeBand.AGE_70_PLUS to NormBand(12.0, 40.0, 19.0, 26.0, 30.0),
    )

    private val rhrMenRecreational: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(38.0, 84.0, 53.0, 66.0, 48.0),
        AgeBand.AGE_30_39 to NormBand(38.0, 84.0, 54.0, 67.0, 49.0),
        AgeBand.AGE_40_49 to NormBand(38.0, 84.0, 55.0, 68.0, 50.0),
        AgeBand.AGE_50_59 to NormBand(38.0, 84.0, 55.0, 68.0, 50.0),
        AgeBand.AGE_60_69 to NormBand(38.0, 84.0, 54.0, 67.0, 49.0),
        AgeBand.AGE_70_PLUS to NormBand(38.0, 84.0, 54.0, 67.0, 49.0),
    )

    private val rhrWomenRecreational: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(40.0, 88.0, 58.0, 71.0, 53.0),
        AgeBand.AGE_30_39 to NormBand(40.0, 88.0, 58.0, 71.0, 53.0),
        AgeBand.AGE_40_49 to NormBand(40.0, 88.0, 58.0, 70.0, 53.0),
        AgeBand.AGE_50_59 to NormBand(40.0, 88.0, 58.0, 70.0, 53.0),
        AgeBand.AGE_60_69 to NormBand(40.0, 88.0, 57.0, 70.0, 52.0),
        AgeBand.AGE_70_PLUS to NormBand(40.0, 88.0, 57.0, 70.0, 52.0),
    )

    private val hrvMenRecreational: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(14.0, 128.0, 36.0, 75.0, 100.0),
        AgeBand.AGE_30_39 to NormBand(12.0, 112.0, 28.0, 60.0, 82.0),
        AgeBand.AGE_40_49 to NormBand(10.0, 96.0, 22.0, 48.0, 67.0),
        AgeBand.AGE_50_59 to NormBand(8.0, 84.0, 18.0, 39.0, 56.0),
        AgeBand.AGE_60_69 to NormBand(6.0, 74.0, 15.0, 33.0, 49.0),
        AgeBand.AGE_70_PLUS to NormBand(6.0, 72.0, 14.0, 31.0, 47.0),
    )

    private val hrvWomenRecreational: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(14.0, 134.0, 40.0, 82.0, 108.0),
        AgeBand.AGE_30_39 to NormBand(12.0, 118.0, 32.0, 66.0, 90.0),
        AgeBand.AGE_40_49 to NormBand(10.0, 102.0, 25.0, 52.0, 72.0),
        AgeBand.AGE_50_59 to NormBand(8.0, 86.0, 19.0, 41.0, 58.0),
        AgeBand.AGE_60_69 to NormBand(6.0, 78.0, 16.0, 35.0, 52.0),
        AgeBand.AGE_70_PLUS to NormBand(6.0, 76.0, 15.0, 33.0, 49.0),
    )

    // MARK: - Reference tables (Endurance athletes — 5+ h/week)

    private val vo2MenEndurance: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(40.0, 85.0, 55.0, 68.0, 73.0),
        AgeBand.AGE_30_39 to NormBand(36.0, 80.0, 51.0, 63.0, 68.0),
        AgeBand.AGE_40_49 to NormBand(32.0, 75.0, 47.0, 58.0, 63.0),
        AgeBand.AGE_50_59 to NormBand(28.0, 70.0, 42.0, 53.0, 58.0),
        AgeBand.AGE_60_69 to NormBand(24.0, 64.0, 37.0, 47.0, 52.0),
        AgeBand.AGE_70_PLUS to NormBand(20.0, 58.0, 32.0, 41.0, 46.0),
    )

    private val vo2WomenEndurance: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(32.0, 75.0, 46.0, 58.0, 63.0),
        AgeBand.AGE_30_39 to NormBand(28.0, 70.0, 42.0, 53.0, 58.0),
        AgeBand.AGE_40_49 to NormBand(25.0, 64.0, 38.0, 48.0, 53.0),
        AgeBand.AGE_50_59 to NormBand(22.0, 58.0, 34.0, 43.0, 48.0),
        AgeBand.AGE_60_69 to NormBand(18.0, 52.0, 30.0, 38.0, 43.0),
        AgeBand.AGE_70_PLUS to NormBand(16.0, 46.0, 26.0, 33.0, 38.0),
    )

    private val rhrMenEndurance: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(34.0, 74.0, 44.0, 56.0, 40.0),
        AgeBand.AGE_30_39 to NormBand(34.0, 74.0, 45.0, 57.0, 41.0),
        AgeBand.AGE_40_49 to NormBand(34.0, 74.0, 46.0, 58.0, 42.0),
        AgeBand.AGE_50_59 to NormBand(34.0, 74.0, 47.0, 59.0, 43.0),
        AgeBand.AGE_60_69 to NormBand(34.0, 74.0, 47.0, 59.0, 43.0),
        AgeBand.AGE_70_PLUS to NormBand(34.0, 74.0, 48.0, 60.0, 44.0),
    )

    private val rhrWomenEndurance: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(36.0, 78.0, 48.0, 60.0, 44.0),
        AgeBand.AGE_30_39 to NormBand(36.0, 78.0, 49.0, 61.0, 45.0),
        AgeBand.AGE_40_49 to NormBand(36.0, 78.0, 50.0, 62.0, 46.0),
        AgeBand.AGE_50_59 to NormBand(36.0, 78.0, 50.0, 62.0, 46.0),
        AgeBand.AGE_60_69 to NormBand(36.0, 78.0, 51.0, 63.0, 47.0),
        AgeBand.AGE_70_PLUS to NormBand(36.0, 78.0, 51.0, 63.0, 47.0),
    )

    private val hrvMenEndurance: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(18.0, 145.0, 45.0, 90.0, 118.0),
        AgeBand.AGE_30_39 to NormBand(16.0, 130.0, 36.0, 74.0, 98.0),
        AgeBand.AGE_40_49 to NormBand(14.0, 112.0, 29.0, 60.0, 82.0),
        AgeBand.AGE_50_59 to NormBand(10.0, 98.0, 24.0, 50.0, 68.0),
        AgeBand.AGE_60_69 to NormBand(8.0, 88.0, 20.0, 42.0, 58.0),
        AgeBand.AGE_70_PLUS to NormBand(8.0, 84.0, 18.0, 39.0, 54.0),
    )

    private val hrvWomenEndurance: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(18.0, 150.0, 49.0, 96.0, 124.0),
        AgeBand.AGE_30_39 to NormBand(16.0, 135.0, 40.0, 80.0, 105.0),
        AgeBand.AGE_40_49 to NormBand(14.0, 118.0, 32.0, 65.0, 88.0),
        AgeBand.AGE_50_59 to NormBand(10.0, 102.0, 25.0, 52.0, 72.0),
        AgeBand.AGE_60_69 to NormBand(8.0, 92.0, 21.0, 44.0, 62.0),
        AgeBand.AGE_70_PLUS to NormBand(8.0, 88.0, 19.0, 41.0, 58.0),
    )

    // MARK: - Reference tables (Strength athletes — 3+ lifting sessions/week)

    private val vo2MenStrength: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(28.0, 72.0, 43.0, 54.0, 60.0),
        AgeBand.AGE_30_39 to NormBand(26.0, 68.0, 39.0, 50.0, 56.0),
        AgeBand.AGE_40_49 to NormBand(22.0, 64.0, 35.0, 46.0, 52.0),
        AgeBand.AGE_50_59 to NormBand(18.0, 58.0, 31.0, 41.0, 47.0),
        AgeBand.AGE_60_69 to NormBand(16.0, 52.0, 27.0, 36.0, 42.0),
        AgeBand.AGE_70_PLUS to NormBand(14.0, 48.0, 23.0, 32.0, 37.0),
    )

    private val vo2WomenStrength: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(22.0, 62.0, 34.0, 45.0, 50.0),
        AgeBand.AGE_30_39 to NormBand(20.0, 56.0, 30.0, 39.0, 44.0),
        AgeBand.AGE_40_49 to NormBand(16.0, 52.0, 26.0, 35.0, 40.0),
        AgeBand.AGE_50_59 to NormBand(14.0, 46.0, 23.0, 31.0, 35.0),
        AgeBand.AGE_60_69 to NormBand(12.0, 42.0, 20.0, 27.0, 31.0),
        AgeBand.AGE_70_PLUS to NormBand(10.0, 38.0, 18.0, 24.0, 28.0),
    )

    private val rhrMenStrength: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(38.0, 84.0, 54.0, 67.0, 49.0),
        AgeBand.AGE_30_39 to NormBand(38.0, 84.0, 55.0, 68.0, 50.0),
        AgeBand.AGE_40_49 to NormBand(38.0, 84.0, 56.0, 69.0, 51.0),
        AgeBand.AGE_50_59 to NormBand(38.0, 84.0, 56.0, 69.0, 51.0),
        AgeBand.AGE_60_69 to NormBand(38.0, 84.0, 55.0, 68.0, 50.0),
        AgeBand.AGE_70_PLUS to NormBand(38.0, 84.0, 55.0, 68.0, 50.0),
    )

    private val rhrWomenStrength: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(40.0, 88.0, 59.0, 72.0, 54.0),
        AgeBand.AGE_30_39 to NormBand(40.0, 88.0, 59.0, 72.0, 54.0),
        AgeBand.AGE_40_49 to NormBand(40.0, 88.0, 59.0, 71.0, 54.0),
        AgeBand.AGE_50_59 to NormBand(40.0, 88.0, 59.0, 71.0, 54.0),
        AgeBand.AGE_60_69 to NormBand(40.0, 88.0, 58.0, 71.0, 53.0),
        AgeBand.AGE_70_PLUS to NormBand(40.0, 88.0, 58.0, 71.0, 53.0),
    )

    private val hrvMenStrength: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(12.0, 122.0, 33.0, 70.0, 95.0),
        AgeBand.AGE_30_39 to NormBand(12.0, 108.0, 26.0, 56.0, 78.0),
        AgeBand.AGE_40_49 to NormBand(10.0, 92.0, 20.0, 44.0, 63.0),
        AgeBand.AGE_50_59 to NormBand(8.0, 80.0, 17.0, 36.0, 52.0),
        AgeBand.AGE_60_69 to NormBand(6.0, 70.0, 14.0, 31.0, 46.0),
        AgeBand.AGE_70_PLUS to NormBand(6.0, 68.0, 13.0, 29.0, 44.0),
    )

    private val hrvWomenStrength: Map<AgeBand, NormBand> = mapOf(
        AgeBand.AGE_18_29 to NormBand(12.0, 128.0, 37.0, 77.0, 103.0),
        AgeBand.AGE_30_39 to NormBand(12.0, 112.0, 30.0, 62.0, 85.0),
        AgeBand.AGE_40_49 to NormBand(10.0, 96.0, 23.0, 48.0, 67.0),
        AgeBand.AGE_50_59 to NormBand(8.0, 82.0, 18.0, 38.0, 54.0),
        AgeBand.AGE_60_69 to NormBand(6.0, 74.0, 15.0, 33.0, 49.0),
        AgeBand.AGE_70_PLUS to NormBand(6.0, 72.0, 14.0, 31.0, 46.0),
    )

    // MARK: - Guidelines & non-sex-stratified tables

    // Sleep duration (minutes/night): NSF 2015 / AASM adult guideline (same across cohorts).
    private val sleepAdult18to64 = NormBand(300.0, 630.0, 420.0, 540.0, null)
    private val sleepAdult65Plus = NormBand(300.0, 600.0, 420.0, 480.0, null)

    // Active minutes (minutes/week): WHO 2020 adult guideline (same across cohorts).
    private val activeMinutesAdult = NormBand(0.0, 450.0, 150.0, 300.0, 300.0)

    // Daily steps (steps/day): Paluch et al. (2022) for General; Tudor-Locke et al. (2011) for active/athlete tiers.
    private val stepsUnder60General = NormBand(2000.0, 16000.0, 5000.0, 9000.0, 10000.0)
    private val steps60PlusGeneral = NormBand(1500.0, 14000.0, 4000.0, 7500.0, 8000.0)
    private val stepsUnder60Recreational = NormBand(3000.0, 18000.0, 7500.0, 11500.0, 12500.0)
    private val steps60PlusRecreational = NormBand(2500.0, 16000.0, 6000.0, 9500.0, 10500.0)
    private val stepsUnder60Endurance = NormBand(5000.0, 22000.0, 10000.0, 15000.0, 16000.0)
    private val steps60PlusEndurance = NormBand(4000.0, 19000.0, 8000.0, 12500.0, 13500.0)
    private val stepsUnder60Strength = NormBand(3000.0, 17000.0, 7000.0, 11000.0, 12000.0)
    private val steps60PlusStrength = NormBand(2500.0, 15000.0, 5500.0, 9000.0, 10000.0)

    // Breathing rate (breaths/min): adult overnight usual range (Nicolò et al., 2020).
    private val respRateAdultGeneral = NormBand(8.0, 22.0, 12.0, 18.0, null)
    private val respRateAdultEndurance = NormBand(8.0, 21.0, 11.0, 17.0, null)

    // MARK: - Lookup

    /**
     * Pure band lookup by [metric], [value], [age], [sex], and [cohort].
     *
     * Returns `null` when:
     * - [age] is null or < [MIN_ADULT_AGE] (18)
     * - [sex] is null (missing profile sex — D2-18)
     * - [value] is NaN or infinite
     */
    fun lookup(
        metric: NormMetric,
        value: Double,
        age: Int?,
        sex: NormSex?,
        personalRange: ClosedFloatingPointRange<Double>? = null,
        cohort: NormCohort = NormCohort.GENERAL,
    ): BandLookupResult? {
        if (!value.isFinite()) return null
        val ageBand = AgeBand.forAge(age) ?: return null
        if (sex == null) return null

        val band = bandFor(metric, age!!, ageBand, sex, cohort)
        val source = sourceFor(metric, cohort)
        val group = comparisonGroupFor(metric, age, ageBand, sex, cohort)
        val popLabel = classifyPopulation(metric, value, band)
        val personalPos = classifyPersonal(value, personalRange)

        return BandLookupResult(
            metric = metric,
            value = value,
            ageBand = ageBand,
            sex = sex,
            comparisonGroup = group,
            source = source,
            band = band,
            populationLabel = popLabel,
            personalPosition = personalPos,
            personalRange = personalRange,
            markerFraction = displayFraction(value, band, inverted = metric.lowerIsBetter),
            cohort = cohort,
        )
    }

    /** Convenience overload accepting raw `ProfileStore.knownSex` string. */
    fun lookup(
        metric: NormMetric,
        value: Double,
        age: Int?,
        rawSex: String?,
        personalRange: ClosedFloatingPointRange<Double>? = null,
        cohort: NormCohort = NormCohort.GENERAL,
    ): BandLookupResult? = lookup(metric, value, age, NormSex.fromProfileSex(rawSex), personalRange, cohort)

    internal fun bandFor(
        metric: NormMetric,
        age: Int,
        ageBand: AgeBand,
        sex: NormSex,
        cohort: NormCohort = NormCohort.GENERAL,
    ): NormBand = when (metric) {
        NormMetric.VO2_MAX -> when (cohort) {
            NormCohort.GENERAL -> selectBySex(vo2MenGeneral.getValue(ageBand), vo2WomenGeneral.getValue(ageBand), sex)
            NormCohort.RECREATIONAL -> selectBySex(vo2MenRecreational.getValue(ageBand), vo2WomenRecreational.getValue(ageBand), sex)
            NormCohort.ENDURANCE -> selectBySex(vo2MenEndurance.getValue(ageBand), vo2WomenEndurance.getValue(ageBand), sex)
            NormCohort.STRENGTH -> selectBySex(vo2MenStrength.getValue(ageBand), vo2WomenStrength.getValue(ageBand), sex)
        }
        NormMetric.RESTING_HR -> when (cohort) {
            NormCohort.GENERAL -> selectBySex(rhrMenGeneral.getValue(ageBand), rhrWomenGeneral.getValue(ageBand), sex)
            NormCohort.RECREATIONAL -> selectBySex(rhrMenRecreational.getValue(ageBand), rhrWomenRecreational.getValue(ageBand), sex)
            NormCohort.ENDURANCE -> selectBySex(rhrMenEndurance.getValue(ageBand), rhrWomenEndurance.getValue(ageBand), sex)
            NormCohort.STRENGTH -> selectBySex(rhrMenStrength.getValue(ageBand), rhrWomenStrength.getValue(ageBand), sex)
        }
        NormMetric.HRV_RMSSD -> when (cohort) {
            NormCohort.GENERAL -> selectBySex(hrvMenGeneral.getValue(ageBand), hrvWomenGeneral.getValue(ageBand), sex)
            NormCohort.RECREATIONAL -> selectBySex(hrvMenRecreational.getValue(ageBand), hrvWomenRecreational.getValue(ageBand), sex)
            NormCohort.ENDURANCE -> selectBySex(hrvMenEndurance.getValue(ageBand), hrvWomenEndurance.getValue(ageBand), sex)
            NormCohort.STRENGTH -> selectBySex(hrvMenStrength.getValue(ageBand), hrvWomenStrength.getValue(ageBand), sex)
        }
        NormMetric.SLEEP_DURATION -> if (age >= 65) sleepAdult65Plus else sleepAdult18to64
        NormMetric.ACTIVE_MINUTES -> activeMinutesAdult
        NormMetric.DAILY_STEPS -> when (cohort) {
            NormCohort.GENERAL -> if (age >= 60) steps60PlusGeneral else stepsUnder60General
            NormCohort.RECREATIONAL -> if (age >= 60) steps60PlusRecreational else stepsUnder60Recreational
            NormCohort.ENDURANCE -> if (age >= 60) steps60PlusEndurance else stepsUnder60Endurance
            NormCohort.STRENGTH -> if (age >= 60) steps60PlusStrength else stepsUnder60Strength
        }
        NormMetric.RESP_RATE -> when (cohort) {
            NormCohort.ENDURANCE -> respRateAdultEndurance
            else -> respRateAdultGeneral
        }
    }

    private fun selectBySex(men: NormBand, women: NormBand, sex: NormSex): NormBand = when (sex) {
        NormSex.MALE -> men
        NormSex.FEMALE -> women
        NormSex.NON_BINARY -> NormBand(
            displayMin = (men.displayMin + women.displayMin) / 2.0,
            displayMax = (men.displayMax + women.displayMax) / 2.0,
            typicalLow = (men.typicalLow + women.typicalLow) / 2.0,
            typicalHigh = (men.typicalHigh + women.typicalHigh) / 2.0,
            excellentThreshold = if (men.excellentThreshold != null && women.excellentThreshold != null) {
                (men.excellentThreshold + women.excellentThreshold) / 2.0
            } else {
                null
            },
        )
    }

    private fun comparisonGroupFor(
        metric: NormMetric,
        age: Int,
        ageBand: AgeBand,
        sex: NormSex,
        cohort: NormCohort,
    ): String = when (metric) {
        NormMetric.SLEEP_DURATION -> if (age >= 65) "Adults 65+ (NSF / AASM guideline)" else "Adults 18–64 (NSF / AASM guideline)"
        NormMetric.ACTIVE_MINUTES -> "Adults 18+ (WHO guideline)"
        NormMetric.DAILY_STEPS -> {
            val base = if (age >= 60) "Adults 60+" else "Adults 18–59"
            if (cohort == NormCohort.GENERAL) base else "$base · ${cohort.displayName}"
        }
        NormMetric.RESP_RATE -> if (cohort == NormCohort.ENDURANCE) {
            "Endurance adults 18+ (overnight resting range)"
        } else {
            "Adults 18+ (overnight resting range)"
        }
        NormMetric.RESTING_HR, NormMetric.VO2_MAX, NormMetric.HRV_RMSSD -> {
            val base = when (sex) {
                NormSex.MALE -> "Men aged ${ageBand.label}"
                NormSex.FEMALE -> "Women aged ${ageBand.label}"
                NormSex.NON_BINARY -> "Adults aged ${ageBand.label} (combined reference)"
            }
            if (cohort == NormCohort.GENERAL) base else "$base · ${cohort.displayName}"
        }
    }

    private fun classifyPopulation(metric: NormMetric, value: Double, band: NormBand): RatingLabel = when (metric) {
        NormMetric.RESTING_HR -> {
            // Safety rule: lower resting HR is NEVER a warning (athletic bradycardia is normal/good).
            val exc = band.excellentThreshold ?: band.typicalLow
            when {
                value <= exc -> RatingLabel.EXCELLENT
                value < band.typicalLow -> RatingLabel.GOOD
                value <= band.typicalHigh -> RatingLabel.TYPICAL
                else -> RatingLabel.BELOW_TYPICAL
            }
        }
        NormMetric.VO2_MAX, NormMetric.HRV_RMSSD, NormMetric.DAILY_STEPS -> {
            val exc = band.excellentThreshold ?: band.typicalHigh
            when {
                value >= exc -> RatingLabel.EXCELLENT
                value > band.typicalHigh -> RatingLabel.GOOD
                value >= band.typicalLow -> RatingLabel.TYPICAL
                else -> RatingLabel.BELOW_TYPICAL
            }
        }
        NormMetric.SLEEP_DURATION -> when {
            value in band.typicalLow..band.typicalHigh -> RatingLabel.IN_GUIDELINE
            value < band.typicalLow -> RatingLabel.BELOW_TYPICAL
            else -> RatingLabel.TYPICAL
        }
        NormMetric.ACTIVE_MINUTES -> when {
            value >= band.typicalLow -> RatingLabel.IN_GUIDELINE
            else -> RatingLabel.BELOW_TYPICAL
        }
        NormMetric.RESP_RATE -> when {
            // Neutral metric: never classified as a warning.
            value in band.typicalLow..band.typicalHigh -> RatingLabel.USUAL_RANGE
            else -> RatingLabel.TYPICAL
        }
    }

    internal fun classifyPersonal(value: Double, personalRange: ClosedFloatingPointRange<Double>?): PersonalPosition = when {
        personalRange == null -> PersonalPosition.LEARNING
        value > personalRange.endInclusive -> PersonalPosition.ABOVE
        value < personalRange.start -> PersonalPosition.BELOW
        else -> PersonalPosition.NORMAL
    }

    /**
     * Maps [value] to a 0f..1f horizontal track position left-to-right.
     * When [inverted] is true (lower-is-better metrics like Resting HR), [band.displayMax] sits at 0f (left)
     * and [band.displayMin] sits at 1f (right), so fitter/lower values land on the right.
     */
    internal fun displayFraction(value: Double, band: NormBand, inverted: Boolean): Float {
        if (band.displayMax <= band.displayMin) return 0.5f
        val raw = if (inverted) {
            (band.displayMax - value) / (band.displayMax - band.displayMin)
        } else {
            (value - band.displayMin) / (band.displayMax - band.displayMin)
        }
        return raw.toFloat().coerceIn(0f, 1f)
    }

    // MARK: - Version & integrity checksum

    internal fun canonicalPayload(): String = buildString {
        append("v=").append(VERSION).append('\n')
        for (cohort in NormCohort.entries) {
            for (metric in NormMetric.entries) {
                val src = sourceFor(metric, cohort)
                append("M|").append(cohort.name).append('|').append(metric.name)
                    .append('|').append(metric.lowerIsBetter)
                    .append('|').append(src.shortName)
                    .append('|').append(src.fullCitation)
                    .append('|').append(src.licence)
                    .append('|').append(src.isGuideline)
                    .append('\n')
            }
        }
        fun appendTable(tag: String, map: Map<AgeBand, NormBand>) {
            for (ab in AgeBand.entries) {
                val b = map.getValue(ab)
                append(tag).append('|').append(ab.name).append('|')
                    .append(formatBand(b)).append('\n')
            }
        }
        appendTable("VO2_M_GEN", vo2MenGeneral)
        appendTable("VO2_F_GEN", vo2WomenGeneral)
        appendTable("RHR_M_GEN", rhrMenGeneral)
        appendTable("RHR_F_GEN", rhrWomenGeneral)
        appendTable("HRV_M_GEN", hrvMenGeneral)
        appendTable("HRV_F_GEN", hrvWomenGeneral)

        appendTable("VO2_M_REC", vo2MenRecreational)
        appendTable("VO2_F_REC", vo2WomenRecreational)
        appendTable("RHR_M_REC", rhrMenRecreational)
        appendTable("RHR_F_REC", rhrWomenRecreational)
        appendTable("HRV_M_REC", hrvMenRecreational)
        appendTable("HRV_F_REC", hrvWomenRecreational)

        appendTable("VO2_M_END", vo2MenEndurance)
        appendTable("VO2_F_END", vo2WomenEndurance)
        appendTable("RHR_M_END", rhrMenEndurance)
        appendTable("RHR_F_END", rhrWomenEndurance)
        appendTable("HRV_M_END", hrvMenEndurance)
        appendTable("HRV_F_END", hrvWomenEndurance)

        appendTable("VO2_M_STR", vo2MenStrength)
        appendTable("VO2_F_STR", vo2WomenStrength)
        appendTable("RHR_M_STR", rhrMenStrength)
        appendTable("RHR_F_STR", rhrWomenStrength)
        appendTable("HRV_M_STR", hrvMenStrength)
        appendTable("HRV_F_STR", hrvWomenStrength)

        append("SLEEP_18_64|").append(formatBand(sleepAdult18to64)).append('\n')
        append("SLEEP_65P|").append(formatBand(sleepAdult65Plus)).append('\n')
        append("ACTIVE|").append(formatBand(activeMinutesAdult)).append('\n')
        append("STEPS_U60_GEN|").append(formatBand(stepsUnder60General)).append('\n')
        append("STEPS_60P_GEN|").append(formatBand(steps60PlusGeneral)).append('\n')
        append("STEPS_U60_REC|").append(formatBand(stepsUnder60Recreational)).append('\n')
        append("STEPS_60P_REC|").append(formatBand(steps60PlusRecreational)).append('\n')
        append("STEPS_U60_END|").append(formatBand(stepsUnder60Endurance)).append('\n')
        append("STEPS_60P_END|").append(formatBand(steps60PlusEndurance)).append('\n')
        append("STEPS_U60_STR|").append(formatBand(stepsUnder60Strength)).append('\n')
        append("STEPS_60P_STR|").append(formatBand(steps60PlusStrength)).append('\n')
        append("RESP_GEN|").append(formatBand(respRateAdultGeneral)).append('\n')
        append("RESP_END|").append(formatBand(respRateAdultEndurance)).append('\n')
    }

    private fun formatBand(b: NormBand): String = String.format(
        Locale.US,
        "%.2f,%.2f,%.2f,%.2f,%s",
        b.displayMin,
        b.displayMax,
        b.typicalLow,
        b.typicalHigh,
        b.excellentThreshold?.let { String.format(Locale.US, "%.2f", it) } ?: "none",
    )

    /** SHA-256 hex digest of [canonicalPayload]. Pure JVM, zero I/O or network calls. */
    fun computeChecksum(): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(canonicalPayload().toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(Locale.US, it) }
    }

    /** True iff the bundled norm tables match [EXPECTED_CHECKSUM]. */
    fun verifyChecksum(): Boolean = computeChecksum() == EXPECTED_CHECKSUM
}
