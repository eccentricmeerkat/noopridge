package com.noop.data

import android.content.Context
import com.noop.ui.NoopPrefs

/**
 * SharedPreferences store for Achievements settings & backfill state (Ridge-S12).
 *
 *  - [KEY_ENABLED]: mirrors the "Badges, streaks and records" master switch at the bottom of
 *    `Achievements.dc.html` (default `true`). Turning it off hides badges/streaks/records across
 *    the UI without deleting earned history.
 *  - [KEY_BACKFILL_COMPLETED]: `true` after the first silent history backfill has persisted, so
 *    subsequent live evaluations emit `notified = false` for newly earned badges.
 */
object AchievementPrefs {
    const val KEY_ENABLED = "achievements.enabled"
    const val KEY_BACKFILL_COMPLETED = "achievements.backfillCompleted"
    const val KEY_PINNED_WIDGET_ACHIEVEMENT_ID = "achievements.pinnedWidgetId"
    /** RS-11d: set once the wrongly earned "Time on the Ridge" rows have been cleared. */
    const val KEY_TENURE_FIX_APPLIED = "achievements.tenureFixV1"

    fun enabled(context: Context): Boolean =
        NoopPrefs.of(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        NoopPrefs.of(context).edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }

    fun tenureFixApplied(context: Context): Boolean =
        NoopPrefs.of(context).getBoolean(KEY_TENURE_FIX_APPLIED, false)

    fun setTenureFixApplied(context: Context, applied: Boolean) {
        NoopPrefs.of(context).edit().putBoolean(KEY_TENURE_FIX_APPLIED, applied).apply()
    }

    fun backfillCompleted(context: Context): Boolean =
        NoopPrefs.of(context).getBoolean(KEY_BACKFILL_COMPLETED, false)

    fun setBackfillCompleted(context: Context, completed: Boolean) {
        NoopPrefs.of(context).edit()
            .putBoolean(KEY_BACKFILL_COMPLETED, completed)
            .apply()
    }

    fun pinnedWidgetAchievementId(context: Context): String? =
        NoopPrefs.of(context).getString(KEY_PINNED_WIDGET_ACHIEVEMENT_ID, null)?.takeIf { it.isNotBlank() }

    fun setPinnedWidgetAchievementId(context: Context, id: String?) {
        val editor = NoopPrefs.of(context).edit()
        if (id.isNullOrBlank()) {
            editor.remove(KEY_PINNED_WIDGET_ACHIEVEMENT_ID)
        } else {
            editor.putString(KEY_PINNED_WIDGET_ACHIEVEMENT_ID, id)
        }
        editor.apply()
    }
}
