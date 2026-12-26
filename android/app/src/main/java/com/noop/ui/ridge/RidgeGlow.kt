package com.noop.ui.ridge

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.noop.ui.LocalPageScrollPx
import com.noop.ui.Ridge

/** RS-9: the tint of a third-level page's top glow; null draws the usual mountain backdrop. */
val LocalRidgeGlow = compositionLocalOf<Color?> { null }

/** Draws [content] as a third-level page: flat navy with a soft [tint] glow at the top, as the V2 boards do. */
@Composable
fun RidgeGlowPage(tint: Color, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalRidgeGlow provides tint, content = content)
}

/** The boards' `radial-gradient(120% 40% at 50% 0%, tint, clear 70%)` over one screen height, scrolling with the page. */
@Composable
internal fun RidgeGlowBackdrop(tint: Color) {
    val height = LocalConfiguration.current.screenHeightDp.dp + 64.dp
    val scrollPx = LocalPageScrollPx.current
    Box(
        Modifier.fillMaxWidth().height(height).graphicsLayer { translationY = -scrollPx() }
            .background(Ridge.bg100).clearAndSetSemantics {}
            .drawBehind {
                val rx = size.width * 1.2f
                val ry = size.height * 0.4f
                val top = Offset(size.width / 2f, 0f)
                scale(1f, ry / rx, pivot = top) {
                    drawCircle(
                        Brush.radialGradient(0f to tint.copy(alpha = 0.15f), 0.7f to tint.copy(alpha = 0f), center = top, radius = rx),
                        radius = rx, center = top,
                    )
                }
            },
    )
}
