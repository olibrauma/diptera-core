package com.olibrauma.dipteracore.ui.settings

import com.olibrauma.dipteracore.ui.common.CodeBlock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.sim.GroupConfiguration
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.pageEmpty
import com.olibrauma.dipteracore.ui.viewmodel.SimViewModel
import org.json.JSONArray

/**
 * The group's user data. If saved as JSON, it is flattened into rows like the group settings; if a string, it is shown
 * as received. JSON whose top level is an array has nothing to name rows with, so it is shown indented with the reason
 * stated. [GroupConfiguration.userData] makes the decision.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserDataScreen(viewModel: SimViewModel = viewModel(factory = SimViewModel.Factory), onBack: () -> Unit) {
    val configuration by viewModel.groupConfiguration.collectAsStateWithLifecycle()
    val reach by viewModel.reach.collectAsStateWithLifecycle()
    val loadState by viewModel.groupConfigurationState.collectAsStateWithLifecycle()
    val loading = loadState is EditState.Running


    val userData = remember(configuration) {
        configuration?.let { GroupConfiguration.userData(it) }
    }
    // No reordering (JSONObject keeps insertion order).
    val rows = remember(userData) {
        (userData as? GroupConfiguration.UserData.Structured)
            ?.takeIf { !it.array }
            ?.let { GroupConfiguration.flatten(it.json) }
            ?.takeIf { it.isNotEmpty() }
    }
    val text = remember(userData) {
        when (userData) {
            is GroupConfiguration.UserData.Text -> userData.text
            is GroupConfiguration.UserData.Structured -> runCatching {
                JSONArray(userData.json).toString(JSON_INDENT)
            }.getOrDefault(userData.json)
            null -> null
        }
    }

    SettingsPage(
        title = GroupConfiguration.USER_DATA,
        onBack = onBack,
        onReachChange = { if (configuration == null) viewModel.loadGroupConfiguration() },
        onRefresh = { viewModel.loadGroupConfiguration() },
        isLoading = loading,
        empty = pageEmpty(reach, SettingsCatalog.subscriber.icon, loadState),
    ) {
        stage(0) {
            // Show first what it was recognized as, so having no rows does not look like "could not read".
            userData?.let {
                section {
                    value(stringResource(R.string.user_data_json_hint), it.savedAsJson.toString(), monospace = true)
                }
            }

            when {
                rows != null -> section {
                    rows.forEach { (name, text) -> value(name, text, monospace = true) }
                }
                text != null -> block { CodeBlock(text, scrollable = true) }
                else -> section {
                    empty(
                        known = configuration != null,
                        loading = loading,
                        none = stringResource(R.string.empty_none),
                    )
                }
            }

            // Why it could not be made into rows. Needed only for arrays.
            if (userData is GroupConfiguration.UserData.Structured && userData.array) {
                note(stringResource(R.string.user_data_array_as_json))
            }
        }
    }
}

private const val JSON_INDENT = 2
