package com.noop.data

import android.content.Context
import com.noop.ui.NoopPrefs

/**
 * SharedPreferences store for Mindfulness preferences (Ridge-S5).
 *
 * Backup contract (`BackupSettingsCodec.WHITELIST`):
 *  - `mind.weeklyTargetDays` (INT, default 5) — backed up in `.noopbak` `settings.json`.
 *  - `mind.reminderTime` (STRING, default `"07:00"`) — backed up in `.noopbak` `settings.json`.
 *  - `mind.hcWriteback` (BOOL, default OFF) — deliberately NOT backed up (device-specific Health
 *    Connect permission state, matching `noop.hcWriteback` exclusion).
 */
object MindPrefs {
    const val KEY_WEEKLY_TARGET_DAYS = "mind.weeklyTargetDays"
    const val KEY_REMINDER_ENABLED = "mind.reminderEnabled"
    const val KEY_REMINDER_TIME = "mind.reminderTime"
    const val KEY_HC_WRITEBACK = "mind.hcWriteback"
    const val KEY_HC_PERMISSION_PAUSED = "mind.hcPermissionPaused"

    const val KEY_SESSION_START_BELL = "mind.session.startBell"
    const val KEY_SESSION_INTERVAL_BELL = "mind.session.intervalBell"
    const val KEY_SESSION_END_BELL = "mind.session.endBell"
    const val KEY_SESSION_HAPTICS = "mind.session.haptics"

    const val KEY_SESSION_NOISE = "mind.session.noise"
    const val KEY_SESSION_AMBIENT = "mind.session.ambient"
    const val KEY_SESSION_MINUTES = "mind.session.minutes"

    const val DEFAULT_WEEKLY_TARGET_DAYS = 5
    const val DEFAULT_REMINDER_TIME = "07:00"

    fun weeklyTargetDays(context: Context): Int =
        NoopPrefs.of(context).getInt(KEY_WEEKLY_TARGET_DAYS, DEFAULT_WEEKLY_TARGET_DAYS)
            .coerceIn(1, 7)

    fun setWeeklyTargetDays(context: Context, days: Int) {
        NoopPrefs.of(context).edit()
            .putInt(KEY_WEEKLY_TARGET_DAYS, days.coerceIn(1, 7))
            .apply()
    }

    fun reminderEnabled(context: Context): Boolean =
        NoopPrefs.of(context).getBoolean(KEY_REMINDER_ENABLED, false)

    fun setReminderEnabled(context: Context, enabled: Boolean) {
        NoopPrefs.of(context).edit()
            .putBoolean(KEY_REMINDER_ENABLED, enabled)
            .apply()
    }

    fun reminderTime(context: Context): String =
        NoopPrefs.of(context).getString(KEY_REMINDER_TIME, DEFAULT_REMINDER_TIME)
            ?.takeIf { it.isNotBlank() } ?: DEFAULT_REMINDER_TIME

    fun setReminderTime(context: Context, time: String) {
        NoopPrefs.of(context).edit()
            .putString(KEY_REMINDER_TIME, time)
            .apply()
    }

    /** Opt-in Health Connect write-back switch — always defaults to OFF until user enables it. */
    fun hcWritebackEnabled(context: Context): Boolean =
        NoopPrefs.of(context).getBoolean(KEY_HC_WRITEBACK, false)

    fun setHcWritebackEnabled(context: Context, enabled: Boolean) {
        NoopPrefs.of(context).edit()
            .putBoolean(KEY_HC_WRITEBACK, enabled)
            .apply()
    }

    /** True when the user previously enabled HC write-back/import and permission was later revoked. */
    fun hcPermissionPaused(context: Context): Boolean =
        NoopPrefs.of(context).getBoolean(KEY_HC_PERMISSION_PAUSED, false)

    fun setHcPermissionPaused(context: Context, paused: Boolean) {
        NoopPrefs.of(context).edit()
            .putBoolean(KEY_HC_PERMISSION_PAUSED, paused)
            .apply()
    }

    fun sessionStartBell(context: Context): Boolean =
        NoopPrefs.of(context).getBoolean(KEY_SESSION_START_BELL, true)

    fun setSessionStartBell(context: Context, on: Boolean) {
        NoopPrefs.of(context).edit().putBoolean(KEY_SESSION_START_BELL, on).apply()
    }

    fun sessionIntervalBell(context: Context): Boolean =
        NoopPrefs.of(context).getBoolean(KEY_SESSION_INTERVAL_BELL, true)

    fun setSessionIntervalBell(context: Context, on: Boolean) {
        NoopPrefs.of(context).edit().putBoolean(KEY_SESSION_INTERVAL_BELL, on).apply()
    }

    fun sessionEndBell(context: Context): Boolean =
        NoopPrefs.of(context).getBoolean(KEY_SESSION_END_BELL, true)

    fun setSessionEndBell(context: Context, on: Boolean) {
        NoopPrefs.of(context).edit().putBoolean(KEY_SESSION_END_BELL, on).apply()
    }

    fun sessionHaptics(context: Context): Boolean =
        NoopPrefs.of(context).getBoolean(KEY_SESSION_HAPTICS, true)

    fun setSessionHaptics(context: Context, on: Boolean) {
        NoopPrefs.of(context).edit().putBoolean(KEY_SESSION_HAPTICS, on).apply()
    }

    /** The length picked for the session about to open. */
    fun sessionMinutes(context: Context): Int =
        NoopPrefs.of(context).getInt(KEY_SESSION_MINUTES, 10)

    fun setSessionMinutes(context: Context, minutes: Int) {
        NoopPrefs.of(context).edit().putInt(KEY_SESSION_MINUTES, minutes).apply()
    }

    /**
     * RS-11: the background sound for a session: 0 off, 1 white noise, 2 deep meditation. A phone that only has the
     * old on/off noise setting reads as white noise.
     */
    fun sessionAmbient(context: Context): Int {
        val prefs = NoopPrefs.of(context)
        return if (prefs.contains(KEY_SESSION_AMBIENT)) prefs.getInt(KEY_SESSION_AMBIENT, 0).coerceIn(0, 2)
        else if (prefs.getBoolean(KEY_SESSION_NOISE, false)) 1 else 0
    }

    fun setSessionAmbient(context: Context, ambient: Int) {
        NoopPrefs.of(context).edit().putInt(KEY_SESSION_AMBIENT, ambient.coerceIn(0, 2)).apply()
    }
}
