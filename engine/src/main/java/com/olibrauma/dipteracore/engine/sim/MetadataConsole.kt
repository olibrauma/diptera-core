package com.olibrauma.dipteracore.engine.sim

import com.olibrauma.dipteracore.engine.metadata.MetadataClient
import com.olibrauma.dipteracore.engine.metadata.MetadataResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Calls metadata service operations one at a time. **For the "Metadata service" screen in settings, which checks how the endpoints behave.**
 * Does not write to what is known about the SIM ([SimRepository]).
 *
 * Shows only results for the current endpoint. When the endpoint changes ([SimKnowledge.forget]), they are cleared,
 * and late responses to requests sent to the previous endpoint are not written.
 */
class MetadataConsole(
    private val client: MetadataClient,
    private val known: SimKnowledge,
    private val scope: CoroutineScope,
    /** Whether it may send ([SimRepository.canCall]). */
    private val canSend: () -> Boolean,
) {
    /** The results, and the generation of the endpoint they were collected for. */
    private val results = MutableStateFlow(known.currentEpoch() to emptyMap<String, MetadataCallState>())

    /** Results of operations called on the metadata service list screen, by operation id. */
    val metadataResults: StateFlow<Map<String, MetadataCallState>> =
        combine(results, known.epoch) { (epoch, map), now -> if (epoch == now) map else emptyMap() }
            .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /**
     * Runs one metadata service operation. **Not limited to reads.**
     *
     * Asking for confirmation before anything other than a read is the screen's job; this only sends.
     *
     * @param id The name to look the result up by (the screen's operation id).
     * @param method An HTTP method such as `GET` or `PUT`.
     * @param path The path actually called. The screen fills placeholders like `{tag_name}` before passing it.
     * @param body The body for POST/PUT. If null, empty JSON is sent.
     */
    fun runMetadataOperation(id: String, method: String, path: String, body: String?) {
        if (path.isBlank()) return
        if (metadataResults.value[id] is MetadataCallState.Running) return
        val epoch = known.currentEpoch()
        if (!canSend()) {
            put(epoch, id, MetadataCallState.NotSent)
            return
        }

        put(epoch, id, MetadataCallState.Running)
        scope.launch {
            val state = when (val result = client.call(method, path, body)) {
                // **Not reformatted.** This screen checks how the endpoint behaves, and needs exactly what was received
                // more than readability. Rebuilding the JSON would make the key order and whitespace ours, and it
                // would no longer be evidence of "what the server returned".
                is MetadataResult.Success -> MetadataCallState.Success(result.body)
                is MetadataResult.Failure -> MetadataCallState.Failure(result.message)
            }
            put(epoch, id, state)
        }
    }

    /** Writes the result for [id] if the endpoint of [epoch] is still the current one. */
    private fun put(epoch: Int, id: String, state: MetadataCallState) {
        if (!known.isCurrent(epoch)) return
        val (resultsEpoch, map) = results.value
        results.value = epoch to (if (resultsEpoch == epoch) map else emptyMap()) + (id to state)
    }
}
