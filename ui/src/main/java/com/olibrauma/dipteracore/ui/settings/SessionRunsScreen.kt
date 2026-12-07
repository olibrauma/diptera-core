package com.olibrauma.dipteracore.ui.settings

import com.olibrauma.dipteracore.ui.common.rememberDateTimeFormatter
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.sim.SessionRun
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.pageEmpty
import com.olibrauma.dipteracore.ui.common.recordsFailure
import com.olibrauma.dipteracore.ui.common.LoadFailedState
import com.olibrauma.dipteracore.ui.common.ifConfirmed
import com.olibrauma.dipteracore.ui.common.loadFailedHint
import com.olibrauma.dipteracore.ui.viewmodel.SimViewModel

/**
 * Session history. The received array splits each session into two elements, Created and Deleted, so they are grouped
 * by sessionId into one card each ([SessionCard]). No date headings (the card's name comes from the date).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionRunsScreen(
    viewModel: SimViewModel = viewModel(factory = SimViewModel.Factory),
    onBack: () -> Unit,
    title: String = stringResource(R.string.session_recent),
) {
    val events by viewModel.sessionEvents.collectAsStateWithLifecycle()
    val reach by viewModel.reach.collectAsStateWithLifecycle()
    val loadState by viewModel.sessionEventsState.collectAsStateWithLifecycle()
    val stored by viewModel.arcConnection.collectAsStateWithLifecycle()
    val simInfoState by viewModel.simInfoState.collectAsStateWithLifecycle()
    val info = stored.ifConfirmed(simInfoState)

    // Show everything known, including the live one. History returns only the past 32 days, and the current one and the
    // one before can fall outside it, so they are added then. It is not everything, so it is titled "Recent".
    val runs = remember(events, info) { SessionRun.withSubscriber(SessionRun.of(events.orEmpty()), info) }

    val formatDateTime = rememberDateTimeFormatter()

    val loading = loadState is EditState.Running
    val listFailure = recordsFailure(reach, loadState, simInfoState).takeIf { runs.isNotEmpty() }


    SettingsPage(
        title = title,
        onBack = onBack,
        onReachChange = {
            if (info == null) viewModel.loadSimInfo()
            viewModel.loadSessionEvents()
        },
        onRefresh = { viewModel.loadSimInfo(); viewModel.loadSessionEvents() },
        isLoading = loading,
        // Ended sessions never change, so if it is only temporarily unreadable, what was read before stays.
        empty = pageEmpty(reach, SettingsCatalog.currentSession.icon, loadState, simInfoState, keepsRecords = runs.isNotEmpty()),
    ) {
        if (runs.isEmpty()) {
            stage(0) {
                // If disconnected and not asked, do not show "none" even from a previous response.
                section {
                    empty(
                        known = events != null && loadState !is EditState.Offline,
                        loading = events == null && loading,
                        none = stringResource(R.string.empty_none),
                    )
                }
            }
        }

        rowList(runs, key = { _, run -> run.cardKey }) { _, run, shapes ->
            SessionCard(
                shape = shapes.shape,
                run = run,
                startedAt = run.startedAtMillis
                    ?.let { formatDateTime(it) }
                    ?: run.createdTime,
                endedAt = run.endedAtMillis
                    ?.let { formatDateTime(it) },
            )
        }

        // History returns 32 days, but the current and previous ones appear even if older. It cannot be fully described
        // in days, so it only says some may not appear.
        if (runs.isNotEmpty()) {
            stage(1) {
                note(stringResource(R.string.session_recent_note))
            }
        }

        // A read failure while keeping what was read before. Shown below the list, like home's list.
        listFailure?.let { problem ->
            stage(2) {
                block { LoadFailedState(problem.loadFailedHint()) }
            }
        }
    }
}

/** The key that tracks cards. A session ID points to exactly one card. */
internal val SessionRun.cardKey: String get() = sessionId.orEmpty()


