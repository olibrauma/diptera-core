package com.olibrauma.dipteracore.ui.settings

import com.olibrauma.dipteracore.engine.decision.isEstablished
import com.olibrauma.dipteracore.ui.common.rememberDateTimeFormatter
import com.olibrauma.dipteracore.ui.common.ifConfirmed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.sim.SessionRun
import com.olibrauma.dipteracore.engine.tunnel.ArcConnectionState
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.pageEmpty
import com.olibrauma.dipteracore.ui.common.ConfirmDialog
import com.olibrauma.dipteracore.ui.common.toLabel
import com.olibrauma.dipteracore.ui.common.valueOrEmpty
import com.olibrauma.dipteracore.ui.viewmodel.SimViewModel

/**
 * The session connected now. `/v1/subscriber` (now) and `/v1/subscriber/events/sessions` (start and end) neither
 * contains the other, so they are shown together. The past is on a screen one level down ([SessionRunsScreen]). Only
 * when disconnected does a "Current state" appear at the top.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionScreen(
    viewModel: SimViewModel = viewModel(factory = SimViewModel.Factory),
    onPastSessionsRequested: () -> Unit,
    onBack: () -> Unit,
) {
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val reach by viewModel.reach.collectAsStateWithLifecycle()
    val stored by viewModel.arcConnection.collectAsStateWithLifecycle()
    val events by viewModel.sessionEvents.collectAsStateWithLifecycle()
    val simInfoState by viewModel.simInfoState.collectAsStateWithLifecycle()
    // The current session changes with each reconnect. If it could not be confirmed, which one is current cannot be shown either.
    val info = stored.ifConfirmed(simInfoState)
    val eventsState by viewModel.sessionEventsState.collectAsStateWithLifecycle()

    // The "now" one. Looked up in history; if not found (right after connecting, or a session set up more than 32 days
    // ago), built from the `/v1/subscriber` response.
    val runs = remember(events) { SessionRun.of(events.orEmpty()) }
    val current = remember(runs, info) { SessionRun.current(runs, info) }

    var disconnecting by rememberSaveable { mutableStateOf(false) }
    val guard = rememberWriteGuard(viewModel)
    val formatDateTime = rememberDateTimeFormatter()

    val loading = simInfoState is EditState.Running || eventsState is EditState.Running

    SettingsPage(
        title = stringResource(R.string.catalog_current_session_title),
        onBack = onBack,
        onReachChange = {
            if (info == null) viewModel.loadSimInfo()
            viewModel.loadSessionEvents()
        },
        // Pulling refreshes both. Refreshing only one would leave half of the combined values stale.
        onRefresh = { viewModel.loadSimInfo(); viewModel.loadSessionEvents() },
        isLoading = loading,
        empty = pageEmpty(reach, SettingsCatalog.currentSession.icon, simInfoState, eventsState),
    ) {
        stage(0) {
            // The whole section appears only when not connected.
            if (!isEstablished(connectionState)) {
                section(stringResource(R.string.session_section_current)) {
                    // Values read stay after disconnecting, so old values may remain listed while only the tunnel is
                    // disconnected. That is when this row matters.
                    value(stringResource(R.string.session_state), connectionState.toLabel())
                }
            }
        }

        // Not a card (there is nothing to compare it with). The end time is always empty, so it is not shown.
        // Sections split by "which session" and "which address".
        stage(1) {
            if (current != null) {
                section(stringResource(R.string.session_section_summary)) {
                    value(stringResource(R.string.connection_field_session_id), current.sessionId, monospace = true)
                    value(
                        stringResource(R.string.connection_field_created),
                        current.startedAtMillis
                            ?.let { formatDateTime(it) }
                            ?: current.createdTime,
                    )
                    // Which placement it was set up with. This is also why one of the gateways is empty in the section below.
                    value(stringResource(R.string.connection_field_vpg), current.vpgId)
                    // History elements have no placement, but it is where it was set up, so it goes in the overview.
                    value(stringResource(R.string.term_region), info.valueOrEmpty { region })
                }

                // From inside out: vSIM → closed network gateway → internet exit.
                section(stringResource(R.string.term_ip_address)) {
                    value(stringResource(R.string.connection_field_ue_ip), current.ueIpAddress)
                    value(
                        stringResource(R.string.connection_field_gateway_private),
                        current.gatewayPrivateIpAddress,
                    )
                    value(
                        stringResource(R.string.connection_field_gateway_public),
                        current.gatewayPublicIpAddress,
                    )
                    // The same value for every session, but where to check when names cannot be resolved.
                    value(
                        stringResource(R.string.connection_field_dns),
                        info.valueOrEmpty { dnsServers.joinToString(", ").ifBlank { null } },
                    )
                }

                section(stringResource(R.string.session_section_history)) {
                    chevron(
                        title = stringResource(R.string.session_recent),
                        value = null,
                        onClick = onPastSessionsRequested,
                    )
                }

                // Whether it is red is decided by severity ([SimRisks]).
                button(
                    label = stringResource(R.string.session_reset_title),
                    onClick = guard { disconnecting = true },
                    destructive = SimRisks.DeleteSession.destructive,
                )
            } else {
                section(stringResource(R.string.session_section_summary)) {
                    empty(
                        known = events != null && info != null,
                        loading = loading,
                        none = stringResource(R.string.empty_none),
                    )
                }
            }
        }
    }

    if (disconnecting) {
        ConfirmDialog(
            // Rarely it cannot reconnect, and the connection config has to be fetched again from the console.
            risk = SimRisks.DeleteSession,
            // Also say that no response comes back. Even on success the screen does not change right away.
            confirmLabel = stringResource(R.string.session_reset_confirm),
            edit = viewModel,
            onConfirm = {
                viewModel.deleteSession()
                disconnecting = false
            },
            onDismiss = { disconnecting = false },
        )
    }
}
