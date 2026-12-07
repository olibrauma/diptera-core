package com.olibrauma.dipteracore.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.ui.common.CollapsedBarHeight
import com.olibrauma.dipteracore.ui.common.RefreshThreshold
import com.olibrauma.dipteracore.ui.common.rememberUserRefreshing
import com.olibrauma.dipteracore.ui.viewmodel.SimViewModel

/** Pull-to-refresh shared by settings screens. The conditions for coexisting with the collapsing top bar are gathered here. */
@OptIn(ExperimentalMaterial3Api::class)
internal class SettingsRefresh(
    val state: PullToRefreshState,
    val isRefreshing: Boolean,
    val pullEnabled: Boolean,
    val onRefresh: () -> Unit,
)

/**
 * Swiping down always rechecks the settings, on every screen. Group settings can change on Soracom's side at any time,
 * so the signal to recheck is consolidated into this one.
 *
 * @param onRefresh What this screen specifically fetches.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberSettingsRefresh(
    viewModel: SimViewModel = viewModel(factory = SimViewModel.Factory),
    listState: LazyListState,
    scrollBehavior: TopAppBarScrollBehavior,
    isLoading: Boolean = false,
    onRefresh: () -> Unit = {},
): SettingsRefresh {
    val checking by viewModel.metadataChecking.collectAsStateWithLifecycle()
    val busy = isLoading || checking
    val state = rememberPullToRefreshState()

    var userRefreshing by rememberUserRefreshing(busy)

    // Enabled only at the very top and fully expanded. Enabled while collapsed, it would take the swipe down meant to
    // expand the bar. Once pulling starts, it stays enabled until the distance returns to 0 (removing it midway would
    // reload even if the finger goes back and releases).
    val atTop = !listState.canScrollBackward &&
        scrollBehavior.state.collapsedFraction == 0f
    val pullEnabled = atTop || state.distanceFraction > 0f

    return SettingsRefresh(
        state = state,
        isRefreshing = userRefreshing,
        pullEnabled = pullEnabled,
        onRefresh = {
            viewModel.checkMetadataAccess()
            onRefresh()
            // If nothing starts, do not show refreshing. The end signal would never come.
            userRefreshing = viewModel.isBusy()
        },
    )
}

/**
 * Attached to the Box outside the Scaffold. It looks only at nested scroll, so it reacts only to what the list leaves
 * over. Placed outside, the collapsing bar gets to decide its share first.
 */
@OptIn(ExperimentalMaterial3Api::class)
internal fun Modifier.settingsPullToRefresh(refresh: SettingsRefresh): Modifier = pullToRefresh(
    isRefreshing = refresh.isRefreshing,
    state = refresh.state,
    enabled = refresh.pullEnabled,
    threshold = RefreshThreshold,
    onRefresh = refresh.onRefresh,
)

/**
 * The indicator. Call it in the Box outside the Scaffold; inside, it is covered by the opaque top bar. The clip matches
 * the collapsed bar's height, so pulling makes it appear from under the bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsRefreshIndicator(refresh: SettingsRefresh) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = CollapsedBarHeight)
            .clipToBounds(),
    ) {
        PullToRefreshDefaults.Indicator(
            state = refresh.state,
            isRefreshing = refresh.isRefreshing,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}
