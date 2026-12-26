package com.noop.ui.ridge

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.noop.ui.LocalPageScrollPx
import com.noop.ui.Ridge
import com.noop.ui.RidgeType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** RS-6-02 visual snapshots: mountain header fade at top of page and scrolled past the bottom edge. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h900dp-xxhdpi")
class Rs6BackdropFadeSnapshotTest {

    @get:Rule val compose = createComposeRule()

    /** The cache is a process-wide object: clear it so later snapshot classes in this JVM render as recorded. */
    @After
    fun clearBackdrop() = RidgeBackdropCache.clear()

    @Test
    fun mountainBackdropTopAndScrolledSeamFree() {
        compose.setContent {
            val config = LocalConfiguration.current
            val density = LocalDensity.current
            val wPx = with(density) { config.screenWidthDp.dp.roundToPx() }
            val hPx = with(density) { (config.screenHeightDp.dp + 64.dp).roundToPx() }
            runBlocking { RidgeBackdropCache.prewarm(wPx, hPx) }
            CompositionLocalProvider(LocalPageScrollPx provides { 0f }) {
                Box(Modifier.fillMaxSize().background(Ridge.bg100)) {
                    RidgePageBackdrop()
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 48.dp)) {
                        Text("Hub", style = RidgeType.titleXl, color = Ridge.ink)
                        Spacer(Modifier.height(220.dp))
                        Text("DEVICES", style = RidgeType.eyebrow, color = Ridge.inkMuted)
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/rs6_02_backdrop_top.png")
    }

    @Test
    fun mountainBackdropScrolledMidScreenNoSeam() {
        compose.setContent {
            val config = LocalConfiguration.current
            val density = LocalDensity.current
            val wPx = with(density) { config.screenWidthDp.dp.roundToPx() }
            val hPx = with(density) { (config.screenHeightDp.dp + 64.dp).roundToPx() }
            val scrollPx = with(density) { 460.dp.toPx() }
            runBlocking { RidgeBackdropCache.prewarm(wPx, hPx) }
            CompositionLocalProvider(LocalPageScrollPx provides { scrollPx }) {
                Box(Modifier.fillMaxSize().background(Ridge.bg100)) {
                    RidgePageBackdrop()
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 48.dp)) {
                        Text("DEVICES (SCROLLED)", style = RidgeType.eyebrow, color = Ridge.inkMuted)
                        Spacer(Modifier.height(340.dp))
                        Text("BOTTOM EDGE TRANSITION AREA", style = RidgeType.eyebrow, color = Ridge.inkMuted)
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("src/test/snapshots/ridge/rs6_02_backdrop_scrolled.png")
    }
}
