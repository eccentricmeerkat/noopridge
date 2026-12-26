package com.noop.ui

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.noop.R
import com.noop.analytics.SleepEditGuard
import com.noop.data.HrSample
import com.noop.data.SleepSession
import com.noop.ui.ridge.RidgeEyebrow
import com.noop.ui.ridge.RidgeSheet

/**
 * RS-5a: edit a nap's start and end on the day's heart-rate line, the same drag timeline and Start / End / Duration
 * tiles as the workout editor, without an activity type (a nap is a nap). Opened from the nap row on Today and from a
 * nap on the Sleep page. [loadHr] reads the day's heart rate; [onSave] receives a window already checked by
 * [SleepEditGuard.clampedEditWindow] (never in the future, never inverted).
 */
@Composable
internal fun NapEditSheet(
    nap: SleepSession,
    loadHr: suspend (fromSec: Long, toSec: Long) -> List<HrSample>,
    onDismiss: () -> Unit,
    onSave: (SleepSession, Long, Long) -> Unit,
    onDelete: ((SleepSession) -> Unit)? = null,
) {
    val context = LocalContext.current
    var startMillis by remember(nap.deviceId, nap.startTs) { mutableLongStateOf(nap.effectiveStartTs * 1000L) }
    var endMillis by remember(nap.deviceId, nap.startTs) { mutableLongStateOf(nap.endTs * 1000L) }
    var dayHr by remember { mutableStateOf<List<HrSample>>(emptyList()) }
    val dayStartSec = startOfDayMillis(startMillis) / 1000L
    LaunchedEffect(dayStartSec) {
        dayHr = runCatching { loadHr(dayStartSec, dayStartSec + 86_400L) }.getOrDefault(emptyList())
    }
    RidgeSheet(onDismiss = onDismiss) {
        NapEditContent(
            startMillis = startMillis,
            endMillis = endMillis,
            dayHr = dayHr,
            onStartChange = { startMillis = it },
            onEndChange = { endMillis = it },
            onDismiss = onDismiss,
            onSave = {
                val safe = SleepEditGuard.clampedEditWindow(
                    startMillis / 1000L, endMillis / 1000L, System.currentTimeMillis() / 1000L,
                )
                if (safe == null) {
                    Toast.makeText(context, context.getString(R.string.nap_ridge_cant_save), Toast.LENGTH_SHORT).show()
                } else {
                    onSave(nap, safe.first, safe.second)
                    onDismiss()
                }
            },
            onDelete = onDelete?.let { delete -> { delete(nap); onDismiss() } },
        )
    }
}

/** The window a new nap opens on: 13:00 to 13:30 on [wakeSec]'s day, moved past any [taken] nap (epoch millis; two
 *  naps starting together are stored once), or the last half hour when that is still ahead. */
internal fun defaultNapWindow(wakeSec: Long, nowMillis: Long, taken: List<LongRange> = emptyList()): Pair<Long, Long> {
    var start = startOfDayMillis(wakeSec * 1000L) + 13 * 3_600_000L
    taken.sortedBy { it.first }.forEach { if (it.first < start + 30 * 60_000L && it.last > start) start = it.last }
    val end = start + 30 * 60_000L
    return if (end <= nowMillis && start > wakeSec * 1000L) start to end else (nowMillis - 30 * 60_000L) to nowMillis
}

/** Add a nap after the night that ended at [wakeTs]: the same sheet as editing one. */
@Composable
internal fun NapAddSheet(
    wakeTs: Long,
    naps: List<SleepSession>,
    loadHr: suspend (fromSec: Long, toSec: Long) -> List<HrSample>,
    onDismiss: () -> Unit,
    onAdd: (Long, Long) -> Unit,
) {
    val context = LocalContext.current
    val initial = remember(wakeTs) {
        defaultNapWindow(wakeTs, System.currentTimeMillis(), naps.map { it.effectiveStartTs * 1000L..it.endTs * 1000L })
    }
    var startMillis by remember(wakeTs) { mutableLongStateOf(initial.first) }
    var endMillis by remember(wakeTs) { mutableLongStateOf(initial.second) }
    var dayHr by remember { mutableStateOf<List<HrSample>>(emptyList()) }
    val dayStartSec = startOfDayMillis(startMillis) / 1000L
    LaunchedEffect(dayStartSec) {
        dayHr = runCatching { loadHr(dayStartSec, dayStartSec + 86_400L) }.getOrDefault(emptyList())
    }
    RidgeSheet(onDismiss = onDismiss) {
        NapEditContent(
            startMillis = startMillis,
            endMillis = endMillis,
            dayHr = dayHr,
            onStartChange = { startMillis = it },
            onEndChange = { endMillis = it },
            onDismiss = onDismiss,
            onSave = {
                val safe = SleepEditGuard.clampedEditWindow(startMillis / 1000L, endMillis / 1000L, System.currentTimeMillis() / 1000L)
                if (safe == null) {
                    Toast.makeText(context, context.getString(R.string.nap_ridge_cant_save), Toast.LENGTH_SHORT).show()
                } else {
                    onAdd(safe.first, safe.second)
                    onDismiss()
                }
            },
            adding = true,
        )
    }
}

/** The nap editor's body, apart from its sheet so it can be drawn in a snapshot test. */
@Composable
internal fun NapEditContent(
    startMillis: Long,
    endMillis: Long,
    dayHr: List<HrSample>,
    onStartChange: (Long) -> Unit,
    onEndChange: (Long) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    adding: Boolean = false,
    onDelete: (() -> Unit)? = null,
) {
    val durationMin = ((endMillis - startMillis) / 60_000L).coerceAtLeast(0L)
    ActivityTimeSheetContent(
        title = stringResource(if (adding) R.string.nap_ridge_add_title else R.string.nap_ridge_edit_title),
        // The activity is always a nap: the board's selected chip, with nothing else to pick.
        activity = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RidgeEyebrow(stringResource(R.string.nap_ridge_activity))
                val pill = RoundedCornerShape(Ridge.radiusPill)
                Text(
                    stringResource(R.string.today_activity_nap), style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold), color = Ridge.brand,
                    modifier = Modifier.background(Ridge.brand.copy(alpha = 0.16f), pill)
                        .border(1.dp, Ridge.brand.copy(alpha = 0.5f), pill).padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }
        },
        startMillis = startMillis,
        endMillis = endMillis,
        durationText = if (durationMin >= 60) "${durationMin / 60}h ${durationMin % 60}m" else "${durationMin}m",
        hr = dayHr,
        // A new day keeps the times of day; neither end may land in the future.
        onDatePicked = { picked ->
            val span = endMillis - startMillis
            val start = (startMillis + startOfDayMillis(picked) - startOfDayMillis(startMillis))
                .coerceAtMost(System.currentTimeMillis() - span)
            onStartChange(start)
            onEndChange(start + span)
        },
        onStartChange = { newStart ->
            // The start never passes the end: a nap keeps at least a minute.
            onStartChange(newStart.coerceAtMost(endMillis - 60_000L))
        },
        onEndChange = { newEnd ->
            onEndChange(newEnd.coerceIn(startMillis + 60_000L, maxOf(startMillis + 60_000L, System.currentTimeMillis())))
        },
        confirmLabel = stringResource(if (adding) R.string.nap_ridge_save_new else R.string.nap_ridge_save),
        onDismiss = onDismiss,
        onConfirm = onSave,
        notes = {
            Text(stringResource(if (adding) R.string.nap_ridge_add_note else R.string.nap_ridge_recalc), style = RidgeType.bodySm, color = Ridge.inkSubtle)
            if (onDelete != null) {
                androidx.compose.material3.TextButton(onClick = onDelete) {
                    Text(stringResource(R.string.l10n_sleep_screen_delete_this_nap_1adf0a3f), style = RidgeType.body, color = Ridge.inkMuted)
                }
            }
        },
    )
}
