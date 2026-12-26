package com.noop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.noop.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Visual snapshot check for the RS-12f Backup & restore board (`Backup.dc.html`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h1200dp-xxhdpi")
class Rs12fBackupSnapshotTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun backupAndRestoreBoard() {
        val noopDesc = buildAnnotatedString {
            append("A Noop backup file. Supports ")
            pushStyle(SpanStyle(color = RidgeShade.cFF9F43, fontWeight = FontWeight.Bold))
            append("Forge")
            pop()
            append(" and ")
            pushStyle(SpanStyle(color = Ridge.effort, fontWeight = FontWeight.Bold))
            append("Aura")
            pop()
            append(" backups.")
        }
        val model = BackupRidgeModel(
            lastMs = 1_766_000_000_000L,
            folder = "Documents/NOOP Backups",
            auto = true,
            stale = true,
            keep = 14,
            backupMinute = 3 * 60,
            busy = false,
            onAuto = {},
            onPickFolder = {},
            onKeep = {},
            onTime = {},
            onBackupNow = {},
            lastFileName = "noop-backup-20260920-031200.noopbak",
            lastFileBytes = 38L * 1024L * 1024L,
            restoreRows = listOf(
                RestoreSourceRow(
                    "whoop", "WHOOP", AnnotatedString("Your official WHOOP data export."),
                    null, "Import", "Imported", false,
                ) {},
                RestoreSourceRow(
                    "noop", "Noop", noopDesc,
                    R.drawable.ridge_src_noop, "Restore", "Restored", false,
                ) {},
                RestoreSourceRow(
                    "openstrap", "OpenStrap", AnnotatedString("OpenStrap Edge backups are supported."),
                    R.drawable.ridge_src_openstrap, "Restore", "Restored", true,
                ) {},
            ),
        )
        compose.setContent {
            Column(Modifier.fillMaxSize().background(Ridge.bg100)) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp)) {
                    Text("Backup & restore", style = RidgeType.titleLg, color = Ridge.ink)
                    Text(
                        "Keep a copy on a schedule, or restore from one.",
                        style = RidgeType.bodySm,
                        color = Ridge.inkMuted,
                    )
                }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) { backupRidgeItems(model) }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/rs12f_backup.png")
    }
}
