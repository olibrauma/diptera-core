package com.olibrauma.dipteracore.ui.home

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.ui.common.rememberUserRefreshing
import com.olibrauma.dipteracore.ui.viewmodel.HomeViewModel

/** The home screen's pull-to-refresh. The component is [PullToRefreshBox] itself. */
@OptIn(ExperimentalMaterial3Api::class)
internal class HarvestRefresh(
    val state: PullToRefreshState,
    val isRefreshing: Boolean,
    val onRefresh: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberHarvestRefresh(viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory)): HarvestRefresh {
    val loading by viewModel.harvestLoading.collectAsStateWithLifecycle()
    val state = rememberPullToRefreshState()

    var pulled by rememberUserRefreshing(loading)

    return HarvestRefresh(
        state = state,
        isRefreshing = pulled,
        onRefresh = {
            // Reconnect if not connected. If nothing starts, do not show refreshing (the end signal would never come).
            pulled = viewModel.refreshHarvest()
        },
    )
}
