package com.noop.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.R
import com.noop.alarm.WindDownStore
import com.noop.ui.ridge.GlassCard
import java.time.LocalDateTime

// RS-11f (C10.4.1): a closable "past your bedtime" card under Readiness on Today.

/** How long after bedtime the card keeps showing; later than this it is the small hours and just noise. */
internal const val PAST_BEDTIME_WINDOW_MIN = 5 * 60

/**
 * Minutes past the planned bedtime [bedMin] (minute of day) at [nowMin] (minute of day), or null when it is not yet bedtime
 * or more than [PAST_BEDTIME_WINDOW_MIN] after it. Circular, so a 23:30 bedtime still counts at 00:20.
 */
internal fun minutesPastBedtime(nowMin: Int, bedMin: Int): Int? {
    val past = Math.floorMod(nowMin - bedMin, 24 * 60)
    return past.takeIf { it in 0..PAST_BEDTIME_WINDOW_MIN }
}

/** The night a dismissal belongs to: before noon it is still last evening's night. */
internal fun bedtimeNightKey(now: LocalDateTime): String =
    (if (now.hour < 12) now.toLocalDate().minusDays(1) else now.toLocalDate()).toString()

private const val KEY_DISMISSED_NIGHT = "today.pastBedtimeDismissedNight"

@Composable
internal fun PastBedtimeCard(modifier: Modifier = Modifier) {
    val context: Context = LocalContext.current
    val now = remember { LocalDateTime.now() }
    val night = remember(now) { bedtimeNightKey(now) }
    var dismissed by remember(night) { mutableStateOf(NoopPrefs.of(context).getString(KEY_DISMISSED_NIGHT, null) == night) }
    val bedMin = remember { WindDownStore.from(context).planBedMinute } ?: return
    val past = minutesPastBedtime(now.hour * 60 + now.minute, bedMin) ?: return
    if (dismissed) return
    PastBedtimeCardContent(
        bedMin = bedMin,
        pastMin = past,
        onDismiss = {
            NoopPrefs.of(context).edit().putString(KEY_DISMISSED_NIGHT, night).apply()
            dismissed = true
        },
        modifier = modifier,
    )
}

/** The card itself, with no state, so it can be snapshotted. */
@Composable
internal fun PastBedtimeCardContent(bedMin: Int, pastMin: Int, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val past = pastMin
    val ago = if (past < 60) "$past min" else "${past / 60} h ${past % 60} min"
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Ridge.space4, vertical = Ridge.space3),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Ridge.space3),
        ) {
            Icon(Icons.Filled.Bedtime, contentDescription = null, tint = Ridge.rest, modifier = Modifier.size(22.dp))
            androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.past_bedtime_title), style = RidgeType.titleSm.copy(fontSize = 16.sp, lineHeight = 20.sp), color = Ridge.ink)
                Text(stringResource(R.string.past_bedtime_body, formatClockMinute(bedMin), ago), style = RidgeType.bodySm, color = Ridge.inkMuted)
            }
            Icon(
                Icons.Filled.Close,
                contentDescription = stringResource(R.string.past_bedtime_dismiss),
                tint = Ridge.inkMuted,
                modifier = Modifier
                    .size(32.dp)
                    .clickable(role = Role.Button, onClick = onDismiss)
                    .padding(6.dp),
            )
        }
    }
}

private fun formatClockMinute(min: Int): String = String.format(java.util.Locale.getDefault(), "%02d:%02d", min / 60 % 24, min % 60)
