package com.olibrauma.dipteracore.ui.settings

import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.pageEmpty
import com.olibrauma.dipteracore.ui.common.TextEditDialog
import com.olibrauma.dipteracore.ui.common.ifConfirmed
import com.olibrauma.dipteracore.ui.common.isFirstRead
import com.olibrauma.dipteracore.ui.viewmodel.SimViewModel

/**
 * The subscriber's information (the metadata service's `/v1/subscriber`), with name, tags, group and termination.
 * Values are listed as is; editable ones open by pressing the row. A different level from "profile" in SORACOM's
 * terms (the ICCID unit).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriberScreen(
    viewModel: SimViewModel = viewModel(factory = SimViewModel.Factory),
    onGroupRequested: () -> Unit,
    onTagsRequested: () -> Unit,
    onDetailRequested: () -> Unit,
    onTerminateRequested: () -> Unit,
    onBack: () -> Unit,
) {
    val stored by viewModel.simInfo.collectAsStateWithLifecycle()
    val reach by viewModel.reach.collectAsStateWithLifecycle()
    val loadState by viewModel.simInfoState.collectAsStateWithLifecycle()
    // The SIM ID never changes for a vSIM, so the previous value is shown even if it cannot be read. The rest can change.
    val info = stored.ifConfirmed(loadState)
    val loading = loadState is EditState.Running
    val firstRead = loadState.isFirstRead(stored)

    var editingName by rememberSaveable { mutableStateOf(false) }
    val guard = rememberWriteGuard(viewModel)


    SettingsPage(
        title = stringResource(R.string.catalog_subscriber_title),
        onBack = onBack,
        onReachChange = { viewModel.loadSimInfo() },
        onRefresh = { viewModel.loadSimInfo() },
        isLoading = loading,
        empty = pageEmpty(reach, SettingsCatalog.subscriber.icon, loadState),
    ) {
        stage(0) {
            // Sections split by "who" (values Soracom decides), "what it is called" (set by people, rewritable), and
            // "cleanup".
            section(stringResource(R.string.about_section_line)) {
                value(stringResource(R.string.term_operator_id), info?.operatorId, firstRead)
                value(stringResource(R.string.term_sim_id), stored?.simId, firstRead)
                chevron(
                    title = stringResource(R.string.term_details),
                    value = stringResource(R.string.about_details_summary),
                    onClick = onDetailRequested,
                )
            }

            section(stringResource(R.string.about_section_manage)) {
                value(
                    title = stringResource(R.string.term_name),
                    value = info?.name ?: if (info != null) stringResource(R.string.about_name_unset) else null,
                    loading = firstRead,
                    onEdit = guard { editingName = true }.takeIf { info != null },
                )
                chevron(
                    title = stringResource(R.string.term_tags),
                    value = info?.userTags?.size?.let { count -> pluralStringResource(R.plurals.count_items, count, count) },
                    onClick = onTagsRequested,
                )
                chevron(
                    title = stringResource(R.string.term_group),
                    value = info?.groupId ?: if (info != null) stringResource(R.string.group_none) else null,
                    onClick = onGroupRequested,
                )
            }

            section(stringResource(R.string.catalog_terminate_title)) {
                chevron(
                    title = stringResource(R.string.catalog_terminate_title),
                    value = stringResource(R.string.about_termination_summary),
                    onClick = onTerminateRequested,
                )
            }
        }
    }

    if (editingName) {
        TextEditDialog(
            title = stringResource(R.string.about_rename_title),
            label = stringResource(R.string.term_name),
            initialValue = info?.name.orEmpty(),
            edit = viewModel,
            onSubmit = { viewModel.updateName(it) },
            onDismiss = { editingName = false },
        )
    }
}
