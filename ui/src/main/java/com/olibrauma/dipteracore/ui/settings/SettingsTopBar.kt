package com.olibrauma.dipteracore.ui.settings

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.olibrauma.dipteracore.ui.R
import kotlinx.coroutines.flow.first

/**
 * The top bar of settings screens. Collapsed on open. The collapsed height is known before measuring, so it is passed
 * as the initial value and the collapsed form is drawn from the first frame.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberCollapsedTopAppBarScrollBehavior(): TopAppBarScrollBehavior {
    val collapsed = with(LocalDensity.current) {
        -(
            TopAppBarDefaults.MediumFlexibleAppBarWithoutSubtitleExpandedHeight -
                TopAppBarDefaults.MediumAppBarCollapsedHeight
            ).toPx()
    }
    val state = rememberTopAppBarState(
        initialHeightOffsetLimit = collapsed,
        initialHeightOffset = collapsed,
    )
    LaunchedEffect(state, collapsed) {
        // Only if the estimate disagrees with the measurement, re-snap while it has not been touched.
        val limit = snapshotFlow { state.heightOffsetLimit }
            .first { it != 0f && !it.isNaN() }
        if (limit != collapsed && state.heightOffset == collapsed && state.contentOffset == 0f) {
            state.heightOffset = limit
        }
    }
    return TopAppBarDefaults.exitUntilCollapsedScrollBehavior(state)
}

@Composable
internal fun BackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
    }
}
