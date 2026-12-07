package com.olibrauma.dipteracore.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.olibrauma.dipteracore.ui.R

/**
 * A screen with nothing. Puts the only thing to do in the middle. Material's empty state order (icon → heading → body
 * → button). The heading states an action, not a state.
 *
 * Callers pass a vertically expanding area (`Modifier.weight(1f)` or `fillParentMaxSize`).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EmptyState(
    @DrawableRes mark: Int,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    actionLabel: String? = null,
    @DrawableRes actionIcon: Int? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        // The geometric center looks low, so shift up a little.
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp)
            .padding(bottom = OpticalLift * 2),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // When height is short (landscape, for example), shrink the shape first. Text and button are not cut.
        Box(
            modifier = Modifier
                .weight(1f, fill = false)
                .sizeIn(maxWidth = EmptyShapeSize, maxHeight = EmptyShapeSize)
                .aspectRatio(1f)
                .clip(MaterialShapes.Cookie9Sided.toShape())
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(mark),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.fillMaxSize(EmptyIconSize / EmptyShapeSize),
            )
        }

        Spacer(Modifier.height(ApartGap))
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        // Body and button are optional.
        body?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(ApartGap))
            Button(
                onClick = onAction,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.MediumContentPadding,
                modifier = Modifier.heightIn(min = ButtonDefaults.MediumContainerHeight),
            ) {
                actionIcon?.let {
                    Icon(
                        painter = painterResource(it),
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.MediumIconSize),
                    )
                    Spacer(Modifier.width(ButtonDefaults.MediumIconSpacing))
                }
                Text(actionLabel)
            }
        }
    }
}

/**
 * Shows that there is no vSIM and that registering one will show it. For screens with nothing to press. Every value is
 * beyond the tunnel, so without a vSIM it falls back here without waiting.
 *
 * [mark] is the icon of the menu row that opened the screen, so the picture shows where the user is.
 */
@Composable
fun NoVsimState(@DrawableRes mark: Int, modifier: Modifier = Modifier) {
    EmptyState(
        mark = mark,
        title = stringResource(R.string.empty_shown_when_added),
        modifier = modifier,
    )
}

/**
 * Shows that the SIM information could not be read. **Home and settings screens both use this and look the same.**
 *
 * @param hint A line added below the title ([com.olibrauma.dipteracore.ui.common.loadFailedHint]).
 */
@Composable
fun LoadFailedState(hint: String?, modifier: Modifier = Modifier) {
    EmptyState(
        // Shows that the value is unknown. A bare ? without a circle (the wavy background already surrounds it).
        mark = R.drawable.ic_question_mark,
        title = stringResource(R.string.about_load_failed),
        body = hint,
        modifier = modifier,
    )
}

/**
 * Shows that the tunnel is down. The same shape as [LoadFailedState]; only the icon and text differ. The exception's
 * message would not lead anywhere to fix it, so it is not shown; the next step is shown in [hint]. The default is where
 * to fix it (connection config).
 */
@Composable
fun ConnectionFailedState(
    modifier: Modifier = Modifier,
    hint: String = stringResource(R.string.status_msg_connection_off_body),
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    EmptyState(
        mark = R.drawable.ic_error,
        title = stringResource(R.string.connection_failed),
        body = hint,
        modifier = modifier,
        actionLabel = actionLabel,
        onAction = onAction,
    )
}

/** The offset between the visual center and the geometric center. Everything is raised by this much. */
private val OpticalLift = 40.dp

/** The empty state icon. As the screen's subject, it stands a size larger than the waiting display. */
private val EmptyShapeSize = 132.dp

/** The icon inside the shape. The shape is a distorted circle, so about half its outer size. */
private val EmptyIconSize = 64.dp
