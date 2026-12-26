package com.noop.ui

import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.noop.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import com.noop.analytics.SleepStageTotals
import com.noop.data.HrSample
import com.noop.data.SleepSession
import com.noop.data.ZoneHistoryStore
import java.time.ZoneId
import com.noop.ui.ridge.RidgeEyebrow

// RS-9 (V2 board `Sleep.dc.html`, Naps): the card's Ridge header and empty state, with the board's "+".

/** "Naps" with the day it is about. */
@Composable
internal fun RidgeNapsHeader(dayLabel: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        RidgeEyebrow(stringResource(R.string.l10n_sleep_screen_naps_2f83e350), Modifier.weight(1f))
        Text(dayLabel, style = RidgeType.bodySm, color = Ridge.inkMuted)
    }
}

/** The day's logged naps: their total, then each one on its own timeline. Tapping a nap opens its editor. */
@Composable
internal fun RidgeNapRecords(
    naps: List<SleepSession>,
    onEditNapTimes: (SleepSession, Long, Long) -> Unit,
    onDeleteNap: (SleepSession) -> Unit,
    loadHr: suspend (Long, Long) -> List<HrSample>,
) {
    val context = LocalContext.current
    val is24h = ClockPrefs.uses24Hour(context)
    fun zoneOf(nap: SleepSession) = resolveSleepZone(nap, ZoneHistoryStore.clock(context))
    fun window(nap: SleepSession) =
        "${clockTimeLabel(nap.effectiveStartTs, is24h, zoneOf(nap))} – ${clockTimeLabel(nap.endTs, is24h, zoneOf(nap))}"
    var editing by remember { mutableStateOf<SleepSession?>(null) }
    val count = pluralStringResource(R.plurals.nap_ridge_count, naps.size, naps.size)
    Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
        Row {
            Text(
                durationText(naps.sumOf { (it.endTs - it.effectiveStartTs) / 60.0 }),
                style = RidgeType.numeralLg, color = Ridge.ink, modifier = Modifier.alignByBaseline(),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                naps.singleOrNull()?.let { stringResource(R.string.trends_ridge_join, count, window(it)) } ?: count,
                style = RidgeType.bodySm, color = Ridge.inkMuted, modifier = Modifier.alignByBaseline(),
            )
        }
        naps.forEachIndexed { index, nap ->
            if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Ridge.inkSubtle.copy(alpha = 0.35f)))
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Ridge.radiusSm))
                    .clickable(onClickLabel = stringResource(R.string.nap_ridge_open), role = Role.Button) { editing = nap }
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (naps.size > 1) Text(window(nap), style = RidgeType.bodySm, color = Ridge.inkMuted)
                NapTimeline(nap, is24h, zoneOf(nap))
            }
        }
    }
    editing?.let { nap ->
        NapEditSheet(nap, loadHr, onDismiss = { editing = null }, onSave = onEditNapTimes, onDelete = onDeleteNap)
    }
}

/** Ten minutes of track either side of the nap, the nap itself coloured by sleep stage. */
@Composable
private fun NapTimeline(nap: SleepSession, is24h: Boolean, zone: ZoneId) {
    val from = nap.effectiveStartTs - NAP_AXIS_PAD_SEC
    val to = nap.endTs + NAP_AXIS_PAD_SEC
    val segments = remember(nap) {
        parsePersistedSegments(SleepStageTotals.clampStagesToOnset(nap.stagesJSON, nap.effectiveStartTs)).orEmpty()
    }
    // A nap with no strap data is stored as one "wake" block: that is unknown, not an hour spent awake.
    val staged = segments.any { it.stage != "wake" && it.stage != "awake" }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.fillMaxWidth().height(30.dp)) {
            val span = (to - from).toFloat()
            fun x(ts: Long) = ((ts - from) / span).coerceIn(0f, 1f) * size.width
            val mid = size.height / 2
            drawLine(Ridge.glassStroke, Offset(0f, mid), Offset(size.width, mid), 3.dp.toPx(), StrokeCap.Round)
            listOf(0.25f, 0.5f, 0.75f).forEach {
                drawLine(Ridge.glassStroke, Offset(size.width * it, mid - 8.dp.toPx()), Offset(size.width * it, mid + 8.dp.toPx()), 1.dp.toPx())
            }
            val left = x(nap.effectiveStartTs)
            val right = x(nap.endTs)
            val capsule = Path().apply {
                addRoundRect(RoundRect(left, mid - 11.dp.toPx(), right, mid + 11.dp.toPx(), CornerRadius(11.dp.toPx())))
            }
            // A soft halo, as the board draws it.
            drawRoundRect(
                (if (staged) Ridge.sleepLight else Ridge.brand).copy(alpha = 0.18f),
                Offset(left - 3.dp.toPx(), mid - 14.dp.toPx()), Size(right - left + 6.dp.toPx(), 28.dp.toPx()), CornerRadius(14.dp.toPx()),
            )
            clipPath(capsule) {
                drawRect(if (staged) Ridge.sleepLight else Ridge.brand, Offset(left, 0f), Size(right - left, size.height))
                if (staged) segments.forEach {
                    val colour = when (it.stage) {
                        "deep" -> Ridge.sleepDeep
                        "rem" -> Ridge.sleepRem
                        "light" -> Ridge.sleepLight
                        else -> Ridge.sleepAwake
                    }
                    drawRect(colour, Offset(x(it.start), 0f), Size(x(it.end) - x(it.start), size.height))
                }
                // Shaded to lit, left to right, over whatever colours are underneath.
                drawRect(
                    Brush.horizontalGradient(
                        0f to Ridge.bg000.copy(alpha = 0.5f), 0.6f to Color.Transparent, 1f to Ridge.ink.copy(alpha = 0.45f),
                        startX = left, endX = right,
                    ),
                    Offset(left, 0f), Size(right - left, size.height),
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(from, (from + to) / 2, to).forEach {
                Text(clockTimeLabel(it, is24h, zone), style = RidgeType.bodySm, color = Ridge.inkSubtle)
            }
        }
    }
}

private const val NAP_AXIS_PAD_SEC = 10 * 60L

/** The dashed "+" well: full height when the day has no nap, half once it has one. */
@Composable
internal fun RidgeNapAddRow(empty: Boolean, onAdd: () -> Unit) {
        val shape = RoundedCornerShape(Ridge.radiusMd)
        val outline = Ridge.inkSubtle.copy(alpha = 0.35f)
        val add = stringResource(R.string.sleep_naps_add)
        Row(
            Modifier.fillMaxWidth().clip(shape).clickable(onClickLabel = add, onClick = onAdd)
                .background(Ridge.bg000.copy(alpha = 0.35f))
                .drawBehind {
                    drawRoundRect(
                        outline, cornerRadius = androidx.compose.ui.geometry.CornerRadius(Ridge.radiusMd.toPx()),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            1.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
                        ),
                    )
                }
                .padding(start = 14.dp, end = 8.dp, top = if (empty) 6.dp else 3.dp, bottom = if (empty) 6.dp else 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (empty) stringResource(R.string.sleep_naps_none_today) else add,
                style = (if (empty) RidgeType.body else RidgeType.bodySm).copy(fontWeight = FontWeight.SemiBold),
                color = if (empty) Ridge.ink else Ridge.inkMuted, modifier = Modifier.weight(1f),
            )
            Box(
                Modifier.size(if (empty) 48.dp else 26.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onAdd).semantics { contentDescription = add },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(if (empty) 36.dp else 22.dp).background(Ridge.brand.copy(alpha = 0.14f), CircleShape).border(1.dp, Ridge.brand.copy(alpha = 0.45f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.compose.material3.Icon(
                        com.noop.ui.ridge.RidgeIcons.plus, contentDescription = null, tint = Ridge.brand,
                        modifier = Modifier.size(if (empty) 18.dp else 12.dp),
                    )
                }
            }
        }
}
