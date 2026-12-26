package com.noop.ui

import com.noop.ui.haptic.isHandledTap
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TapHapticsTest {
    @Test fun onlyAHandledShortStillTapTicks() {
        assertTrue(isHandledTap(consumed = true, movedPx = 2f, slopPx = 18f, heldMs = 90, longPressMs = 400))
        assertFalse(isHandledTap(consumed = false, movedPx = 2f, slopPx = 18f, heldMs = 90, longPressMs = 400))
        assertFalse(isHandledTap(consumed = true, movedPx = 60f, slopPx = 18f, heldMs = 90, longPressMs = 400))
        assertFalse(isHandledTap(consumed = true, movedPx = 2f, slopPx = 18f, heldMs = 600, longPressMs = 400))
    }
}
