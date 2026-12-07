package com.olibrauma.dipteracore.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.sim.ArcConnectionInfo
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.NoVsimState
import com.olibrauma.dipteracore.ui.common.TextEditDialog
import com.olibrauma.dipteracore.ui.common.emptyValue
import com.olibrauma.dipteracore.ui.viewmodel.StoredPeer
import com.olibrauma.dipteracore.ui.viewmodel.SimViewModel
import com.olibrauma.dipteracore.ui.viewmodel.VsimViewModel

/**
 * The WireGuard config saved on the device (the screen is named "Connection config"). Saved, so it is the only screen
 * readable without the tunnel connected. When the server side changes and traffic stops getting through, only the
 * server side can be rewritten and reconnected, keeping the device's keys.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WireGuardScreen(
    viewModel: VsimViewModel = viewModel(factory = VsimViewModel.Factory),
    sim: SimViewModel = viewModel(factory = SimViewModel.Factory),
    onBack: () -> Unit,
    onAllowedIpsRequested: () -> Unit,
    onClientKeyRequested: () -> Unit,
    onQrRequested: () -> Unit,
) {
    val info by sim.arcConnection.collectAsStateWithLifecycle()
    val loadState by sim.simInfoState.collectAsStateWithLifecycle()
    val activeProfile by viewModel.activeProfile.collectAsStateWithLifecycle()

    val loading = loadState is EditState.Running

    // Parsing happens outside composition (in the ViewModel), so the opening animation does not skip.
    val stored by viewModel.storedPeer.collectAsStateWithLifecycle()
    val routesDiffer = remember(stored, info) { routesDiffer(stored, info) }
    var editingEndpoint by rememberSaveable { mutableStateOf(false) }
    var editingPublicKey by rememberSaveable { mutableStateOf(false) }
    var editingAddresses by rememberSaveable { mutableStateOf(false) }


    SettingsPage(
        title = stringResource(R.string.catalog_wireguard_title),
        onBack = onBack,
        onReachChange = { if (info == null) sim.loadSimInfo() },
        onRefresh = { sim.loadSimInfo() },
        isLoading = loading,
        // Without a vSIM, the same empty state as other settings screens. Entry points for adding a vSIM are gathered on
        // the Eject screen (and home when there are none), not placed here.
        empty = if (activeProfile == null) {
            { NoVsimState(SettingsCatalog.WIREGUARD_ICON, Modifier.fillMaxSize()) }
        } else {
            null
        },
    ) {
        // Split in two as wg-quick's [Peer] and [Interface]. How to fix them and who can fix them differ.
        stage(0) {
            section(stringResource(R.string.wireguard_section_server)) {
                value(
                    stringResource(R.string.term_endpoint),
                    stored?.endpoint ?: emptyValue,
                    monospace = true,
                    onEdit = { editingEndpoint = true }.takeIf { stored != null },
                )
                // The 44-character base64 is cut to one line. To take it out, long press to copy.
                value(
                    stringResource(R.string.term_public_key),
                    stored?.publicKey ?: emptyValue,
                    monospace = true,
                    onEdit = { editingPublicKey = true }.takeIf { stored != null },
                    maxLines = 1,
                )
                // Show only the count; the contents go on a screen one level down.
                chevron(
                    title = stringResource(R.string.term_allowed_ips),
                    value = stored?.allowedIps?.size?.let { pluralStringResource(R.plurals.count_items, it, it) }
                        ?: emptyValue,
                    onClick = onAllowedIpsRequested,
                )
            }
        }

        stage(1) {
            section(stringResource(R.string.wireguard_section_client)) {
                value(
                    stringResource(R.string.term_ip_address),
                    stored?.addresses ?: emptyValue,
                    monospace = true,
                    onEdit = { editingAddresses = true }.takeIf { stored != null },
                )
                // Regenerating is on a screen one level down. This screen is for viewing values side by side.
                chevron(
                    title = stringResource(R.string.term_public_key),
                    value = stored?.interfacePublicKey ?: emptyValue,
                    onClick = onClientKeyRequested,
                    monospace = true,
                )
            }
        }

        // Exporting covers both server and client, so it is a separate section.
        stage(2) {
            section(stringResource(R.string.wireguard_section_export)) {
                chevron(
                    title = stringResource(R.string.config_qr_title),
                    value = stringResource(R.string.config_qr_row),
                    onClick = onQrRequested,
                )
            }
        }

        if (routesDiffer) {
            stage(3) {
                block {
                    SettingsAlert(
                        title = stringResource(R.string.wireguard_allowed_ips_mismatch),
                        body = stringResource(R.string.wireguard_allowed_ips_mismatch_detail),
                        tone = AlertTone.Warning,
                    )
                }
            }
        }
    }

    // Only the config saved on the device is rewritten. If it disagrees with Soracom's settings, the callout below says so.
    if (editingEndpoint) {
        TextEditDialog(
            title = stringResource(R.string.wireguard_endpoint_title),
            label = stringResource(R.string.wireguard_endpoint_label),
            initialValue = stored?.endpoint.orEmpty(),
            edit = viewModel,
            onSubmit = { viewModel.editServerPeer(endpoint = it) },
            onDismiss = { editingEndpoint = false },
        )
    }

    if (editingPublicKey) {
        TextEditDialog(
            title = stringResource(R.string.wireguard_server_key_title),
            label = stringResource(R.string.wireguard_server_key_label),
            initialValue = stored?.publicKey.orEmpty(),
            edit = viewModel,
            wrapValue = true,
            onSubmit = { viewModel.editServerPeer(publicKey = it) },
            onDismiss = { editingPublicKey = false },
        )
    }

    if (editingAddresses) {
        TextEditDialog(
            title = stringResource(R.string.wireguard_address_title),
            label = stringResource(R.string.wireguard_address_label),
            initialValue = stored?.addresses.orEmpty(),
            edit = viewModel,
            onSubmit = { viewModel.editInterfaceAddress(it) },
            onDismiss = { editingAddresses = false },
        )
    }
}

/** What this screen shows, taken from the saved WireGuard config. */
/**
 * Whether the saved routes differ from the value Soracom returns. Unnoticed, destinations thought to go through would
 * not enter the tunnel. If Soracom's value is empty, no comparison (it may just not have been read). Order has no
 * meaning, so they are compared as sets.
 */
internal fun routesDiffer(stored: StoredPeer?, info: ArcConnectionInfo?): Boolean {
    val named = info?.allowedIps.orEmpty()
    if (stored == null || named.isEmpty()) return false
    return named.toSet() != stored.allowedIps.toSet()
}

