package com.olibrauma.dipteracore.ui.settings

import com.olibrauma.dipteracore.ui.common.rememberFormCheck
import com.olibrauma.dipteracore.ui.common.focusOn
import com.olibrauma.dipteracore.ui.common.missingText

import com.olibrauma.dipteracore.ui.common.ifConfirmed
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.sim.SimInfo
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.pageEmpty
import com.olibrauma.dipteracore.ui.common.SettingsDialog
import com.olibrauma.dipteracore.ui.viewmodel.SimViewModel

/** Listing, adding and removing tags. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagsScreen(viewModel: SimViewModel = viewModel(factory = SimViewModel.Factory), onBack: () -> Unit) {
    val stored by viewModel.simInfo.collectAsStateWithLifecycle()
    val reach by viewModel.reach.collectAsStateWithLifecycle()
    val loadState by viewModel.simInfoState.collectAsStateWithLifecycle()
    // All of these can change on Soracom's side. Not shown if they could not be confirmed.
    val info = stored.ifConfirmed(loadState)

    var adding by rememberSaveable { mutableStateOf(false) }
    var editingKey by rememberSaveable { mutableStateOf<String?>(null) }
    val guard = rememberWriteGuard(viewModel)
    // A removed tag can be added again, so it is removed right away without confirming. Failure is shown in a snackbar.
    val write = rememberDirectWrite(viewModel)

    SettingsPage(
        title = stringResource(R.string.term_tags),
        onBack = onBack,
        onReachChange = { if (info == null) viewModel.loadSimInfo() },
        onRefresh = { viewModel.loadSimInfo() },
        isLoading = loadState is EditState.Running,
        empty = pageEmpty(reach, SettingsCatalog.subscriber.icon, loadState),
    ) {
        stage(0) {
            // The name is treated as a separate concept, so it is not shown here.
            val tags = info?.userTags.orEmpty().toList().sortedBy { it.first }
            section {
                if (tags.isEmpty()) {
                    empty(
                        known = info != null,
                        loading = loadState is EditState.Running,
                        none = stringResource(R.string.tags_empty),
                    )
                }
                tags.forEach { (key, value) ->
                    removable(
                        title = key,
                        value = value,
                        onEdit = guard { editingKey = key },
                        onDelete = guard { write { viewModel.deleteTag(key) } },
                    )
                }
            }

            button(
                label = stringResource(R.string.tags_add),
                onClick = guard { adding = true },
                icon = R.drawable.ic_add,
            )
        }
    }

    if (adding) {
        KeyValueDialog(
            title = stringResource(R.string.tags_add),
            initialKey = "",
            initialValue = "",
            keyEditable = true,
            viewModel = viewModel,
            onSubmit = { k, v -> viewModel.putTag(k, v) },
            onDismiss = { adding = false },
            // Letting users create a name tag would rewrite the "name" behind their back and confuse them.
            reservedKeys = setOf(SimInfo.NAME_TAG),
        )
    }

    editingKey?.let { key ->
        KeyValueDialog(
            title = stringResource(R.string.tags_edit_title),
            initialKey = key,
            initialValue = info?.tags?.get(key).orEmpty(),
            keyEditable = false,
            viewModel = viewModel,
            onSubmit = { k, v -> viewModel.putTag(k, v) },
            onDismiss = { editingKey = null },
        )
    }
}

@Composable
private fun KeyValueDialog(
    title: String,
    initialKey: String,
    initialValue: String,
    keyEditable: Boolean,
    viewModel: SimViewModel = viewModel(factory = SimViewModel.Factory),
    onSubmit: (String, String) -> Unit,
    onDismiss: () -> Unit,
    reservedKeys: Set<String> = emptySet(),
) {
    var key by rememberSaveable { mutableStateOf(initialKey) }
    var value by rememberSaveable { mutableStateOf(initialValue) }
    val keyReserved = key.trim() in reservedKeys
    val check = rememberFormCheck()
    val problems = buildList {
        if (key.isBlank() || keyReserved) add(KeyField)
        if (value.isBlank()) add(ValueField)
    }

    SettingsDialog(
        title = title,
        confirmLabel = stringResource(R.string.action_save),
        onConfirm = { onSubmit(key.trim(), value.trim()) },
        onDismiss = onDismiss,
        edit = viewModel,
        check = check,
        problems = problems,
    ) { running ->
        val keyMissing = check.error(KeyField, problems) && !keyReserved
        val valueMissing = check.error(ValueField, problems)
        OutlinedTextField(
            value = key,
            onValueChange = { key = it },
            label = { Text(stringResource(R.string.tags_key)) },
            singleLine = true,
            enabled = keyEditable && !running,
            // An unusable name is shown before pressing (the typed text is the reason).
            isError = keyReserved || keyMissing,
            supportingText = if (keyReserved) {
                { Text(stringResource(R.string.tags_key_reserved, key.trim())) }
            } else {
                missingText(keyMissing)
            },
            modifier = Modifier.fillMaxWidth().focusOn(check, KeyField),
        )
        OutlinedTextField(
            value = value,
            onValueChange = { value = it },
            label = { Text(stringResource(R.string.tags_value)) },
            singleLine = true,
            enabled = !running,
            isError = valueMissing,
            supportingText = missingText(valueMissing),
            modifier = Modifier.fillMaxWidth().focusOn(check, ValueField),
        )
    }
}

/** The keys of [KeyValueDialog]'s fields ([com.olibrauma.dipteracore.ui.common.FormCheck]). */
private const val KeyField = "key"
private const val ValueField = "value"
