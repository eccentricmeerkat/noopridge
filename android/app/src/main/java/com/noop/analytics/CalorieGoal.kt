package com.noop.analytics

import kotlin.math.roundToInt

/**
 * RS-11c (C8, decision D5): the daily calorie target behind the weight goal's "hit your calorie goal" habit.
 *
 * Maintenance is estimated with Mifflin-St Jeor at a light activity factor. The goal is maintenance minus 500 kcal, but the
 * deficit never exceeds 25 percent of maintenance and the goal never drops below a safe floor (1,500 kcal for women, 1,800
 * for men, the midpoint for anyone who is neither). It is an estimate from age, sex, height and weight, not medical advice.
 */
object CalorieGoal {
    const val DEFICIT_KCAL = 500.0
    const val MAX_DEFICIT_FRACTION = 0.25
    const val FLOOR_FEMALE = 1500.0
    const val FLOOR_MALE = 1800.0
    const val ACTIVITY_FACTOR = 1.4

    /** A day counts as a hit when intake is within this much of the goal, and never under the floor. */
    private const val BELOW_GOAL_KCAL = 150.0
    private const val ABOVE_GOAL_KCAL = 100.0

    data class Plan(val maintenance: Double, val goal: Double, val floor: Double, val range: ClosedFloatingPointRange<Double>)

    fun floorFor(sex: String): Double = when (sex.lowercase()) {
        "female" -> FLOOR_FEMALE
        "male" -> FLOOR_MALE
        else -> (FLOOR_FEMALE + FLOOR_MALE) / 2.0
    }

    fun maintenanceKcal(sex: String, age: Int, heightCm: Double, weightKg: Double): Double {
        val sexTerm = when (sex.lowercase()) { "female" -> -161.0; "male" -> 5.0; else -> -78.0 }
        val bmr = 10.0 * weightKg + 6.25 * heightCm - 5.0 * age + sexTerm
        return bmr * ACTIVITY_FACTOR
    }

    fun plan(sex: String, age: Int, heightCm: Double, weightKg: Double): Plan {
        val maintenance = maintenanceKcal(sex, age, heightCm, weightKg)
        val floor = floorFor(sex)
        val deficit = minOf(DEFICIT_KCAL, maintenance * MAX_DEFICIT_FRACTION)
        // Never above maintenance, even when the floor is higher than a small person's maintenance.
        val goal = minOf(maxOf(maintenance - deficit, floor), maintenance)
        val low = maxOf(floor, goal - BELOW_GOAL_KCAL).coerceAtMost(goal)
        val high = minOf(goal + ABOVE_GOAL_KCAL, maintenance).coerceAtLeast(goal)
        return Plan(maintenance, goal, floor, low..high)
    }

    /** "1,850 kcal" style label for the rounded goal. */
    fun label(plan: Plan): String = "${plan.goal.roundToInt()} kcal"
}
