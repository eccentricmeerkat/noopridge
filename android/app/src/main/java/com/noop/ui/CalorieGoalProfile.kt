package com.noop.ui

import android.content.Context
import com.noop.analytics.CalorieGoal

/** RS-11c: reads the profile once and returns the calorie range, or null while age or sex has not been entered. */
object CalorieGoalProfile {
    fun planOrNull(context: Context): CalorieGoal.Plan? {
        val p = ProfileStore.from(context)
        val sex = p.knownSex ?: return null
        if (!p.ageEntered) return null
        return CalorieGoal.plan(sex, p.age, p.heightCm, p.weightKg)
    }

    fun rangeOrNull(context: Context): ClosedFloatingPointRange<Double>? = planOrNull(context)?.range
}
