package com.olibrauma.dipteracore

import com.olibrauma.dipteracore.engine.edition.EditionState
import com.olibrauma.dipteracore.engine.edition.Edition
import com.olibrauma.dipteracore.engine.sending.BackgroundSending
import com.olibrauma.dipteracore.engine.vsim.InMemoryProfileStore
import com.olibrauma.dipteracore.engine.vsim.VsimSource
import com.olibrauma.dipteracore.engine.vsim.ProfileStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Diptera Core. **One vSIM, held in memory, and sending only while the screen is open.**
 *
 * The storage is fixed from the start, so there is nothing to wait for. It has no way to keep sending
 * in the background, so sending pauses when the app moves to the background.
 */
class CoreEdition : Edition {
    override val state: StateFlow<EditionState> =
        MutableStateFlow(EditionState(vsims = VsimSource(InMemoryProfileStore()))).asStateFlow()
}
