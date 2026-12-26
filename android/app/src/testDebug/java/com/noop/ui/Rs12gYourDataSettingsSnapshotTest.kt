package com.noop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.noop.ui.ridge.RidgeIcons
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Visual snapshot check for RS-12g Your data (single page) and Settings (grouped Data + Storage + Tools). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h1480dp-xxhdpi")
class Rs12gYourDataSettingsSnapshotTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun yourDataAndSettingsBoard() {
        val sampleState = YourDataMainUiState(
            whoopSubtitle = "412 days · 186 workouts · adds new days",
            whoopImported = true,
            whoopWorking = false,
            hcConnected = true,
            hcSubtitle = "Synced 07:02 · every 6 hours",
            hcOpen = false,
            anotherAppOpen = false,
            anotherAppImportedCount = 2,
            anotherAppRows = listOf(
                WearableImportRow("apple", "Apple Health", "An export file from an iPhone.", RidgeIcons.heart, Ridge.dataHeart, true),
                WearableImportRow("amazfit", "Amazfit", "Your Amazfit export file.", RidgeIcons.wearAmazfit, RidgeShade.cFF8A65, false, available = false),
            ),
            anotherAppBusyKey = null,
            phoneStepsOn = true,
            conflictCount = 2,
            busy = false,
        )
        compose.setContent {
            Column(Modifier.fillMaxSize().background(Ridge.bg100)) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Your data", style = RidgeType.titleLg, color = Ridge.ink)
                            Text("Everything stays on this phone.", style = RidgeType.bodySm, color = Ridge.inkMuted)
                        }
                    }
                    item {
                        YourDataMainContent(
                            state = sampleState,
                            onImportWhoop = {},
                            onToggleHc = {},
                            hcExpandedContent = {},
                            onToggleAnotherApp = {},
                            onTogglePhoneSteps = {},
                            onOpenTakeOut = {},
                            onOpenWhereFrom = {},
                            onOpenBackup = {},
                        )
                    }
                    item {
                        SettingsGroupHeader("Data")
                    }
                    item {
                        SettingsNavRowCard(
                            icon = Icons.Filled.Storage,
                            eyebrow = "Data",
                            title = "Backup & restore",
                            summary = "Back up now or restore from a backup",
                            onClick = {},
                        )
                    }
                    item {
                        SettingsNavRowCard(
                            icon = Icons.Filled.CloudSync,
                            eyebrow = "Data",
                            title = "Automatic backups",
                            summary = "Daily · 01:00 · 7 copies",
                            onClick = {},
                        )
                    }
                    item {
                        SettingsStorageCard(
                            snapshot = SettingsStorageSnapshot(
                                dbBytes = 41L * 1024L * 1024L,
                                streamBytes = 32L * 1024L * 1024L,
                                rawCaptureBytes = 1_300_000L,
                            ),
                            loading = false,
                        )
                    }
                    item {
                        SettingsGroupHeader("Tools")
                    }
                    item {
                        SettingsNavRowCard(
                            icon = Icons.Filled.BugReport,
                            eyebrow = "Tools",
                            title = "Test Centre",
                            summary = "Check strap, sensors and sync",
                            onClick = {},
                        )
                    }
                    item {
                        SettingsNavRowCard(
                            icon = Icons.Filled.Info,
                            eyebrow = "Tools",
                            title = "About",
                            summary = "Version 12.3.2",
                            onClick = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/rs12g_your_data_settings.png")
    }
}
