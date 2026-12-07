package com.olibrauma.dipteracore.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

/**
 * The round icon at the start of a row. **Rows use only this for icons; size and color are decided here.**
 *
 * @param neutral Makes it achromatic. For rows where another component (a method chip, for example) carries the color.
 * @param selected For a selected row. The row itself is filled with the same color as the default circle
 *   (secondaryContainer), so the circle becomes primary to stand out.
 * @param busy Waiting. A spinner runs around the icon.
 */
@Composable
internal fun IconAvatar(
    @DrawableRes icon: Int,
    contentDescription: String? = null,
    neutral: Boolean = false,
    selected: Boolean = false,
    busy: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val container = when {
        selected -> colors.primary
        neutral -> colors.surfaceContainerHighest
        else -> colors.secondaryContainer
    }
    val tint = when {
        selected -> colors.onPrimary
        neutral -> colors.onSurfaceVariant
        else -> colors.onSecondaryContainer
    }
    Box(
        Modifier
            .size(AvatarSize)
            .clip(CircleShape)
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(AvatarIconSize),
        )
        // While waiting, keep the icon and run a spinner around it. Material's spinner default diameter (40dp) is the
        // same as the avatar, so it overlays without shrinking. Not shown for short waits.
        if (busy) Spinner(Modifier.matchParentSize(), size = AvatarSize)
    }
}

/** The size of the leading avatar in Material list items. */
private val AvatarSize = 40.dp

private val AvatarIconSize = 22.dp
