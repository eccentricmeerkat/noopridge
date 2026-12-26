package com.noop.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.R
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeBackButton
import com.noop.ui.ridge.RidgeEyebrow

// RS-12h: Ridge Metrics (`RidgeMetrics.dc.html`).
// Searchable, collapsible directory of all 39 metrics in RidgeMetricsRegistry + "What the labels mean"
// section (#kinds anchor). Tapping any metric opens its GuideScore page in RidgeScoringGuide via
// ScoringGuideLink.pending.

/** Route that opens Ridge Metrics directly on the expanded "What the labels mean" section (`#kinds`). */
internal const val RIDGE_METRICS_KINDS_ROUTE = "ridge_metrics/kinds"

/** Build the navigation route for Ridge Metrics; [openKinds] corresponds to `#kinds` on the board. */
internal fun ridgeMetricsRoute(openKinds: Boolean = false): String =
    if (openKinds) RIDGE_METRICS_KINDS_ROUTE else Destination.RidgeMetrics.route

private const val ICON_SEARCH = "M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM16.2 16.2 21 21"
private const val ICON_CLEAR = "M6 6l12 12M18 6L6 18"
private const val ICON_CHEVRON_DOWN = "M6 9l6 6 6-6"
private const val ICON_CHEVRON_RIGHT = "M9 5l7 7-7 7"
private const val ICON_TAG = "M4 4h8l8.500 8.500-8 8L4 12zM8 8h.010"

private val SearchFill = Color(0x12AACDDC)
private val SearchStroke = Color(0x3DBEDCEB)
private val GroupDivider = Color(0x24BEDCEB)
private val RowDivider = Color(0x1ABEDCEB)
private val InsetFill = Color(0x52081015)
private val InsetStroke = Color(0x14BEDCEB)

/**
 * Full-screen Ridge Metrics destination (`ridge_metrics` and `ridge_metrics/kinds`).
 *
 * [openKinds] expands and scrolls to "What the labels mean" (the `#kinds` anchor from Your data).
 * [onOpenMetric] opens the chosen metric's [GuideScore] page.
 */
@Composable
internal fun RidgeMetricsScreen(
    openKinds: Boolean = false,
    onBack: () -> Unit,
    onOpenMetric: (GuideScore) -> Unit,
) {
    val scroll = rememberScrollState()
    var kindsOffsetY by remember { mutableIntStateOf(0) }
    var scrolledToKinds by rememberSaveable(openKinds) { mutableStateOf(false) }

    LaunchedEffect(openKinds, kindsOffsetY) {
        if (openKinds && !scrolledToKinds && kindsOffsetY > 0) {
            scrolledToKinds = true
            scroll.animateScrollTo(kindsOffsetY)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Ridge.bg100)
            // Keeps the header below the camera and the last card above the bottom bar.
            .pageStatusBarPadding()
            .verticalScroll(scroll)
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 48.dp + BottomBarStyleStore.barHeightForContent()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RidgeMetricsHeader(onBack = onBack)
        RidgeMetricsBody(
            initialOpenGroups = emptySet(),
            initialOpenKinds = openKinds,
            onOpenMetric = { score ->
                ScoringGuideLink.pending = score
                onOpenMetric(score)
            },
            onKindsPositioned = { kindsOffsetY = it },
        )
    }
}

@Composable
private fun RidgeMetricsHeader(onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RidgeBackButton(onClick = onBack, description = stringResource(R.string.nav_hub))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.ridge_metrics_title),
                style = RidgeType.titleLg,
                color = Ridge.ink,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.ridge_metrics_sub),
                style = RidgeType.bodySm,
                color = Ridge.inkMuted,
            )
        }
    }
}

/**
 * The interactive body of Ridge Metrics: search pill, 6 collapsible groups (Core first), empty search
 * state, and collapsible "What the labels mean" card. Separated for direct snapshot & unit testing.
 */
@Composable
internal fun RidgeMetricsBody(
    initialOpenGroups: Set<RidgeMetricGroup> = emptySet(),
    initialOpenKinds: Boolean = false,
    initialQuery: String = "",
    onOpenMetric: (GuideScore) -> Unit,
    onKindsPositioned: (Int) -> Unit = {},
) {
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var openGroups by remember { mutableStateOf(initialOpenGroups) }
    var kindsOpen by rememberSaveable { mutableStateOf(initialOpenKinds) }

    val trimmed = query.trim()
    val searching = trimmed.isNotEmpty()
    val matching = remember(trimmed) { RidgeMetricsRegistry.search(trimmed) }
    val visibleGroups = remember(matching, searching) {
        RidgeMetricGroup.entries.mapNotNull { g ->
            val rows = matching.filter { it.group == g }
            if (rows.isEmpty()) null else g to rows
        }
    }

    // Search bar
    RidgeMetricsSearchBar(
        query = query,
        totalCount = RidgeMetricsRegistry.entries.size,
        onQueryChange = { query = it },
        onClear = { query = "" },
    )

    // Matching groups
    if (visibleGroups.isNotEmpty()) {
        Column(
            modifier = Modifier.padding(top = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RidgeEyebrow(
                text = stringResource(
                    if (searching) R.string.ridge_metrics_eyebrow_results else R.string.ridge_metrics_eyebrow_metrics,
                ),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 2.dp),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    visibleGroups.forEachIndexed { index, (group, rows) ->
                        if (index > 0) {
                            Box(Modifier.fillMaxWidth().height(1.dp).background(GroupDivider))
                        }
                        val expanded = searching || group in openGroups
                        val subtitle = if (searching) {
                            if (rows.size == 1) stringResource(R.string.ridge_metrics_match_one)
                            else stringResource(R.string.ridge_metrics_match_many, rows.size)
                        } else {
                            rows.joinToString(", ") { it.name }
                        }
                        RidgeMetricGroupSection(
                            group = group,
                            subtitle = subtitle,
                            rows = rows,
                            expanded = expanded,
                            onToggle = {
                                if (!searching) {
                                    openGroups = if (group in openGroups) openGroups - group else openGroups + group
                                }
                            },
                            onOpenMetric = onOpenMetric,
                        )
                    }
                }
            }
        }
    } else if (searching) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.ridge_metrics_empty_title, trimmed),
                style = RidgeType.body.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
                color = Ridge.ink,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.ridge_metrics_empty_hint),
                style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = Ridge.inkMuted,
                textAlign = TextAlign.Center,
            )
        }
    }

    // Labels section ("What the labels mean", shown when not searching)
    if (!searching) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .onGloballyPositioned { onKindsPositioned(it.positionInParent().y.toInt()) },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RidgeEyebrow(
                text = stringResource(R.string.ridge_metrics_eyebrow_labels),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 2.dp),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    val chevronAngle by animateFloatAsState(if (kindsOpen) 180f else 0f)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .clickable { kindsOpen = !kindsOpen }
                            .semantics { role = Role.Button }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        RidgeMetricSvgIcon(ICON_TAG, size = 22.dp, color = Ridge.inkMuted)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = stringResource(R.string.ridge_metrics_kinds_title),
                                style = RidgeType.body.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
                                color = Ridge.ink,
                            )
                            Text(
                                text = stringResource(R.string.ridge_metrics_kinds_sub),
                                style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
                                color = Ridge.inkSubtle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        RidgeMetricSvgIcon(
                            ICON_CHEVRON_DOWN,
                            size = 18.dp,
                            color = Ridge.inkSubtle,
                            modifier = Modifier.rotate(chevronAngle),
                        )
                    }
                    if (kindsOpen) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 14.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(InsetFill)
                                .border(1.dp, InsetStroke, RoundedCornerShape(16.dp))
                                .padding(horizontal = 14.dp),
                        ) {
                            MetricDataTag.entries.forEachIndexed { index, tag ->
                                if (index > 0) {
                                    Box(Modifier.fillMaxWidth().height(1.dp).background(RowDivider))
                                }
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    MetricDataTagPill(tag = tag, fontSizeSp = 12f)
                                    Text(
                                        text = stringResource(tag.explanationRes),
                                        style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 21.sp),
                                        color = Ridge.inkMuted,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RidgeMetricsSearchBar(
    query: String,
    totalCount: Int,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
) {
    val shape = RoundedCornerShape(Ridge.radiusPill)
    val clearLabel = stringResource(R.string.ridge_metrics_search_clear)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .height(48.dp)
            .clip(shape)
            .background(SearchFill)
            .border(1.dp, SearchStroke, shape)
            .padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RidgeMetricSvgIcon(ICON_SEARCH, size = 18.dp, color = Ridge.inkMuted, strokeWidth = 2f)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = stringResource(R.string.ridge_metrics_search_placeholder, totalCount),
                    style = RidgeType.body.copy(fontSize = 16.sp, lineHeight = 20.sp),
                    color = Ridge.inkSubtle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = RidgeType.body.copy(fontSize = 16.sp, lineHeight = 20.sp, color = Ridge.ink),
                cursorBrush = SolidColor(Ridge.brand),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clickable(onClick = onClear)
                    .semantics {
                        role = Role.Button
                        contentDescription = clearLabel
                    },
                contentAlignment = Alignment.Center,
            ) {
                RidgeMetricSvgIcon(ICON_CLEAR, size = 16.dp, color = Ridge.inkMuted, strokeWidth = 2.4f)
            }
        }
    }
}

@Composable
private fun RidgeMetricGroupSection(
    group: RidgeMetricGroup,
    subtitle: String,
    rows: List<RidgeMetricEntry>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenMetric: (GuideScore) -> Unit,
) {
    val chevronAngle by animateFloatAsState(if (expanded) 180f else 0f)
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clickable(onClick = onToggle)
                .semantics { role = Role.Button }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            RidgeMetricSvgIcon(group.iconPath, size = 22.dp, color = group.iconColor)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = stringResource(group.titleRes),
                    style = RidgeType.body.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
                    color = Ridge.ink,
                )
                Text(
                    text = subtitle,
                    style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
                    color = Ridge.inkSubtle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            RidgeMetricSvgIcon(
                ICON_CHEVRON_DOWN,
                size = 18.dp,
                color = Ridge.inkSubtle,
                modifier = Modifier.rotate(chevronAngle),
            )
        }
        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(InsetFill)
                    .border(1.dp, InsetStroke, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp),
            ) {
                rows.forEachIndexed { index, metric ->
                    if (index > 0) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(RowDivider))
                    }
                    RidgeMetricRow(metric = metric, onClick = { onOpenMetric(metric.guideScore) })
                }
            }
        }
    }
}

@Composable
private fun RidgeMetricRow(
    metric: RidgeMetricEntry,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 62.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RidgeMetricSvgIcon(metric.iconPath, size = 20.dp, color = metric.iconColor)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = metric.name,
                    style = RidgeType.body.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
                    color = Ridge.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                MetricDataTagPill(tag = metric.tag)
            }
            Text(
                text = metric.summary,
                style = RidgeType.bodySm.copy(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal),
                color = Ridge.inkSubtle,
            )
        }
        RidgeMetricSvgIcon(ICON_CHEVRON_RIGHT, size = 18.dp, color = Ridge.inkSubtle, strokeWidth = 2f)
    }
}
