package com.olibrauma.dipteracore.ui.settings

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Velocity
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.edition.SettingsEntry
import com.olibrauma.dipteracore.ui.status.StatusState
import com.olibrauma.dipteracore.ui.status.hasGroupOrNull
import com.olibrauma.dipteracore.ui.status.settingsStatuses
import com.olibrauma.dipteracore.ui.viewmodel.SimViewModel

/** The settings entry. The status panel at the top, with SIM and app rows stacked below. */
@Composable
fun SettingsHomeScreen(
    viewModel: SimViewModel = viewModel(factory = SimViewModel.Factory),
    onNodeSelected: (String) -> Unit,
    onBack: () -> Unit,
    onTelemetryRequested: () -> Unit,
    onSecurityLegalRequested: () -> Unit,
    /** Rows the edition adds ([com.olibrauma.dipteracore.ui.edition.EditionUi.settingsEntries]). */
    extraEntries: List<SettingsEntry> = emptyList(),
    onExtraEntryRequested: (route: String) -> Unit = {},
    /**
     * Overrides the "Safety & regulatory" subtitle ([com.olibrauma.dipteracore.ui.edition.EditionUi.securityLegalSummary]).
     * Null means the default.
     */
    securityLegalSummary: @Composable () -> String? = { null },
) {
    val hasVsim by viewModel.hasVsim.collectAsStateWithLifecycle()
    val access by viewModel.metadataAccess.collectAsStateWithLifecycle()
    val checking by viewModel.metadataChecking.collectAsStateWithLifecycle()
    val link by viewModel.link.collectAsStateWithLifecycle()
    val snapshot by viewModel.sensorSnapshot.collectAsStateWithLifecycle()
    val simInfo by viewModel.simInfo.collectAsStateWithLifecycle()
    val harvestEnabled by viewModel.harvestEnabled.collectAsStateWithLifecycle()

    val listState = rememberLazyListState()
    val statuses = settingsStatuses(
        link = link,
        hasGroup = hasGroupOrNull(simInfo, access),
        metadata = access,
        harvestEnabled = harvestEnabled,
        hasVsim = hasVsim,
    )
    // Whether the status panel is open. **Held as one value.** Held separately for scroll direction and the row press,
    // one could change while the other stays closed, and it might not open by pulling down or pressing. When what is
    // missing changes, it reopens by whether anything is missing (no reason to keep an earlier decision to collapse).
    val trouble = statuses.any { it.state == StatusState.Off }
    val panelOpen = rememberSaveable(trouble) { mutableStateOf(trouble) }
    // Scrolling up collapses it; pulling further down from the top opens it.
    // **Collapsing takes priority over scrolling.** While open, upward scroll is consumed in onPreScroll to close the
    // panel, and the rest of that gesture (including the fling) is consumed too. The list starts moving with the next gesture.
    // **Not decided by the list's position.** Collapsing makes the list fit on screen, resetting the position to 0, then
    // opening makes it overflow again, repeating for as long as scrolling continues. Nested scroll receives only finger motion.
    val foldOnScroll = remember(panelOpen) {
        object : NestedScrollConnection {
            /** This gesture closed the panel. Upward scroll is consumed until the gesture ends. */
            var folding = false

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < 0 && panelOpen.value) {
                    panelOpen.value = false
                    folding = true
                }
                return if (folding && available.y < 0) Offset(0f, available.y) else Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0) panelOpen.value = true
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!folding) return Velocity.Zero
                folding = false
                return available
            }
        }
    }
    // Most of the screen depends on the metadata service, so check reachability on open.
    // It is not a pull, so no indicator appears ([rememberSettingsRefresh] distinguishes them).
    LaunchedEffect(Unit) { viewModel.checkMetadataAccess() }

    // The panel's [Connection] shows signal strength as bars, so only the signal is subscribed while visible.
    LifecycleStartEffect(viewModel) {
        viewModel.startSignalPreview()
        onStopOrDispose { viewModel.stopSignalPreview() }
    }

    SettingsPage(
        title = stringResource(R.string.title_settings),
        onBack = onBack,
        onRefresh = viewModel::refreshSettings,
        isLoading = checking,
        listState = listState,
        // Attached to the frame around the list, so scrolls over the panel reach it too.
        contentModifier = Modifier.nestedScroll(foldOnScroll),
    ) {
        // The status panel comes first. Not pinned at the top; it scrolls with the other items.
        stage(0) {
            block {
                SettingsStatusStrip(
                    entries = statuses,
                    signalLevel = snapshot.rs,
                    open = panelOpen.value,
                    onToggle = { panelOpen.value = !panelOpen.value },
                    checking = checking,
                )
            }
        }
        stage(1) {
            section(stringResource(R.string.term_vsim)) {
                SettingsCatalog.settingsEntries.forEach { node ->
                    chevron(
                        title = stringResource(node.title),
                        value = stringResource(node.subtitle),
                        onClick = { onNodeSelected(node.id) },
                        icon = node.icon,
                    )
                }
            }
        }

        stage(2) {
            section(stringResource(R.string.settings_section_app)) {
                chevron(
                    title = stringResource(R.string.title_telemetry),
                    value = stringResource(R.string.settings_telemetry_summary),
                    onClick = onTelemetryRequested,
                    icon = R.drawable.ic_sensors_fill,
                )
                extraEntries.forEach { entry ->
                    chevron(
                        title = entry.title(),
                        value = entry.subtitle(),
                        onClick = { onExtraEntryRequested(entry.route) },
                        icon = entry.icon,
                    )
                }
                chevron(
                    title = stringResource(R.string.title_security_legal),
                    value = securityLegalSummary() ?: stringResource(R.string.settings_security_legal_summary),
                    onClick = onSecurityLegalRequested,
                    icon = R.drawable.ic_security_fill,
                )
            }
        }
    }
}
