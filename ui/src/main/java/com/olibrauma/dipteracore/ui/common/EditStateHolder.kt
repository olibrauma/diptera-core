package com.olibrauma.dipteracore.ui.common

import com.olibrauma.dipteracore.engine.problem.EditState
import kotlinx.coroutines.flow.StateFlow

/**
 * Holds a write's progress. **Edit dialogs ([SettingsDialog] and so on) look only at this.**
 * Shared components do not know the screen layer (view models). The view model implements this and passes it.
 */
interface EditStateHolder {
    val editState: StateFlow<EditState>
    fun resetEditState()
}
