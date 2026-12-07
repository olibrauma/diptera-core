package com.olibrauma.dipteracore.engine.metadata

import kotlinx.coroutines.CompletableDeferred

/**
 * A fake metadata service. Looks up responses by keys like `"GET /v1/subscriber"`.
 *
 * Endpoints not defined return a non-HTTP failure, as outside the tunnel. [calls] keeps them in arrival order.
 * Endpoints put in [hold] withhold their reply until [release] (to make the endpoint change before the reply).
 */
class FakeMetadataTransport : MetadataTransport {
    val responses = mutableMapOf<String, MetadataResult>()
    val calls = mutableListOf<String>()
    private val held = mutableMapOf<String, CompletableDeferred<Unit>>()

    fun respond(key: String, result: MetadataResult) {
        responses[key] = result
    }

    fun hold(key: String) {
        held[key] = CompletableDeferred()
    }

    fun release(key: String) {
        held.remove(key)?.complete(Unit)
    }

    override suspend fun send(method: String, path: String, jsonBody: String?): MetadataResult {
        val key = "$method $path"
        calls += key
        held[key]?.await()
        return responses[key] ?: MetadataResult.Failure("unreachable")
    }
}
