package com.noop.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.noop.R

/** The art key that draws Ridge's own launcher icon in a source row. */
@DrawableRes
internal val RIDGE_APP_ICON_ART: Int = R.drawable.ic_launcher_orb_foreground

/**
 * Ridge's launcher icon at [size]. An adaptive icon cannot be loaded as a painter, so its two layers are stacked here:
 * the launcher shows the middle 72 of the foreground's 108 units, hence the half again.
 */
@Composable
internal fun RidgeAppIconArt(size: Dp, corner: Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(corner)), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.ic_launcher_orb_background), contentDescription = null, modifier = Modifier.matchParentSize())
        Image(
            painterResource(RIDGE_APP_ICON_ART), contentDescription = null,
            contentScale = ContentScale.Fit, modifier = Modifier.requiredSize(size * 1.5f),
        )
    }
}
