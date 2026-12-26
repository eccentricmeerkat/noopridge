package com.noop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.noop.notif.StrapBuzz
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Visual snapshot check for the RS-12e Notifications, Haptics & Quiet Hours board (`Notifications.dc.html`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h1500dp-xxhdpi")
class Rs12eNotificationsSnapshotTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun notificationsBoard() {
        val model = NotificationsListModel(
            health = true,
            strap = true,
            charge = true,
            workout = true,
            target = true,
            move = false,
            buzzByAlert = mapOf(
                StrapBuzz.Alert.HEALTH to true,
                StrapBuzz.Alert.STRAP to true,
                StrapBuzz.Alert.CHARGE to false,
                StrapBuzz.Alert.WORKOUT to false,
                StrapBuzz.Alert.TARGET to false,
                StrapBuzz.Alert.MOVE to true,
            ),
            wristOn = true,
            powerOn = false,
            smartHapticsOn = true,
            quietOn = true,
            quietStartMinutes = 22 * 60,
            quietEndMinutes = 7 * 60,
            healthExceptionsBreakThrough = false,
            is24h = true,
            onHealth = {},
            onStrap = {},
            onCharge = {},
            onWorkout = {},
            onTarget = {},
            onMove = {},
            onBuzz = { _, _ -> },
            onOpenWrist = {},
            onOpenPower = {},
            onOpenSmartHaptics = {},
            onQuiet = {},
            onQuietStart = {},
            onQuietEnd = {},
            onHealthExceptionsBreakThrough = {},
        )
        compose.setContent {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(Ridge.bg100)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 20.dp),
            ) {
                Column(Modifier.padding(bottom = 14.dp)) {
                    Text("Notifications", style = RidgeType.titleLg, color = Ridge.ink)
                    Text(
                        "What may interrupt you",
                        style = RidgeType.bodySm,
                        color = Ridge.inkMuted,
                    )
                }
                RidgeNotificationsListContent(model)
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/rs12e_notifications.png")
    }
}
