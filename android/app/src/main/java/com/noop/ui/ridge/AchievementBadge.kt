package com.noop.ui.ridge

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.noop.R
import com.noop.analytics.AchievementCatalog
import com.noop.ui.Ridge
import com.noop.ui.RidgeShade
import com.noop.ui.RidgeType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The 5 verified Ridge 2.0 badge tiers (D2-12, `Achievements.dc.html:4-6`).
 *
 * Frame art references `R.drawable.badge_frame_<tier>` and `badge_frame_<tier>_glyph`
 * (`design/badge-frames/`, 1024×1126 PNGs). Replacing those drawables with final vector/SVG art
 * requires zero screen-logic changes.
 */
enum class AchievementBadgeTier(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val accent: Color,
    val glyphTint: Color,
    @DrawableRes val frameRes: Int,
    @DrawableRes val frameGlyphRes: Int,
) {
    BLUE(
        id = "blue",
        displayName = "Blue",
        subtitle = "Starter",
        accent = RidgeShade.c3F9BFF,
        glyphTint = RidgeShade.c8CCBFF,
        frameRes = R.drawable.badge_frame_blue,
        frameGlyphRes = R.drawable.badge_frame_blue_glyph,
    ),
    BRONZE(
        id = "bronze",
        displayName = "Bronze",
        subtitle = "Momentum",
        accent = RidgeShade.cC97B45,
        glyphTint = RidgeShade.cF0B07A,
        frameRes = R.drawable.badge_frame_bronze,
        frameGlyphRes = R.drawable.badge_frame_bronze_glyph,
    ),
    SILVER(
        id = "silver",
        displayName = "Silver",
        subtitle = "Consistent",
        accent = RidgeShade.cC3CED8,
        glyphTint = RidgeShade.cF3F7FB,
        frameRes = R.drawable.badge_frame_silver,
        frameGlyphRes = R.drawable.badge_frame_silver_glyph,
    ),
    GOLD(
        id = "gold",
        displayName = "Gold",
        subtitle = "Strong habit",
        accent = RidgeShade.cF2C14E,
        glyphTint = RidgeShade.cF6CF5C,
        frameRes = R.drawable.badge_frame_gold,
        frameGlyphRes = R.drawable.badge_frame_gold_glyph,
    ),
    PLATINUM(
        id = "platinum",
        displayName = "Platinum",
        subtitle = "Elite",
        accent = RidgeShade.cC8B8FF,
        glyphTint = RidgeShade.cEFE9FF,
        frameRes = R.drawable.badge_frame_platinum,
        frameGlyphRes = R.drawable.badge_frame_platinum_glyph,
    );

    companion object {
        fun fromCatalog(tier: AchievementCatalog.Tier): AchievementBadgeTier = when (tier) {
            AchievementCatalog.Tier.BLUE -> BLUE
            AchievementCatalog.Tier.BRONZE -> BRONZE
            AchievementCatalog.Tier.SILVER -> SILVER
            AchievementCatalog.Tier.GOLD -> GOLD
            AchievementCatalog.Tier.PLATINUM -> PLATINUM
        }

        fun fromId(raw: String?): AchievementBadgeTier =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: BLUE
    }
}

/**
 * Only the gradient hexagon ring of the tier's badge frame (`badge_ring_<tier>.webp`, cut from `badge_frame_<tier>.png`
 * without its glow or picture, the bevel widened to about 2.6 dp at the default size), for places too small for [AchievementBadge] to be read (Today's achievement widgets).
 */
@Composable
fun AchievementTierHexagon(tier: AchievementBadgeTier, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    val ring = when (tier) {
        AchievementBadgeTier.BLUE -> R.drawable.badge_ring_blue
        AchievementBadgeTier.BRONZE -> R.drawable.badge_ring_bronze
        AchievementBadgeTier.SILVER -> R.drawable.badge_ring_silver
        AchievementBadgeTier.GOLD -> R.drawable.badge_ring_gold
        AchievementBadgeTier.PLATINUM -> R.drawable.badge_ring_platinum
    }
    Image(painterResource(ring), contentDescription = null, modifier = modifier.size(width = size, height = size * 1.24f))
}

/** Visual unlock state for [AchievementBadge]. */
enum class AchievementBadgeState {
    LOCKED,
    IN_PROGRESS,
    UNLOCKED,
}

/**
 * Parameterised hexagonal Ridge 2.0 achievement badge (`Badge.dc.html`, D2-12).
 *
 * Uses the staged `badge_frame_<tier>[_glyph].png` drawables (1024×1126, aspect ratio ~1:1.10)
 * as the layered frame and composites the glyph, Playfair Display numeral ([bigValue]), uppercase
 * Inter caption ([label]), and optional progress indicator on top.
 *
 * Swapping final designer SVGs or vector drawables only changes [AchievementBadgeTier]'s drawable
 * resources and [AchievementBadgeGlyph] — no screen logic needs to change.
 */
@Composable
fun AchievementBadge(
    tier: AchievementBadgeTier,
    state: AchievementBadgeState,
    bigValue: String,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 84.dp,
    iconKey: String? = null,
    progress: Float = if (state == AchievementBadgeState.UNLOCKED) 1f else 0f,
    showProgressBar: Boolean = false,
    contentDescription: String? = null,
    glyph: (@Composable BoxScope.(tint: Color) -> Unit)? = null,
) {
    val hasGlyph = glyph != null || (!iconKey.isNullOrBlank() && iconKey != "none")
    val heightDp = size * 1.12f
    val isLocked = state != AchievementBadgeState.UNLOCKED
    val clampedProgress = progress.coerceIn(0f, 1f)

    // Locked / in-progress desaturation + dim matching Badge.dc.html (`grayscale(1) brightness(0.55); opacity: 0.7`)
    val lockedColorFilter = remember {
        val sat = ColorMatrix().apply { setToSaturation(0f) }
        val dim = ColorMatrix(
            floatArrayOf(
                0.55f, 0f, 0f, 0f, 0f,
                0f, 0.55f, 0f, 0f, 0f,
                0f, 0f, 0.55f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        sat.timesAssign(dim)
        ColorFilter.colorMatrix(sat)
    }

    val frameRes = if (hasGlyph) tier.frameGlyphRes else tier.frameRes
    val bigScale = when {
        bigValue.length > 4 -> 0.66f
        bigValue.length > 3 -> 0.74f
        else -> 1f
    }
    val numFontSp = (size.value * (if (hasGlyph) 0.20f else 0.29f) * bigScale).coerceAtLeast(10f)
    val lblFontSp = (size.value * 0.068f).coerceAtLeast(6.5f)
    val glyphSizeDp = (size * 0.14f).coerceAtLeast(9.dp)
    val glyphColor = if (isLocked) RidgeShade.cD5DDE3 else tier.glyphTint
    // Gold and platinum frames have laurels beside the number (Tools/compose_badge_frames.py SPRIG_INNER_X); a long
    // number shrinks to fit between them, and any number shrinks rather than reach the rim.
    val numberRoom = when {
        tier == AchievementBadgeTier.GOLD || tier == AchievementBadgeTier.PLATINUM -> if (hasGlyph) 0.29f else 0.31f
        else -> 0.70f
    }
    val numberStyle = TextStyle(
        fontFamily = RidgeType.display,
        fontWeight = FontWeight.Bold,
        fontSize = numFontSp.sp,
        fontFeatureSettings = "lnum",
    )
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val numberWidth = remember(bigValue, numFontSp, density) { measurer.measure(bigValue, numberStyle, softWrap = false, maxLines = 1).size.width }
    val roomPx = with(density) { (size * numberRoom).toPx() }
    val fittedSp = if (numberWidth > roomPx) numFontSp * roomPx / numberWidth else numFontSp
    // The caption sits where the hexagon starts to narrow: a long one shrinks (to 70%) before it is cut short.
    val caption = label.uppercase()
    val captionStyle = TextStyle(fontFamily = RidgeType.sans, fontWeight = FontWeight.SemiBold, fontSize = lblFontSp.sp, letterSpacing = 0.14.em)
    val captionWidth = remember(caption, lblFontSp, density) { measurer.measure(caption, captionStyle, softWrap = false, maxLines = 1).size.width }
    val captionRoomPx = with(density) { (size * if (hasGlyph) 0.54f else 0.58f).toPx() }
    val captionSp = if (captionWidth > captionRoomPx) lblFontSp * maxOf(0.7f, captionRoomPx / captionWidth) else lblFontSp
    // The icon, number and caption sit in the band the board gives them (an icon badge's band is narrower: the window
    // tapers above and below it). A small badge's minimum text sizes need more height than that, so the band grows
    // evenly toward the rim, never past the 15%..80% the hexagon's sides allow.
    val glyphGap = heightDp * 0.015f
    val captionGap = heightDp * 0.025f
    val numberLine = numberStyle.copy(
        fontSize = fittedSp.sp,
        lineHeight = (numFontSp * 1.02f).sp,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )
    val captionLine = captionStyle.copy(
        fontSize = captionSp.sp,
        lineHeight = (lblFontSp * 1.18f).sp,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )
    val textPx = remember(bigValue, caption, numberLine, captionLine, density) {
        measurer.measure(bigValue, numberLine, maxLines = 1).size.height +
            measurer.measure(caption, captionLine, maxLines = 1).size.height
    }
    val contentDp = with(density) { textPx.toDp() } + captionGap + (if (hasGlyph) glyphSizeDp + glyphGap else 0.dp)
    val bandTop = if (hasGlyph) 0.21f else 0.18f
    val bandBottom = if (hasGlyph) 0.31f else 0.20f
    val spare = (heightDp * (1f - bandTop - bandBottom) - contentDp).coerceAtMost(0.dp)
    val padTop = (heightDp * bandTop + spare / 2).coerceAtLeast(heightDp * 0.15f)
    val padBottom = (heightDp * bandBottom + spare / 2).coerceAtLeast(heightDp * 0.20f)

    Column(
        modifier = modifier
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(width = size, height = heightDp)
                .alpha(if (isLocked) 0.72f else 1f),
        ) {
            Image(
                painter = painterResource(id = frameRes),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                colorFilter = if (isLocked) lockedColorFilter else null,
                modifier = Modifier.fillMaxSize(),
            )

            // Optically center the glyph + numeral + caption in the band worked out above, so text never sinks
            // toward the bottom point.
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = size * 0.13f,
                        end = size * 0.13f,
                        top = padTop,
                        bottom = padBottom,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (hasGlyph) {
                    Box(
                        modifier = Modifier
                            .padding(bottom = glyphGap)
                            .size(glyphSizeDp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (glyph != null) {
                            glyph(glyphColor)
                        } else if (!iconKey.isNullOrBlank()) {
                            AchievementBadgeGlyph(
                                iconKey = iconKey,
                                tint = glyphColor,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }

                Text(
                    text = bigValue,
                    style = TextStyle(
                        fontFamily = RidgeType.display,
                        fontWeight = FontWeight.Bold,
                        fontSize = fittedSp.sp,
                        lineHeight = (numFontSp * 1.02f).sp,
                        fontFeatureSettings = "lnum",
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.62f),
                            offset = Offset(0f, 3f),
                            blurRadius = 10f,
                        ),
                    ),
                    color = RidgeShade.cFBF3E4,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = caption,
                    style = TextStyle(
                        fontFamily = RidgeType.sans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = captionSp.sp,
                        lineHeight = (lblFontSp * 1.18f).sp,
                        letterSpacing = 0.14.em,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.72f),
                            offset = Offset(0f, 2f),
                            blurRadius = 8f,
                        ),
                    ),
                    color = Ridge.ink,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = captionGap, start = size * 0.03f, end = size * 0.03f),
                )
            }
        }

        if (showProgressBar && state == AchievementBadgeState.IN_PROGRESS) {
            Box(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .size(width = size * 0.72f, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(RidgeShade.cBEDCEB.copy(alpha = 0.14f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(clampedProgress.coerceAtLeast(0.06f))
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(tier.accent),
                )
            }
        }
    }
}

/**
 * Clean vector placeholder glyph renderer for [AchievementBadge] and `AchievementsScreen` category
 * chips. Kept isolated so swapping to final designer vector drawables touches only this function.
 */
@Composable
fun AchievementBadgeGlyph(
    iconKey: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeW = (size.minDimension * 0.095f).coerceAtLeast(1.4f)
        val stroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (iconKey.lowercase()) {
            "steps" -> drawStepsGlyph(w, h, tint)
            "run" -> drawRunGlyph(w, h, tint, stroke)
            "moon" -> drawMoonGlyph(w, h, tint, stroke)
            "bolt" -> drawBoltGlyph(w, h, tint)
            "battery" -> drawBatteryGlyph(w, h, tint, stroke)
            "calendar" -> drawCalendarGlyph(w, h, tint, stroke)
            "lotus" -> drawLotusGlyph(w, h, tint, stroke)
            "wind" -> drawWindGlyph(w, h, tint, stroke)
            "flag" -> drawFlagGlyph(w, h, tint, stroke)
            "peak" -> drawPeakGlyph(w, h, tint, stroke)
            "timer" -> drawTimerGlyph(w, h, tint, stroke)
            "sun" -> drawSunGlyph(w, h, tint, stroke)
            "heart" -> drawHeartGlyph(w, h, tint)
            "arrow" -> drawArrowUpGlyph(w, h, tint, stroke)
            "dumbbell" -> drawDumbbellGlyph(w, h, tint, stroke)
            "trophy" -> drawTrophyGlyph(w, h, tint, stroke)
            "wave" -> drawWaveGlyph(w, h, tint, stroke)
            "bike" -> drawBikeGlyph(w, h, tint, stroke)
            "book" -> drawBookGlyph(w, h, tint, stroke)
            "chat" -> drawChatGlyph(w, h, tint, stroke)
            "check" -> drawCheckGlyph(w, h, tint, stroke)
            "cloud" -> drawCloudGlyph(w, h, tint, stroke)
            "cup" -> drawCupGlyph(w, h, tint, stroke)
            "drop" -> drawDropGlyph(w, h, tint)
            "flame" -> drawFlameGlyph(w, h, tint)
            "flask" -> drawFlaskGlyph(w, h, tint, stroke)
            "fork" -> drawForkGlyph(w, h, tint, stroke)
            "leaf" -> drawLeafGlyph(w, h, tint, stroke)
            "people" -> drawPeopleGlyph(w, h, tint, stroke)
            "pill" -> drawPillGlyph(w, h, tint, stroke)
            "spark" -> drawSparkGlyph(w, h, tint)
            "swim" -> drawSwimGlyph(w, h, tint, stroke)
            "sync" -> drawSyncGlyph(w, h, tint, stroke)
            "watch" -> drawWatchGlyph(w, h, tint, stroke)
            else -> drawStarGlyph(w, h, tint)
        }
    }
}

private fun DrawScope.drawStepsGlyph(w: Float, h: Float, tint: Color) {
    drawOval(tint, topLeft = Offset(w * 0.20f, h * 0.14f), size = Size(w * 0.24f, h * 0.36f))
    drawCircle(tint, radius = w * 0.085f, center = Offset(w * 0.32f, h * 0.61f))
    drawOval(tint, topLeft = Offset(w * 0.56f, h * 0.36f), size = Size(w * 0.24f, h * 0.36f))
    drawCircle(tint, radius = w * 0.085f, center = Offset(w * 0.68f, h * 0.83f))
}

private fun DrawScope.drawRunGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    drawCircle(tint, radius = w * 0.10f, center = Offset(w * 0.64f, h * 0.18f))
    val p = Path().apply {
        moveTo(w * 0.55f, h * 0.35f)
        lineTo(w * 0.45f, h * 0.62f)
        lineTo(w * 0.62f, h * 0.74f)
        lineTo(w * 0.66f, h * 0.90f)
        moveTo(w * 0.45f, h * 0.62f)
        lineTo(w * 0.30f, h * 0.74f)
        lineTo(w * 0.18f, h * 0.77f)
        moveTo(w * 0.55f, h * 0.38f)
        lineTo(w * 0.75f, h * 0.48f)
        lineTo(w * 0.86f, h * 0.44f)
        moveTo(w * 0.55f, h * 0.38f)
        lineTo(w * 0.38f, h * 0.44f)
        lineTo(w * 0.28f, h * 0.56f)
    }
    drawPath(p, tint, style = stroke)
}

private fun DrawScope.drawMoonGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    val p = Path().apply {
        moveTo(w * 0.76f, h * 0.62f)
        cubicTo(w * 0.52f, h * 0.66f, w * 0.34f, h * 0.48f, w * 0.38f, h * 0.24f)
        cubicTo(w * 0.20f, h * 0.32f, w * 0.18f, h * 0.60f, w * 0.36f, h * 0.76f)
        cubicTo(w * 0.52f, h * 0.88f, w * 0.74f, h * 0.78f, w * 0.76f, h * 0.62f)
        close()
    }
    drawPath(p, tint.copy(alpha = 0.88f))
    drawPath(p, tint, style = stroke)
}

private fun DrawScope.drawBoltGlyph(w: Float, h: Float, tint: Color) {
    val p = Path().apply {
        moveTo(w * 0.56f, h * 0.10f)
        lineTo(w * 0.22f, h * 0.56f)
        lineTo(w * 0.48f, h * 0.56f)
        lineTo(w * 0.42f, h * 0.90f)
        lineTo(w * 0.78f, h * 0.44f)
        lineTo(w * 0.52f, h * 0.44f)
        close()
    }
    drawPath(p, tint)
}

private fun DrawScope.drawBatteryGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    drawRoundRect(
        color = tint,
        topLeft = Offset(w * 0.12f, h * 0.30f),
        size = Size(w * 0.64f, h * 0.40f),
        cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
        style = stroke,
    )
    drawLine(tint, Offset(w * 0.84f, h * 0.42f), Offset(w * 0.84f, h * 0.58f), stroke.width * 1.3f, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.30f, h * 0.43f), Offset(w * 0.30f, h * 0.57f), stroke.width, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.46f, h * 0.43f), Offset(w * 0.46f, h * 0.57f), stroke.width, StrokeCap.Round)
}

private fun DrawScope.drawCalendarGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    drawRoundRect(
        color = tint,
        topLeft = Offset(w * 0.16f, h * 0.24f),
        size = Size(w * 0.68f, h * 0.60f),
        cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
        style = stroke,
    )
    drawLine(tint, Offset(w * 0.16f, h * 0.42f), Offset(w * 0.84f, h * 0.42f), stroke.width, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.34f, h * 0.14f), Offset(w * 0.34f, h * 0.30f), stroke.width, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.66f, h * 0.14f), Offset(w * 0.66f, h * 0.30f), stroke.width, StrokeCap.Round)
}

private fun DrawScope.drawLotusGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    val center = Path().apply {
        moveTo(w * 0.50f, h * 0.16f)
        quadraticBezierTo(w * 0.66f, h * 0.42f, w * 0.50f, h * 0.70f)
        quadraticBezierTo(w * 0.34f, h * 0.42f, w * 0.50f, h * 0.16f)
    }
    val left = Path().apply {
        moveTo(w * 0.46f, h * 0.68f)
        quadraticBezierTo(w * 0.18f, h * 0.64f, w * 0.14f, h * 0.44f)
        quadraticBezierTo(w * 0.32f, h * 0.44f, w * 0.42f, h * 0.58f)
    }
    val right = Path().apply {
        moveTo(w * 0.54f, h * 0.68f)
        quadraticBezierTo(w * 0.82f, h * 0.64f, w * 0.86f, h * 0.44f)
        quadraticBezierTo(w * 0.68f, h * 0.44f, w * 0.58f, h * 0.58f)
    }
    drawPath(center, tint, style = stroke)
    drawPath(left, tint, style = stroke)
    drawPath(right, tint, style = stroke)
    drawLine(tint, Offset(w * 0.24f, h * 0.82f), Offset(w * 0.76f, h * 0.82f), stroke.width, StrokeCap.Round)
}

private fun DrawScope.drawWindGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    // Three gusts, the outer two ending in curls, so it never reads as a menu icon.
    val p = Path().apply {
        moveTo(w * 0.10f, h * 0.36f)
        lineTo(w * 0.60f, h * 0.36f)
        cubicTo(w * 0.80f, h * 0.36f, w * 0.80f, h * 0.10f, w * 0.62f, h * 0.10f)
        cubicTo(w * 0.53f, h * 0.10f, w * 0.49f, h * 0.18f, w * 0.52f, h * 0.24f)
        moveTo(w * 0.10f, h * 0.54f)
        lineTo(w * 0.86f, h * 0.54f)
        moveTo(w * 0.10f, h * 0.72f)
        lineTo(w * 0.52f, h * 0.72f)
        cubicTo(w * 0.72f, h * 0.72f, w * 0.72f, h * 0.96f, w * 0.55f, h * 0.96f)
        cubicTo(w * 0.47f, h * 0.96f, w * 0.43f, h * 0.90f, w * 0.45f, h * 0.84f)
    }
    drawPath(p, tint, style = stroke)
}

private fun DrawScope.drawFlagGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    drawLine(tint, Offset(w * 0.26f, h * 0.16f), Offset(w * 0.26f, h * 0.86f), stroke.width, StrokeCap.Round)
    val p = Path().apply {
        moveTo(w * 0.26f, h * 0.18f)
        lineTo(w * 0.76f, h * 0.18f)
        lineTo(w * 0.64f, h * 0.36f)
        lineTo(w * 0.76f, h * 0.54f)
        lineTo(w * 0.26f, h * 0.54f)
    }
    drawPath(p, tint, style = stroke)
}

private fun DrawScope.drawPeakGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    val p = Path().apply {
        moveTo(w * 0.10f, h * 0.82f)
        lineTo(w * 0.38f, h * 0.30f)
        lineTo(w * 0.54f, h * 0.58f)
        lineTo(w * 0.66f, h * 0.42f)
        lineTo(w * 0.90f, h * 0.82f)
        close()
    }
    drawPath(p, tint.copy(alpha = 0.25f))
    drawPath(p, tint, style = stroke)
}

private fun DrawScope.drawTimerGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    drawCircle(tint, radius = w * 0.34f, center = Offset(w * 0.50f, h * 0.56f), style = stroke)
    drawLine(tint, Offset(w * 0.38f, h * 0.14f), Offset(w * 0.62f, h * 0.14f), stroke.width, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.50f, h * 0.56f), Offset(w * 0.50f, h * 0.38f), stroke.width, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.50f, h * 0.56f), Offset(w * 0.64f, h * 0.62f), stroke.width, StrokeCap.Round)
}

private fun DrawScope.drawSunGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    val c = Offset(w * 0.50f, h * 0.50f)
    drawCircle(tint, radius = w * 0.18f, center = c, style = stroke)
    for (i in 0 until 8) {
        val a = i * (PI / 4.0)
        val r0 = w * 0.29f
        val r1 = w * 0.40f
        drawLine(
            tint,
            Offset(c.x + (cos(a) * r0).toFloat(), c.y + (sin(a) * r0).toFloat()),
            Offset(c.x + (cos(a) * r1).toFloat(), c.y + (sin(a) * r1).toFloat()),
            stroke.width,
            StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawHeartGlyph(w: Float, h: Float, tint: Color) {
    val p = Path().apply {
        moveTo(w * 0.50f, h * 0.84f)
        cubicTo(w * 0.14f, h * 0.58f, w * 0.16f, h * 0.22f, w * 0.36f, h * 0.22f)
        cubicTo(w * 0.45f, h * 0.22f, w * 0.50f, h * 0.30f, w * 0.50f, h * 0.34f)
        cubicTo(w * 0.50f, h * 0.30f, w * 0.55f, h * 0.22f, w * 0.64f, h * 0.22f)
        cubicTo(w * 0.84f, h * 0.22f, w * 0.86f, h * 0.58f, w * 0.50f, h * 0.84f)
        close()
    }
    drawPath(p, tint)
}

private fun DrawScope.drawArrowUpGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    drawLine(tint, Offset(w * 0.50f, h * 0.82f), Offset(w * 0.50f, h * 0.20f), stroke.width, StrokeCap.Round)
    val p = Path().apply {
        moveTo(w * 0.24f, h * 0.46f)
        lineTo(w * 0.50f, h * 0.20f)
        lineTo(w * 0.76f, h * 0.46f)
    }
    drawPath(p, tint, style = stroke)
}

private fun DrawScope.drawDumbbellGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    drawLine(tint, Offset(w * 0.26f, h * 0.50f), Offset(w * 0.74f, h * 0.50f), stroke.width, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.26f, h * 0.30f), Offset(w * 0.26f, h * 0.70f), stroke.width, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.74f, h * 0.30f), Offset(w * 0.74f, h * 0.70f), stroke.width, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.14f, h * 0.38f), Offset(w * 0.14f, h * 0.62f), stroke.width, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.86f, h * 0.38f), Offset(w * 0.86f, h * 0.62f), stroke.width, StrokeCap.Round)
}

private fun DrawScope.drawTrophyGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    val cup = Path().apply {
        moveTo(w * 0.30f, h * 0.18f)
        lineTo(w * 0.70f, h * 0.18f)
        lineTo(w * 0.66f, h * 0.46f)
        quadraticBezierTo(w * 0.50f, h * 0.62f, w * 0.34f, h * 0.46f)
        close()
    }
    drawPath(cup, tint, style = stroke)
    drawLine(tint, Offset(w * 0.50f, h * 0.56f), Offset(w * 0.50f, h * 0.76f), stroke.width, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.34f, h * 0.82f), Offset(w * 0.66f, h * 0.82f), stroke.width, StrokeCap.Round)
}

private fun DrawScope.drawWaveGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    val p = Path().apply {
        moveTo(w * 0.12f, h * 0.54f)
        lineTo(w * 0.28f, h * 0.54f)
        lineTo(w * 0.40f, h * 0.26f)
        lineTo(w * 0.56f, h * 0.74f)
        lineTo(w * 0.68f, h * 0.42f)
        lineTo(w * 0.88f, h * 0.54f)
    }
    drawPath(p, tint, style = stroke)
}

private fun DrawScope.drawStarGlyph(w: Float, h: Float, tint: Color) {
    val p = Path()
    val cx = w * 0.50f
    val cy = h * 0.50f
    val rOuter = w * 0.38f
    val rInner = w * 0.16f
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) rOuter else rInner
        val angle = (-90.0 + i * 36.0) * (PI / 180.0)
        val x = cx + (cos(angle) * r).toFloat()
        val y = cy + (sin(angle) * r).toFloat()
        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    p.close()
    drawPath(p, tint)
}

private fun DrawScope.drawBikeGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    drawCircle(tint, radius = w * 0.15f, center = Offset(w * 0.24f, h * 0.72f), style = stroke)
    drawCircle(tint, radius = w * 0.15f, center = Offset(w * 0.76f, h * 0.72f), style = stroke)
    val frame = Path().apply {
        moveTo(w * 0.24f, h * 0.72f)
        lineTo(w * 0.44f, h * 0.40f)
        lineTo(w * 0.66f, h * 0.40f)
        lineTo(w * 0.76f, h * 0.72f)
        moveTo(w * 0.44f, h * 0.40f)
        lineTo(w * 0.36f, h * 0.26f)
        lineTo(w * 0.26f, h * 0.26f)
        moveTo(w * 0.50f, h * 0.62f)
        lineTo(w * 0.66f, h * 0.40f)
    }
    drawPath(frame, tint, style = stroke)
}

private fun DrawScope.drawBookGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    drawRoundRect(
        color = tint,
        topLeft = Offset(w * 0.22f, h * 0.16f),
        size = Size(w * 0.56f, h * 0.68f),
        cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
        style = stroke,
    )
    drawLine(tint, Offset(w * 0.22f, h * 0.68f), Offset(w * 0.78f, h * 0.68f), stroke.width, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.36f, h * 0.34f), Offset(w * 0.64f, h * 0.34f), stroke.width, StrokeCap.Round)
}

private fun DrawScope.drawChatGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    val p = Path().apply {
        moveTo(w * 0.18f, h * 0.22f)
        lineTo(w * 0.82f, h * 0.22f)
        lineTo(w * 0.82f, h * 0.66f)
        lineTo(w * 0.48f, h * 0.66f)
        lineTo(w * 0.28f, h * 0.82f)
        lineTo(w * 0.28f, h * 0.66f)
        lineTo(w * 0.18f, h * 0.66f)
        close()
    }
    drawPath(p, tint, style = stroke)
}

private fun DrawScope.drawCheckGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    val p = Path().apply {
        moveTo(w * 0.20f, h * 0.52f)
        lineTo(w * 0.42f, h * 0.74f)
        lineTo(w * 0.82f, h * 0.28f)
    }
    drawPath(p, tint, style = stroke)
}

private fun DrawScope.drawCloudGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    val p = Path().apply {
        moveTo(w * 0.28f, h * 0.74f)
        cubicTo(w * 0.12f, h * 0.74f, w * 0.12f, h * 0.48f, w * 0.28f, h * 0.46f)
        cubicTo(w * 0.32f, h * 0.24f, w * 0.64f, h * 0.22f, w * 0.70f, h * 0.44f)
        cubicTo(w * 0.86f, h * 0.46f, w * 0.86f, h * 0.74f, w * 0.70f, h * 0.74f)
        close()
    }
    drawPath(p, tint, style = stroke)
}

private fun DrawScope.drawCupGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    drawRoundRect(
        color = tint,
        topLeft = Offset(w * 0.20f, h * 0.34f),
        size = Size(w * 0.48f, h * 0.46f),
        cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
        style = stroke,
    )
    drawArc(
        color = tint,
        startAngle = -90f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(w * 0.58f, h * 0.42f),
        size = Size(w * 0.22f, h * 0.22f),
        style = stroke,
    )
    drawLine(tint, Offset(w * 0.36f, h * 0.16f), Offset(w * 0.36f, h * 0.26f), stroke.width, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.52f, h * 0.16f), Offset(w * 0.52f, h * 0.26f), stroke.width, StrokeCap.Round)
}

private fun DrawScope.drawDropGlyph(w: Float, h: Float, tint: Color) {
    val p = Path().apply {
        moveTo(w * 0.50f, h * 0.12f)
        cubicTo(w * 0.76f, h * 0.42f, w * 0.80f, h * 0.68f, w * 0.50f, h * 0.86f)
        cubicTo(w * 0.20f, h * 0.68f, w * 0.24f, h * 0.42f, w * 0.50f, h * 0.12f)
        close()
    }
    drawPath(p, tint)
}

private fun DrawScope.drawFlameGlyph(w: Float, h: Float, tint: Color) {
    val p = Path().apply {
        moveTo(w * 0.52f, h * 0.12f)
        cubicTo(w * 0.76f, h * 0.34f, w * 0.80f, h * 0.66f, w * 0.50f, h * 0.88f)
        cubicTo(w * 0.22f, h * 0.68f, w * 0.24f, h * 0.44f, w * 0.40f, h * 0.32f)
        cubicTo(w * 0.40f, h * 0.44f, w * 0.46f, h * 0.48f, w * 0.52f, h * 0.12f)
        close()
    }
    drawPath(p, tint)
}

private fun DrawScope.drawFlaskGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    drawLine(tint, Offset(w * 0.38f, h * 0.14f), Offset(w * 0.62f, h * 0.14f), stroke.width, StrokeCap.Round)
    val p = Path().apply {
        moveTo(w * 0.42f, h * 0.14f)
        lineTo(w * 0.42f, h * 0.40f)
        lineTo(w * 0.22f, h * 0.80f)
        lineTo(w * 0.78f, h * 0.80f)
        lineTo(w * 0.58f, h * 0.40f)
        lineTo(w * 0.58f, h * 0.14f)
    }
    drawPath(p, tint, style = stroke)
    drawLine(tint, Offset(w * 0.32f, h * 0.64f), Offset(w * 0.68f, h * 0.64f), stroke.width, StrokeCap.Round)
}

private fun DrawScope.drawForkGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    drawLine(tint, Offset(w * 0.32f, h * 0.14f), Offset(w * 0.32f, h * 0.86f), stroke.width, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.22f, h * 0.14f), Offset(w * 0.22f, h * 0.42f), stroke.width, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.42f, h * 0.14f), Offset(w * 0.42f, h * 0.42f), stroke.width, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.22f, h * 0.42f), Offset(w * 0.42f, h * 0.42f), stroke.width, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.70f, h * 0.14f), Offset(w * 0.70f, h * 0.86f), stroke.width, StrokeCap.Round)
    val blade = Path().apply {
        moveTo(w * 0.70f, h * 0.14f)
        quadraticBezierTo(w * 0.54f, h * 0.26f, w * 0.56f, h * 0.48f)
        lineTo(w * 0.70f, h * 0.48f)
    }
    drawPath(blade, tint, style = stroke)
}

private fun DrawScope.drawLeafGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    val p = Path().apply {
        moveTo(w * 0.22f, h * 0.80f)
        cubicTo(w * 0.22f, h * 0.42f, w * 0.44f, h * 0.20f, w * 0.80f, h * 0.20f)
        cubicTo(w * 0.80f, h * 0.56f, w * 0.58f, h * 0.80f, w * 0.22f, h * 0.80f)
        close()
    }
    drawPath(p, tint, style = stroke)
    drawLine(tint, Offset(w * 0.22f, h * 0.80f), Offset(w * 0.56f, h * 0.46f), stroke.width, StrokeCap.Round)
}

private fun DrawScope.drawPeopleGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    drawCircle(tint, radius = w * 0.12f, center = Offset(w * 0.38f, h * 0.38f), style = stroke)
    drawCircle(tint, radius = w * 0.10f, center = Offset(w * 0.68f, h * 0.42f), style = stroke)
    val p1 = Path().apply {
        moveTo(w * 0.16f, h * 0.78f)
        quadraticBezierTo(w * 0.38f, h * 0.56f, w * 0.60f, h * 0.78f)
    }
    val p2 = Path().apply {
        moveTo(w * 0.62f, h * 0.64f)
        quadraticBezierTo(w * 0.76f, h * 0.64f, w * 0.84f, h * 0.78f)
    }
    drawPath(p1, tint, style = stroke)
    drawPath(p2, tint, style = stroke)
}

private fun DrawScope.drawPillGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    val p = Path().apply {
        moveTo(w * 0.24f, h * 0.62f)
        lineTo(w * 0.62f, h * 0.24f)
        cubicTo(w * 0.72f, h * 0.14f, w * 0.86f, h * 0.28f, w * 0.76f, h * 0.38f)
        lineTo(w * 0.38f, h * 0.76f)
        cubicTo(w * 0.28f, h * 0.86f, w * 0.14f, h * 0.72f, w * 0.24f, h * 0.62f)
        close()
    }
    drawPath(p, tint, style = stroke)
    drawLine(tint, Offset(w * 0.40f, h * 0.42f), Offset(w * 0.58f, h * 0.60f), stroke.width, StrokeCap.Round)
}

private fun DrawScope.drawSparkGlyph(w: Float, h: Float, tint: Color) {
    val p = Path().apply {
        moveTo(w * 0.50f, h * 0.12f)
        quadraticBezierTo(w * 0.54f, h * 0.46f, w * 0.88f, h * 0.50f)
        quadraticBezierTo(w * 0.54f, h * 0.54f, w * 0.50f, h * 0.88f)
        quadraticBezierTo(w * 0.46f, h * 0.54f, w * 0.12f, h * 0.50f)
        quadraticBezierTo(w * 0.46f, h * 0.46f, w * 0.50f, h * 0.12f)
        close()
    }
    drawPath(p, tint)
}

private fun DrawScope.drawSwimGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    drawCircle(tint, radius = w * 0.09f, center = Offset(w * 0.66f, h * 0.28f))
    val arms = Path().apply {
        moveTo(w * 0.30f, h * 0.54f)
        lineTo(w * 0.52f, h * 0.40f)
        lineTo(w * 0.68f, h * 0.52f)
    }
    drawPath(arms, tint, style = stroke)
    val wave1 = Path().apply {
        moveTo(w * 0.14f, h * 0.72f)
        quadraticBezierTo(w * 0.32f, h * 0.62f, w * 0.50f, h * 0.72f)
        quadraticBezierTo(w * 0.68f, h * 0.82f, w * 0.86f, h * 0.72f)
    }
    drawPath(wave1, tint, style = stroke)
}

private fun DrawScope.drawSyncGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    drawArc(
        color = tint,
        startAngle = 210f,
        sweepAngle = 140f,
        useCenter = false,
        topLeft = Offset(w * 0.20f, h * 0.20f),
        size = Size(w * 0.60f, h * 0.60f),
        style = stroke,
    )
    drawArc(
        color = tint,
        startAngle = 30f,
        sweepAngle = 140f,
        useCenter = false,
        topLeft = Offset(w * 0.20f, h * 0.20f),
        size = Size(w * 0.60f, h * 0.60f),
        style = stroke,
    )
}

private fun DrawScope.drawWatchGlyph(w: Float, h: Float, tint: Color, stroke: Stroke) {
    drawRoundRect(
        color = tint,
        topLeft = Offset(w * 0.28f, h * 0.26f),
        size = Size(w * 0.44f, h * 0.48f),
        cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
        style = stroke,
    )
    drawLine(tint, Offset(w * 0.36f, h * 0.12f), Offset(w * 0.64f, h * 0.12f), stroke.width, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.36f, h * 0.88f), Offset(w * 0.64f, h * 0.88f), stroke.width, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.50f, h * 0.50f), Offset(w * 0.50f, h * 0.38f), stroke.width, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.50f, h * 0.50f), Offset(w * 0.60f, h * 0.54f), stroke.width, StrokeCap.Round)
}

// MARK: - Previews for every tier and state (R2-S12-01)

@Preview(name = "AchievementBadge — All 5 Tiers (Unlocked)", showBackground = true, backgroundColor = 0xFF0B1921)
@Composable
private fun AchievementBadgeAllTiersPreview() {
    Row(
        modifier = Modifier
            .background(Ridge.bg100)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AchievementBadge(AchievementBadgeTier.BLUE, AchievementBadgeState.UNLOCKED, "10K", "Steps", size = 72.dp, iconKey = "steps")
        AchievementBadge(AchievementBadgeTier.BRONZE, AchievementBadgeState.UNLOCKED, "7", "Days", size = 72.dp, iconKey = "calendar")
        AchievementBadge(AchievementBadgeTier.SILVER, AchievementBadgeState.UNLOCKED, "21K", "Half", size = 72.dp, iconKey = "run")
        AchievementBadge(AchievementBadgeTier.GOLD, AchievementBadgeState.UNLOCKED, "90+", "Rest", size = 72.dp, iconKey = "moon")
        AchievementBadge(AchievementBadgeTier.PLATINUM, AchievementBadgeState.UNLOCKED, "1K", "Days", size = 72.dp, iconKey = "peak")
    }
}

@Preview(name = "AchievementBadge — States (Locked / In Progress / Unlocked)", showBackground = true, backgroundColor = 0xFF0B1921)
@Composable
private fun AchievementBadgeStatesPreview() {
    Row(
        modifier = Modifier
            .background(Ridge.bg100)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AchievementBadge(
            tier = AchievementBadgeTier.GOLD,
            state = AchievementBadgeState.LOCKED,
            bigValue = "30K",
            label = "Steps",
            size = 84.dp,
            iconKey = "steps",
        )
        AchievementBadge(
            tier = AchievementBadgeTier.GOLD,
            state = AchievementBadgeState.IN_PROGRESS,
            bigValue = "30K",
            label = "Steps",
            size = 84.dp,
            iconKey = "steps",
            progress = 0.72f,
            showProgressBar = true,
        )
        AchievementBadge(
            tier = AchievementBadgeTier.GOLD,
            state = AchievementBadgeState.UNLOCKED,
            bigValue = "30K",
            label = "Steps",
            size = 84.dp,
            iconKey = "steps",
        )
    }
}
