package com.noop.notif

import android.content.Context
import com.noop.NoopApplication
import com.noop.ui.NotifPrefs

/**
 * RS-9 (V2 Notifications board): each alert is either phone only or also buzzes the strap, set by the strap icon on
 * its row. The poster calls [fire] after it has posted its notification. Quiet hours silence the buzz.
 */
internal object StrapBuzz {
    enum class Alert(val key: String, val defaultOn: Boolean) {
        HEALTH("health", true),
        STRAP("strap", true),
        CHARGE("charge", false),
        WORKOUT("workout", false),
        TARGET("target", false),
        MOVE("move", true),
    }

    private fun prefKey(alert: Alert) = "notif.strapBuzz.${alert.key}"

    fun enabled(ctx: Context, alert: Alert): Boolean = NotifPrefs.getBool(ctx, prefKey(alert), alert.defaultOn)

    fun setEnabled(ctx: Context, alert: Alert, on: Boolean) = NotifPrefs.setBool(ctx, prefKey(alert), on)

    /** Pure quiet-hours gate (`RS-12e`): health exceptions (illness & HR alerts) break through when enabled. */
    fun shouldSuppressForQuietHours(
        alert: Alert,
        inQuietHours: Boolean,
        healthExceptionsBreakThrough: Boolean,
    ): Boolean {
        if (!inQuietHours) return false
        if (alert == Alert.HEALTH && healthExceptionsBreakThrough) return false
        return true
    }

    /** A no-op when the alert is phone only, inside quiet hours (unless health exception breaks through), or with no strap connected. */
    fun fire(ctx: Context, alert: Alert, loops: Int = 2) {
        if (!enabled(ctx, alert)) return
        if (shouldSuppressForQuietHours(alert, NotifPrefs.inQuietHours(ctx), NotifPrefs.healthExceptionsBreakThrough(ctx))) {
            return
        }
        runCatching { (ctx.applicationContext as? NoopApplication)?.ble?.buzz(loops) }
    }
}
