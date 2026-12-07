package com.olibrauma.dipteracore.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.sim.MetadataAccess
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.LocalMessages
import com.olibrauma.dipteracore.ui.common.rememberNotice
import com.olibrauma.dipteracore.ui.common.failureText
import com.olibrauma.dipteracore.ui.common.EditStateHolder
import com.olibrauma.dipteracore.ui.viewmodel.SimViewModel

/**
 * A gate that keeps write forms from opening in a read-only group. Rather than being refused after writing and pressing,
 * a snackbar shows the moment it is touched. It blocks only when [MetadataAccess.READ_ONLY] is known.
 */
internal class WriteGuard(private val blocked: Boolean, private val warn: () -> Unit) {
    /** Wraps what happens on press. In a form that can be passed directly to a row's `onEdit`. */
    operator fun invoke(action: () -> Unit): () -> Unit = { run(action) }

    /** Lets one call through on the spot. For callers that take an argument, like switches. */
    fun run(action: () -> Unit) {
        if (blocked) warn() else action()
    }
}

/** This screen's gate. */
@Composable
internal fun rememberWriteGuard(viewModel: SimViewModel = viewModel(factory = SimViewModel.Factory)): WriteGuard {
    val access by viewModel.metadataAccess.collectAsStateWithLifecycle()
    val showReadOnlyNotice = rememberNotice(stringResource(R.string.write_read_only))
    return remember(access, showReadOnlyNotice) { WriteGuard(blocked = access == MetadataAccess.READ_ONLY, warn = showReadOnlyNotice) }
}

/**
 * A function that sends writes not made through a dialog (switches and so on). **Failures are shown in a snackbar.**
 *
 * Every write that changes the vSIM's state is a one-time event whose result appears right when pressed. Kept on screen
 * as a frame, it could not be told apart from a read failure, and the frame's "Retry" would only reread, not redo the
 * write. Writes from dialogs show failures inside the dialog (it stays open and can retry there), so they do not go
 * through this.
 */
@Composable
internal fun rememberDirectWrite(edit: EditStateHolder): (() -> Unit) -> Unit {
    val state by edit.editState.collectAsStateWithLifecycle()
    val messages = LocalMessages.current
    val failure = state.failureText()
    var waiting by remember { mutableStateOf(false) }

    LaunchedEffect(state, waiting) {
        if (!waiting) return@LaunchedEffect
        when (state) {
            is EditState.Failure -> {
                failure?.let(messages::show)
                edit.resetEditState()
                waiting = false
            }
            EditState.Success -> {
                edit.resetEditState()
                waiting = false
            }
            else -> Unit
        }
    }
    return remember(edit) {
        { write ->
            waiting = true
            write()
        }
    }
}
