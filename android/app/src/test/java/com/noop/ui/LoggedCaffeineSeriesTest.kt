package com.noop.ui

import com.noop.data.JournalEntry
import org.junit.Assert.assertEquals
import org.junit.Test

/** RS-16: caffeine logged in Ridge reaches the Insights series beside the food apps' figures. */
class LoggedCaffeineSeriesTest {
    private fun entry(day: String, mg: Double?, question: String = CAFFEINE_JOURNAL_QUESTION) =
        JournalEntry(deviceId = JOURNAL_DEVICE_ID, day = day, question = question, answeredYes = true, numericValue = mg)

    @Test fun loggedAmountsFillZeroDaysAndNeverAddToTheFoodAppsFigure() {
        val byDay = mutableMapOf("2026-12-01" to 0.0, "2026-12-02" to 200.0, "2026-12-03" to 50.0)
        addLoggedCaffeine(
            byDay,
            listOf(
                entry("2026-12-01", 95.0), entry("2026-12-02", 95.0), entry("2026-12-03", 190.0), entry("2026-12-04", 95.0),
                entry("2026-12-05", null), entry("2026-12-06", 2.0, question = "Did you drink alcohol?"),
            ),
        )
        assertEquals(mapOf("2026-12-01" to 95.0, "2026-12-02" to 200.0, "2026-12-03" to 190.0, "2026-12-04" to 95.0), byDay)
    }
}
