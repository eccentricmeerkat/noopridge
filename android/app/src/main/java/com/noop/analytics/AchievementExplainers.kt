package com.noop.analytics

import com.noop.analytics.AchievementCatalog.RuleKind as R

/**
 * RS-11d (B9): one plain line per rule that says what a badge's vague word actually counts. Each line restates what
 * [AchievementEngine] does, using its own constants where it has them, so the screen cannot promise more than the code checks.
 * Rules whose title already says everything (a plain count of steps, say) return null.
 */
object AchievementExplainers {

    private fun n(v: Double): String = v.toInt().toString()

    fun lineFor(rule: R): String? = when (rule) {
        R.STEPS_STREAK_DAYS ->
            "A day counts once it reaches ${"%,d".format(AchievementEngine.STEP_STREAK_DAILY_THRESHOLD)} steps."
        R.STEPS_TOTAL ->
            "Adds up every day of step history Ridge can see, including days imported from Health Connect."
        R.WORKOUTS_TOTAL -> "Counts each workout you have recorded or imported."
        R.WORKOUT_LONGEST_MIN -> "Your longest single recorded workout."
        R.SLEEP_7H_TOTAL_NIGHTS, R.SLEEP_7H_STREAK_NIGHTS ->
            "A night counts at ${n(AchievementEngine.SLEEP_7H_MINUTES / 60.0)} hours or more asleep."
        R.STEADY_BEDTIME_STREAK -> "Nights in a row where you fell asleep within 45 minutes of the night before."
        R.REST_85_TOTAL_NIGHTS ->
            "Rest is your sleep score. A night counts at ${n(AchievementEngine.REST_STRONG_THRESHOLD)} or higher."
        R.REST_90_SINGLE_NIGHT -> "Rest is your sleep score for one night, out of 100."
        R.DEEP_SLEEP_SINGLE_NIGHT_MIN -> "Minutes of deep sleep in one night."
        R.SLEEP_DEBT_CLEARED -> "A night under 6.5 hours, followed later by a night of 8 hours or more."
        R.ACTIVE_MINUTES_SINGLE_DAY ->
            "Active minutes are the total length of the workouts you recorded that day. Time spent walking or standing is not counted."
        R.ACTIVE_MINUTES_SINGLE_WEEK ->
            "Active minutes are the total length of your recorded workouts in a week (Monday to Sunday)."
        R.WEEKS_150_ACTIVE_MIN ->
            "A week (Monday to Sunday) counts when your recorded workouts add up to 150 minutes."
        R.EFFORT_70_TOTAL_DAYS -> "A day counts when Effort, scored 0 to 100, reaches ${n(AchievementEngine.EFFORT_HIGH_THRESHOLD)}."
        R.HARD_ZONES_HOURS_TOTAL -> "Time spent in heart-rate zones 4 and 5 during recorded workouts."
        R.ACTIVE_KCAL_SINGLE_DAY ->
            "Active calories are energy burned above resting. The day's estimate or its workouts, whichever is higher."
        R.CHARGE_80_TOTAL_DAYS, R.CHARGE_80_STREAK_DAYS ->
            "Charge is your daily recovery score. A day counts at ${n(AchievementEngine.CHARGE_HIGH_THRESHOLD)} or higher."
        R.CHARGE_PEAK_SINGLE_DAY -> "Charge is your daily recovery score, out of 100."
        R.CHARGE_BOUNCE_BACK ->
            "How many Charge points you gain the day after a day below ${n(AchievementEngine.CHARGE_LOW_THRESHOLD)}."
        R.RHR_BELOW_BASELINE_BPM ->
            "Beats per minute below your usual resting heart rate (your median). Needs at least 7 days of readings."
        R.HRV_ABOVE_BASELINE_PCT ->
            "How far one day's HRV sits above your usual level (your median). Needs at least 7 days of readings."
        R.HEART_DATA_HOURS_TOTAL ->
            "Counted as 24 hours for each day with a resting heart rate or HRV reading, unless Ridge has exact hours."
        R.RHR_PERSONAL_LOW, R.HRV_PERSONAL_HIGH ->
            "Beats your best reading so far. Starts after your first week of readings."
        R.CALM_DAYS_TOTAL -> "A calm day has Charge of 70 or more and Effort under 55."
        R.BREATHE_SESSIONS_TOTAL -> "Counts breathing sessions you finished in Ridge."
        R.BREATHE_CALMED_DOWN_TOTAL -> "A breathing session that lasted 3 minutes or more."
        R.MINDFUL_SESSIONS_TOTAL, R.MINDFUL_MINUTES_TOTAL, R.MINDFUL_LONGEST_SESSION_MIN ->
            "A mindful session is a meditation or breathing session in Ridge, or mindful minutes imported from Health Connect."
        R.MINDFUL_DAYS_IN_MONTH -> "Days in one calendar month with at least one mindful session."
        R.MINDFUL_RHYTHM_WEEKS -> "A week (Monday to Sunday) with mindful sessions on 3 or more days."
        R.MINDFUL_SUNRISE_SESSIONS -> "Mindful sessions that start before 9:00 am."
        R.MINDFUL_WINDDOWN_SESSIONS -> "Mindful sessions that start at 8:00 pm or later."
        R.HYDRATION_GOAL_DAYS_TOTAL, R.HYDRATION_GOAL_STREAK_DAYS -> "A day counts when you log your daily water goal."
        R.HYDRATION_HEAT_DAYS_TOTAL ->
            "A day you hit your water goal and also had Effort of 65 or more, or 600+ active calories."
        R.FOOD_DAYS_LOGGED_TOTAL -> "A day counts once you have logged at least one meal."
        R.FOOD_LOGGING_WEEKS -> "A week (Monday to Sunday) counts when you logged food on 5 or more days."
        R.FOOD_PROTEIN_GOAL_DAYS -> "A day counts at 100 g of protein or more."
        R.CAFFEINE_WITHIN_LIMIT_DAYS -> "A day you logged food or caffeine and stayed at 400 mg of caffeine or under."
        R.STRENGTH_SESSIONS_TOTAL -> "Lifting sessions you logged, plus strength workouts from your strap or Health Connect."
        R.STRENGTH_PRS_TOTAL ->
            "A personal record is a heavier working weight than you had lifted before on the same exercise. Warm-up sets do not count."
        R.STRENGTH_TONNES_TOTAL -> "Weight times reps for every working set, added up. Warm-ups do not count."
        R.STRENGTH_ALL_OVER_WEEKS -> "A week (Monday to Sunday) where your working sets hit 4 or more different muscle groups."
        R.STRENGTH_LEG_WEEKS -> "A week (Monday to Sunday) with at least one set that works your legs or glutes."
        R.RUN_LONGEST_KM, R.RUN_DISTANCE_TOTAL_KM, R.RUNS_TOTAL -> "Counts workouts recorded as a run."
        R.CLIMB_TOTAL_M, R.CLIMB_SINGLE_DAY_M -> "Height gained going uphill, from your recorded elevation."
        R.BODY_AGE_YOUNGER_THAN_START -> "Years your Body age has fallen since your first reading."
        R.BODY_AGE_PLAN_WEEKS -> "Weeks you met the weekly goals set by your Body age goal."
        R.BODY_AGE_CHECKINS -> "Counts months in which you have a Body age reading."
        R.VO2_MAX_GAIN -> "How far your VO2 max has risen since your first reading."
        R.BODY_AGE_YOUNGER_THAN_CALENDAR -> "Your Body age is below your age in years."
        R.DAYS_WITH_DATA_TOTAL, R.DAYS_WORN_STREAK ->
            "A day counts when Ridge has any sleep, steps, Charge, Effort, resting heart rate or HRV for it."
        R.TIME_ON_RIDGE_DAYS -> "Days from the day you installed Ridge to your most recent day with data."
        R.WEEKS_IN_REVIEW_TOTAL -> "A week (Monday to Sunday) with data on 5 or more days."
        R.PERFECT_WEEKS_TOTAL -> "A week where you met every weekly goal you had set."
        R.PERFECT_MONTHS_TOTAL -> "A month where you met every monthly goal you had set."
        R.JOURNAL_ENTRIES_TOTAL -> "Counts the days you journalled. Answering several questions in one day counts as one."
        R.SUPPLEMENT_DAYS_TOTAL -> "Days you answered yes to a journal question about supplements or vitamins."
        R.EARLY_BIRD_WORKOUTS -> "A workout that starts before ${AchievementEngine.EARLY_BIRD_HOUR_EXCLUSIVE}:00 am."
        R.SOLSTICE_JUNE_WORKOUT -> "A workout on 21 June."
        R.SOLSTICE_DEC_WORKOUT -> "A workout on 21 December."
        R.NEW_YEAR_GOAL -> "Set or meet a goal between 1 and 7 January."
        else -> null
    }

    fun lineFor(def: AchievementCatalog.Definition): String? = lineFor(def.rule)
}
