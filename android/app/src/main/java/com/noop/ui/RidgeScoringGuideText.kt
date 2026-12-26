package com.noop.ui

// RS-3g: the words of "How your numbers work", one entry per score, in the page's three parts: what it measures, how it's
// captured and what it means. Each statement of method is checked against the code that does it, so change them together.
// The layout follows ScoringGuide.dc.html; where the board's words and the app's calculation differed, the app wins.
// English only (owner, 27 Nov 2026).

/** Everything the page shows for one score. [bands] is empty where the app has no threshold of its own to quote. */
internal class GuideContent(
    val score: GuideScore,
    val title: String,
    val scale: String,
    val intro: String,
    val measures: String,
    val captured: String,
    val means: String,
    val note: String,
    val inputs: List<String>,
    val liquid: RidgeLiquid,
    val bands: List<GuideBand> = emptyList(),
)

internal const val GUIDE_CONFIDENCE =
    "A Calibrating tag means NOOP doesn’t have enough data yet, or the number isn’t final, so it can still move a lot. " +
        "Charge needs 4 nights to start, and your normal ranges become personal after 14 tracked nights. Without the tag a " +
        "number is still an estimate."

internal fun guideContent(score: GuideScore): GuideContent = when (score) {
    GuideScore.READINESS -> GuideContent(
        score, "Readiness", "0–100 · how ready you are now",
        intro = "Readiness blends this morning’s Charge and Rest, then comes down as you build Effort.",
        measures = "How ready you are right now to take on more today.",
        captured = "Each morning it blends Charge (80%) and Rest (20%): Charge to the power 0.8 times Rest to the power 0.2. " +
            "Rest also feeds into Charge, so it counts twice. Effort then takes off up to half, reached at your Effort target: " +
            "86 with a Charge of 67 or more, 67 from 34 to 66, and 48 below 34. The score moves halfway to a new reading every " +
            "15 minutes, and the word changes once it is 2 points past an edge.",
        means = "A higher category leaves more room to train. Today shows the word without a number; past days and the Trends " +
            "calendar use the morning figure.",
        note = "NOOP’s own weights, not validated against how ready people felt. Not medical advice.",
        inputs = listOf("Charge", "Rest", "Effort", "Effort target"),
        liquid = RidgeLiquid.CHARGE, bands = ScoringGuideBands.readiness(),
    )
    GuideScore.CHARGE -> GuideContent(
        score, "Charge", "0–100 · how recovered your body is",
        intro = "Charge reads your overnight signals and tells you how recovered you are this morning.",
        measures = "How recovered your body is this morning, from 0 to 100.",
        captured = "From last night: HRV, which counts most, then resting heart rate, sleep, breathing rate and skin temperature. " +
            "Your heart signals, breathing and skin temperature are compared with your own baseline, which gives recent nights " +
            "more weight. A signal that’s missing is left out. Charge needs 4 nights before it starts. " +
            "Tomorrow’s Charge forecast on Insights anchors halfway between your 14-calendar-day Charge average (after any baseline reset) " +
            "and your last 3 nights, then adjusts for planned sleep against your personal sleep need and today’s Effort against your " +
            "prior 14 days (before 18:00, low Effort never inflates the forecast).",
        means = "Higher means your body is better placed for strain today. It sets the Effort target in Today’s plan.",
        note = "An estimate, not a diagnosis.",
        inputs = listOf("HRV", "Resting HR", "Sleep performance", "Respiratory rate", "Skin temperature"),
        liquid = RidgeLiquid.CHARGE, bands = ScoringGuideBands.chargeShown(),
    )
    GuideScore.EFFORT -> GuideContent(
        score, "Effort", "0–100 · cardiovascular load today",
        intro = "Effort grows with time at a raised heart rate and gets harder to climb the higher you go.",
        measures = "How much cardiovascular load you’ve built so far today, from 0 to 100.",
        captured = "From your heart rate, using zones between your resting and maximum heart rate; harder zones count for more. " +
            "Steps and active energy set a floor for long, easy activity. By default a new day starts when you fall asleep; " +
            "you can choose midnight in Settings.",
        means = "A higher number means a harder day. It isn’t good or bad on its own: match it to your Charge.",
        note = "A training estimate, not a diagnosis.",
        inputs = listOf("Heart rate", "HR zones", "Duration", "Resting and max HR", "Steps and energy"),
        liquid = RidgeLiquid.EFFORT, bands = ScoringGuideBands.effort(),
    )
    GuideScore.REST -> GuideContent(
        score, "Rest", "0–100 · last night’s sleep",
        intro = "Rest is mostly how long you slept, with how well you slept alongside.",
        measures = "Last night’s sleep, as a score from 0 to 100.",
        captured = "From the sleep NOOP detects. Half is time asleep against a fixed 8 hours, not your personal need; 20% is sleep " +
            "efficiency and 20% deep and REM sleep. The last 10% is set aside for consistency, but at present every night gets " +
            "the same 5 points for it. An imported WHOOP sleep performance is shown instead for any day that has one.",
        means = "Higher means a fuller night. Rest also feeds into Charge and Readiness.",
        note = "A sleep estimate, not a diagnosis.",
        inputs = listOf("Time asleep", "8-hour target", "Efficiency", "Deep and REM sleep"),
        liquid = RidgeLiquid.REST, bands = ScoringGuideBands.rest(),
    )
    GuideScore.SLEEP_SCORE -> GuideContent(
        score, "Sleep score", "0–100 · how well you slept",
        intro = "Sleep score is how well a night went, measured against your own need, routine and sleeping heart rate.",
        measures = "How well last night went, from 0 to 100.",
        captured = "45% is time asleep against what you needed going into that night: your base need, plus extra for a high-Effort " +
            "day, plus part of your sleep debt; sleeping past need adds nothing. 20% is how close your bed and wake times were across " +
            "that night and the three before; a two-hour spread scores nothing, and it needs at least two of those three. 20% is " +
            "efficiency, the share of your time in bed that you were asleep. The final 15% compares your lowest overnight sleeping heart " +
            "rate against your own 14-night baseline once at least 14 nights are logged: lower heart rate is never penalised, elevated " +
            "heart rate reduces the score by up to 15 points, and missing or poor HR data drops this component and re-weights the rest " +
            "rather than scoring zero.",
        means = "Higher means a fuller, steadier, less broken night with calm sleeping heart rate. Earlier versions of NOOP’s Rest " +
            "and Sleep score ignored heart rate; Sleep score now includes sleeping heart rate after 14 nights, while Rest (which feeds " +
            "Charge and Readiness) stays unchanged.",
        note = "NOOP’s own weights, not validated. Sleep stress isn’t included. Not medical advice.",
        inputs = listOf("Time asleep", "Sleep need", "Bed and wake times", "Efficiency", "Sleeping heart rate"),
        liquid = RidgeLiquid.NIGHT,
    )
    GuideScore.STRESS -> GuideContent(
        score, "Stress", "0–3 · against your last 30 days",
        intro = "Stress compares your resting heart rate and HRV with your own recent days.",
        measures = "Load on your nervous system, estimated on a 0–3 scale.",
        captured = "The day’s score sets its resting heart rate and HRV against the 30 days before. A higher heart rate or lower " +
            "HRV raises it, and 1.5 is your usual. A stored daily stress value is used when there is one. The hour-by-hour line " +
            "on the Stress page is a separate read, which leaves out hours when motion data shows you were moving.",
        means = "Higher means your signals sit further from your usual in the strained direction. They can’t tell physical load " +
            "from mental load or illness.",
        note = "Not a diagnosis.",
        inputs = listOf("Resting HR", "HRV", "Previous 30 days"),
        liquid = RidgeLiquid.CHARGE, bands = ScoringGuideBands.stress(),
    )
    GuideScore.DEBT -> GuideContent(
        score, "Sleep debt", "time owed · last 14 tracked nights",
        intro = "Sleep debt is a running balance, not a verdict on one night.",
        measures = "The sleep you still owe, worked out over your last 14 nights with sleep data.",
        captured = "Night by night, NOOP keeps 60% of yesterday’s debt and adds what you slept short of your base need: " +
            "the median of your last 90 days of nights between 5 and 10 hours (8 hours with fewer than 7). Extra sleep repays " +
            "it minute for minute, up to 90 minutes a night, and it never passes 6 hours. A nap lowers the next day’s need, " +
            "never today’s debt. An imported WHOOP debt is used for its own day. Tonight’s Sleep needed adds 25% of your debt.",
        means = "Lower is better. A rising balance means your recent nights have fallen short of your need; because 25% of it " +
            "is added to tonight’s Sleep needed, 2 hours of debt adds 30 minutes rather than 2 full hours.",
        note = "A sleep estimate, not a diagnosis.",
        inputs = listOf("90-day base need", "Time asleep", "Naps", "6h cap", "25% payback"),
        liquid = RidgeLiquid.REST,
    )
    GuideScore.SLEEP_NEED -> GuideContent(
        score, "Sleep need", "hours · your nightly target",
        intro = "Your base sleep need starts at an age-based floor and only adjusts upward automatically — or you can set it yourself in Profile.",
        measures = "How much sleep your body asks for as a base target, and what tonight’s target adds on top.",
        captured = "Automatic base need has a floor of 8 hours for adults (9 hours under 18). With at least 7 tracked nights in the " +
            "last 21 days, NOOP takes your upper-quartile (75th-percentile) sleep length, floored at 8 hours and capped at 9h 30m — " +
            "so shorter sleepers stay at 8 hours automatically unless they set a manual Sleep need in Profile (5 to 12 hours). " +
            "Tonight’s Sleep needed, shown on Today, Sleep and Trends, is the median of your last 90 days of nights instead, " +
            "plus 25% of your sleep debt, less any nap taken today.",
        means = "If your base need stays at 8h 00m, your recent upper-quartile nights are 8 hours or less; set a manual target in Profile if you naturally need less or more.",
        note = "An estimate from your own nights, not a medical target.",
        inputs = listOf("Last 21 nights", "8h adult floor", "Profile override", "90-day median", "25% sleep debt", "Today’s naps"),
        liquid = RidgeLiquid.REST,
    )
    GuideScore.VO2 -> GuideContent(
        score, "VO₂ max", "ml/kg/min · an estimate",
        intro = "Estimated weekly. Treat small changes as noise and watch the longer trend.",
        measures = "An estimate of how much oxygen your body can use at full effort.",
        captured = "It is worked out, not measured, and doesn’t use pace or GPS. With a waist measurement in your profile it uses " +
            "age, sex, waist, resting heart rate and how active your last week was. Without one it uses your resting heart rate " +
            "and a maximum heart rate predicted from your age. It needs your age, sex and at least 4 nights of resting heart rate.",
        means = "Higher generally points to better aerobic fitness. A wrist estimate can be well off for any one person.",
        note = "A fitness estimate, not a diagnosis.",
        inputs = listOf("Resting HR", "Age", "Sex", "Waist (optional)", "Activity (with waist)"),
        liquid = RidgeLiquid.REST,
    )
    GuideScore.VITALITY -> GuideContent(
        score, "Vitality", "0–100 · weekly wellness balance",
        intro = "Vitality turns how your recent habits compare with reference ranges into a 0 to 100 score.",
        measures = "A weekly summary of how your recovery, sleep and movement signals sit against age-based references, from 0 to 100.",
        captured = "Updated weekly every Saturday from your last 7 days: median resting heart rate, average sleep duration, how " +
            "steady your sleep lengths are, median HRV for your age, and average daily steps. At least 3 of the 5 are needed. " +
            "A score of 50 puts your Body Age level with your calendar age, shifting by 2.5 points for each year younger or older.",
        means = "Higher means your recent week leans healthier than the population reference for your age. Watch the longer trend " +
            "rather than one week on its own.",
        note = "An estimate from your own baseline, not a medical measure.",
        inputs = listOf("Resting HR (7d median)", "Sleep hours (7d mean)", "Sleep regularity (7d)", "HRV (7d median)", "Steps (7d mean)"),
        liquid = RidgeLiquid.CHARGE,
    )
    GuideScore.BODY_AGE -> GuideContent(
        score, "Body age", "years · an estimate",
        intro = "Body age turns how a few of your measures compare with reference values into years.",
        measures = "An estimate of the age your recent measures resemble.",
        captured = "Updated weekly from your last 7 days: resting heart rate, hours of sleep, how regular your sleep is, HRV for " +
            "your age, and steps. It needs your age and at least 3 of those 5.",
        means = "Below your calendar age means these measures look better than their references; above means worse. It is a rough " +
            "guide, not your biological age.",
        note = "A model estimate, not a clinical measurement.",
        inputs = listOf("Resting HR", "Sleep hours", "Sleep regularity", "HRV", "Steps"),
        liquid = RidgeLiquid.REST,
    )
    GuideScore.FIT_AGE -> GuideContent(
        score, "Fitness age", "years · a fitness comparison",
        intro = "Fitness age compares your resting heart rate and activity with a reference person of your age.",
        measures = "The age that matches your recent aerobic-fitness signals.",
        captured = "Updated weekly from your last 7 days: your typical resting heart rate, and how many days reached an Effort of " +
            "30 or more and how high they went. It needs your age, sex and at least 4 nights of resting heart rate. It doesn’t " +
            "use your VO₂ max figure.",
        means = "Below your calendar age suggests better aerobic fitness than the reference. Allow about 5 years either way; it is " +
            "not a biological age.",
        note = "A fitness estimate, not a diagnosis.",
        inputs = listOf("Resting HR", "Active days", "Age", "Sex"),
        liquid = RidgeLiquid.REST,
    )
    GuideScore.BASELINES -> GuideContent(
        score, "Your normal", "HRV, resting HR, breathing, skin temperature",
        intro = "Your normal comes from your own nights, not from other people’s.",
        measures = "Your usual range for HRV, resting heart rate, breathing rate and skin temperature.",
        captured = "The ranges here and on charts come from your last 60 tracked nights, the average plus or minus one standard " +
            "deviation, from night 14. Before then HRV, resting heart rate and breathing use a general range.",
        means = "A reading inside your range is usual for you. Vital signs and Today’s alert use a wider range that favours recent " +
            "nights, so they can differ from a chart. Charge has its own baseline and compares each night with it.",
        note = "Your own ranges, not a medical reference.",
        inputs = listOf("Overnight readings", "Last 60 tracked nights", "Personal from night 14"),
        liquid = RidgeLiquid.CHARGE,
    )
    GuideScore.WHAT_MOVES_YOU -> GuideContent(
        score, "What moves you", "5+ Yes & 5+ No days · personal patterns",
        intro = "What moves you compares nights after you log a behaviour against nights after you explicitly log that you didn’t.",
        measures = "How much each logged behaviour tends to line up with your Charge, Rest, HRV and resting heart rate.",
        captured = "NOOP pairs your journal entries (and caffeine logs) with your outcomes on the same day, the next morning and " +
            "two mornings later. Only days where you explicitly log ‘Yes’ or ‘No’ are included — unlogged days are skipped so " +
            "missing days never count as ‘No’. A behaviour needs at least 5 days with and 5 days without before it appears, and " +
            "p < 0.05 is marked statistically significant.",
        means = "A shift shows an association in your own data, not proof of cause. Small samples can swing easily; watch " +
            "patterns that stay steady as you log more days.",
        note = "Association in your own data, not proof of cause or medical advice.",
        inputs = listOf("Journal ‘Yes’ days (5+)", "Journal ‘No’ days (5+)", "Caffeine log", "Same-day to +2d outcomes"),
        liquid = RidgeLiquid.CHARGE,
    )

    // --- RS-12h: additional Ridge Metrics guide pages (each verified against code) ---
    GuideScore.TIME_ASLEEP -> GuideContent(
        score, "Time asleep", "hours · excluding awake time",
        intro = "Time asleep counts only the minutes you were actually asleep, not the minutes you spent lying awake in bed.",
        measures = "Total sleep duration for the main night (plus naps shown separately), in hours and minutes.",
        captured = "Derived from the strap’s overnight heart rate, heart-rate variability and motion via NOOP’s sleep stager, " +
            "or read from an imported sleep session. Awake epochs inside the sleep window are excluded.",
        means = "Higher is better up to your personal sleep need. Sleeping well past your need adds little, while falling short builds sleep debt.",
        note = "A wrist-based sleep estimate, not polysomnography.",
        inputs = listOf("Overnight HR & HRV", "Wrist motion", "Imported sleep sessions"),
        liquid = RidgeLiquid.REST,
    )
    GuideScore.SLEEP_STAGES -> GuideContent(
        score, "Sleep stages", "Light, Deep, REM & Awake",
        intro = "Sleep stages break your night into Light, Deep (slow-wave), REM and Awake periods.",
        measures = "How much of your night was spent in each stage, in minutes and as a share of the night.",
        captured = "NOOP’s sleep stager classifies overnight epochs from heart-rate patterns, HRV and wrist movement, or displays " +
            "stage totals imported from WHOOP or Health Connect.",
        means = "Higher Deep and REM shares generally support physical repair and memory consolidation, while lower awake time is better. " +
            "Wrist staging is less exact than a sleep lab, so watch multi-night trends.",
        note = "An estimate from wrist signals, not clinical sleep staging.",
        inputs = listOf("Heart rate", "HRV", "Wrist motion", "Imported stage totals"),
        liquid = RidgeLiquid.NIGHT,
    )
    GuideScore.SLEEP_EFFICIENCY -> GuideContent(
        score, "Sleep efficiency", "0–100% · share of time in bed",
        intro = "Sleep efficiency is the percentage of time in bed that you actually spent asleep.",
        measures = "Time asleep divided by total time in bed (asleep plus awake time in the sleep window), expressed as a percentage.",
        captured = "Computed from the detected or imported sleep window’s total sleep duration and awake duration. " +
            "Efficiency feeds directly into both Rest (20%) and Sleep score (20%).",
        means = "Higher is better. Above 85% is typical for good sleepers; lower values reflect frequent awakenings or long stretches lying awake.",
        note = "A sleep estimate, not a clinical diagnosis.",
        inputs = listOf("Time asleep", "Time in bed", "Awake epochs"),
        liquid = RidgeLiquid.REST,
    )
    GuideScore.SLEEP_CONSISTENCY -> GuideContent(
        score, "Sleep consistency", "0–100% · schedule steadiness",
        intro = "Sleep consistency tracks how steady your bedtime and wake time are from night to night.",
        measures = "How closely last night’s bed and wake times matched the three nights before it.",
        captured = "Compares last night’s local bed and wake times against the preceding 3 nights (needing at least 2 of those 3). " +
            "A spread of two hours or more scores zero; tighter timing scores higher. Consistency makes up 20% of Sleep score.",
        means = "Higher is better. Going to bed and waking near the same times anchors your circadian rhythm and supports steadier deep and REM sleep.",
        note = "Based on detected or edited main-night bed and wake times.",
        inputs = listOf("Last night’s bed & wake", "Prior 3 nights (2+ needed)"),
        liquid = RidgeLiquid.REST,
    )
    GuideScore.SLEEPING_HR -> GuideContent(
        score, "Sleeping heart rate", "bpm · overnight heart rate",
        intro = "Sleeping heart rate shows how hard your heart worked while you slept.",
        measures = "Your heart rate overnight during sleep, in beats per minute.",
        captured = "Computed from the strap’s overnight optical heart-rate samples during your detected sleep window. " +
            "Sleep score also compares your lowest sleeping heart rate against your 14-night baseline (15% weight once 14 nights are logged).",
        means = "Lower is better, judged against your own baseline. A calm sleeping heart rate points to smooth recovery; an elevated rate " +
            "often follows late meals, alcohol, stress or heavy training.",
        note = "An optical wrist reading, not a medical ECG.",
        inputs = listOf("Overnight HR stream", "Sleep window", "14-night baseline"),
        liquid = RidgeLiquid.CHARGE,
    )
    GuideScore.HRV -> GuideContent(
        score, "HRV", "ms (rMSSD) · overnight recovery",
        intro = "HRV measures the millisecond variation between consecutive heartbeats while you sleep.",
        measures = "Overnight root-mean-square of successive beat-to-beat differences (rMSSD), in milliseconds.",
        captured = "Calculated from beat-to-beat RR intervals captured by the strap during sleep, filtering out motion and artefacts. " +
            "Compared against your own EWMA baseline (14-night center half-life) for Charge and your 60-night normal band on charts.",
        means = "Higher is better, judged against your own baseline. Readings above your normal usually signal strong recovery; " +
            "a run of lower nights is a sign to ease off. HRV is highly individual — compare with yourself, not other people.",
        note = "Overnight rMSSD estimate from wrist PPG, not a clinical ECG.",
        inputs = listOf("Overnight RR intervals", "Artefact filtering", "Personal baseline"),
        liquid = RidgeLiquid.CHARGE,
    )
    GuideScore.RESTING_HR -> GuideContent(
        score, "Resting heart rate", "bpm · lowest steady overnight rate",
        intro = "Resting heart rate is your lowest steady heart rate during sleep.",
        measures = "The lowest sustained heart rate overnight, in beats per minute.",
        captured = "Extracted from your strap’s overnight heart-rate stream during deep, still sleep (or imported from WHOOP / Health Connect). " +
            "Compared against your own baseline in Charge, Stress, Vitality, Fitness age and VO₂ max.",
        means = "Lower is better, judged against your own baseline. Long-term drops often track improving aerobic fitness, while a sudden " +
            "rise of a few beats can flag illness, poor sleep, alcohol, or accumulated fatigue.",
        note = "An estimate from wrist PPG, not a medical device reading.",
        inputs = listOf("Overnight HR stream", "Personal baseline"),
        liquid = RidgeLiquid.CHARGE,
    )
    GuideScore.HEART_RATE -> GuideContent(
        score, "Heart rate", "bpm · live from the strap",
        intro = "Heart rate is your live pulse in beats per minute, streamed straight from your wrist.",
        measures = "Beats per minute, sampled continuously while you wear the strap.",
        captured = "Read directly from the strap’s optical PPG sensor over Bluetooth during live sessions and synced in history packets. " +
            "Drives Effort, heart-rate zones, active energy, sleep staging and heart-rate recovery.",
        means = "Neither higher nor lower is better on its own: lower is better at rest, while higher is expected during exercise and reflects intensity.",
        note = "Optical wrist sensor reading; snug fit improves accuracy during movement.",
        inputs = listOf("Strap optical PPG sensor"),
        liquid = RidgeLiquid.EFFORT,
    )
    GuideScore.BREATHING_RATE -> GuideContent(
        score, "Breathing rate", "rpm · breaths per minute asleep",
        intro = "Breathing rate is how many breaths you take each minute while asleep.",
        measures = "Overnight respiratory rate in breaths per minute (rpm).",
        captured = "Derived from respiratory sinus arrhythmia — the subtle speeding and slowing of your heartbeat as you inhale and exhale — " +
            "using overnight RR intervals, or read from imported daily data.",
        means = "Lower or steadier within your own baseline is better. Most adults sit around 12–20 rpm and vary very little night to night, " +
            "so a jump of 1–2 breaths/min above your normal is worth noticing (illness, altitude or heavy strain).",
        note = "Derived from heartbeat rhythm, not a medical respiratory monitor.",
        inputs = listOf("Overnight RR intervals", "60-night normal band"),
        liquid = RidgeLiquid.REST,
    )
    GuideScore.SKIN_TEMP -> GuideContent(
        score, "Skin temperature", "°C · deviation from your normal",
        intro = "Skin temperature tracks how warm or cool your wrist ran overnight compared with your own usual.",
        measures = "Overnight skin temperature offset from your personal baseline, in degrees Celsius (°C).",
        captured = "Measured by the strap’s skin-temperature sensor during sleep and compared against your personal overnight baseline " +
            "(60-night normal band on charts, EWMA baseline for Charge).",
        means = "Closer to your own baseline (0.0 °C) is better. Small nightly swings are normal; a sustained rise can accompany illness, " +
            "hard training, a late meal or menstrual cycle phase changes.",
        note = "Wrist skin temperature relative to baseline, not a core fever thermometer.",
        inputs = listOf("Overnight strap temp sensor", "Personal baseline"),
        liquid = RidgeLiquid.CHARGE,
    )
    GuideScore.BLOOD_OXYGEN -> GuideContent(
        score, "Blood oxygen", "% SpO₂ · overnight estimate",
        intro = "Blood oxygen estimates the share of red blood cells carrying oxygen while you sleep.",
        measures = "Estimated overnight oxygen saturation (SpO₂), as a percentage.",
        captured = "Read from imported health data or the strap’s overnight optical estimate when supported (WHOOP 5.0/MG; WHOOP 4.0 " +
            "does not expose a live SpO₂ stream to NOOP).",
        means = "Higher is better, with 95–100% typical at sea level. Lower readings can occur at altitude or when the strap sits loosely.",
        note = "Wellness estimate only — not a medical pulse oximeter.",
        inputs = listOf("Optical SpO₂ sensor / import", "Strap fit"),
        liquid = RidgeLiquid.EFFORT,
    )
    GuideScore.EFFORT_TARGET -> GuideContent(
        score, "Effort target", "0–100 · daily target from Charge",
        intro = "Effort target suggests how much cardiovascular load suits your body today based on this morning’s Charge.",
        measures = "Your suggested Effort ceiling for today on the 0–100 scale (with a ±8 target band).",
        captured = "Mapped from this morning’s Charge using NOOP’s optimal strain bands (converted from 0–21 to 0–100): " +
            "86 when Charge is 67 or higher, 67 from 34 to 66, and 48 below 34. Also used by Readiness to scale how much Effort reduces your score.",
        means = "Neither higher nor lower is better on its own: aiming near your target balances building fitness with giving your body room to recover.",
        note = "A daily training guide derived from Charge, not a medical prescription.",
        inputs = listOf("Morning Charge", "Optimal strain band"),
        liquid = RidgeLiquid.EFFORT,
    )
    GuideScore.HR_ZONES -> GuideContent(
        score, "Heart-rate zones", "Zones 1–5 · % of max HR",
        intro = "Heart-rate zones divide your training intensity into five bands from easy recovery to all-out effort.",
        measures = "Minutes spent in each of the five bands: Zone 1 (50–60%), Zone 2 (60–70%), Zone 3 (70–80%), Zone 4 (80–90%) and Zone 5 (90–100%) of max HR.",
        captured = "Built from your max heart rate (Tanaka formula 208 − 0.7 × age, or your manual override / custom zone boundaries in Settings) " +
            "and applied to your workout and daily heart-rate samples.",
        means = "Neither higher nor lower is better on its own: Zones 1–2 build aerobic base and support recovery, Zone 3 builds tempo endurance, " +
            "and Zones 4–5 push threshold and peak capacity.",
        note = "Zone accuracy depends on an accurate max heart rate.",
        inputs = listOf("Heart-rate samples", "Max heart rate", "Custom zone overrides"),
        liquid = RidgeLiquid.EFFORT,
    )
    GuideScore.MAX_HR -> GuideContent(
        score, "Max heart rate", "bpm · ceiling for zones & Effort",
        intro = "Max heart rate is the upper ceiling used to place your heart-rate zones and scale Effort.",
        measures = "Your estimated or user-set maximum heart rate, in beats per minute.",
        captured = "Defaults to the Tanaka (2001) age equation: 208 − 0.7 × age. If you know your true maximum from a hard field test " +
            "or lab test, you can enter a manual override in Settings.",
        means = "Neither higher nor lower is better — max heart rate is mostly genetic and declines with age. Having an accurate value " +
            "is what matters so your Effort and zones are calibrated to you.",
        note = "Age formulas can be off by 10+ bpm for any individual; override if known.",
        inputs = listOf("Profile age (Tanaka formula)", "Manual override in Settings"),
        liquid = RidgeLiquid.EFFORT,
    )
    GuideScore.TRAINING_LOAD -> GuideContent(
        score, "Training load", "ACWR · 7d acute vs 28–42d chronic",
        intro = "Training load compares how hard you have trained this week against your recent month of work.",
        measures = "Acute-to-chronic workload ratio (7-day vs 28-day rolling Effort) alongside exponentially weighted Fitness (42d) and Fatigue (7d).",
        captured = "Computed from your contiguous daily Effort history (needs at least 14 days for Fitness/Fatigue, established at 42 days). " +
            "Missing days are never silently filled with zero.",
        means = "Neither higher nor lower is better: an ACWR around 0.8 to 1.3 marks a steady build; above 1.5 means you ramped up quickly " +
            "(higher injury risk), and below 0.8 means you are tapering or easing off.",
        note = "A workload estimate from daily Effort, not a medical injury predictor.",
        inputs = listOf("Daily Effort", "7-day acute window", "28d / 42d chronic window"),
        liquid = RidgeLiquid.EFFORT,
    )
    GuideScore.ACTIVE_ENERGY -> GuideContent(
        score, "Active energy", "kcal · calories burned",
        intro = "Active energy estimates the calories you burned through movement and daily activity.",
        measures = "Estimated energy expenditure in kilocalories (kcal) for the day.",
        captured = "Estimated from your continuous heart rate and body profile on the strap first; if a day has no strap estimate, " +
            "NOOP falls back to Health Connect or Apple Health totals when available.",
        means = "Neither higher nor lower is better on its own: it reflects how much you moved and feeds into your daily Energy balance.",
        note = "Heart-rate calorie estimates are approximate, not a lab calorimeter.",
        inputs = listOf("Continuous heart rate", "Body profile", "Health Connect fallback"),
        liquid = RidgeLiquid.CHARGE,
    )
    GuideScore.STEPS -> GuideContent(
        score, "Steps", "count · daily walking & movement",
        intro = "Steps counts how many steps you took today.",
        measures = "Total daily step count.",
        captured = "Read from your strap first; when the strap has no step count (such as on WHOOP 4.0 without phone gaps filled), " +
            "NOOP falls back to Health Connect / Apple Health or the on-device phone step estimate without double-counting.",
        means = "Higher is generally better for everyday cardiovascular and metabolic health, and daily steps also contribute to Body age.",
        note = "Wrist and phone step counts are estimates and vary slightly by gait.",
        inputs = listOf("Strap step counter", "Phone / Health Connect fallback"),
        liquid = RidgeLiquid.REST,
    )
    GuideScore.HRR -> GuideContent(
        score, "Heart-rate recovery", "bpm drop · 1, 2 & 5 min post-workout",
        intro = "Heart-rate recovery measures how quickly your pulse drops once you stop a hard workout.",
        measures = "The drop in beats per minute from your end-of-workout peak at 1, 2 and 5 minutes after finishing.",
        captured = "Calculated automatically after any workout that held at least 70% of max HR continuously for 2+ minutes in its final " +
            "5 minutes, using median post-workout HR within ±15 seconds of each mark. Missing coverage stays blank rather than interpolated.",
        means = "Higher is better: a faster drop (for example 20+ bpm in the first minute) reflects strong parasympathetic rebound and aerobic fitness.",
        note = "Requires continuous strap wear immediately after the workout ends.",
        inputs = listOf("Workout end peak HR", "Post-workout HR at +1m, +2m, +5m", "≥70% max HR for 2+ min"),
        liquid = RidgeLiquid.EFFORT,
    )
    GuideScore.TRAINING_VOLUME -> GuideContent(
        score, "Training volume", "kg lifted · working sets × reps",
        intro = "Training volume sums the total weight you lifted across your strength sessions.",
        measures = "Total kilograms lifted (weight × reps) across working sets.",
        captured = "Calculated from imported strength workouts (Hevy, Liftosaur or manual sets). Warm-up sets are excluded so only " +
            "working volume is counted.",
        means = "Neither higher nor lower is better on a single day: gradual volume progression over weeks drives strength and hypertrophy, " +
            "while planned lighter weeks aid recovery.",
        note = "Counts working sets only; bodyweight exercises without added load contribute zero kg.",
        inputs = listOf("Working sets (weight × reps)", "Hevy / Liftosaur imports"),
        liquid = RidgeLiquid.EFFORT,
    )
    GuideScore.MUSCLE_LOAD -> GuideContent(
        score, "Muscle load", "ratio vs 28d usual · per muscle",
        intro = "Muscle load shows which muscle groups worked harder than your usual over the last 24h, 72h or 7 days.",
        measures = "Recent load per muscle group compared with your own trailing 28-day usual: Usual (≤1.25×), Above usual (1.25–1.60×), Well above (>1.60×), or Not lately (≥14 days).",
        captured = "Combines strength sets (main muscle counts 1.0, assisting muscle counts 0.5) and sport muscle mappings from your workouts, " +
            "deduplicated across sources.",
        means = "Neither higher nor lower is better: it shows what was worked and helps balance push/pull and upper/lower training. " +
            "It reflects work done, not clinical soreness or injury.",
        note = "Shows what was worked, not soreness or tissue recovery.",
        inputs = listOf("Strength working sets", "Sport muscle mappings", "Trailing 28-day usual"),
        liquid = RidgeLiquid.CHARGE,
    )
    GuideScore.WEIGHT -> GuideContent(
        score, "Weight", "kg · body mass",
        intro = "Weight tracks your body mass over time.",
        measures = "Body weight in kilograms (or your preferred display unit).",
        captured = "Imported from Health Connect or Apple Health (including connected smart scales), or entered manually in Profile.",
        means = "Neither higher nor lower is better on its own: interpret it alongside your training, body composition and personal goal, " +
            "watching the 7-day trend rather than single-day water fluctuations.",
        note = "Daily weight naturally fluctuates by 1–2 kg with hydration and meals.",
        inputs = listOf("Health Connect / scale import", "Manual entry"),
        liquid = RidgeLiquid.CHARGE,
    )
    GuideScore.CALORIES_EATEN -> GuideContent(
        score, "Calories eaten", "kcal · food energy logged",
        intro = "Calories eaten totals the food energy from the meals you logged.",
        measures = "Daily dietary energy intake in kilocalories (kcal).",
        captured = "Read from nutrition records synced via Health Connect or imported nutrition files.",
        means = "Neither higher nor lower is better on its own: match intake to your energy expenditure and whether you are aiming to maintain, lose or gain.",
        note = "Depends on complete meal logging in your food app.",
        inputs = listOf("Health Connect nutrition", "Nutrition import"),
        liquid = RidgeLiquid.CHARGE,
    )
    GuideScore.ENERGY_BALANCE -> GuideContent(
        score, "Energy balance", "kcal · eaten minus burned",
        intro = "Energy balance compares the calories you ate with the calories you burned.",
        measures = "Daily net energy: calories eaten minus total calories burned (negative = deficit, positive = surplus).",
        captured = "Computed on days that have both logged food intake (Calories eaten) and estimated daily expenditure (Active energy).",
        means = "Neither higher nor lower is better on its own: a small deficit supports fat loss, near zero maintains weight, and a modest surplus supports muscle gain.",
        note = "Both food logs and wearable calorie burn carry estimation error.",
        inputs = listOf("Calories eaten", "Calories burned"),
        liquid = RidgeLiquid.CHARGE,
    )
    GuideScore.FOOD_MACRO_RANGES -> GuideContent(
        score, "Food macro ranges", "grams · ±10% around daily targets",
        intro = "Food macro ranges turn the calories you burn into target bands for carbohydrates, fat and protein.",
        measures = "Your logged carbs, fat and protein in grams compared with a ±10% target band for each macronutrient.",
        captured = "Splits your daily calories burned about 55% carbs (55.2%), 28% fat (27.6%) and 17% protein (17.2%) — " +
            "converted to grams at 4 kcal/g for carbs and protein and 9 kcal/g for fat — with a ±10% band around each target " +
            "(below 90% is under, above 110% is over).",
        means = "Staying inside each band supports steady energy and recovery. Neither higher nor lower is always better: " +
            "heavy strength or endurance blocks may warrant higher protein or carb intake than the general reference split.",
        note = "General reference split based on estimated calorie burn, not individualised dietetic advice.",
        inputs = listOf("Calories burned", "Logged carbs, fat & protein", "55 / 28 / 17% split", "±10% target band"),
        liquid = RidgeLiquid.CHARGE,
    )
    GuideScore.HYDRATION -> GuideContent(
        score, "Hydration", "ml · logged water vs goal",
        intro = "Hydration tracks what you drank today against your personal daily fluid goal.",
        measures = "Water logged today (in ml or L) against your daily target.",
        captured = "Totals water you log in NOOP (or sync). Your daily goal starts from a sex baseline (3,700 ml male, 2,700 ml female, " +
            "3,200 ml other) plus up to 700 ml scaled by today’s Effort, rounded to the nearest 50 ml.",
        means = "Higher is better up to your daily goal. Staying hydrated supports blood volume, heart-rate stability and recovery.",
        note = "A general fluid guide; hot weather and heavy sweating raise needs.",
        inputs = listOf("Logged water", "Sex baseline", "Today’s Effort bump"),
        liquid = RidgeLiquid.REST,
    )
    GuideScore.ACTIVE_CAFFEINE -> GuideContent(
        score, "Active caffeine", "mg · estimated still on board",
        intro = "Active caffeine estimates how much of the caffeine you logged is still active in your system right now.",
        measures = "Estimated remaining milligrams of caffeine at the current time.",
        captured = "Decays each logged caffeine dose exponentially using a 5.5-hour population-average half-life. " +
            "Intakes with an unknown mg dose are flagged as active without inventing a milligram amount.",
        means = "Lower is better close to bedtime. Residual caffeine in the evening can delay sleep onset and trim deep sleep, " +
            "even when you fall asleep normally.",
        note = "Rough guide using a 5.5 h average half-life; real clearance varies widely.",
        inputs = listOf("Logged caffeine doses & times", "5.5-hour half-life"),
        liquid = RidgeLiquid.CHARGE,
    )
    GuideScore.MINDFUL_MINUTES -> GuideContent(
        score, "Mindful minutes", "min · breathing & meditation",
        intro = "Mindful minutes counts the time you spent in guided breathing or meditation sessions.",
        measures = "Total minutes of mindful practice per day.",
        captured = "Summed from breathing and mindfulness sessions completed in Ridge’s Mind tab plus mindful sessions imported from Health Connect.",
        means = "Higher is generally better, as far as it suits your routine. Even short daily sessions can help settle elevated daytime stress.",
        note = "Logged and imported session minutes.",
        inputs = listOf("Ridge Mind sessions", "Health Connect mindfulness"),
        liquid = RidgeLiquid.REST,
    )
    GuideScore.MOOD -> GuideContent(
        score, "Mood", "1–5 · daily check-in",
        intro = "Mood records how you felt each day on a simple 1 to 5 scale.",
        measures = "Your self-reported daily mood rating from 1 (low) to 5 (great).",
        captured = "Saved directly from your daily check-in in Journal / Mind.",
        means = "Higher is better. Tracking mood alongside sleep, Charge and journal habits helps surface what actually makes you feel your best.",
        note = "Self-reported check-in, stored privately on your device.",
        inputs = listOf("Daily 1–5 check-in"),
        liquid = RidgeLiquid.REST,
    )
}
