package com.noop.analytics

import com.noop.data.LiftMuscle

/**
 * Bundled, local-only exercise-to-muscle and sport-to-muscle tables for Ridge 2.0's Muscle map
 * (`R2-S6-01`).
 *
 * Contract:
 *  - Uses `LiftMuscle`'s exact 20-token vocabulary untouched (D2-21: `shins` ignored).
 *  - Reuses `LiftMuscle.directSetCredit` (1.0) and `LiftMuscle.indirectSetCredit` (0.5).
 *  - Pure Kotlin, zero Android dependencies, 100% JVM-testable.
 */
object SportMuscleCatalog {

    /** Primary + secondary movers for a strength exercise. */
    data class ExerciseMuscleMapping(
        val primary: LiftMuscle,
        val secondary: List<LiftMuscle> = emptyList(),
    )

    /**
     * Weighted muscle profile for a sport without logged sets (running, cycling, rowing, etc.).
     * Each weight is in `(0.0, 1.0]` representing relative muscular demand during the activity.
     * [defaultIntensity] is the fallback intensity multiplier when no strap Effort (`strain`) is recorded.
     */
    data class SportMuscleProfile(
        val weights: Map<LiftMuscle, Double>,
        val defaultIntensity: Double = 0.85,
    )

    /** Coarse 6-group rollup matching `Workouts.dc.html` ("Muscle groups trained"). */
    enum class CoarseGroup(val displayName: String) {
        CHEST("Chest"),
        BACK("Back"),
        SHOULDERS("Shoulders"),
        ARMS("Arms"),
        LEGS("Legs"),
        CORE("Core"),
    }

    /** Human-readable name for every one of the 20 `LiftMuscle` tokens. */
    fun displayName(muscle: LiftMuscle): String = when (muscle) {
        LiftMuscle.chest -> "Chest"
        LiftMuscle.frontDelts -> "Front shoulders"
        LiftMuscle.sideDelts -> "Side shoulders"
        LiftMuscle.rearDelts -> "Rear shoulders"
        LiftMuscle.triceps -> "Triceps"
        LiftMuscle.lats -> "Lats"
        LiftMuscle.upperBack -> "Upper back"
        LiftMuscle.traps -> "Traps"
        LiftMuscle.biceps -> "Biceps"
        LiftMuscle.forearms -> "Forearms"
        LiftMuscle.quads -> "Quads"
        LiftMuscle.hamstrings -> "Hamstrings"
        LiftMuscle.glutes -> "Glutes"
        LiftMuscle.adductors -> "Adductors"
        LiftMuscle.abductors -> "Abductors"
        LiftMuscle.calves -> "Calves"
        LiftMuscle.abs -> "Abs"
        LiftMuscle.obliques -> "Obliques"
        LiftMuscle.lowerBack -> "Lower back"
        LiftMuscle.neck -> "Neck"
    }

    /** Coarse 6-group bucket for every `LiftMuscle` token. */
    fun coarseGroup(muscle: LiftMuscle): CoarseGroup = when (muscle) {
        LiftMuscle.chest -> CoarseGroup.CHEST
        LiftMuscle.lats, LiftMuscle.upperBack, LiftMuscle.traps, LiftMuscle.lowerBack -> CoarseGroup.BACK
        LiftMuscle.frontDelts, LiftMuscle.sideDelts, LiftMuscle.rearDelts, LiftMuscle.neck -> CoarseGroup.SHOULDERS
        LiftMuscle.biceps, LiftMuscle.triceps, LiftMuscle.forearms -> CoarseGroup.ARMS
        LiftMuscle.quads, LiftMuscle.hamstrings, LiftMuscle.glutes,
        LiftMuscle.adductors, LiftMuscle.abductors, LiftMuscle.calves -> CoarseGroup.LEGS
        LiftMuscle.abs, LiftMuscle.obliques -> CoarseGroup.CORE
    }

    // MARK: - Balance classifications (Push/Pull · Upper/Lower · Front/Back)

    val PUSH_MUSCLES: Set<LiftMuscle> = setOf(
        LiftMuscle.chest, LiftMuscle.frontDelts, LiftMuscle.sideDelts, LiftMuscle.triceps,
    )

    val PULL_MUSCLES: Set<LiftMuscle> = setOf(
        LiftMuscle.lats, LiftMuscle.upperBack, LiftMuscle.rearDelts,
        LiftMuscle.traps, LiftMuscle.biceps, LiftMuscle.forearms,
    )

    val UPPER_MUSCLES: Set<LiftMuscle> = setOf(
        LiftMuscle.chest, LiftMuscle.frontDelts, LiftMuscle.sideDelts, LiftMuscle.rearDelts,
        LiftMuscle.triceps, LiftMuscle.lats, LiftMuscle.upperBack, LiftMuscle.traps,
        LiftMuscle.biceps, LiftMuscle.forearms, LiftMuscle.neck,
    )

    val LOWER_MUSCLES: Set<LiftMuscle> = setOf(
        LiftMuscle.quads, LiftMuscle.hamstrings, LiftMuscle.glutes,
        LiftMuscle.adductors, LiftMuscle.abductors, LiftMuscle.calves,
    )

    val FRONT_MUSCLES: Set<LiftMuscle> = setOf(
        LiftMuscle.chest, LiftMuscle.frontDelts, LiftMuscle.biceps, LiftMuscle.forearms,
        LiftMuscle.abs, LiftMuscle.obliques, LiftMuscle.quads, LiftMuscle.adductors,
    )

    val BACK_MUSCLES: Set<LiftMuscle> = setOf(
        LiftMuscle.lats, LiftMuscle.upperBack, LiftMuscle.rearDelts, LiftMuscle.traps,
        LiftMuscle.triceps, LiftMuscle.lowerBack, LiftMuscle.glutes, LiftMuscle.hamstrings,
        LiftMuscle.calves, LiftMuscle.abductors,
    )

    /** Normalise an exercise or sport name: lowercase ASCII/letters/digits separated by single spaces. */
    fun normalise(raw: String): String {
        val out = StringBuilder(raw.length)
        var lastWasSpace = false
        for (ch in raw.lowercase()) {
            if (ch.isLetterOrDigit()) {
                out.append(ch)
                lastWasSpace = false
            } else if (!lastWasSpace) {
                out.append(' ')
                lastWasSpace = true
            }
        }
        return out.toString().trim()
    }

    // MARK: - Exercise-to-muscle table (longest-phrase-first)

    /**
     * Resolve primary and secondary [LiftMuscle]s for an exercise name.
     * Order matters: specific phrases precede generic words (e.g. "leg curl" before "curl",
     * "reverse fly" before "fly", "upright row" before "row", "neck curl" before "curl").
     */
    fun exerciseMuscles(exerciseName: String): ExerciseMuscleMapping? {
        val n = normalise(exerciseName)
        if (n.isEmpty()) return null
        for ((needle, mapping) in exerciseRules) {
            if (n.contains(needle)) return mapping
        }
        return null
    }

    internal val exerciseRules: List<Pair<String, ExerciseMuscleMapping>> = listOf(
        // Neck (must precede "curl" and "extension")
        "neck curl" to ExerciseMuscleMapping(LiftMuscle.neck),
        "neck extension" to ExerciseMuscleMapping(LiftMuscle.neck, listOf(LiftMuscle.traps)),
        "neck bridge" to ExerciseMuscleMapping(LiftMuscle.neck, listOf(LiftMuscle.traps)),
        "neck" to ExerciseMuscleMapping(LiftMuscle.neck),

        // Legs — specific curls, extensions, hip work before generic rules
        "nordic curl" to ExerciseMuscleMapping(LiftMuscle.hamstrings, listOf(LiftMuscle.glutes, LiftMuscle.calves)),
        "jefferson curl" to ExerciseMuscleMapping(LiftMuscle.lowerBack, listOf(LiftMuscle.hamstrings, LiftMuscle.glutes)),
        "leg curl" to ExerciseMuscleMapping(LiftMuscle.hamstrings),
        "hamstring curl" to ExerciseMuscleMapping(LiftMuscle.hamstrings),
        "romanian deadlift" to ExerciseMuscleMapping(LiftMuscle.hamstrings, listOf(LiftMuscle.glutes, LiftMuscle.lowerBack)),
        "rdl" to ExerciseMuscleMapping(LiftMuscle.hamstrings, listOf(LiftMuscle.glutes, LiftMuscle.lowerBack)),
        "stiff leg deadlift" to ExerciseMuscleMapping(LiftMuscle.hamstrings, listOf(LiftMuscle.glutes, LiftMuscle.lowerBack)),
        "good morning" to ExerciseMuscleMapping(LiftMuscle.hamstrings, listOf(LiftMuscle.lowerBack, LiftMuscle.glutes)),
        "leg extension" to ExerciseMuscleMapping(LiftMuscle.quads),
        "hip adduction" to ExerciseMuscleMapping(LiftMuscle.adductors),
        "adductor" to ExerciseMuscleMapping(LiftMuscle.adductors),
        "hip abduction" to ExerciseMuscleMapping(LiftMuscle.abductors, listOf(LiftMuscle.glutes)),
        "abductor" to ExerciseMuscleMapping(LiftMuscle.abductors, listOf(LiftMuscle.glutes)),
        "clamshell" to ExerciseMuscleMapping(LiftMuscle.abductors, listOf(LiftMuscle.glutes)),
        "lateral band walk" to ExerciseMuscleMapping(LiftMuscle.abductors, listOf(LiftMuscle.glutes)),
        "hip thrust" to ExerciseMuscleMapping(LiftMuscle.glutes, listOf(LiftMuscle.hamstrings)),
        "glute bridge" to ExerciseMuscleMapping(LiftMuscle.glutes, listOf(LiftMuscle.hamstrings)),
        "glute kickback" to ExerciseMuscleMapping(LiftMuscle.glutes),
        "bulgarian" to ExerciseMuscleMapping(LiftMuscle.quads, listOf(LiftMuscle.glutes, LiftMuscle.adductors)),
        "split squat" to ExerciseMuscleMapping(LiftMuscle.quads, listOf(LiftMuscle.glutes)),
        "hack squat" to ExerciseMuscleMapping(LiftMuscle.quads, listOf(LiftMuscle.glutes)),
        "front squat" to ExerciseMuscleMapping(LiftMuscle.quads, listOf(LiftMuscle.glutes, LiftMuscle.abs)),
        "goblet squat" to ExerciseMuscleMapping(LiftMuscle.quads, listOf(LiftMuscle.glutes)),
        "lunge" to ExerciseMuscleMapping(LiftMuscle.quads, listOf(LiftMuscle.glutes, LiftMuscle.hamstrings)),
        "step up" to ExerciseMuscleMapping(LiftMuscle.quads, listOf(LiftMuscle.glutes)),
        "leg press" to ExerciseMuscleMapping(LiftMuscle.quads, listOf(LiftMuscle.glutes, LiftMuscle.adductors)),
        "squat" to ExerciseMuscleMapping(LiftMuscle.quads, listOf(LiftMuscle.glutes, LiftMuscle.adductors, LiftMuscle.lowerBack)),
        "calf raise" to ExerciseMuscleMapping(LiftMuscle.calves),
        "calf press" to ExerciseMuscleMapping(LiftMuscle.calves),
        "calf" to ExerciseMuscleMapping(LiftMuscle.calves),

        // Back / Hinge
        "sumo deadlift" to ExerciseMuscleMapping(LiftMuscle.glutes, listOf(LiftMuscle.quads, LiftMuscle.adductors, LiftMuscle.hamstrings, LiftMuscle.lowerBack)),
        "deadlift" to ExerciseMuscleMapping(LiftMuscle.lowerBack, listOf(LiftMuscle.glutes, LiftMuscle.hamstrings, LiftMuscle.traps, LiftMuscle.forearms)),
        "back extension" to ExerciseMuscleMapping(LiftMuscle.lowerBack, listOf(LiftMuscle.glutes, LiftMuscle.hamstrings)),
        "hyperextension" to ExerciseMuscleMapping(LiftMuscle.lowerBack, listOf(LiftMuscle.glutes)),
        "pull up" to ExerciseMuscleMapping(LiftMuscle.lats, listOf(LiftMuscle.biceps, LiftMuscle.upperBack, LiftMuscle.forearms)),
        "pullup" to ExerciseMuscleMapping(LiftMuscle.lats, listOf(LiftMuscle.biceps, LiftMuscle.upperBack, LiftMuscle.forearms)),
        "chin up" to ExerciseMuscleMapping(LiftMuscle.lats, listOf(LiftMuscle.biceps, LiftMuscle.forearms)),
        "chinup" to ExerciseMuscleMapping(LiftMuscle.lats, listOf(LiftMuscle.biceps, LiftMuscle.forearms)),
        "lat pulldown" to ExerciseMuscleMapping(LiftMuscle.lats, listOf(LiftMuscle.biceps, LiftMuscle.upperBack)),
        "pulldown" to ExerciseMuscleMapping(LiftMuscle.lats, listOf(LiftMuscle.biceps, LiftMuscle.upperBack)),
        "pullover" to ExerciseMuscleMapping(LiftMuscle.lats, listOf(LiftMuscle.chest, LiftMuscle.triceps)),
        "face pull" to ExerciseMuscleMapping(LiftMuscle.rearDelts, listOf(LiftMuscle.upperBack, LiftMuscle.traps)),
        "shrug" to ExerciseMuscleMapping(LiftMuscle.traps, listOf(LiftMuscle.upperBack, LiftMuscle.forearms)),
        "upright row" to ExerciseMuscleMapping(LiftMuscle.sideDelts, listOf(LiftMuscle.traps, LiftMuscle.upperBack)),
        "row" to ExerciseMuscleMapping(LiftMuscle.upperBack, listOf(LiftMuscle.lats, LiftMuscle.biceps, LiftMuscle.rearDelts)),

        // Push — Chest & Shoulders
        "incline bench" to ExerciseMuscleMapping(LiftMuscle.chest, listOf(LiftMuscle.frontDelts, LiftMuscle.triceps)),
        "bench press" to ExerciseMuscleMapping(LiftMuscle.chest, listOf(LiftMuscle.triceps, LiftMuscle.frontDelts)),
        "chest press" to ExerciseMuscleMapping(LiftMuscle.chest, listOf(LiftMuscle.triceps, LiftMuscle.frontDelts)),
        "chest fly" to ExerciseMuscleMapping(LiftMuscle.chest, listOf(LiftMuscle.frontDelts)),
        "pec deck" to ExerciseMuscleMapping(LiftMuscle.chest),
        "rear delt" to ExerciseMuscleMapping(LiftMuscle.rearDelts, listOf(LiftMuscle.upperBack)),
        "reverse fly" to ExerciseMuscleMapping(LiftMuscle.rearDelts, listOf(LiftMuscle.upperBack)),
        "fly" to ExerciseMuscleMapping(LiftMuscle.chest, listOf(LiftMuscle.frontDelts)),
        "push up" to ExerciseMuscleMapping(LiftMuscle.chest, listOf(LiftMuscle.triceps, LiftMuscle.frontDelts, LiftMuscle.abs)),
        "pushup" to ExerciseMuscleMapping(LiftMuscle.chest, listOf(LiftMuscle.triceps, LiftMuscle.frontDelts, LiftMuscle.abs)),
        "tricep dip" to ExerciseMuscleMapping(LiftMuscle.triceps, listOf(LiftMuscle.chest, LiftMuscle.frontDelts)),
        "dip" to ExerciseMuscleMapping(LiftMuscle.chest, listOf(LiftMuscle.triceps, LiftMuscle.frontDelts)),
        "overhead press" to ExerciseMuscleMapping(LiftMuscle.frontDelts, listOf(LiftMuscle.sideDelts, LiftMuscle.triceps)),
        "shoulder press" to ExerciseMuscleMapping(LiftMuscle.frontDelts, listOf(LiftMuscle.sideDelts, LiftMuscle.triceps)),
        "military press" to ExerciseMuscleMapping(LiftMuscle.frontDelts, listOf(LiftMuscle.sideDelts, LiftMuscle.triceps)),
        "arnold press" to ExerciseMuscleMapping(LiftMuscle.frontDelts, listOf(LiftMuscle.sideDelts, LiftMuscle.triceps)),
        "lateral raise" to ExerciseMuscleMapping(LiftMuscle.sideDelts, listOf(LiftMuscle.traps)),
        "side raise" to ExerciseMuscleMapping(LiftMuscle.sideDelts),
        "front raise" to ExerciseMuscleMapping(LiftMuscle.frontDelts),

        // Arms
        "skullcrusher" to ExerciseMuscleMapping(LiftMuscle.triceps),
        "skull crusher" to ExerciseMuscleMapping(LiftMuscle.triceps),
        "tricep" to ExerciseMuscleMapping(LiftMuscle.triceps),
        "pushdown" to ExerciseMuscleMapping(LiftMuscle.triceps),
        "kickback" to ExerciseMuscleMapping(LiftMuscle.triceps),
        "wrist" to ExerciseMuscleMapping(LiftMuscle.forearms),
        "farmer" to ExerciseMuscleMapping(LiftMuscle.forearms, listOf(LiftMuscle.traps, LiftMuscle.abs)),
        "hammer curl" to ExerciseMuscleMapping(LiftMuscle.biceps, listOf(LiftMuscle.forearms)),
        "preacher curl" to ExerciseMuscleMapping(LiftMuscle.biceps),
        "bicep" to ExerciseMuscleMapping(LiftMuscle.biceps, listOf(LiftMuscle.forearms)),
        "curl" to ExerciseMuscleMapping(LiftMuscle.biceps, listOf(LiftMuscle.forearms)),

        // Trunk / Core
        "side plank" to ExerciseMuscleMapping(LiftMuscle.obliques, listOf(LiftMuscle.abs)),
        "russian twist" to ExerciseMuscleMapping(LiftMuscle.obliques, listOf(LiftMuscle.abs)),
        "woodchop" to ExerciseMuscleMapping(LiftMuscle.obliques, listOf(LiftMuscle.abs)),
        "oblique" to ExerciseMuscleMapping(LiftMuscle.obliques, listOf(LiftMuscle.abs)),
        "pallof" to ExerciseMuscleMapping(LiftMuscle.obliques, listOf(LiftMuscle.abs)),
        "plank" to ExerciseMuscleMapping(LiftMuscle.abs, listOf(LiftMuscle.obliques, LiftMuscle.lowerBack)),
        "crunch" to ExerciseMuscleMapping(LiftMuscle.abs),
        "sit up" to ExerciseMuscleMapping(LiftMuscle.abs),
        "situp" to ExerciseMuscleMapping(LiftMuscle.abs),
        "leg raise" to ExerciseMuscleMapping(LiftMuscle.abs, listOf(LiftMuscle.obliques)),
        "hanging raise" to ExerciseMuscleMapping(LiftMuscle.abs, listOf(LiftMuscle.forearms)),
        "ab wheel" to ExerciseMuscleMapping(LiftMuscle.abs, listOf(LiftMuscle.lats, LiftMuscle.obliques)),
        "dead bug" to ExerciseMuscleMapping(LiftMuscle.abs),
    )

    // MARK: - Sport-to-muscle table

    /**
     * Resolve the estimated muscle weight profile for a sport name (case-insensitive).
     * Returns null for non-muscular / recovery-only activities (e.g. Meditation, Sauna) or unknown names.
     */
    fun sportMuscles(sportName: String): SportMuscleProfile? {
        val n = normalise(sportName)
        if (n.isEmpty()) return null
        if (n in nonMuscularSports) return null
        for ((needle, profile) in sportRules) {
            if (n.contains(needle)) return profile
        }
        return null
    }

    /** True if a workout's sport represents a strength / resistance training session. */
    fun isStrengthSport(sportName: String): Boolean {
        val n = normalise(sportName)
        return n.contains("strength") ||
            n.contains("weightlifting") ||
            n.contains("bodybuilding") ||
            n.contains("powerlifting") ||
            n.contains("lifting") ||
            n.contains("calisthenics") ||
            n.contains("functional fitness")
    }

    private val nonMuscularSports: Set<String> = setOf(
        "meditation", "sauna", "ice bath", "breathwork", "massage", "nap", "sleep",
    )

    private val runningProfile = SportMuscleProfile(
        weights = mapOf(
            LiftMuscle.calves to 1.0,
            LiftMuscle.quads to 0.85,
            LiftMuscle.hamstrings to 0.80,
            LiftMuscle.glutes to 0.70,
            LiftMuscle.adductors to 0.35,
            LiftMuscle.abductors to 0.35,
            LiftMuscle.abs to 0.30,
        ),
        defaultIntensity = 1.0,
    )

    private val walkingProfile = SportMuscleProfile(
        weights = mapOf(
            LiftMuscle.calves to 0.65,
            LiftMuscle.quads to 0.50,
            LiftMuscle.glutes to 0.50,
            LiftMuscle.hamstrings to 0.45,
            LiftMuscle.abs to 0.15,
        ),
        defaultIntensity = 0.45,
    )

    private val hikingProfile = SportMuscleProfile(
        weights = mapOf(
            LiftMuscle.quads to 0.90,
            LiftMuscle.glutes to 0.85,
            LiftMuscle.calves to 0.85,
            LiftMuscle.hamstrings to 0.65,
            LiftMuscle.lowerBack to 0.35,
            LiftMuscle.abs to 0.30,
        ),
        defaultIntensity = 0.75,
    )

    private val cyclingProfile = SportMuscleProfile(
        weights = mapOf(
            LiftMuscle.quads to 1.0,
            LiftMuscle.glutes to 0.75,
            LiftMuscle.hamstrings to 0.60,
            LiftMuscle.calves to 0.55,
            LiftMuscle.adductors to 0.30,
            LiftMuscle.lowerBack to 0.25,
        ),
        defaultIntensity = 0.90,
    )

    private val rowingProfile = SportMuscleProfile(
        weights = mapOf(
            LiftMuscle.lats to 0.90,
            LiftMuscle.upperBack to 0.90,
            LiftMuscle.quads to 0.80,
            LiftMuscle.glutes to 0.70,
            LiftMuscle.hamstrings to 0.65,
            LiftMuscle.lowerBack to 0.60,
            LiftMuscle.biceps to 0.55,
            LiftMuscle.forearms to 0.50,
            LiftMuscle.abs to 0.45,
        ),
        defaultIntensity = 1.0,
    )

    private val swimmingProfile = SportMuscleProfile(
        weights = mapOf(
            LiftMuscle.lats to 0.95,
            LiftMuscle.frontDelts to 0.80,
            LiftMuscle.sideDelts to 0.70,
            LiftMuscle.rearDelts to 0.60,
            LiftMuscle.chest to 0.60,
            LiftMuscle.triceps to 0.65,
            LiftMuscle.upperBack to 0.65,
            LiftMuscle.abs to 0.60,
            LiftMuscle.quads to 0.45,
            LiftMuscle.glutes to 0.45,
        ),
        defaultIntensity = 0.95,
    )

    private val racquetProfile = SportMuscleProfile(
        weights = mapOf(
            LiftMuscle.calves to 0.80,
            LiftMuscle.quads to 0.75,
            LiftMuscle.glutes to 0.65,
            LiftMuscle.adductors to 0.55,
            LiftMuscle.forearms to 0.65,
            LiftMuscle.frontDelts to 0.60,
            LiftMuscle.sideDelts to 0.50,
            LiftMuscle.obliques to 0.60,
            LiftMuscle.abs to 0.45,
        ),
        defaultIntensity = 0.90,
    )

    private val fieldCourtProfile = SportMuscleProfile(
        weights = mapOf(
            LiftMuscle.quads to 0.90,
            LiftMuscle.calves to 0.85,
            LiftMuscle.hamstrings to 0.80,
            LiftMuscle.glutes to 0.75,
            LiftMuscle.adductors to 0.60,
            LiftMuscle.abductors to 0.50,
            LiftMuscle.abs to 0.45,
        ),
        defaultIntensity = 1.0,
    )

    private val hiitProfile = SportMuscleProfile(
        weights = mapOf(
            LiftMuscle.quads to 0.85,
            LiftMuscle.glutes to 0.75,
            LiftMuscle.hamstrings to 0.65,
            LiftMuscle.calves to 0.65,
            LiftMuscle.chest to 0.55,
            LiftMuscle.frontDelts to 0.55,
            LiftMuscle.triceps to 0.50,
            LiftMuscle.upperBack to 0.50,
            LiftMuscle.abs to 0.70,
            LiftMuscle.obliques to 0.50,
        ),
        defaultIntensity = 1.15,
    )

    private val boxingProfile = SportMuscleProfile(
        weights = mapOf(
            LiftMuscle.frontDelts to 0.90,
            LiftMuscle.sideDelts to 0.75,
            LiftMuscle.triceps to 0.75,
            LiftMuscle.chest to 0.60,
            LiftMuscle.upperBack to 0.60,
            LiftMuscle.obliques to 0.80,
            LiftMuscle.abs to 0.75,
            LiftMuscle.calves to 0.65,
            LiftMuscle.quads to 0.55,
            LiftMuscle.neck to 0.35,
        ),
        defaultIntensity = 1.05,
    )

    private val climbingProfile = SportMuscleProfile(
        weights = mapOf(
            LiftMuscle.forearms to 1.0,
            LiftMuscle.lats to 0.95,
            LiftMuscle.upperBack to 0.85,
            LiftMuscle.biceps to 0.80,
            LiftMuscle.abs to 0.65,
            LiftMuscle.rearDelts to 0.55,
            LiftMuscle.calves to 0.45,
            LiftMuscle.quads to 0.45,
        ),
        defaultIntensity = 0.90,
    )

    private val yogaPilatesProfile = SportMuscleProfile(
        weights = mapOf(
            LiftMuscle.abs to 0.70,
            LiftMuscle.obliques to 0.60,
            LiftMuscle.lowerBack to 0.50,
            LiftMuscle.glutes to 0.50,
            LiftMuscle.frontDelts to 0.45,
            LiftMuscle.quads to 0.45,
            LiftMuscle.hamstrings to 0.40,
        ),
        defaultIntensity = 0.55,
    )

    private val skiingProfile = SportMuscleProfile(
        weights = mapOf(
            LiftMuscle.quads to 1.0,
            LiftMuscle.glutes to 0.80,
            LiftMuscle.hamstrings to 0.65,
            LiftMuscle.calves to 0.70,
            LiftMuscle.adductors to 0.60,
            LiftMuscle.abductors to 0.60,
            LiftMuscle.abs to 0.55,
            LiftMuscle.obliques to 0.55,
            LiftMuscle.lowerBack to 0.45,
        ),
        defaultIntensity = 0.90,
    )

    private val paddlingProfile = SportMuscleProfile(
        weights = mapOf(
            LiftMuscle.lats to 0.90,
            LiftMuscle.upperBack to 0.80,
            LiftMuscle.frontDelts to 0.75,
            LiftMuscle.obliques to 0.75,
            LiftMuscle.abs to 0.65,
            LiftMuscle.biceps to 0.55,
            LiftMuscle.triceps to 0.55,
            LiftMuscle.forearms to 0.60,
        ),
        defaultIntensity = 0.85,
    )

    /** Fallback for unattributed strength sessions (when no `LiftSetEntity` rows exist). */
    private val generalStrengthProfile = SportMuscleProfile(
        weights = mapOf(
            LiftMuscle.chest to 0.65,
            LiftMuscle.lats to 0.65,
            LiftMuscle.upperBack to 0.65,
            LiftMuscle.frontDelts to 0.55,
            LiftMuscle.triceps to 0.50,
            LiftMuscle.biceps to 0.50,
            LiftMuscle.quads to 0.70,
            LiftMuscle.glutes to 0.65,
            LiftMuscle.hamstrings to 0.60,
            LiftMuscle.abs to 0.50,
        ),
        defaultIntensity = 0.85,
    )

    internal val sportRules: List<Pair<String, SportMuscleProfile>> = listOf(
        // Running / Walking / Hiking
        "treadmill run" to runningProfile,
        "trail run" to runningProfile,
        "running" to runningProfile,
        "run" to runningProfile,
        "treadmill walk" to walkingProfile,
        "walking" to walkingProfile,
        "walk" to walkingProfile,
        "rucking" to hikingProfile,
        "hiking" to hikingProfile,
        "hike" to hikingProfile,
        "snowshoeing" to hikingProfile,
        "stair climber" to hikingProfile,
        "elliptical" to runningProfile,
        "jump rope" to SportMuscleProfile(
            weights = mapOf(
                LiftMuscle.calves to 1.0,
                LiftMuscle.quads to 0.65,
                LiftMuscle.forearms to 0.45,
                LiftMuscle.frontDelts to 0.40,
                LiftMuscle.abs to 0.40,
            ),
            defaultIntensity = 1.0,
        ),

        // Cycling
        "mountain biking" to cyclingProfile,
        "indoor cycle" to cyclingProfile,
        "spinning" to cyclingProfile,
        "cycling" to cyclingProfile,
        "biking" to cyclingProfile,
        "bike" to cyclingProfile,

        // Rowing & Paddling
        "row machine" to rowingProfile,
        "rowing" to rowingProfile,
        "kayaking" to paddlingProfile,
        "stand up paddleboard" to paddlingProfile,
        "paddling" to paddlingProfile,
        "surfing" to paddlingProfile,

        // Swimming & Water
        "open water swim" to swimmingProfile,
        "pool swim" to swimmingProfile,
        "swimming" to swimmingProfile,
        "swim" to swimmingProfile,
        "water polo" to swimmingProfile,

        // Racquet sports
        "padel" to racquetProfile,
        "tennis" to racquetProfile,
        "pickleball" to racquetProfile,
        "badminton" to racquetProfile,
        "squash" to racquetProfile,
        "racquetball" to racquetProfile,
        "table tennis" to racquetProfile,
        "golf" to SportMuscleProfile(
            weights = mapOf(
                LiftMuscle.obliques to 0.70,
                LiftMuscle.upperBack to 0.50,
                LiftMuscle.forearms to 0.50,
                LiftMuscle.glutes to 0.45,
                LiftMuscle.calves to 0.40,
            ),
            defaultIntensity = 0.50,
        ),

        // Field & Court
        "soccer" to fieldCourtProfile,
        "football" to fieldCourtProfile,
        "rugby" to fieldCourtProfile,
        "basketball" to fieldCourtProfile,
        "volleyball" to fieldCourtProfile,
        "handball" to fieldCourtProfile,
        "lacrosse" to fieldCourtProfile,
        "hockey" to fieldCourtProfile,
        "netball" to fieldCourtProfile,
        "frisbee" to fieldCourtProfile,
        "cricket" to fieldCourtProfile,
        "baseball" to fieldCourtProfile,
        "softball" to fieldCourtProfile,
        "spikeball" to fieldCourtProfile,
        "dancing" to fieldCourtProfile,

        // Combat
        "kickboxing" to boxingProfile,
        "boxing" to boxingProfile,
        "martial arts" to boxingProfile,
        "jiu jitsu" to boxingProfile,
        "wrestling" to boxingProfile,
        "fencing" to racquetProfile,

        // Climbing / Gymnastics / Calisthenics
        "climbing" to climbingProfile,
        "gymnastics" to climbingProfile,
        "calisthenics" to hiitProfile,

        // Snow & Skate
        "skiing" to skiingProfile,
        "snowboarding" to skiingProfile,
        "skating" to skiingProfile,
        "skateboarding" to skiingProfile,

        // HIIT / CrossFit / Boot camp
        "hiit" to hiitProfile,
        "crossfit" to hiitProfile,
        "boot camp" to hiitProfile,

        // Mind-body
        "yoga" to yogaPilatesProfile,
        "pilates" to yogaPilatesProfile,
        "stretching" to SportMuscleProfile(
            weights = mapOf(
                LiftMuscle.hamstrings to 0.30,
                LiftMuscle.quads to 0.30,
                LiftMuscle.lowerBack to 0.30,
                LiftMuscle.upperBack to 0.30,
            ),
            defaultIntensity = 0.30,
        ),

        // Strength fallback (only used if a Strength workout has no LiftSetEntity rows)
        "strength" to generalStrengthProfile,
        "weightlifting" to generalStrengthProfile,
        "bodybuilding" to generalStrengthProfile,
        "powerlifting" to generalStrengthProfile,
    )
}
