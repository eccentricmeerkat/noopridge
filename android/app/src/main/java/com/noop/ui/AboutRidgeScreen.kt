package com.noop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.R
import com.noop.ui.ridge.GlassCard
import com.noop.ui.ridge.RidgeEyebrow
import com.noop.ui.ridge.RidgeIcons
import com.noop.ui.ridge.RidgeRowDivider

internal val OpenSourceLime = RidgeShade.cB8F27A
private val DiscordBlurple = RidgeShade.c8F9CFF

internal const val RIDGE_COMMUNITY_URL = "https://discord.com/channels/1523991899336216696/1574860156628635730"

/**
 * R2-S3-03 (`AboutRidge.dc.html`, D2-05): the open-source project page, reached from the last row on
 * Hub 2.0 ("About Noop Ridge").
 */
@Composable
fun AboutRidgeScreen() {
    val uriHandler = LocalUriHandler.current
    val under: @Composable () -> Unit = {
        Text(
            text = stringResource(R.string.about_ridge_page_sub),
            style = RidgeType.bodySm,
            color = Ridge.inkMuted,
        )
    }
    CompositionLocalProvider(
        LocalRidgeTitleOverride provides stringResource(R.string.hub_about_ridge_title),
        LocalRidgeUnderTitle provides under,
    ) {
        ScreenScaffold(title = stringResource(R.string.hub_about_ridge_title), subtitle = null) {
            // Logo glass card
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 24.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Image(
                        painter = painterResource(R.drawable.ridge_logo),
                        contentDescription = stringResource(R.string.hub_about_ridge_title),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 280.dp)
                            .height(72.dp),
                    )
                    Text(
                        text = stringResource(R.string.about_ridge_page_blurb),
                        style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 21.sp),
                        color = Ridge.inkMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 280.dp),
                    )
                }
            }

            // Open source highlight card
            val openShape = RoundedCornerShape(Ridge.radiusLg)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(openShape)
                    .background(
                        Brush.linearGradient(
                            0f to OpenSourceLime.copy(alpha = 0.14f),
                            1f to OpenSourceLime.copy(alpha = 0.04f),
                        ),
                    )
                    .border(1.dp, OpenSourceLime.copy(alpha = 0.40f), openShape)
                    .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(Ridge.radiusPill))
                        .background(OpenSourceLime.copy(alpha = 0.18f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = RidgeIcons.code,
                        contentDescription = null,
                        tint = OpenSourceLime,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(R.string.about_ridge_open_source_pill).uppercase(),
                        style = RidgeType.eyebrow.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.12.sp),
                        color = OpenSourceLime,
                    )
                }
                Text(
                    text = stringResource(R.string.about_ridge_open_source_heading),
                    style = RidgeType.titleSm.copy(fontSize = 22.sp, lineHeight = 27.sp),
                    color = Ridge.ink,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.about_ridge_open_source_body),
                    style = RidgeType.body.copy(fontSize = 14.sp, lineHeight = 21.sp),
                    color = Ridge.inkMuted,
                )
            }

            // Join in section
            Column(verticalArrangement = Arrangement.spacedBy(Ridge.space2)) {
                RidgeEyebrow(
                    text = stringResource(R.string.about_ridge_join_in),
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp),
                )
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 2.dp),
                ) {
                    Column {
                        AboutRidgeJoinRow(
                            title = stringResource(R.string.about_ridge_github_title),
                            subtitle = stringResource(R.string.about_ridge_github_sub),
                            icon = gitHubMarkVector(),
                            iconTint = Ridge.ink,
                            badgeFill = Ridge.ink.copy(alpha = 0.08f),
                            badgeBorder = Ridge.ink.copy(alpha = 0.33f),
                            onClick = { runCatching { uriHandler.openUri(RidgeReleaseNotes.PROJECT_URL) } },
                        )
                        RidgeRowDivider()
                        AboutRidgeJoinRow(
                            title = stringResource(R.string.about_ridge_discord_title),
                            subtitle = stringResource(R.string.about_ridge_discord_sub),
                            icon = discordMarkVector(),
                            iconTint = DiscordBlurple,
                            badgeFill = DiscordBlurple.copy(alpha = 0.12f),
                            badgeBorder = DiscordBlurple.copy(alpha = 0.33f),
                            onClick = { runCatching { uriHandler.openUri(RIDGE_COMMUNITY_URL) } },
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.about_ridge_page_footer),
                style = RidgeType.bodySm.copy(fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 18.sp),
                color = Ridge.inkSubtle,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun AboutRidgeJoinRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconTint: Color,
    badgeFill: Color,
    badgeBorder: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val badgeShape = RoundedCornerShape(14.dp)
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(badgeShape)
                .background(badgeFill)
                .border(1.dp, badgeBorder, badgeShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(24.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(text = title, style = RidgeType.listTitle, color = Ridge.ink)
            Text(
                text = subtitle,
                style = RidgeType.bodySm.copy(fontWeight = FontWeight.Normal),
                color = Ridge.inkMuted,
            )
        }
        Icon(
            imageVector = RidgeIcons.chevronRight,
            contentDescription = null,
            tint = Ridge.inkSubtle,
            modifier = Modifier.size(18.dp),
        )
    }
}

private fun gitHubMarkVector(): ImageVector = ImageVector.Builder("githubMark", 24.dp, 24.dp, 24f, 24f).apply {
    addPath(
        pathData = addPathNodes(
            "M12 .5C5.65.5.5 5.65.5 12c0 5.08 3.29 9.39 7.86 10.91.58.1.79-.25.79-.56v-2" +
                "c-3.2.7-3.87-1.37-3.87-1.37-.52-1.33-1.28-1.69-1.28-1.69-1.04-.71.08-.7.08-.7" +
                " 1.15.08 1.76 1.19 1.76 1.19 1.03 1.76 2.69 1.25 3.35.96.1-.74.4-1.25.73-1.54" +
                "-2.55-.29-5.24-1.28-5.24-5.69 0-1.26.45-2.28 1.19-3.09-.12-.29-.52-1.46.11-3.05" +
                " 0 0 .97-.31 3.17 1.18a11 11 0 0 1 5.78 0c2.2-1.49 3.17-1.18 3.17-1.18" +
                ".63 1.59.23 2.76.11 3.05.74.81 1.19 1.83 1.19 3.09 0 4.42-2.69 5.39-5.25 5.68" +
                ".41.36.78 1.06.78 2.14v3.17c0 .31.21.67.79.56A11.5 11.5 0 0 0 23.5 12" +
                "C23.5 5.65 18.35.5 12 .5z",
        ),
        fill = SolidColor(Color.Black),
    )
}.build()

private fun discordMarkVector(): ImageVector = ImageVector.Builder("discordMark", 24.dp, 24.dp, 24f, 24f).apply {
    addPath(
        pathData = addPathNodes(
            "M19.6 5.3A16.5 16.5 0 0 0 15.5 4l-.2.4a15 15 0 0 1 3.7 1.9 13.6 13.6 0 0 0-12 0" +
                "A15 15 0 0 1 10.7 4.4L10.5 4a16.5 16.5 0 0 0-4.1 1.3C3.8 9.2 3.1 13 3.4 16.7" +
                "a16.6 16.6 0 0 0 5 2.5l1.1-1.7a10.7 10.7 0 0 1-1.7-.8l.4-.3a11.9 11.9 0 0 0 10.2 0" +
                "l.4.3c-.5.3-1.1.6-1.7.8l1.1 1.7a16.6 16.6 0 0 0 5-2.5c.4-4.3-.7-8.1-3-11.4z" +
                "M9.3 14.4c-1 0-1.7-.9-1.7-2s.8-2 1.7-2 1.8.9 1.7 2c0 1.1-.7 2-1.7 2z" +
                "m5.4 0c-1 0-1.7-.9-1.7-2s.8-2 1.7-2 1.8.9 1.7 2c0 1.1-.7 2-1.7 2z",
        ),
        fill = SolidColor(Color.Black),
    )
}.build()
