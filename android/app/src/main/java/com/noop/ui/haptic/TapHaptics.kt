package com.noop.ui.haptic

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView

/**
 * A tiny tick on every tap that something handled. It listens on the Final pass, so it sees whether a button, switch
 * or row underneath consumed the tap: a tap on empty space, a scroll, a drag or a long press gives nothing. The
 * phone's own "touch feedback" setting still applies. Put it once at the root of each window.
 */
fun Modifier.tapHaptics(): Modifier = composed {
    val view = LocalView.current
    pointerInput(view) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            var farthest = 0f
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id } ?: break
                farthest = maxOf(farthest, (change.position - down.position).getDistance())
                if (change.changedToUpIgnoreConsumed()) {
                    val held = change.uptimeMillis - down.uptimeMillis
                    if (isHandledTap(change.isConsumed, farthest, viewConfiguration.touchSlop, held, viewConfiguration.longPressTimeoutMillis)) {
                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    }
                    break
                }
            }
        }
    }
}

internal fun isHandledTap(consumed: Boolean, movedPx: Float, slopPx: Float, heldMs: Long, longPressMs: Long): Boolean =
    consumed && movedPx <= slopPx && heldMs < longPressMs
