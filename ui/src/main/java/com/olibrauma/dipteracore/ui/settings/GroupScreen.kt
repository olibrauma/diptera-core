package com.olibrauma.dipteracore.ui.settings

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
import com.olibrauma.dipteracore.engine.sim.GroupConfiguration
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.pageEmpty
import com.olibrauma.dipteracore.ui.common.ConfirmDialog
import com.olibrauma.dipteracore.ui.common.TextEditDialog
import com.olibrauma.dipteracore.ui.common.ifConfirmed
import com.olibrauma.dipteracore.ui.common.isFirstRead
import com.olibrauma.dipteracore.ui.viewmodel.SimViewModel

/** The group screen. Changing and leaving are not packed into one dialog but split into rows at the entry point. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupScreen(
    viewModel: SimViewModel = viewModel(factory = SimViewModel.Factory),
    onUserDataRequested: () -> Unit,
    onBack: () -> Unit,
) {
    val stored by viewModel.simInfo.collectAsStateWithLifecycle()
    val reach by viewModel.reach.collectAsStateWithLifecycle()
    val loadState by viewModel.simInfoState.collectAsStateWithLifecycle()
    // All of these can change on Soracom's side. Not shown if they could not be confirmed.
    val info = stored.ifConfirmed(loadState)
    val configuration by viewModel.groupConfiguration.collectAsStateWithLifecycle()
    val configurationState by viewModel.groupConfigurationState.collectAsStateWithLifecycle()
    val loading = loadState is EditState.Running
    val firstRead = loadState.isFirstRead(stored)

    var editingGroup by rememberSaveable { mutableStateOf(false) }
    val guard = rememberWriteGuard(viewModel)
    var leavingGroup by rememberSaveable { mutableStateOf(false) }


    // Flattened into rows only once after receiving. If the shape is unreadable, the received body is shown as is.
    val configurationSections = remember(configuration) {
        configuration?.let { GroupConfiguration.sections(it) }
    }
    // User data has no fixed length or shape, so it is not a row but placed on a screen one level down.
    val userData = remember(configuration) {
        configuration?.let { GroupConfiguration.userData(it) }
    }

    SettingsPage(
        title = stringResource(R.string.term_group),
        onBack = onBack,
        onReachChange = {
            if (info == null) viewModel.loadSimInfo()
            viewModel.loadGroupConfiguration()
        },
        onRefresh = { viewModel.loadSimInfo(); viewModel.loadGroupConfiguration() },
        isLoading = loading,
        empty = pageEmpty(reach, SettingsCatalog.subscriber.icon, loadState, configurationState),
    ) {
        stage(0) {

            section(stringResource(R.string.group_section_membership)) {
                value(
                    title = stringResource(R.string.term_group_id),
                    value = info?.groupId ?: if (info != null) stringResource(R.string.group_none) else null,
                    loading = firstRead,
                    monospace = true,
                    onEdit = guard { editingGroup = true }.takeIf { info != null },
                )
            }
            // The leave button is right below the membership, so its position does not move with the amount of settings below.
            if (info?.groupId != null) {
                button(
                    label = stringResource(R.string.group_leave),
                    onClick = guard { leavingGroup = true },
                    destructive = SimRisks.LeaveGroup.destructive,
                )
            }

            // What the group has set. What is listed differs per group, so sections and rows are built from the response.
            if (configurationSections.isNullOrEmpty()) {
                section(stringResource(R.string.group_configuration)) {
                    empty(
                        known = configuration != null,
                        loading = configurationState is EditState.Running,
                        // Received but not made into rows means unreadable; made into rows and empty means none.
                        none = stringResource(
                            if (configurationSections == null) R.string.group_configuration_unreadable else R.string.empty_none,
                        ),
                    )
                }
            } else {
                configurationSections.forEach { configSection ->
                    section(configSection.title ?: stringResource(R.string.group_section_other)) {
                        configSection.rows.forEach { (name, text) ->
                            value(name, text, monospace = true)
                        }
                        if (configSection.title == AIR_TITLE && userData != null) {
                            // How it is stored is shown at the top of the screen one level down.
                            chevron(
                                title = GroupConfiguration.USER_DATA,
                                value = null,
                                onClick = onUserDataRequested,
                            )
                        }
                    }
                }
            }
        }
    }

    if (editingGroup) {
        TextEditDialog(
            title = stringResource(R.string.group_change_title),
            label = stringResource(R.string.term_group_id),
            initialValue = info?.groupId.orEmpty(),
            supportingText = stringResource(SimRisks.SetGroup.message),
            confirmLabel = stringResource(R.string.group_change_confirm),
            edit = viewModel,
            onSubmit = { viewModel.updateGroup(it) },
            onDismiss = { editingGroup = false },
            destructive = SimRisks.SetGroup.destructive,
        )
    }

    if (leavingGroup) {
        LeaveGroupDialog(
            viewModel = viewModel,
            onDismiss = { leavingGroup = false },
        )
    }
}

/** The heading of the section that adds user data rows. The notation [GroupConfiguration.sections] produces. */
private const val AIR_TITLE = "Soracom Air"

/** Confirmation of leaving the group. Like unregistering a vSIM, one sentence says what happens. */
@Composable
internal fun LeaveGroupDialog(viewModel: SimViewModel = viewModel(factory = SimViewModel.Factory), onDismiss: () -> Unit) = ConfirmDialog(
    risk = SimRisks.LeaveGroup,
    confirmLabel = stringResource(R.string.leave_group_confirm),
    edit = viewModel,
    onConfirm = { viewModel.leaveGroup() },
    onDismiss = onDismiss,
)
