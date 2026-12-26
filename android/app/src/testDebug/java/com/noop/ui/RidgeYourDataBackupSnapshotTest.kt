package com.noop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.noop.R
import com.noop.ui.ridge.RidgeIcons
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Visual checks for the 20.12 Your data and Backup boards: Other wearables, the Backup link, the Restore section. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h1100dp-xxhdpi")
class RidgeYourDataBackupSnapshotTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun otherWearablesOpen() {
        val rows = listOf(
            WearableImportRow("oura", "Oura", "Your Oura export file.", RidgeIcons.wearOura, Ridge.dataHrv, imported = true),
            WearableImportRow("fitbit", "Fitbit", "Your Fitbit export file.", RidgeIcons.wearFitbit, Ridge.dataBreath, imported = false),
            WearableImportRow("garmin", "Garmin", "Your Garmin export file.", RidgeIcons.wearGarmin, Ridge.effort, imported = false),
            WearableImportRow("mi", "Mi Band", "Your Mi Band export file.", RidgeIcons.wearMiBand, RidgeShade.cF0A860, imported = false),
            WearableImportRow(
                "amazfit", "Amazfit", "Your Amazfit export file.", RidgeIcons.wearAmazfit, RidgeShade.cFF8A65,
                imported = false, available = false,
            ),
            WearableImportRow("hevy", "Hevy", "Lifting logs from Hevy.", RidgeIcons.wearHevy, Ridge.effort, imported = false),
            WearableImportRow("liftosaur", "Liftosaur", "Lifting logs from Liftosaur.", RidgeIcons.wearLiftosaur, Ridge.stateGood, imported = false),
            WearableImportRow(
                "gps", "GPX, TCX or FIT files", "Runs, rides and walks from a GPS watch or app.", RidgeIcons.wearGps,
                RidgeShade.c5FE6C3, imported = false,
            ),
        )
        compose.setContent {
            Column(
                Modifier.fillMaxSize().background(Ridge.bg000).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                RidgeOtherWearablesCard(rows, busyKey = "garmin", open = true, onToggle = {})
                RidgeBackupLinkCard(onClick = {})
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/r2_yourdata_wearables.png")
    }

    @Test
    fun backupRestoreSection() {
        val model = BackupRidgeModel(
            lastMs = 1_766_000_000_000L,
            folder = "Drive / Noop",
            auto = true,
            stale = false,
            keep = 7,
            backupMinute = 3 * 60,
            busy = false,
            onAuto = {}, onPickFolder = {}, onKeep = {}, onTime = {}, onBackupNow = {},
            restoreRows = listOf(
                RestoreSourceRow("whoop", "WHOOP", AnnotatedString("Your official WHOOP data export."), null, "Import", "Imported", true) {},
                RestoreSourceRow(
                    "noop", "Noop",
                    AnnotatedString("Restore a Noop backup file. Ridge supports backups from Forge and Aura."),
                    R.drawable.ridge_src_noop, "Restore", "Restored", false,
                ) {},
                RestoreSourceRow(
                    "openstrap", "OpenStrap", AnnotatedString("OpenStrap Edge backups are supported."),
                    R.drawable.ridge_src_openstrap, "Restore", "Restored", false,
                ) {},
            ),
        )
        compose.setContent {
            LazyColumn(
                Modifier.fillMaxSize().background(Ridge.bg000),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) { backupRidgeItems(model) }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/r2_backup_restore.png")
    }
}
