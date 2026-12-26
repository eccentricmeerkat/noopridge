package com.noop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.noop.R
import com.noop.data.HrSample
import com.noop.ui.ridge.RidgeButton
import com.noop.ui.ridge.RidgeButtonKind
import com.noop.ui.ridge.RidgeEyebrow

/**
 * The body of the board's time sheet, shared by the workout editor and the nap sheet so the two cannot drift:
 * title and close, the activity, the date, the drag timeline on the day's heart rate, Start / End / Duration,
 * any [notes], then Cancel and confirm.
 */
@Composable
internal fun ActivityTimeSheetContent(
    title: String,
    activity: @Composable () -> Unit,
    startMillis: Long,
    endMillis: Long,
    durationText: String,
    hr: List<HrSample>,
    onDatePicked: (Long) -> Unit,
    onStartChange: (Long) -> Unit,
    onEndChange: (Long) -> Unit,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    notes: @Composable ColumnScope.() -> Unit = {},
) {
    val cancel = stringResource(R.string.l10n_workouts_screen_cancel_77dfd213)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(title, style = RidgeType.titleLg, color = Ridge.ink, modifier = Modifier.weight(1f).semantics { heading() })
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = cancel, tint = Ridge.inkMuted)
            }
        }
        activity()
        WorkoutDateField(startMillis, onDatePicked)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RidgeEyebrow(stringResource(R.string.nap_ridge_start_end), Modifier.weight(1f))
            Text(stringResource(R.string.nap_ridge_drag), style = RidgeType.bodySm, color = Ridge.inkMuted)
        }
        WorkoutTimeDragTimeline(startMillis, endMillis, hr, onStartChange, onEndChange)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            TimelineTile(stringResource(R.string.nap_ridge_start), timeOfDayLabel(startMillis), Modifier.weight(1f))
            TimelineTile(stringResource(R.string.nap_ridge_end), timeOfDayLabel(endMillis), Modifier.weight(1f))
            TimelineTile(stringResource(R.string.nap_ridge_duration), durationText, Modifier.weight(1f))
        }
        notes()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            RidgeButton(cancel, onDismiss, modifier = Modifier.weight(1f), kind = RidgeButtonKind.Secondary)
            RidgeButton(confirmLabel, onConfirm, modifier = Modifier.weight(1f), kind = RidgeButtonKind.Primary)
        }
    }
}
