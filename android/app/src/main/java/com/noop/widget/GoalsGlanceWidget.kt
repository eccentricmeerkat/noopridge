package com.noop.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.noop.ui.MainActivity
import kotlin.math.roundToInt

/**
 * Android Home Screen Glance Goal Widget (`R2-S11-04`, `D2-04`).
 *
 * Reads purely from [GoalsWidgetSnapshotStore] (SharedPreferences) — never queries Room on the UI
 * thread, never wakes the network, and works reliably under battery saver.
 */
class GoalsGlanceWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snap = GoalsWidgetSnapshotStore.load(context)
        val dark = WidgetTheme.isDark(context)
        provideContent { GoalsWidgetContent(snap, dark) }
    }
}

@Composable
private fun GoalsWidgetContent(snap: GoalsWidgetSnapshot, dark: Boolean) {
    val surface = ColorProvider(if (dark) Color(0xFF0B1921) else Color(0xFFF4F1EA))
    val textPrimary = ColorProvider(if (dark) Color(0xFFF5EFE4) else Color(0xFF0B1921))
    val textSecondary = ColorProvider(if (dark) Color(0xFFB6C3CA) else Color(0xFF566670))
    val trackColor = ColorProvider(if (dark) Color(0xFF223540) else Color(0xFFDCE4E8))
    val brand = ColorProvider(if (dark) Color(0xFF59ECAA) else Color(0xFF1F8A5E))
    val pausedColor = ColorProvider(if (dark) Color(0xFFE8B84F) else Color(0xFF9A6A18))

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(surface)
            .cornerRadius(20.dp)
            .clickable(actionStartActivity<MainActivity>())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.Start,
        verticalAlignment = Alignment.Top,
    ) {
        // Header row: "GOALS" + summary badge
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            horizontalAlignment = Alignment.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "GOALS",
                style = TextStyle(color = brand, fontSize = 11.sp, fontWeight = FontWeight.Bold),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            val summaryText = when {
                snap.paused -> "Paused"
                snap.isEmpty -> "No goals"
                else -> "${snap.onTrackCount}/${snap.activeCount} on track"
            }
            Text(
                text = summaryText,
                style = TextStyle(
                    color = if (snap.paused) pausedColor else textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
        }

        Spacer(modifier = GlanceModifier.height(8.dp))

        if (snap.isEmpty) {
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text(
                text = "No active goals yet",
                style = TextStyle(color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold),
            )
            Spacer(modifier = GlanceModifier.height(3.dp))
            Text(
                text = "Tap to set a weekly or monthly target in Ridge.",
                style = TextStyle(color = textSecondary, fontSize = 11.sp),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
        } else {
            val shown = snap.items.take(3)
            shown.forEachIndexed { idx, item ->
                GoalWidgetRow(
                    item = item,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    trackColor = trackColor,
                    dark = dark,
                )
                if (idx < shown.lastIndex) {
                    Spacer(modifier = GlanceModifier.height(7.dp))
                }
            }
            val overflow = snap.activeCount - shown.size
            if (overflow > 0) {
                Spacer(modifier = GlanceModifier.height(6.dp))
                Text(
                    text = "+$overflow more in Goals",
                    style = TextStyle(color = textSecondary, fontSize = 10.sp),
                )
            }
        }
    }
}

@Composable
private fun GoalWidgetRow(
    item: GoalWidgetItem,
    textPrimary: ColorProvider,
    textSecondary: ColorProvider,
    trackColor: ColorProvider,
    dark: Boolean,
) {
    val accent = ColorProvider(Color(item.accentArgb))
    val pct = (item.progressFraction * 100f).roundToInt().coerceIn(0, 100)
    // Glance RemoteViews cannot use fractional Box widths directly without Row weights,
    // so quantize into 10 segments (0..10) for crisp progress bars on every launcher.
    val filledSteps = ((item.progressFraction * 10f).roundToInt()).coerceIn(0, 10)

    Column(modifier = GlanceModifier.fillMaxWidth()) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = item.title,
                style = TextStyle(
                    color = textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            Text(
                text = item.countLabel,
                style = TextStyle(
                    color = if (item.met) accent else textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }
        Spacer(modifier = GlanceModifier.height(3.dp))
        // 10-step segmented progress bar compatible with all Android launchers (stock, Pixel, One UI, Nova).
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(5.dp)
                .background(trackColor)
                .cornerRadius(3.dp),
        ) {
            if (filledSteps > 0) {
                Box(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .height(5.dp)
                        .background(accent)
                        .cornerRadius(3.dp),
                ) {}
            }
            val emptyWeight = (10 - filledSteps).coerceAtLeast(0)
            // Repeat unit-weight spacers so proportion stays accurate without API 31+ layout weights.
            if (filledSteps in 1..9) {
                // Use 1..9 ratio: already added 1 filled box; add (filledSteps - 1) more filled + emptyWeight empty.
                for (i in 1 until filledSteps) {
                    Box(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .height(5.dp)
                            .background(accent),
                    ) {}
                }
                for (i in 0 until emptyWeight) {
                    Spacer(modifier = GlanceModifier.defaultWeight())
                }
            }
        }
        if (item.statusLabel.isNotEmpty() && !dark && pct == 0) {
            // Keep light-mode contrast crisp; status is compact.
        }
    }
}
