package com.noop.notif

import android.app.Notification
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.noop.NoopApplication
import com.noop.ui.NotifPrefs

/**
 * Wrist alerts & Smart Haptics — mirror selected app, person, and call notifications to a strap buzz.
 *
 * Declaring this service (with BIND_NOTIFICATION_LISTENER_SERVICE in the manifest) is what makes NOOP
 * appear in Android's **Notification Access** list at all (issue #52). When the user grants access,
 * Android binds this service and delivers [onNotificationPosted]; we gate on [SmartHapticsDelivery]
 * in the exact RS-12e delivery order:
 *   master on -> noise/repeat dedupe -> chosen person or app -> quiet hours -> worn -> importance -> buzz.
 *
 * Privacy contract: we read ONLY package name, channel importance, flags, and in-memory sender label
 * to match against the user's chosen people list. Message text and notification history are NEVER
 * read, stored, or logged.
 */
class NoopNotificationListener : NotificationListenerService() {

    // #1115: notification keys we've already buzzed for a native timer/alarm (CATEGORY_ALARM).
    private val buzzedAlarmKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    // RS-12e: notification keys we've already buzzed for Smart Haptics / Wrist Alerts so updates
    // and repeats buzz once; cleared in onNotificationRemoved when the notification is dismissed.
    private val buzzedNotifKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val ctx = applicationContext
        val n = sbn.notification ?: return

        if (VoipCallClassifier.isKnownVoipPackage(sbn.packageName)) {
            val metadata = VoipCallClassifier.metadataOf(n, isOngoing = sbn.isOngoing)
            if (VoipCallClassifier.isIncomingCallNotification(sbn.packageName, metadata)) {
                // An incoming VoIP call is handled ONLY by the Calls path — never ALSO as a per-app alert.
                CallAlertController.start(ctx, CallAlertSource.VOIP, sbn.key)
                return
            } else {
                CallAlertController.stop(CallAlertSource.VOIP, sbn.key)
            }
        }

        // Native Clock timer/alarm -> wrist buzz (#1115 follow-up).
        if (n.category == Notification.CATEGORY_ALARM &&
            sbn.packageName != ctx.packageName &&
            NotifPrefs.getBool(ctx, NotifPrefs.MASTER, false) &&
            NotifPrefs.getBool(ctx, NotifPrefs.ALARM_TIMER, false)) {
            val ble = (application as? NoopApplication)?.ble
            if (ble != null && !NotifPrefs.inQuietHours(ctx) &&
                (!NotifPrefs.getBool(ctx, NotifPrefs.WORN, true) || ble.state.value.worn) &&
                buzzedAlarmKeys.add(sbn.key)) {
                ble.buzz(3)
            }
            return
        }

        // Never mirror NOOP's own notifications back to the strap.
        if (sbn.packageName == ctx.packageName) return

        val ble = (application as? NoopApplication)?.ble ?: return

        val channelImportance = resolveChannelImportance(sbn.key)
        val incoming = SmartHapticsDelivery.extractMetadata(
            key = sbn.key,
            packageName = sbn.packageName,
            notification = n,
            isOngoing = sbn.isOngoing,
            channelImportance = channelImportance,
        )

        val smartMaster = SmartHapticsPrefs.masterEnabled(ctx)
        val wristMaster = NotifPrefs.getBool(ctx, NotifPrefs.MASTER, false)
        val enabledApps = buildMap<String, Int> {
            if (NotifPrefs.appEnabled(ctx, sbn.packageName)) {
                val taps = if (smartMaster) {
                    val spec = SmartHapticsPrefs.APP_CATALOG.firstOrNull { it.packageName == sbn.packageName }
                    SmartHapticsPrefs.appTaps(ctx, sbn.packageName, spec?.defaultTaps ?: NotifPrefs.appLoops(ctx, sbn.packageName))
                } else {
                    NotifPrefs.appLoops(ctx, sbn.packageName)
                }
                put(sbn.packageName, taps)
            }
        }

        val config = SmartHapticsDelivery.Config(
            smartHapticsMaster = smartMaster,
            wristAlertsMaster = wristMaster,
            messagesEnabled = SmartHapticsPrefs.messagesEnabled(ctx),
            messagesTaps = SmartHapticsPrefs.messagesTaps(ctx),
            people = SmartHapticsPrefs.people(ctx),
            enabledApps = enabledApps,
            allOtherApps = NotifPrefs.getBool(ctx, NotifPrefs.ALL_OTHER, false),
            importantOnly = SmartHapticsPrefs.importantOnly(ctx),
            inQuietHours = NotifPrefs.inQuietHours(ctx),
            onlyWhenWorn = NotifPrefs.getBool(ctx, NotifPrefs.WORN, true),
            strapWorn = ble.state.value.worn,
        )

        val decision = SmartHapticsDelivery.evaluate(incoming, config, buzzedNotifKeys)
        if (decision.shouldBuzz) {
            ble.buzz(decision.taps)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (VoipCallClassifier.isKnownVoipPackage(sbn.packageName)) {
            CallAlertController.stop(CallAlertSource.VOIP, sbn.key)
        }
        buzzedAlarmKeys.remove(sbn.key)
        buzzedNotifKeys.remove(sbn.key)
    }

    private fun resolveChannelImportance(key: String): Int? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        return runCatching {
            val rankingMap = currentRanking ?: return null
            val ranking = Ranking()
            if (rankingMap.getRanking(key, ranking)) ranking.importance else null
        }.getOrNull()
    }
}
