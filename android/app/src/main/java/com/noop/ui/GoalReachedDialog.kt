package com.noop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.noop.ui.haptic.Dialog
import androidx.compose.ui.window.DialogProperties
import com.noop.R
import com.noop.analytics.AchievementCatalog
import com.noop.ui.ridge.AchievementBadge
import com.noop.ui.ridge.AchievementBadgeState
import com.noop.ui.ridge.AchievementBadgeTier
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Visual tier for the celebration badge medallion (`GoalReached.dc.html`). */
enum class GoalCelebrationTier(
    val rayColor: Color,
    val ringStart: Color,
    val ringEnd: Color,
    val innerFill: Color,
) {
    BLUE(
        rayColor = RidgeShade.c3F9BFF,
        ringStart = RidgeShade.c7CC4FF,
        ringEnd = RidgeShade.c2B6FD6,
        innerFill = RidgeShade.c102840,
    ),
    BRONZE(
        rayColor = RidgeShade.cD6844A,
        ringStart = RidgeShade.cF0B27A,
        ringEnd = RidgeShade.c9C5425,
        innerFill = RidgeShade.c2C1B12,
    ),
    SILVER(
        rayColor = RidgeShade.cC3CED8,
        ringStart = RidgeShade.cE6EDF3,
        ringEnd = RidgeShade.c8396A6,
        innerFill = RidgeShade.c1C2730,
    ),
    GOLD(
        rayColor = RidgeShade.cF2C14E,
        ringStart = RidgeShade.cFFE08A,
        ringEnd = RidgeShade.cB57C1A,
        innerFill = RidgeShade.c2B2210,
    ),
    PLATINUM(
        rayColor = RidgeShade.c59ECAA,
        ringStart = RidgeShade.cB6FCE0,
        ringEnd = RidgeShade.c2CA878,
        innerFill = RidgeShade.c102A24,
    ),
}

/** Payload rendered by [GoalReachedDialog] and [GoalReachedContent]. */
data class GoalCelebration(
    val eyebrow: String = "GOAL REACHED",
    val title: String,
    val description: String,
    val bigValue: String,
    val unitLabel: String,
    val tier: GoalCelebrationTier = GoalCelebrationTier.PLATINUM,
    val ctaLabel: String = "View achievement",
    val iconKey: String? = null,
    /** RS-13 (#5): catalog badge ID so "View achievement" opens directly to this badge on [AchievementsScreen]. */
    val badgeId: String? = null,
) {
    companion object {
        fun sampleWeeklyStreak(): GoalCelebration = GoalCelebration(
            eyebrow = "GOAL REACHED",
            title = "Two Weeks Strong",
            description = "You hit all your weekly goals two weeks in a row.",
            bigValue = "2",
            unitLabel = "Weeks",
            tier = GoalCelebrationTier.BRONZE,
        )

        /** Build a celebration modal payload for an unlocked [AchievementCatalog.Definition]. */
        fun fromAchievement(def: AchievementCatalog.Definition): GoalCelebration = GoalCelebration(
            eyebrow = "ACHIEVEMENT UNLOCKED",
            title = def.title,
            description = def.description,
            bigValue = def.bigValue,
            unitLabel = def.badgeLabel,
            tier = when (def.tier) {
                AchievementCatalog.Tier.BLUE -> GoalCelebrationTier.BLUE
                AchievementCatalog.Tier.BRONZE -> GoalCelebrationTier.BRONZE
                AchievementCatalog.Tier.SILVER -> GoalCelebrationTier.SILVER
                AchievementCatalog.Tier.GOLD -> GoalCelebrationTier.GOLD
                AchievementCatalog.Tier.PLATINUM -> GoalCelebrationTier.PLATINUM
            },
            ctaLabel = "View achievement",
            iconKey = def.iconKey,
            badgeId = def.id,
        )
    }
}

/**
 * Celebration modal shown when a goal or milestone is reached (`GoalReached.dc.html`, Ridge-S8).
 */
@Composable
fun GoalReachedDialog(
    celebration: GoalCelebration,
    onOpenAchievements: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        GoalReachedContent(
            celebration = celebration,
            onOpenAchievements = onOpenAchievements,
            onDismiss = onDismiss,
        )
    }
}

/**
 * Pure, stateless content of [GoalReachedDialog], exposed `internal` for Roborazzi visual snapshots.
 */
@Composable
internal fun GoalReachedContent(
    celebration: GoalCelebration,
    onOpenAchievements: () -> Unit = {},
    onDismiss: () -> Unit = {},
) {
    val cardShape = RoundedCornerShape(30.dp)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(RidgeShade.c060C10.copy(alpha = 0.30f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(cardShape)
                .background(RidgeShade.c0F1D24)
                .border(1.dp, RidgeShade.c6EE6BE.copy(alpha = 0.45f), cardShape)
                .clickable(enabled = false) {},
        ) {
            // Mountain hero inside the celebration card
            Image(
                painter = painterResource(id = R.drawable.ridge_goals_hero),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.matchParentSize(),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to RidgeShade.c0C1A22.copy(alpha = 0.18f),
                            0.38f to RidgeShade.c0C1A22.copy(alpha = 0.42f),
                            0.68f to RidgeShade.c0C1A22.copy(alpha = 0.92f),
                            1.0f to RidgeShade.c0F1D24,
                        ),
                    ),
            )

            // Close button (top-right)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(14.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(RidgeShade.c0C161C.copy(alpha = 0.58f))
                    .border(1.dp, Ridge.ink.copy(alpha = 0.25f), CircleShape)
                    .semantics { contentDescription = "Close" }
                    .clickable(role = Role.Button, onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(16.dp)) {
                    val s = size.width
                    drawLine(
                        color = Ridge.ink,
                        start = Offset(s * 0.18f, s * 0.18f),
                        end = Offset(s * 0.82f, s * 0.82f),
                        strokeWidth = 2.2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = Ridge.ink,
                        start = Offset(s * 0.82f, s * 0.18f),
                        end = Offset(s * 0.18f, s * 0.82f),
                        strokeWidth = 2.2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 22.dp, end = 22.dp, top = 34.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Radiant medallion (Ridge-S12: backed by parameterised AchievementBadge)
                CelebrationMedallion(
                    bigValue = celebration.bigValue,
                    unitLabel = celebration.unitLabel,
                    tier = celebration.tier,
                    iconKey = celebration.iconKey,
                )

                Spacer(Modifier.height(2.dp))

                // Laurel-flanked eyebrow
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LaurelSprig(flipHorizontal = false)
                    Text(
                        text = celebration.eyebrow.uppercase(),
                        style = RidgeType.eyebrow.copy(
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            letterSpacing = 0.26.em,
                        ),
                        color = RidgeShade.cCFE9B0,
                    )
                    LaurelSprig(flipHorizontal = true)
                }

                // Warm-gold serif headline
                Text(
                    text = celebration.title,
                    style = RidgeType.titleXl.copy(
                        fontSize = 36.sp,
                        lineHeight = 40.sp,
                        brush = Brush.verticalGradient(
                            listOf(RidgeShade.cFFF6E6, RidgeShade.cE3C79A),
                        ),
                    ),
                    textAlign = TextAlign.Center,
                )

                Text(
                    text = celebration.description,
                    style = RidgeType.body,
                    color = Ridge.ink.copy(alpha = 0.86f),
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(8.dp))

                // Primary mint pill CTA
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(RidgeShade.c7FF5C0, RidgeShade.c3FD99A),
                            ),
                        )
                        .clickable(role = Role.Button, onClick = onOpenAchievements),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = celebration.ctaLabel,
                            style = RidgeType.listTitle.copy(
                                fontSize = 17.sp,
                                lineHeight = 22.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = RidgeShade.c08201A,
                        )
                        Canvas(modifier = Modifier.size(18.dp)) {
                            val w = size.width
                            val h = size.height
                            val stroke = 2.2.dp.toPx()
                            val ink = RidgeShade.c08201A
                            drawLine(
                                color = ink,
                                start = Offset(w * 0.15f, h * 0.5f),
                                end = Offset(w * 0.82f, h * 0.5f),
                                strokeWidth = stroke,
                                cap = StrokeCap.Round,
                            )
                            val arrow = Path().apply {
                                moveTo(w * 0.54f, h * 0.22f)
                                lineTo(w * 0.84f, h * 0.5f)
                                lineTo(w * 0.54f, h * 0.78f)
                            }
                            drawPath(
                                path = arrow,
                                color = ink,
                                style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CelebrationMedallion(
    bigValue: String,
    unitLabel: String,
    tier: GoalCelebrationTier,
    iconKey: String? = null,
) {
    val badgeTier = when (tier) {
        GoalCelebrationTier.BLUE -> AchievementBadgeTier.BLUE
        GoalCelebrationTier.BRONZE -> AchievementBadgeTier.BRONZE
        GoalCelebrationTier.SILVER -> AchievementBadgeTier.SILVER
        GoalCelebrationTier.GOLD -> AchievementBadgeTier.GOLD
        GoalCelebrationTier.PLATINUM -> AchievementBadgeTier.PLATINUM
    }
    Box(
        modifier = Modifier.size(216.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Rays + soft radial halo
        // Battery saver and Reduce motion hold the burst still, like every other looping effect.
        val still = rememberPoseStill()
        val burstTurn = if (still) 0f else {
            val turn by rememberInfiniteTransition(label = "burst").animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(tween(durationMillis = 120_000, easing = LinearEasing)),
            )
            turn
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to tier.rayColor.copy(alpha = 0.42f),
                    0.62f to tier.rayColor.copy(alpha = 0.10f),
                    1.0f to Color.Transparent,
                    center = c,
                    radius = maxR,
                ),
                radius = maxR,
                center = c,
            )
            // RS-11d (B7): a soft light burst. Wide tapered wedges that fade out with distance replace the thin lines, drawn
            // faint and turning slowly, so the medallion glows without hard spokes.
            val wedges = 24
            rotate(degrees = burstTurn, pivot = c) {
                for (i in 0 until wedges) {
                    val long = i % 2 == 0
                    // Half the visible length of the first version (the badge covers the inner 0.72 of the radius).
                    val reach = maxR * (if (long) 1.13f else 0.96f)
                    val half = Math.toRadians(if (long) 3.2 else 2.2)
                    val mid = Math.toRadians(i * (360.0 / wedges))
                    val inner = maxR * 0.5f
                    val path = Path().apply {
                        moveTo(c.x + (cos(mid - half) * inner).toFloat(), c.y + (sin(mid - half) * inner).toFloat())
                        lineTo(c.x + (cos(mid - half * 0.35) * reach).toFloat(), c.y + (sin(mid - half * 0.35) * reach).toFloat())
                        lineTo(c.x + (cos(mid + half * 0.35) * reach).toFloat(), c.y + (sin(mid + half * 0.35) * reach).toFloat())
                        lineTo(c.x + (cos(mid + half) * inner).toFloat(), c.y + (sin(mid + half) * inner).toFloat())
                        close()
                    }
                    drawPath(
                        path = path,
                        brush = Brush.radialGradient(
                            0.0f to tier.rayColor.copy(alpha = 0.0f),
                            0.32f to tier.rayColor.copy(alpha = if (long) 0.16f else 0.10f),
                            1.0f to Color.Transparent,
                            center = c,
                            radius = reach,
                        ),
                    )
                }
            }
        }

        // Parameterised hexagonal AchievementBadge (`GoalReached.dc.html:41`)
        AchievementBadge(
            tier = badgeTier,
            state = AchievementBadgeState.UNLOCKED,
            bigValue = bigValue,
            label = unitLabel,
            size = 156.dp,
            iconKey = iconKey,
        )
    }
}

@Composable
private fun LaurelSprig(flipHorizontal: Boolean) {
    Canvas(modifier = Modifier.size(width = 16.dp, height = 22.dp)) {
        val w = size.width
        val h = size.height
        fun fx(x: Float) = if (flipHorizontal) w - x else x
        val color = RidgeShade.cB7E86A
        val stroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
        val stem = Path().apply {
            moveTo(fx(w * 0.78f), h * 0.92f)
            quadraticBezierTo(fx(w * 0.22f), h * 0.68f, fx(w * 0.34f), h * 0.12f)
        }
        drawPath(stem, color = color, style = stroke)
        drawLine(color, Offset(fx(w * 0.50f), h * 0.72f), Offset(fx(w * 0.20f), h * 0.76f), stroke.width, StrokeCap.Round)
        drawLine(color, Offset(fx(w * 0.40f), h * 0.54f), Offset(fx(w * 0.12f), h * 0.54f), stroke.width, StrokeCap.Round)
        drawLine(color, Offset(fx(w * 0.36f), h * 0.34f), Offset(fx(w * 0.12f), h * 0.28f), stroke.width, StrokeCap.Round)
    }
}
