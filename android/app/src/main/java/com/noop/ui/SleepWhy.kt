package com.noop.ui

import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.noop.R
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeEyebrow
import kotlin.math.abs
import kotlin.math.roundToInt

// RS-9 (V2 board `Sleep.dc.html`, "Why last night"): three plain comparisons of the night against the
// reader's own recent nights. Differences only; no claim about what caused what.

internal enum class SleepWhyKind { REM, BEDTIME, DEEP }

/** How the night sits against the usual: clearly under, about the same, clearly over. */
internal enum class SleepWhyTone { UNDER, SAME, OVER }

/** [minutes] is the night's own figure; [deltaMin] is night minus usual. */
internal data class SleepWhyReason(val kind: SleepWhyKind, val tone: SleepWhyTone, val minutes: Int, val deltaMin: Int)

internal object SleepWhy {
    const val STAGE_MARGIN_MIN = 10
    const val BEDTIME_MARGIN_MIN = 15

    private fun tone(delta: Int, margin: Int) = when {
        delta <= -margin -> SleepWhyTone.UNDER
        delta >= margin -> SleepWhyTone.OVER
        else -> SleepWhyTone.SAME
    }

    /** Signed minutes from [usual] to [actual] clock times, taking the short way round midnight. */
    fun clockDelta(actual: Int, usual: Int): Int = Math.floorMod(actual - usual + 720, 1440) - 720

    /** Each reason appears only when both the night's figure and its usual are known. */
    fun reasons(remMin: Double?, usualRem: Double?, deepMin: Double?, usualDeep: Double?, bedMin: Int?, usualBedMin: Int?): List<SleepWhyReason> =
        listOfNotNull(
            stage(SleepWhyKind.REM, remMin, usualRem),
            if (bedMin != null && usualBedMin != null) {
                val d = clockDelta(bedMin, usualBedMin)
                SleepWhyReason(SleepWhyKind.BEDTIME, tone(d, BEDTIME_MARGIN_MIN), bedMin, d)
            } else null,
            stage(SleepWhyKind.DEEP, deepMin, usualDeep),
        )

    private fun stage(kind: SleepWhyKind, night: Double?, usual: Double?): SleepWhyReason? {
        if (night == null || usual == null) return null
        val d = (night - usual).roundToInt()
        return SleepWhyReason(kind, tone(d, STAGE_MARGIN_MIN), night.roundToInt(), d)
    }
}

@Composable
internal fun RidgeSleepWhyCard(reasons: List<SleepWhyReason>, usualBedMin: Int?, uses24Hour: Boolean) {
    if (reasons.isEmpty()) return
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(Ridge.space3)) {
            RidgeEyebrow(stringResource(R.string.vital_ridge_sleep_why_title))
            reasons.forEach { r ->
                val signed = (if (r.deltaMin > 0) "+" else if (r.deltaMin < 0) "−" else "±") + "${abs(r.deltaMin)}m"
                val figure = if (r.kind == SleepWhyKind.DEEP) hoursMinutesPadded(r.minutes.toDouble()) else signed
                val color = when (r.kind) {
                    SleepWhyKind.REM -> Ridge.dataHrv
                    SleepWhyKind.BEDTIME -> Ridge.stateLow
                    SleepWhyKind.DEEP -> Ridge.effort
                }
                val title = when (r.kind) {
                    SleepWhyKind.REM -> when (r.tone) {
                        SleepWhyTone.UNDER -> R.string.sleep_why_rem_short
                        SleepWhyTone.OVER -> R.string.sleep_why_rem_long
                        SleepWhyTone.SAME -> R.string.sleep_why_rem_same
                    }
                    SleepWhyKind.BEDTIME -> when (r.tone) {
                        SleepWhyTone.UNDER -> R.string.sleep_why_bed_early
                        SleepWhyTone.OVER -> R.string.sleep_why_bed_late
                        SleepWhyTone.SAME -> R.string.sleep_why_bed_same
                    }
                    SleepWhyKind.DEEP -> when (r.tone) {
                        SleepWhyTone.UNDER -> R.string.sleep_why_deep_short
                        SleepWhyTone.OVER -> R.string.sleep_why_deep_long
                        SleepWhyTone.SAME -> R.string.sleep_why_deep_same
                    }
                }
                val body = if (r.kind == SleepWhyKind.BEDTIME) {
                    stringResource(R.string.sleep_why_bed_body, clockOfMinutes(r.minutes, uses24Hour), clockOfMinutes(usualBedMin ?: r.minutes, uses24Hour))
                } else {
                    stringResource(R.string.sleep_why_stage_body, hoursMinutesPadded(r.minutes.toDouble()), hoursMinutesPadded((r.minutes - r.deltaMin).toDouble()))
                }
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(Ridge.space2)) {
                    Text(
                        figure, style = RidgeType.titleSm.copy(fontSize = RidgeType.body.fontSize * 2, lineHeight = RidgeType.body.fontSize * 2.2f),
                        color = color, maxLines = 1, softWrap = false,
                        // Capped below the text beside it, so the larger figure does not make the row taller.
                        modifier = Modifier.width(100.dp).height(36.dp).wrapContentHeight(Alignment.Top, unbounded = true),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(title), style = RidgeType.body.copy(fontWeight = FontWeight.SemiBold), color = Ridge.ink)
                        Text(body, style = RidgeType.bodySm, color = Ridge.inkMuted)
                    }
                }
            }
        }
    }
}
