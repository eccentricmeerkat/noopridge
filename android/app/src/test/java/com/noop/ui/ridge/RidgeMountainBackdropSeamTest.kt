package com.noop.ui.ridge

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * RS-6-02: verifies [RidgeMountainBackdrop.render] finishes cleanly at [RidgeMountainBackdrop.PAGE_BASE]
 * across short/tall dimensions and 1x/2x pixel densities, eliminating the bottom fog/grain seam.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class RidgeMountainBackdropSeamTest {

    @Test
    fun bottomEdgeDissolvesCleanlyIntoPageBaseAcrossSizesAndDensities() {
        val cases = listOf(
            // 1x short, 1x tall, 2x short, 2x tall
            360 to 640,
            411 to 915,
            720 to 1280,
            822 to 1830,
        )
        val expected = RidgeMountainBackdrop.PAGE_BASE
        val er = Color.red(expected)
        val eg = Color.green(expected)
        val eb = Color.blue(expected)

        for ((w, h) in cases) {
            val bmp = RidgeMountainBackdrop.render(w, h, RIDGE_BACKDROP_SEED)
            try {
                // Bottom rows (last 2% of height) must match PAGE_BASE with no fog glow or grain step.
                val checkYs = listOf(h - 1, h - 2, (h * 0.985f).toInt())
                for (y in checkYs) {
                    for (x in listOf(0, w / 4, w / 2, (w * 3) / 4, w - 1)) {
                        val px = bmp.getPixel(x, y)
                        assertEquals("alpha at ($x,$y) for ${w}x${h}", 255, Color.alpha(px))
                        assertTrue(
                            "red channel seam at ($x,$y) for ${w}x${h}: got ${Color.red(px)} expected $er",
                            abs(Color.red(px) - er) <= 1,
                        )
                        assertTrue(
                            "green channel seam at ($x,$y) for ${w}x${h}: got ${Color.green(px)} expected $eg",
                            abs(Color.green(px) - eg) <= 1,
                        )
                        assertTrue(
                            "blue channel seam at ($x,$y) for ${w}x${h}: got ${Color.blue(px)} expected $eb",
                            abs(Color.blue(px) - eb) <= 1,
                        )
                    }
                }
            } finally {
                bmp.recycle()
            }
        }
    }
}
