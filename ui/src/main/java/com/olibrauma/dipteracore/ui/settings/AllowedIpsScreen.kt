package com.olibrauma.dipteracore.ui.settings

import com.olibrauma.dipteracore.ui.common.InfoTooltip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.vsim.ArcProfile
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.rememberNotice
import com.olibrauma.dipteracore.ui.common.ConfirmDialog
import com.olibrauma.dipteracore.ui.common.TextEditDialog
import com.olibrauma.dipteracore.ui.viewmodel.SimViewModel
import com.olibrauma.dipteracore.ui.viewmodel.VsimViewModel

/**
 * The list of destinations routed through the tunnel. Destinations not listed go out the device's regular network.
 *
 * It is really assembled and distributed by Soracom, so the default is automatic (keep overwriting with Soracom's
 * value). It can be edited by hand because a vSIM with regenerated keys cannot know the real array until it connects.
 * While automatic is on, it cannot be edited by hand.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllowedIpsScreen(
    viewModel: VsimViewModel = viewModel(factory = VsimViewModel.Factory),
    sim: SimViewModel = viewModel(factory = SimViewModel.Factory),
    onBack: () -> Unit,
) {
    val activeProfile by viewModel.activeProfile.collectAsStateWithLifecycle()

    val stored by viewModel.storedPeer.collectAsStateWithLifecycle()
    val routes = stored?.allowedIps.orEmpty()
    val auto = activeProfile?.autoAllowedIps == true

    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val showAutoNotice = rememberNotice(stringResource(R.string.allowed_ips_auto_locked))
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }

    // What pulling reads again is Soracom's value. When automatic, that becomes the list as is.
    val loadState by sim.simInfoState.collectAsStateWithLifecycle()

    SettingsPage(
        title = stringResource(R.string.term_allowed_ips),
        onBack = onBack,
        onRefresh = { sim.loadSimInfo() },
        isLoading = loadState is EditState.Running,
        pinned = { frame ->
            AutoUpdateBar(
                checked = auto,
                enabled = activeProfile != null,
                onCheckedChange = viewModel::setAutoAllowedIps,
                modifier = frame,
            )
        },
    ) {
        stage(0) {
            section {
                // A value only parsed from the config saved on the device, so "Loading" is not shown.
                if (routes.isEmpty()) empty(stringResource(R.string.allowed_ips_empty))
                routes.forEach { cidr ->
                    // While left to automatic, rows cannot be edited. Pressing shows the reason.
                    removable(
                        title = cidr,
                        value = null,
                        onEdit = { editing = cidr }.takeUnless { auto },
                        onDelete = { deleting = cidr }.takeUnless { auto },
                        onLocked = showAutoNotice,
                        monospace = true,
                    )
                }
            }
        }

        if (!auto) {
            stage(1) {
                button(label = stringResource(R.string.action_add), onClick = { adding = true }, icon = R.drawable.ic_add)
            }
        }
    }

    // Only the config saved on the device is rewritten. It reconnects after the change.
    editing?.let { cidr ->
        TextEditDialog(
            title = stringResource(R.string.allowed_ips_edit_title),
            label = stringResource(R.string.term_cidr),
            initialValue = cidr,
            supportingText = stringResource(R.string.allowed_ips_edit_hint),
            edit = viewModel,
            onSubmit = { value ->
                viewModel.editServerPeer(allowedIps = routes.map { if (it == cidr) value else it })
            },
            onDismiss = { editing = null },
        )
    }

    if (adding) {
        TextEditDialog(
            title = stringResource(R.string.allowed_ips_add_title),
            label = stringResource(R.string.term_cidr),
            initialValue = "",
            supportingText = stringResource(R.string.allowed_ips_add_hint),
            edit = viewModel,
            confirmLabel = stringResource(R.string.action_add),
            onSubmit = { value -> viewModel.editServerPeer(allowedIps = routes + value) },
            onDismiss = { adding = false },
        )
    }

    deleting?.let { cidr ->
        ConfirmDialog(
            risk = SimRisks.DeleteAllowedIp,
            messageArgs = listOf(cidr),
            confirmLabel = stringResource(R.string.action_delete),
            edit = viewModel,
            onConfirm = { viewModel.editServerPeer(allowedIps = routes - cidr) },
            onDismiss = { deleting = null },
        )
    }
}

/** The main switch for automatic overwriting. It decides whose values are below, so it is not one of the rows. */
@Composable
private fun AutoUpdateBar(
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    // On press, only the switch moves first. Saving and reconnecting start after it finishes moving.
    var shown by remember(checked) { mutableStateOf(checked) }

    InfoTooltip(
        contentDescription = stringResource(R.string.allowed_ips_auto_help),
        body = stringResource(R.string.allowed_ips_auto_help_body, ArcProfile.BOOTSTRAP_ALLOWED_IPS),
        modifier = modifier,
    ) { infoButton ->
        MainSwitchBar(
            title = stringResource(R.string.allowed_ips_auto_label),
            checked = shown,
            enabled = enabled,
            onCheckedChange = { shown = it; onCheckedChange(it) },
            help = infoButton,
        )
    }
}
