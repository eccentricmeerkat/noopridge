package com.noop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.takahirom.roborazzi.captureRoboImage
import com.noop.ui.ridge.StrapOrbState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * RS-12p1 visual snapshot covering the three newly aligned S12 boards:
 * 1. Hub 2.0 (`Hub2.dc.html`): "EVERYTHING ELSE · 2.0", 3 gradient-bordered hero tiles (Goals, Sage, Device 40% orb)
 * 2. Settings (`Settings.dc.html`): Wear streak card, 4 grouped GlassCards with bare semantic icons, expanded Storage bar
 * 3. Automations (`Automations.dc.html`): standalone accordion cards with mint ON chip, Double-tap pill chips, Alarms card
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h2400dp-xxhdpi")
class Rs12p1BoardsSnapshotTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun settingsHubAndAutomationsBoards() {
        compose.setContent {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(Ridge.bg100),
            ) {
                // --- 1. Hub 2.0 hero + Insights group ---
                Box(Modifier.fillMaxWidth().height(540.dp)) {
                    RidgeHubContent(
                        unreadCount = 3,
                        alarmActive = true,
                        goalsSummary = "3 of 4",
                        batteryPct = 40,
                        connected = true,
                        lowBattery = false,
                        orbState = StrapOrbState.LEVEL,
                        devicesSub = "WHOOP 4.0 · Polar H10",
                        profileSub = "Alex · body details, units",
                    )
                }

                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // --- 2. Settings (Settings.dc.html) ---
                    Text("Settings", style = RidgeType.titleLg, color = Ridge.ink)
                    SettingsWearStreakCard(current = 12, longest = 31)
                    SettingsGroupSection("General") {
                        SettingsGroupAccordionRow(
                            icon = Icons.Filled.Autorenew,
                            iconTint = Ridge.charge,
                            title = "Day cycle",
                            summary = "Day starts at 4:00 AM",
                        ) {}
                        SettingsGroupDivider()
                        SettingsGroupAccordionRow(
                            icon = Icons.Filled.Brightness6,
                            iconTint = Ridge.dataHrv,
                            title = "Appearance",
                            summary = "English · 12-hour · Metric",
                        ) {}
                    }
                    SettingsGroupSection("Device and health") {
                        SettingsGroupAccordionRow(
                            icon = Icons.Filled.Sensors,
                            iconTint = Ridge.brand,
                            title = "Strap",
                            summary = "Connected · battery 82%",
                        ) {}
                        SettingsGroupDivider()
                        SettingsGroupAccordionRow(
                            icon = Icons.Filled.Science,
                            iconTint = Ridge.dataHeart,
                            title = "Health & wellness",
                            summary = "Alerts, reminders, Health Connect",
                        ) {}
                        SettingsGroupDivider()
                        SettingsGroupAccordionRow(
                            icon = Icons.Filled.Favorite,
                            iconTint = Ridge.charge,
                            title = "Charge",
                            summary = "Learned from 30 nights",
                        ) {}
                    }
                    SettingsGroupSection("Data") {
                        SettingsGroupNavRow(
                            icon = Icons.Filled.SaveAlt,
                            iconTint = Ridge.effort,
                            title = "Backup & restore",
                            summary = "Back up now or restore from a backup",
                            onClick = {},
                        )
                        SettingsGroupDivider()
                        SettingsGroupNavRow(
                            icon = Icons.Filled.CloudSync,
                            iconTint = Ridge.effort,
                            title = "Automatic backups",
                            summary = "Daily · 01:00 · 7 copies",
                            onClick = {},
                        )
                        SettingsGroupDivider()
                        SettingsStorageCard(
                            snapshot = SettingsStorageSnapshot(
                                dbBytes = 41L * 1024L * 1024L,
                                streamBytes = 32L * 1024L * 1024L,
                                rawCaptureBytes = 12L * 1024L * 1024L,
                            ),
                            loading = false,
                            initiallyExpanded = true,
                        )
                        SettingsGroupDivider()
                        SettingsGroupAccordionRow(
                            icon = Icons.Filled.Shield,
                            iconTint = SettingsPrivacyTint,
                            title = "Privacy",
                            summary = "Your data stays on this phone",
                        ) {}
                    }
                    SettingsGroupSection("Tools") {
                        SettingsGroupNavRow(
                            icon = Icons.Filled.BugReport,
                            iconTint = RidgeShade.c5FE6C3,
                            title = "Test Centre",
                            summary = "Check strap, sensors and sync",
                            onClick = {},
                        )
                        SettingsGroupDivider()
                        SettingsGroupAccordionRow(
                            icon = Icons.Filled.Tune,
                            iconTint = Ridge.inkMuted,
                            title = "Advanced",
                            summary = "Self-hosted push, diagnostics",
                        ) {}
                        SettingsGroupDivider()
                        SettingsGroupNavRow(
                            icon = Icons.Filled.Info,
                            iconTint = Ridge.inkMuted,
                            title = "About",
                            summary = "Version 12.3.2",
                            onClick = {},
                        )
                    }
                    Text(
                        text = "NOOP is not a medical device. Scores are estimates for wellness, not diagnosis.",
                        style = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
                        color = Ridge.inkMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    )

                    // --- 3. Automations (Automations.dc.html) ---
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Automations", style = RidgeType.titleLg, color = Ridge.ink)
                        Text("Tap to act, walk away to lock, train by feel.", style = RidgeType.bodySm, color = Ridge.inkMuted)
                    }
                    AutomationsRidgeAccordionCard(
                        title = "Haptics",
                        anyOn = true,
                        expanded = true,
                        onToggle = {},
                    ) {
                        AutomationsRidgeToggleRow("Breathing pacer", "Buzz each breath phase", true) {}
                        AutomationsRidgeToggleRow("Interval timer", "Buzz work and rest changes", true) {}
                        AutomationsRidgeToggleRow("Live Session cues", "Push and ease buzzes", true) {}
                        AutomationsRidgeToggleRow("Workout start & end", "A buzz when NOOP detects one", false) {}
                    }
                    AutomationsRidgeAccordionCard(
                        title = "Double-tap",
                        anyOn = true,
                        expanded = true,
                        onToggle = {},
                    ) {
                        AutomationsRidgeDoubleTapBody(
                            selected = DoubleTapAction.BUZZ_BACK,
                            tested = false,
                            onSelect = {},
                            onTest = {},
                        )
                    }
                    AutomationsRidgeAccordionCard(
                        title = "Inactivity reminder",
                        anyOn = true,
                        expanded = false,
                        onToggle = {},
                    ) {}
                    AutomationsRidgeAlarmsLinkCard(onClick = {})
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/rs12p1_settings_hub_automations.png")
    }
}
