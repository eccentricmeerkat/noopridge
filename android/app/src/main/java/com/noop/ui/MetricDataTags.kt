package com.noop.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.R
import java.time.LocalDate

/**
 * RS-12h: the four provenance labels shared by Ridge Metrics, Today, detail pages and Your data.
 * Icons are the board's own 24-unit line drawings (`RidgeMetrics.dc.html`).
 */
internal enum class MetricDataTag(
    val key: String,
    val displayName: String,
    @StringRes val labelRes: Int,
    @StringRes val explanationRes: Int,
    val iconPath: String,
) {
    STRAP(
        key = "strap",
        displayName = "Strap",
        labelRes = R.string.ridge_metrics_label_strap,
        explanationRes = R.string.ridge_metrics_label_strap_desc,
        iconPath = "M9 3h6l.6 3.4H8.4zM8.4 17.6h7.2L15 21H9zM7 6.5h10v11H7z",
    ),
    IMPORTED(
        key = "imp",
        displayName = "Imported",
        labelRes = R.string.ridge_metrics_label_imported,
        explanationRes = R.string.ridge_metrics_label_imported_desc,
        iconPath = "M12 4v11M8 11l4 4 4-4M5 19h14",
    ),
    DERIVED(
        key = "der",
        displayName = "Derived",
        labelRes = R.string.ridge_metrics_label_derived,
        explanationRes = R.string.ridge_metrics_label_derived_desc,
        iconPath = "M17 5H7l6 7-6 7h10",
    ),
    RIDGE_FORMULA(
        key = "ridge",
        displayName = "Ridge Formula",
        labelRes = R.string.ridge_metrics_label_ridge,
        explanationRes = R.string.ridge_metrics_label_ridge_desc,
        iconPath = "M2.5 19 9 8l3.200 5.200L15 9l6.500 10z",
    ),
}

private val TagPillFill = Ridge.dataHydration.copy(alpha = 0.14f)
private val TagPillStroke = Ridge.dataHydration.copy(alpha = 0.36f)
private val TagPillInk = Ridge.dataHydration

/** Draws a 24-unit SVG path string from the Ridge board at [size] with [color] and [strokeWidth]. */
@Composable
internal fun RidgeMetricSvgIcon(
    pathData: String,
    size: Dp,
    color: Color,
    strokeWidth: Float = 1.75f,
    modifier: Modifier = Modifier,
) {
    val path = remember(pathData) { PathParser().parsePathString(pathData).toPath() }
    Canvas(modifier.size(size)) {
        val unit = this.size.minDimension / 24f
        scale(unit, unit, pivot = Offset.Zero) {
            drawPath(path, color, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/**
 * The provenance pill shown on Ridge Metrics rows, the "What the labels mean" legend, and detail pages.
 * Matches `RidgeMetrics.dc.html` (22dp height, rounded pill, 12dp glyph + semibold label).
 */
@Composable
internal fun MetricDataTagPill(
    tag: MetricDataTag,
    modifier: Modifier = Modifier,
    fontSizeSp: Float = 11f,
) {
    val shape = RoundedCornerShape(Ridge.radiusPill)
    Row(
        modifier = modifier
            .height(22.dp)
            .background(TagPillFill, shape)
            .border(1.dp, TagPillStroke, shape)
            .padding(start = 7.dp, end = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        RidgeMetricSvgIcon(tag.iconPath, size = 12.dp, color = TagPillInk, strokeWidth = 2.2f)
        Text(
            text = stringResource(tag.labelRes),
            style = RidgeType.bodySm.copy(
                fontSize = fontSizeSp.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = TagPillInk,
            maxLines = 1,
        )
    }
}

/**
 * True when [points] holds any reading up to [today]. Fix 5: any reading at all, not just the last 90 days, because the chart
 * widens to show older readings and a row tagged "No data" over a chart that has data read as a bug (Blood oxygen).
 */
internal fun hasRecentData(points: List<SeriesPoint>, today: LocalDate): Boolean {
    val to = today.toString()
    return points.any { it.day <= to && it.value.isFinite() }
}

/**
 * The metric keys tagged "No data" (Insights' picker and the Key Metrics editor): [load] reads each metric's series (the same
 * reader the chart uses), and a metric with no reading at all is returned. A read that throws counts as no data.
 */
internal suspend fun metricsWithoutRecentData(
    keys: List<String>,
    today: LocalDate,
    load: suspend (String) -> List<SeriesPoint>,
): Set<String> = keys.filterTo(LinkedHashSet()) { key ->
    !hasRecentData(runCatching { load(key) }.getOrDefault(emptyList()), today)
}
