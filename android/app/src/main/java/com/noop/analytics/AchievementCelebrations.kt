package com.noop.analytics

import com.noop.data.AchievementRow

/**
 * RS-11d (B11.1): which unlock, if any, the Achievements screen celebrates when it opens.
 *
 * The screen used to take the OLDEST unseen unlocked badge, so a backlog (a restored or refreshed old database, many badges
 * unlocking in one evaluation) came back as one pop-up per visit. Now only the most recent unlock is shown, and only when it
 * is no older than [MAX_AGE_SEC]; the caller then marks the whole backlog seen so nothing replays.
 */
object AchievementCelebrations {
    /** Two weeks. An unlock older than this is history, not news. */
    const val MAX_AGE_SEC: Long = 14L * 24 * 60 * 60

    /** The unseen unlock to celebrate: the newest within [MAX_AGE_SEC] of [nowSec], or null. */
    fun pick(pending: List<AchievementRow>, nowSec: Long): AchievementRow? =
        pending
            .filter { (it.unlockedAt ?: Long.MIN_VALUE) >= nowSec - MAX_AGE_SEC }
            .maxByOrNull { it.unlockedAt ?: Long.MIN_VALUE }
}
