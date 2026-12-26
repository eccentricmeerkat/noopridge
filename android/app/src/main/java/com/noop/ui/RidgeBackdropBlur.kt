package com.noop.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Compose 1.6 cannot blur what lies behind a surface, so a card that wants that look draws its own soft copy of the
// Today photograph, lined up with the real one.

/** How far the Today photograph has left the screen (0 to 1), while it is on screen; null with no photograph behind. */
internal object RidgeBackdropTracker {
    var exit by mutableStateOf<(() -> Float)?>(null)
}

/** How much the copy is darkened, so a tinted rim and wash stand out on it. */
private const val FROST_DARKEN = 0.45f

private val softPhotos = HashMap<Int, ImageBitmap>()

/** Three box-blur passes over [pixels], near enough to a Gaussian. */
private fun boxBlur(pixels: IntArray, w: Int, h: Int, radius: Int) {
    val line = IntArray(maxOf(w, h))
    fun pass(count: Int, length: Int, index: (Int, Int) -> Int) {
        for (row in 0 until count) {
            for (i in 0 until length) line[i] = pixels[index(row, i)]
            for (i in 0 until length) {
                var r = 0
                var g = 0
                var b = 0
                for (k in -radius..radius) {
                    val c = line[(i + k).coerceIn(0, length - 1)]
                    r += c shr 16 and 0xFF
                    g += c shr 8 and 0xFF
                    b += c and 0xFF
                }
                val n = 2 * radius + 1
                pixels[index(row, i)] = (0xFF shl 24) or (r / n shl 16) or (g / n shl 8) or (b / n)
            }
        }
    }
    repeat(3) {
        pass(h, w) { y, x -> y * w + x }
        pass(w, h) { x, y -> y * w + x }
    }
}

private fun softPhoto(resources: android.content.res.Resources, id: Int): ImageBitmap? = synchronized(softPhotos) {
    softPhotos[id] ?: BitmapFactory.decodeResource(
        resources, id, BitmapFactory.Options().apply { inSampleSize = 8; inScaled = false; inMutable = false },
    )?.let { small ->
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        boxBlur(pixels, small.width, small.height, radius = 3)
        Bitmap.createBitmap(pixels, small.width, small.height, Bitmap.Config.ARGB_8888).asImageBitmap()
            .also { softPhotos[id] = it }
    }
}

/**
 * Frosted glass over the Today photograph: a blurred, darkened copy of the part behind this surface. Draw it first and
 * clip at the call site. With no photograph behind, it is the darkened ground alone.
 */
internal fun Modifier.ridgeFrostedBackdrop(): Modifier = composed {
    val slot by rememberHeroSlot()
    val resources = LocalContext.current.resources
    val id = slot.drawable
    val photo by produceState<ImageBitmap?>(null, id) {
        value = withContext(Dispatchers.Default) { softPhoto(resources, id) }
    }
    var x by remember { mutableFloatStateOf(0f) }
    var y by remember { mutableFloatStateOf(0f) }
    var rootWidth by remember { mutableFloatStateOf(0f) }
    onGloballyPositioned {
        val at = it.positionInRoot()
        x = at.x
        y = at.y
        rootWidth = it.findRootCoordinates().size.width.toFloat()
    }.drawBehind {
        val exit = RidgeBackdropTracker.exit
        val image = photo
        if (exit != null && image != null && rootWidth > 0f) {
            val height = rootWidth * image.height / image.width
            // The photograph's box is a dp taller than the photograph, and it leaves by that box's height.
            val box = height + 1.dp.toPx()
            val top = -box * exit() - y
            drawRect(Ridge.bg100)
            drawImage(
                image,
                dstOffset = IntOffset((-x).toInt(), top.toInt()),
                dstSize = IntSize(rootWidth.toInt(), height.toInt()),
            )
            // The same fade into the ground as RidgeBackdrop's.
            drawRect(
                Brush.verticalGradient(
                    0.62f to Color.Transparent,
                    0.97f to Ridge.bg100,
                    startY = top,
                    endY = top + box,
                ),
                topLeft = Offset.Zero,
            )
        }
        drawRect(Ridge.bg100.copy(alpha = FROST_DARKEN))
    }
}
