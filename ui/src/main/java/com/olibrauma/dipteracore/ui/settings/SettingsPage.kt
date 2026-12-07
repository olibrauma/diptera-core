package com.olibrauma.dipteracore.ui.settings

import com.olibrauma.dipteracore.ui.common.rememberPageStretch
import com.olibrauma.dipteracore.ui.common.stretchOnEdges
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.ui.common.ContentTopGap
import com.olibrauma.dipteracore.ui.common.ScreenPadding
import com.olibrauma.dipteracore.ui.common.LocalPageReturned
import androidx.compose.ui.res.stringResource
import com.olibrauma.dipteracore.ui.common.pageVisit
import com.olibrauma.dipteracore.ui.theme.pageBackground
import com.olibrauma.dipteracore.ui.viewmodel.SimViewModel

/**
 * The frame for each settings screen: top bar, pull-to-refresh, list. Screens write only the list's content
 * ([content]), built from stages ([stage]) and blocks.
 *
 * Swiping down rechecks the settings on every screen ([rememberSettingsRefresh]). Only this frame owns the horizontal
 * padding ([ScreenPadding]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPage(
    title: String,
    onBack: () -> Unit,
    /** What this screen specifically fetches on pull-to-refresh. */
    onRefresh: (() -> Unit)? = null,
    /**
     * The read called on open and whenever reachability ([com.olibrauma.dipteracore.engine.decision.Reachability])
     * changes. :engine decides whether to send (not sent when unreachable; read once it becomes reachable).
     */
    onReachChange: (() -> Unit)? = null,
    /** This screen's fetching. Whether settings are being checked is added here. */
    isLoading: Boolean = false,
    listState: LazyListState = rememberLazyListState(),
    /** The padding at the top of the list. By default [ContentTopGap] if nothing is pinned, or 0 if something is ([pinnedGap] leaves the space). */
    listTop: Dp? = null,
    /**
     * The gap between what is pinned and the list. **Placed outside the list**, so it does not scroll away. Rows are cut
     * at the bottom of this gap and never touch the pinned element's edge (like the main switch in Pixel's Settings app).
     */
    pinnedGap: Dp = MainSwitchBarGap,
    /**
     * Attached to the frame around the content (both [pinned] and the list). Screens that need the scroll amount (the
     * settings top that collapses its status panel) add nested scroll. **Attached to the list alone, it would not
     * receive scrolls made over the pinned element.**
     */
    contentModifier: Modifier = Modifier,
    /** The gap between list rows. Used by lists composed lazily per row (ones that do not stack sections one by one). */
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    /** What goes at the right of the top bar. */
    actions: @Composable RowScope.() -> Unit = {},
    /** What is pinned above the list. The given Modifier goes outermost. */
    pinned: (@Composable (Modifier) -> Unit)? = null,
    /** What is shown instead of the list (a screen with no vSIM, for example). Null shows the list. Pull-to-refresh still works. */
    empty: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    if (onReachChange != null) {
        val simViewModel: SimViewModel = viewModel(factory = SimViewModel.Factory)
        // Read when it becomes reachable (connected, or a block lifted).
        val reach by simViewModel.reach.collectAsStateWithLifecycle()
        val load by rememberUpdatedState(onReachChange)
        LaunchedEffect(reach) { load() }
    }
    val scrollBehavior = rememberCollapsedTopAppBarScrollBehavior()
    val visit = pageVisit()
    val refresh = rememberSettingsRefresh(
        isLoading = isLoading,
        listState = listState,
        scrollBehavior = scrollBehavior,
        onRefresh = { onRefresh?.invoke() },
    )

    // Even if the list is short and does not move, scrolling at the edge stretches it. Attached outside pull-to-refresh.
    val stretch = rememberPageStretch()
    stretch.follow(listState)

    Box(Modifier.fillMaxSize().stretchOnEdges(stretch).settingsPullToRefresh(refresh)) {
        Scaffold(
            // The screen background is one step darker than the content.
            containerColor = MaterialTheme.colorScheme.pageBackground,
            modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                MediumFlexibleTopAppBar(
                    title = { Text(title) },
                    navigationIcon = { BackButton(onBack) },
                    actions = actions,
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.pageBackground,
                        scrolledContainerColor = MaterialTheme.colorScheme.pageBackground,
                    ),
                )
            },
        ) { inner ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = inner.calculateTopPadding())
                    .then(contentModifier),
            ) {
                if (empty != null) {
                    // The empty state is also placed as one list item so pull-to-refresh works. If reading failed from a
                    // temporary network failure, pulling again fixes it.
                    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), overscrollEffect = stretch.effect) {
                        item { Box(Modifier.fillParentMaxSize()) { empty() } }
                    }
                    return@Column
                }
                // The pinned element owns its padding.
                pinned?.invoke(
                    Modifier
                        .padding(start = ScreenPadding, end = ScreenPadding, top = ContentTopGap)
                        // Scroll flows outward via nested scroll (to collapsing and pull-to-refresh).
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = pinnedGap),
                )
                CompositionLocalProvider(LocalPageReturned provides visit.returned) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = ScreenPadding,
                            end = ScreenPadding,
                            top = listTop ?: if (pinned != null) 0.dp else ContentTopGap,
                            bottom = inner.calculateBottomPadding() + 24.dp,
                        ),
                        verticalArrangement = verticalArrangement,
                        overscrollEffect = stretch.effect,
                    ) {
                        if (visit.settled) content()
                    }
                }
            }
        }
        SettingsRefreshIndicator(refresh)
    }
}
