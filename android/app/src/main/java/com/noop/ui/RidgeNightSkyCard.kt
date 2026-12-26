package com.noop.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/** The orb's halo: a wide blue light with a fainter lime one close in, [reach] out from the orb's centre. */
internal fun DrawScope.drawOrbHalo(reach: Float) {
    val c = Offset(size.width / 2f, size.height / 2f)
    fun ring(color: Color, alpha: Float, at: Float, radius: Float) = drawCircle(
        Brush.radialGradient(0f to color.copy(alpha = alpha), at to color.copy(alpha = alpha), 1f to color.copy(alpha = 0f), center = c, radius = radius),
        radius = radius, center = c,
    )
    ring(RidgeNightSky.orbGlow, 0.22f, 0.74f, reach)
    ring(RidgeNightSky.flare, 0.06f, 0.86f, reach * 0.9f)
}
