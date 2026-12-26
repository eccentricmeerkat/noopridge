package com.noop.notif

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.noop.ui.NoopPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Robolectric tests for [BatteryAlertNotifier] verifying RS-6-01 copy, dedicated "Strap battery"
 * channel, threshold, hysteresis, charging suppression, unknown state, and the Notifications toggle.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BatteryAlertNotifierTest {

    private lateinit var context: Context
    private lateinit var nm: NotificationManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        NoopPrefs.of(context).edit().clear().commit()
        nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancelAll()
        val app = context as android.app.Application
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    @Test
    fun fifteenPercentDoesNothingAndFourteenPostsDedicatedChannelNotification() {
        BatteryAlertNotifier.onBatteryUpdate(context, currPct = 15, charging = false)
        assertEquals(0, Shadows.shadowOf(nm).allNotifications.size)

        BatteryAlertNotifier.onBatteryUpdate(context, currPct = 14, charging = false)
        val posted = Shadows.shadowOf(nm).allNotifications
        assertEquals(1, posted.size)
        val notif = posted.single()
        assertEquals(BatteryAlertNotifier.LOW_CHANNEL_ID, notif.channelId)
        assertEquals("Strap battery low", notif.extras.getString(Notification.EXTRA_TITLE))
        assertEquals(
            "Your strap is at 14%. Charge it soon so tonight's sleep is recorded.",
            notif.extras.getString(Notification.EXTRA_TEXT),
        )
        val channel = nm.getNotificationChannel(BatteryAlertNotifier.LOW_CHANNEL_ID)
        assertNotNull(channel)
        assertEquals("Strap battery", channel.name.toString())
    }

    @Test
    fun hysteresisDoesNotRefireUntilChargingOrAboveTwenty() {
        BatteryAlertNotifier.onBatteryUpdate(context, currPct = 14, charging = false)
        assertEquals(1, Shadows.shadowOf(nm).allNotifications.size)
        nm.cancelAll()

        BatteryAlertNotifier.onBatteryUpdate(context, currPct = 13, charging = false)
        BatteryAlertNotifier.onBatteryUpdate(context, currPct = 12, charging = false)
        BatteryAlertNotifier.onBatteryUpdate(context, currPct = 20, charging = false)
        BatteryAlertNotifier.onBatteryUpdate(context, currPct = 14, charging = false)
        assertEquals(0, Shadows.shadowOf(nm).allNotifications.size)

        // Strictly > 20% re-arms.
        BatteryAlertNotifier.onBatteryUpdate(context, currPct = 21, charging = false)
        BatteryAlertNotifier.onBatteryUpdate(context, currPct = 13, charging = false)
        assertEquals(1, Shadows.shadowOf(nm).allNotifications.size)
        assertTrue(
            Shadows.shadowOf(nm).allNotifications.single().extras
                .getString(Notification.EXTRA_TEXT)!!
                .contains("13%"),
        )
        nm.cancelAll()

        // Charging re-arms without posting at 10%.
        BatteryAlertNotifier.onBatteryUpdate(context, currPct = 10, charging = true)
        assertEquals(0, Shadows.shadowOf(nm).allNotifications.size)

        BatteryAlertNotifier.onBatteryUpdate(context, currPct = 10, charging = false)
        assertEquals(1, Shadows.shadowOf(nm).allNotifications.size)
        assertTrue(
            Shadows.shadowOf(nm).allNotifications.single().extras
                .getString(Notification.EXTRA_TEXT)!!
                .contains("10%"),
        )
    }

    @Test
    fun unknownBatteryDoesNothing() {
        BatteryAlertNotifier.onBatteryUpdate(context, currPct = null, charging = false)
        assertEquals(0, Shadows.shadowOf(nm).allNotifications.size)
    }

    @Test
    fun settingOffSuppressesNotificationWhileInAppWarningRemainsActive() {
        assertTrue(NoopPrefs.batteryAlerts(context))
        NoopPrefs.setBatteryAlerts(context, false)
        assertFalse(NoopPrefs.batteryAlerts(context))

        BatteryAlertNotifier.onBatteryUpdate(context, currPct = 14, charging = false)
        assertEquals(0, Shadows.shadowOf(nm).allNotifications.size)
        // In-app warning remains active even when the notification toggle is off or permission is denied.
        assertTrue(BatteryAlertPolicy.isLow(pct = 14, connected = true, charging = false))

        // Permission check helper tracks grant state cleanly.
        val app = context as android.app.Application
        Shadows.shadowOf(app).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        assertEquals(
            PackageManager.PERMISSION_DENIED,
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS),
        )
        assertFalse(BatteryAlertNotifier.hasNotificationPermission(context))
    }
}
