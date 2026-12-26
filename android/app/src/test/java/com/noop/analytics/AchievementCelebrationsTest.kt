package com.noop.analytics

import com.noop.data.AchievementRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AchievementCelebrationsTest {
    private val now = 1_800_000_000L
    private fun row(id: String, ageDays: Long) =
        AchievementRow(id = id, tier = "gold", unlockedAt = now - ageDays * 86_400L, progress = 1.0, notified = false, updatedAt = now)

    @Test fun picksTheMostRecentNotTheOldest() {
        val picked = AchievementCelebrations.pick(listOf(row("old", 9), row("new", 1), row("mid", 4)), now)
        assertEquals("new", picked?.id)
    }

    @Test fun ignoresUnlocksOlderThanTwoWeeks() {
        assertNull(AchievementCelebrations.pick(listOf(row("a", 15), row("b", 400)), now))
    }

    @Test fun anUnlockExactlyTwoWeeksOldStillCounts() {
        assertEquals("edge", AchievementCelebrations.pick(listOf(row("edge", 14)), now)?.id)
    }

    @Test fun emptyIsNull() = assertNull(AchievementCelebrations.pick(emptyList(), now))
}
