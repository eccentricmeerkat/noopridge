package com.noop.data

import android.content.Context
import com.noop.ui.NoopPrefs
import java.time.DayOfWeek

/**
 * SharedPreferences store for Goals preferences (Ridge-S8).
 *
 * Backup contract (`BackupSettingsCodec.WHITELIST`):
 *  - `goals.weekStart` (STRING, default `"MONDAY"`) — backed up in `.noopbak` `settings.json`.
 */
object GoalPrefs {
    const val KEY_WEEK_START = "goals.weekStart"
    const val KEY_PAUSED = "goals.paused"
    const val KEY_NOTIF_WEEKLY_REACHED = "goals.notif.weeklyReached"
    const val KEY_NOTIF_FALLING_BEHIND = "goals.notif.fallingBehind"
    const val KEY_NOTIF_NEW_BADGE = "goals.notif.newBadge"
    const val KEY_NOTIF_LONG_MILESTONE = "goals.notif.longMilestone"

    const val DEFAULT_WEEK_START = "MONDAY"

    /** Pure parser shared with tests and backup restore; invalid/null defaults to [DayOfWeek.MONDAY]. */
    fun parseWeekStart(raw: String?): DayOfWeek {
        val cleaned = raw?.trim()?.uppercase().orEmpty()
        return DayOfWeek.entries.firstOrNull { it.name == cleaned } ?: DayOfWeek.MONDAY
    }

    fun weekStart(context: Context): DayOfWeek =
        parseWeekStart(NoopPrefs.of(context).getString(KEY_WEEK_START, DEFAULT_WEEK_START))

    fun setWeekStart(context: Context, dayOfWeek: DayOfWeek) {
        NoopPrefs.of(context).edit()
            .putString(KEY_WEEK_START, dayOfWeek.name)
            .apply()
    }

    fun paused(context: Context): Boolean =
        NoopPrefs.of(context).getBoolean(KEY_PAUSED, false)

    fun setPaused(context: Context, paused: Boolean) {
        NoopPrefs.of(context).edit()
            .putBoolean(KEY_PAUSED, paused)
            .apply()
    }

    fun notifWeeklyReached(context: Context): Boolean =
        NoopPrefs.of(context).getBoolean(KEY_NOTIF_WEEKLY_REACHED, true)

    fun setNotifWeeklyReached(context: Context, on: Boolean) {
        NoopPrefs.of(context).edit().putBoolean(KEY_NOTIF_WEEKLY_REACHED, on).apply()
    }

    fun notifFallingBehind(context: Context): Boolean =
        NoopPrefs.of(context).getBoolean(KEY_NOTIF_FALLING_BEHIND, false)

    fun setNotifFallingBehind(context: Context, on: Boolean) {
        NoopPrefs.of(context).edit().putBoolean(KEY_NOTIF_FALLING_BEHIND, on).apply()
    }

    fun notifNewBadge(context: Context): Boolean =
        NoopPrefs.of(context).getBoolean(KEY_NOTIF_NEW_BADGE, true)

    fun setNotifNewBadge(context: Context, on: Boolean) {
        NoopPrefs.of(context).edit().putBoolean(KEY_NOTIF_NEW_BADGE, on).apply()
    }

    fun notifLongMilestone(context: Context): Boolean =
        NoopPrefs.of(context).getBoolean(KEY_NOTIF_LONG_MILESTONE, true)

    fun setNotifLongMilestone(context: Context, on: Boolean) {
        NoopPrefs.of(context).edit().putBoolean(KEY_NOTIF_LONG_MILESTONE, on).apply()
    }

    private const val KEY_DESCRIPTION_PREFIX = "goals.desc."

    fun goalDescription(context: Context, goalId: String): String? =
        NoopPrefs.of(context).getString(KEY_DESCRIPTION_PREFIX + goalId, null)?.takeIf { it.isNotBlank() }

    fun setGoalDescription(context: Context, goalId: String, description: String?) {
        val editor = NoopPrefs.of(context).edit()
        if (description.isNullOrBlank()) {
            editor.remove(KEY_DESCRIPTION_PREFIX + goalId)
        } else {
            editor.putString(KEY_DESCRIPTION_PREFIX + goalId, description.trim())
        }
        editor.apply()
    }

    /**
     * Resolve a goal's persisted description, falling back deterministically to the reviewed
     * template explanation for [metricKey] (so goals created prior to this fix still show context).
     */
    fun resolveGoalDescription(context: Context, goalId: String, metricKey: String): String? =
        goalDescription(context, goalId)
            ?: com.noop.analytics.GoalDecompositionEngine.defaultDescriptionForMetric(metricKey)
}
