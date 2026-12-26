package com.noop.notif

import android.app.Notification
import android.app.NotificationManager
import android.os.Build

/**
 * Pure delivery decision engine for [NoopNotificationListener] (`RS-12e`).
 *
 * Enforces the exact delivery order from the RS-12e specification:
 *  1. Master on (Smart Haptics master or Wrist Alerts master)
 *  2. Skip noise: ongoing / foreground-service / group summary / repeat duplicate
 *  3. Chosen person or app (person match beats app pattern)
 *  4. Quiet hours
 *  5. Worn check (if "only when worn" is enabled)
 *  6. Importance check (high-importance channel; chosen people still get through)
 *  7. Buzz that entry's tap pattern (`1..5`)
 *
 * Privacy contract: [IncomingNotification] carries ONLY package name, importance, flags,
 * key, and an in-memory sender label (never message text, body, or history). Nothing in
 * this class logs or persists sender names or notification payloads.
 */
object SmartHapticsDelivery {

    /** Reason a notification was suppressed or delivered. */
    enum class Reason {
        BUZZ_PERSON,
        BUZZ_MESSAGES,
        BUZZ_APP,
        MASTER_OFF,
        NOISE_FILTERED,
        REPEAT_DEDUPED,
        NO_MATCH,
        QUIET_HOURS,
        NOT_WORN,
        LOW_IMPORTANCE,
    }

    /** Result of evaluating a single incoming notification. */
    data class Decision(
        val shouldBuzz: Boolean,
        val taps: Int = 0,
        val reason: Reason,
    )

    /** Privacy-minimal metadata read from a posted notification (never message text). */
    data class IncomingNotification(
        val key: String,
        val packageName: String,
        val senderName: String?,
        val importance: Int,
        val isOngoing: Boolean = false,
        val isForegroundService: Boolean = false,
        val isGroupSummary: Boolean = false,
    )

    /** Snapshot of user preferences + strap state for pure evaluation. */
    data class Config(
        val smartHapticsMaster: Boolean,
        val wristAlertsMaster: Boolean,
        val messagesEnabled: Boolean,
        val messagesTaps: Int,
        val people: List<SmartHapticsPerson>,
        val enabledApps: Map<String, Int>,
        val allOtherApps: Boolean,
        val allOtherAppsTaps: Int = 2,
        val importantOnly: Boolean,
        val inQuietHours: Boolean,
        val onlyWhenWorn: Boolean,
        val strapWorn: Boolean,
        val messagingPackages: Set<String> = SmartHapticsPrefs.MESSAGING_PACKAGES,
    )

    /**
     * Evaluate [incoming] against [config] in the exact RS-12e delivery order.
     *
     * [alreadyBuzzedKeys] tracks active notification keys that have already triggered a buzz
     * (cleared when the notification is removed) so updating/repeating notifications buzz once.
     */
    fun evaluate(
        incoming: IncomingNotification,
        config: Config,
        alreadyBuzzedKeys: MutableSet<String>? = null,
    ): Decision {
        // 1. Master gate
        val anyMaster = config.smartHapticsMaster || config.wristAlertsMaster
        if (!anyMaster) return Decision(shouldBuzz = false, reason = Reason.MASTER_OFF)

        // 2. Skip noise (ongoing, foreground service, group summaries) & repeats
        if (incoming.isOngoing || incoming.isForegroundService || incoming.isGroupSummary) {
            return Decision(shouldBuzz = false, reason = Reason.NOISE_FILTERED)
        }
        if (alreadyBuzzedKeys != null && incoming.key in alreadyBuzzedKeys) {
            return Decision(shouldBuzz = false, reason = Reason.REPEAT_DEDUPED)
        }

        // 3. Chosen person or app (person match beats app pattern)
        val matchedPerson = if (config.smartHapticsMaster) {
            matchPerson(incoming.senderName, config.people)
        } else {
            null
        }
        val appTaps = config.enabledApps[incoming.packageName]
        val messagesMatch = config.smartHapticsMaster &&
            config.messagesEnabled &&
            incoming.packageName in config.messagingPackages
        val otherMatch = config.wristAlertsMaster && config.allOtherApps

        val matchReason: Reason
        val matchTaps: Int
        when {
            matchedPerson != null -> {
                matchReason = Reason.BUZZ_PERSON
                matchTaps = SmartHapticsPrefs.clampTaps(matchedPerson.taps)
            }
            appTaps != null -> {
                matchReason = Reason.BUZZ_APP
                matchTaps = SmartHapticsPrefs.clampTaps(appTaps)
            }
            messagesMatch -> {
                matchReason = Reason.BUZZ_MESSAGES
                matchTaps = SmartHapticsPrefs.clampTaps(config.messagesTaps)
            }
            otherMatch -> {
                matchReason = Reason.BUZZ_APP
                matchTaps = SmartHapticsPrefs.clampTaps(config.allOtherAppsTaps)
            }
            else -> return Decision(shouldBuzz = false, reason = Reason.NO_MATCH)
        }

        // 4. Quiet hours
        if (config.inQuietHours) {
            return Decision(shouldBuzz = false, reason = Reason.QUIET_HOURS)
        }

        // 5. Worn check (if "only when worn")
        if (config.onlyWhenWorn && !config.strapWorn) {
            return Decision(shouldBuzz = false, reason = Reason.NOT_WORN)
        }

        // 6. Importance check (high-importance channel; chosen people still get through)
        if (config.smartHapticsMaster && config.importantOnly && matchedPerson == null) {
            if (incoming.importance < NotificationManager.IMPORTANCE_HIGH) {
                return Decision(shouldBuzz = false, reason = Reason.LOW_IMPORTANCE)
            }
        }

        // 7. Record key for repeat dedupe and buzz
        alreadyBuzzedKeys?.add(incoming.key)
        return Decision(shouldBuzz = true, taps = matchTaps, reason = matchReason)
    }

    /** Match an incoming sender label against enabled chosen people (case-insensitive, trimmed). */
    internal fun matchPerson(senderName: String?, people: List<SmartHapticsPerson>): SmartHapticsPerson? {
        val sender = senderName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return people.firstOrNull { person ->
            if (!person.enabled) return@firstOrNull false
            val target = person.name.trim()
            if (target.isEmpty()) return@firstOrNull false
            sender.equals(target, ignoreCase = true) ||
                sender.startsWith("$target:", ignoreCase = true) ||
                sender.startsWith("$target (", ignoreCase = true)
        }
    }

    /**
     * Extract ONLY privacy-safe metadata from an Android [Notification]: flags, importance,
     * and the sender title (never `EXTRA_TEXT`, `EXTRA_BIG_TEXT`, `EXTRA_MESSAGES`, or body).
     */
    fun extractMetadata(
        key: String,
        packageName: String,
        notification: Notification,
        isOngoing: Boolean,
        channelImportance: Int?,
    ): IncomingNotification {
        val extras = notification.extras
        // Privacy: read ONLY sender title — never EXTRA_TEXT / EXTRA_BIG_TEXT / EXTRA_MESSAGES.
        val sender = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
            ?.takeIf { it.isNotEmpty() }
        val importance = channelImportance ?: legacyPriorityToImportance(notification.priority)
        return IncomingNotification(
            key = key,
            packageName = packageName,
            senderName = sender,
            importance = importance,
            isOngoing = isOngoing,
            isForegroundService = (notification.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0,
            isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0,
        )
    }

    @Suppress("DEPRECATION")
    private fun legacyPriorityToImportance(priority: Int): Int = when {
        priority >= Notification.PRIORITY_HIGH -> NotificationManager.IMPORTANCE_HIGH
        priority >= Notification.PRIORITY_DEFAULT -> NotificationManager.IMPORTANCE_DEFAULT
        priority >= Notification.PRIORITY_LOW -> NotificationManager.IMPORTANCE_LOW
        else -> NotificationManager.IMPORTANCE_MIN
    }
}
