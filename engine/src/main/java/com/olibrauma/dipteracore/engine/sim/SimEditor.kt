package com.olibrauma.dipteracore.engine.sim

import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.problem.launchEdit
import com.olibrauma.dipteracore.engine.metadata.DestructiveMetadataOperation
import com.olibrauma.dipteracore.engine.metadata.ExpiryAction
import com.olibrauma.dipteracore.engine.metadata.MetadataClient
import com.olibrauma.dipteracore.engine.metadata.MetadataResult
import com.olibrauma.dipteracore.engine.metadata.Tag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Writes to the current SIM. **Name, tags, group, session, expiry, termination.**
 *
 * Its state is kept apart from the reading side ([SimRepository]). When a write succeeds, the reading side is
 * asked to fetch again the details shown on screen.
 */
class SimEditor(
    private val client: MetadataClient,
    private val sim: SimRepository,
    private val scope: CoroutineScope,
) {
    private val _editState = MutableStateFlow<EditState>(EditState.Idle)

    /** Progress of writes. */
    val editState: StateFlow<EditState> = _editState.asStateFlow()

    /** Changes the name. Actually an update to the `name` tag. */
    fun updateName(newName: String) = runEdit {
        client.putTags(listOf(Tag(SimInfo.NAME_TAG, newName)))
    }

    /** Adds or updates one tag. */
    fun putTag(key: String, value: String) = runEdit {
        client.putTags(listOf(Tag(key, value)))
    }

    /** Deletes one tag. */
    fun deleteTag(key: String) = runEdit {
        client.deleteTag(key)
    }

    /**
     * Changes the group.
     *
     * If the metadata service is off in the destination group, nothing can be done from this screen afterwards.
     * Called only after the UI shows a warning and asks for explicit confirmation.
     *
     * **Soracom rejects a group ID that does not exist (measured).** It fails with SEM0095 and the group does not
     * change. So even sending unvalidated input cannot strand it in a nonexistent group.
     */
    @OptIn(DestructiveMetadataOperation::class)
    fun updateGroup(groupId: String) = runEdit {
        client.setGroup(groupId)
    }

    /**
     * Ends the current session. **Soracom reconnects automatically.**
     *
     * Not run through [runEdit]. That waits for a response and shows success or failure, but this request **gets no
     * response:** it cuts the very route the request travels, so it always times out (measured; see
     * [MetadataClient.deleteSession]). Showing that as a failure would report failure when it succeeded.
     *
     * Instead, it waits a little after sending and reads again. A new session in the response is the proof of success.
     */
    @OptIn(DestructiveMetadataOperation::class)
    fun deleteSession() {
        scope.launch {
            runCatching { client.deleteSession() }
            // HTTP fails during the switch (measured: back within tens of seconds).
            // Read again after it is back. If that fails, the screen stays as is, and pulling fixes it.
            delay(SESSION_RESET_SETTLE_MILLIS)
            sim.loadSimInfo()
            sim.loadSessionEvents()
        }
    }

    /**
     * Leaves the current group.
     *
     * Leaving removes all group settings (metadata service, Unified Endpoint and so on), and this API stops
     * working too. It cannot be undone from the device. Called only after the UI states the consequences and gets
     * explicit consent.
     */
    @OptIn(DestructiveMetadataOperation::class)
    fun leaveGroup() = runEdit {
        client.unsetGroup()
    }

    /**
     * Sets the expiry time and the action on expiry.
     *
     * The API takes the time and the action together; the action alone cannot be changed (omitting it resets it to
     * null on Soracom's side). So the UI makes it one operation too.
     */
    @OptIn(DestructiveMetadataOperation::class)
    fun updateExpiry(millis: Long, action: ExpiryAction?) = runEdit {
        client.setExpiryTime(millis, action)
    }

    /** Removes the expiry. The expiry action no longer runs either. */
    fun clearExpiryTime() = runEdit {
        client.unsetExpiryTime()
    }

    /**
     * Turns termination protection on or off.
     *
     * [protect] true is the protecting side (`disable_termination` in Soracom's API). Turning it off satisfies the
     * precondition for termination, so the UI asks for explicit confirmation before calling it.
     */
    @OptIn(DestructiveMetadataOperation::class)
    fun setTerminationProtection(protect: Boolean) = runEdit {
        if (protect) client.disableTermination() else client.enableTermination()
    }

    /**
     * **Terminates the SIM. Cannot be undone.**
     *
     * After termination, this vSIM can no longer communicate, and it cannot be brought back. Called only after the
     * UI lists the consequences and gets explicit consent.
     */
    @OptIn(DestructiveMetadataOperation::class)
    fun terminateSubscriber() = runEdit {
        client.terminate()
    }

    private fun runEdit(block: suspend () -> MetadataResult) = _editState.launchEdit(
        scope,
        work = block,
        stateOf = { result ->
            when (result) {
                is MetadataResult.Success -> EditState.Success
                is MetadataResult.Failure -> result.asEditState()
            }
        },
        // If something was rewritten, fetch the SIM details shown on screen again.
        then = { result -> if (result is MetadataResult.Success) sim.loadSimInfo() },
    )

    /** Keeps the previous result from carrying over when a dialog closes or opens. */
    fun resetEditState() {
        _editState.value = EditState.Idle
    }

    private companion object {
        /** The wait between ending the session and reading again. Measured: HTTP comes back within tens of seconds. */
        const val SESSION_RESET_SETTLE_MILLIS = 20_000L
    }
}
