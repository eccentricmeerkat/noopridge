package com.noop.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Workout detection is on until the user turns it off (owner). */
@RunWith(RobolectricTestRunner::class)
class AutoDetectDefaultTest {

    @Test
    fun onByDefaultAndAChoiceSticks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertTrue(NoopPrefs.autoDetectWorkouts(context))
        NoopPrefs.setAutoDetectWorkouts(context, false)
        assertFalse(NoopPrefs.autoDetectWorkouts(context))
    }
}
