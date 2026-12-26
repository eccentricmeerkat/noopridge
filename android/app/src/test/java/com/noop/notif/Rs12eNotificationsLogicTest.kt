package com.noop.notif

import android.app.NotificationManager
import com.noop.ble.PowerSavingPolicy
import com.noop.data.BackupSettingsCodec
import com.noop.ui.NotifPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for RS-12e Notifications, Smart Haptics delivery order, Quiet Hours boundaries &
 * health exceptions, Power Saving threshold + hysteresis, and privacy guarantees.
 */
class Rs12eNotificationsLogicTest {

    private fun baseConfig(
        smartHapticsMaster: Boolean = true,
        wristAlertsMaster: Boolean = false,
        messagesEnabled: Boolean = true,
        messagesTaps: Int = 1,
        people: List<SmartHapticsPerson> = listOf(
            SmartHapticsPerson(id = "p_mum", name = "Mum", enabled = true, taps = 4),
        ),
        enabledApps: Map<String, Int> = mapOf("com.whatsapp" to 2),
        allOtherApps: Boolean = false,
        importantOnly: Boolean = false,
        inQuietHours: Boolean = false,
        onlyWhenWorn: Boolean = true,
        strapWorn: Boolean = true,
    ) = SmartHapticsDelivery.Config(
        smartHapticsMaster = smartHapticsMaster,
        wristAlertsMaster = wristAlertsMaster,
        messagesEnabled = messagesEnabled,
        messagesTaps = messagesTaps,
        people = people,
        enabledApps = enabledApps,
        allOtherApps = allOtherApps,
        importantOnly = importantOnly,
        inQuietHours = inQuietHours,
        onlyWhenWorn = onlyWhenWorn,
        strapWorn = strapWorn,
    )

    private fun incoming(
        key: String = "k1",
        pkg: String = "com.whatsapp",
        sender: String? = "Someone",
        importance: Int = NotificationManager.IMPORTANCE_DEFAULT,
        isOngoing: Boolean = false,
        isForegroundService: Boolean = false,
        isGroupSummary: Boolean = false,
    ) = SmartHapticsDelivery.IncomingNotification(
        key = key,
        packageName = pkg,
        senderName = sender,
        importance = importance,
        isOngoing = isOngoing,
        isForegroundService = isForegroundService,
        isGroupSummary = isGroupSummary,
    )

    // ── Smart Haptics delivery order ─────────────────────────────────────────

    @Test fun masterOffSuppressesEverything() {
        val d = SmartHapticsDelivery.evaluate(
            incoming(sender = "Mum"),
            baseConfig(smartHapticsMaster = false, wristAlertsMaster = false),
        )
        assertFalse(d.shouldBuzz)
        assertEquals(SmartHapticsDelivery.Reason.MASTER_OFF, d.reason)
    }

    @Test fun personMatchBeatsAppPattern() {
        val d = SmartHapticsDelivery.evaluate(
            incoming(pkg = "com.whatsapp", sender = "Mum"),
            baseConfig(
                people = listOf(SmartHapticsPerson("p_mum", "Mum", enabled = true, taps = 4)),
                enabledApps = mapOf("com.whatsapp" to 2),
            ),
        )
        assertTrue(d.shouldBuzz)
        assertEquals(SmartHapticsDelivery.Reason.BUZZ_PERSON, d.reason)
        assertEquals(4, d.taps)
    }

    @Test fun disabledPersonFallsBackToAppPattern() {
        val d = SmartHapticsDelivery.evaluate(
            incoming(pkg = "com.whatsapp", sender = "Mum"),
            baseConfig(
                people = listOf(SmartHapticsPerson("p_mum", "Mum", enabled = false, taps = 4)),
                enabledApps = mapOf("com.whatsapp" to 2),
            ),
        )
        assertTrue(d.shouldBuzz)
        assertEquals(SmartHapticsDelivery.Reason.BUZZ_APP, d.reason)
        assertEquals(2, d.taps)
    }

    @Test fun quietHoursSuppressesSmartHaptics() {
        val d = SmartHapticsDelivery.evaluate(
            incoming(sender = "Mum"),
            baseConfig(inQuietHours = true),
        )
        assertFalse(d.shouldBuzz)
        assertEquals(SmartHapticsDelivery.Reason.QUIET_HOURS, d.reason)
    }

    @Test fun wornCheckSuppressesWhenOffWrist() {
        val d = SmartHapticsDelivery.evaluate(
            incoming(sender = "Mum"),
            baseConfig(onlyWhenWorn = true, strapWorn = false),
        )
        assertFalse(d.shouldBuzz)
        assertEquals(SmartHapticsDelivery.Reason.NOT_WORN, d.reason)

        val allowed = SmartHapticsDelivery.evaluate(
            incoming(sender = "Mum"),
            baseConfig(onlyWhenWorn = false, strapWorn = false),
        )
        assertTrue(allowed.shouldBuzz)
    }

    @Test fun importantOnlyFiltersAppsButChosenPeopleStillGetThrough() {
        val lowApp = SmartHapticsDelivery.evaluate(
            incoming(pkg = "com.whatsapp", sender = "Work Group", importance = NotificationManager.IMPORTANCE_DEFAULT),
            baseConfig(importantOnly = true),
        )
        assertFalse(lowApp.shouldBuzz)
        assertEquals(SmartHapticsDelivery.Reason.LOW_IMPORTANCE, lowApp.reason)

        val highApp = SmartHapticsDelivery.evaluate(
            incoming(pkg = "com.whatsapp", sender = "Work Group", importance = NotificationManager.IMPORTANCE_HIGH),
            baseConfig(importantOnly = true),
        )
        assertTrue(highApp.shouldBuzz)
        assertEquals(SmartHapticsDelivery.Reason.BUZZ_APP, highApp.reason)

        val chosenPersonLowImportance = SmartHapticsDelivery.evaluate(
            incoming(pkg = "com.whatsapp", sender = "Mum", importance = NotificationManager.IMPORTANCE_LOW),
            baseConfig(importantOnly = true),
        )
        assertTrue(chosenPersonLowImportance.shouldBuzz)
        assertEquals(SmartHapticsDelivery.Reason.BUZZ_PERSON, chosenPersonLowImportance.reason)
        assertEquals(4, chosenPersonLowImportance.taps)
    }

    @Test fun groupSummaryAndRepeatsBuzzOnce() {
        val summary = SmartHapticsDelivery.evaluate(
            incoming(key = "sum", isGroupSummary = true),
            baseConfig(),
        )
        assertFalse(summary.shouldBuzz)
        assertEquals(SmartHapticsDelivery.Reason.NOISE_FILTERED, summary.reason)

        val seen = mutableSetOf<String>()
        val first = SmartHapticsDelivery.evaluate(incoming(key = "msg-1"), baseConfig(), seen)
        assertTrue(first.shouldBuzz)

        val repeat = SmartHapticsDelivery.evaluate(incoming(key = "msg-1"), baseConfig(), seen)
        assertFalse(repeat.shouldBuzz)
        assertEquals(SmartHapticsDelivery.Reason.REPEAT_DEDUPED, repeat.reason)

        // Removing the key (onNotificationRemoved) allows a fresh notification with that key to buzz.
        seen.remove("msg-1")
        val afterDismiss = SmartHapticsDelivery.evaluate(incoming(key = "msg-1"), baseConfig(), seen)
        assertTrue(afterDismiss.shouldBuzz)
    }

    // ── Quiet hours boundaries & health exceptions ───────────────────────────

    @Test fun quietHoursMidnightCrossingAndSameDayBoundaries() {
        // 22:00 -> 07:00 (crosses midnight)
        val start = 22 * 60
        val end = 7 * 60
        assertFalse(NotifPrefs.isMinuteInQuietWindow(21 * 60 + 59, start, end))
        assertTrue(NotifPrefs.isMinuteInQuietWindow(22 * 60, start, end))
        assertTrue(NotifPrefs.isMinuteInQuietWindow(23 * 60 + 59, start, end))
        assertTrue(NotifPrefs.isMinuteInQuietWindow(0, start, end))
        assertTrue(NotifPrefs.isMinuteInQuietWindow(6 * 60 + 59, start, end))
        assertFalse(NotifPrefs.isMinuteInQuietWindow(7 * 60, start, end))

        // Same-day window 13:00 -> 17:00
        assertFalse(NotifPrefs.isMinuteInQuietWindow(12 * 60 + 59, 13 * 60, 17 * 60))
        assertTrue(NotifPrefs.isMinuteInQuietWindow(13 * 60, 13 * 60, 17 * 60))
        assertTrue(NotifPrefs.isMinuteInQuietWindow(16 * 60 + 59, 13 * 60, 17 * 60))
        assertFalse(NotifPrefs.isMinuteInQuietWindow(17 * 60, 13 * 60, 17 * 60))

        // Empty window (start == end)
        assertFalse(NotifPrefs.isMinuteInQuietWindow(12 * 60, 12 * 60, 12 * 60))
    }

    @Test fun healthExceptionsBreakThroughQuietHoursOnlyWhenEnabled() {
        // Default OFF: health alert is suppressed in quiet hours.
        assertTrue(StrapBuzz.shouldSuppressForQuietHours(StrapBuzz.Alert.HEALTH, inQuietHours = true, healthExceptionsBreakThrough = false))
        // Enabled: health alert breaks through; other alerts stay suppressed.
        assertFalse(StrapBuzz.shouldSuppressForQuietHours(StrapBuzz.Alert.HEALTH, inQuietHours = true, healthExceptionsBreakThrough = true))
        assertTrue(StrapBuzz.shouldSuppressForQuietHours(StrapBuzz.Alert.STRAP, inQuietHours = true, healthExceptionsBreakThrough = true))
        assertTrue(StrapBuzz.shouldSuppressForQuietHours(StrapBuzz.Alert.CHARGE, inQuietHours = true, healthExceptionsBreakThrough = true))
        assertTrue(StrapBuzz.shouldSuppressForQuietHours(StrapBuzz.Alert.WORKOUT, inQuietHours = true, healthExceptionsBreakThrough = true))
        assertTrue(StrapBuzz.shouldSuppressForQuietHours(StrapBuzz.Alert.TARGET, inQuietHours = true, healthExceptionsBreakThrough = true))
        assertTrue(StrapBuzz.shouldSuppressForQuietHours(StrapBuzz.Alert.MOVE, inQuietHours = true, healthExceptionsBreakThrough = true))
        // Outside quiet hours: nothing suppressed.
        assertFalse(StrapBuzz.shouldSuppressForQuietHours(StrapBuzz.Alert.MOVE, inQuietHours = false, healthExceptionsBreakThrough = false))
    }

    // ── Power saving threshold + hysteresis ──────────────────────────────────

    @Test fun powerSavingThresholdAndHysteresisPreventFlapping() {
        val threshold = PowerSavingPolicy.DEFAULT_THRESHOLD_PCT // 20%
        // Above threshold while inactive -> stays inactive
        assertFalse(PowerSavingPolicy.evaluate(currentlyActive = false, batteryPct = 21, charging = false, thresholdPct = threshold))
        // At or below threshold while discharging -> activates
        assertTrue(PowerSavingPolicy.evaluate(currentlyActive = false, batteryPct = 20, charging = false, thresholdPct = threshold))
        assertTrue(PowerSavingPolicy.evaluate(currentlyActive = false, batteryPct = 15, charging = false, thresholdPct = threshold))

        // Hysteresis: while active & discharging, jitter up to threshold + 4% stays active (no flap)
        assertTrue(PowerSavingPolicy.evaluate(currentlyActive = true, batteryPct = 21, charging = false, thresholdPct = threshold))
        assertTrue(PowerSavingPolicy.evaluate(currentlyActive = true, batteryPct = 24, charging = false, thresholdPct = threshold))
        // At threshold + HYSTERESIS_PCT (25%) -> deactivates cleanly
        assertFalse(PowerSavingPolicy.evaluate(currentlyActive = true, batteryPct = 25, charging = false, thresholdPct = threshold))

        // Charging immediately deactivates regardless of battery %
        assertFalse(PowerSavingPolicy.evaluate(currentlyActive = true, batteryPct = 10, charging = true, thresholdPct = threshold))
        // Disabled (threshold 0) -> always false
        assertFalse(PowerSavingPolicy.evaluate(currentlyActive = true, batteryPct = 5, charging = false, thresholdPct = 0))

        // Offload interval: 45 min when active, 15 min when inactive
        val base15 = 15 * 60_000L
        val low45 = 45 * 60_000L
        assertEquals(low45, PowerSavingPolicy.offloadIntervalMs(base15, low45, powerSavingActive = true))
        assertEquals(base15, PowerSavingPolicy.offloadIntervalMs(base15, low45, powerSavingActive = false))
    }

    // ── Privacy: only chosen people stored, never message text or history ────

    @Test fun peopleCodecAndBackupWhitelistStoreOnlyChosenPeople() {
        val added = SmartHapticsPrefs.addPerson(emptyList(), "  Mum  ", taps = 3)
        val deduped = SmartHapticsPrefs.addPerson(added, "mum", taps = 5)
        assertEquals(1, deduped.size)
        assertEquals("Mum", deduped[0].name)
        assertEquals(3, deduped[0].taps)

        val encoded = SmartHapticsPrefs.encodePeople(deduped)
        assertFalse(encoded.contains("message"))
        assertFalse(encoded.contains("history"))

        val decoded = SmartHapticsPrefs.decodePeople(encoded)
        assertEquals(deduped, decoded)

        val removed = SmartHapticsPrefs.removePerson(decoded, decoded[0].id)
        assertTrue(removed.isEmpty())

        // Backup codec carries chosen people + quiet health exceptions, drops any unknown message/history keys.
        val backupJson = requireNotNull(
            BackupSettingsCodec.encode(
                mapOf(
                    SmartHapticsPrefs.KEY_PEOPLE to encoded,
                    NotifPrefs.QUIET_HEALTH_EXCEPTIONS to 1,
                    "notif.messageText" to "secret body",
                    "notif.history" to "last sender",
                ),
            ),
        )
        assertFalse(backupJson.contains("secret body"))
        assertFalse(backupJson.contains("last sender"))
        val restored = BackupSettingsCodec.decode(backupJson)
        assertEquals(encoded, restored[SmartHapticsPrefs.KEY_PEOPLE])
        assertEquals(1, restored[NotifPrefs.QUIET_HEALTH_EXCEPTIONS])
        assertNull(restored["notif.messageText"])
    }
}
