package com.olibrauma.dipteracore.engine.metadata

import com.olibrauma.dipteracore.engine.concurrent.BackgroundDispatcher
import com.olibrauma.dipteracore.engine.transport.SharedHttpClient
import com.olibrauma.dipteracore.engine.transport.httpFailureText
import com.olibrauma.dipteracore.engine.transport.stringAtMost
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import android.net.Network
import com.olibrauma.dipteracore.engine.tunnel.TunnelNetwork
import com.olibrauma.dipteracore.engine.tunnel.BoundClients
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Client for the Soracom Air metadata service.
 *
 * The metadata service is an API for a SIM to read and write its own information. Calling
 * `/v1/subscriber/...` without authentication does the same as the matching `/v1/subscribers/{imsi}/...`
 * operation, applied to that SIM itself. The IMSI is not (and cannot be) specified, so other SIMs cannot be
 * operated on.
 *
 * Reachable when:
 *  - The Arc tunnel is up (metadata.soracom.io = 100.127.100.127 is inside the AllowedIPs range
 *    100.127.64.0/18)
 *  - "Soracom Air Metadata Service" is enabled in the group settings
 *  - For writes, "Read only" in the same settings is OFF
 *    (while ON, anything but GET returns an error)
 *
 * The sender is [transport]. Defaults to HTTP ([HttpMetadataTransport]).
 */
class MetadataClient(private val transport: MetadataTransport) {

    // ---------------------------------------------------------------- Reads

    /** Gets all of the SIM's own information as JSON. */
    suspend fun getSubscriber(): MetadataResult = execute("GET", "/v1/subscriber")

    /**
     * Gets one part of the SIM's information.
     *
     * Examples: `getSubscriberField("imsi")`, `getSubscriberField("groupId")`,
     * `getSubscriberField("tags")`. For nested values, give the top-level key name, such as `speedClass`.
     */
    suspend fun getSubscriberField(jsonKey: String): MetadataResult =
        execute("GET", "/v1/subscriber.$jsonKey")

    /** Gets the user data set on the group (any text or JSON). Read only. */
    suspend fun getUserData(): MetadataResult = execute("GET", "/v1/userdata")

    /**
     * Gets **the configuration itself** of the group this SIM belongs to.
     *
     * The same content as `configuration` returned by the Soracom API's `Group:getGroup` can be read here
     * without an API key (measured: called both back to back and compared; they matched exactly, with
     * `operatorId` and `groupId` added here). The only API that tells whether Harvest Data is on. How to read
     * it: [com.olibrauma.dipteracore.engine.sim.GroupConfiguration].
     *
     * **Read only. There is no API to change it anywhere** (measured, with read only turned off).
     *
     * | Sent | Response |
     * |---|---|
     * | `GET /v1/subscriber/configuration` | 200 |
     * | `DELETE` same path | 404, no body |
     * | `PUT` same path | 404, no body |
     * | `OPTIONS` same path | 404, no body, no `Allow` header |
     * | `GET,PUT /v1/subscriber/configuration/{namespace}` | 404, no body |
     * | `GET /v1/configuration`, `/v1/configuration/{ns}` | 404 `Resource requested does not exist.` |
     * | `GET /v1/subscriber/configuration.{ns}` (dot notation) | 404, no body |
     *
     * This service routes by **method and path pairs**, and returns 404 with no body when the pair does not
     * exist. A route that exists always returns something: a broken body to `PUT /v1/subscriber/tags` gives
     * 400 `Error decoding json body: …JsonParseException…`, and `DELETE /v1/subscriber/tags/{missing name}`
     * gives 404 `{"code":"SEM0001","message":"No such resource found"}`. A 404 with no body means "no route".
     *
     * So there is nothing equivalent to the Public API's `PUT /v1/groups/{group_id}/configuration/{namespace}`
     * or `DELETE /v1/groups/{group_id}`. Changing the group settings from the device requires an API key and the
     * Public API.
     *
     * **The group's "name" cannot be read from anywhere (measured).** Not by brute force: this service lists
     * its own tree, so it can be enumerated:
     *
     * ```
     * GET /    → v1
     * GET /v1  → subscriber
     *            userdata
     * ```
     *
     * There are only two children, and `/v1/group`, `/v1/groups`, `/v1/group/configuration`, `/v1/operator`
     * and `/v1/operator/groups` all return `404 Resource requested does not exist.` (no route). `.name`,
     * `.tags`, `/name` and `/tags` under `configuration` also return 404 with no body.
     *
     * `/v1/subscriber` leads to the same conclusion. Dot notation **reports whether a key exists**, so it can be
     * checked without reading the response: `.groupId` returns a value, while `.groupName` and `.group` return
     * `404 Specified key does not exist.`. None of the 38 keys in the response is a name either.
     *
     * The name is a **sibling** of `configuration` in `Group:getGroup` (`tags.name`), and there is no API for it.
     * **Two things look like a group name; beware:** `configuration.SoracomHarvest.category.value` is the
     * Harvest category name, and `tags.name` in `/v1/subscriber` is the SIM's name.
     */
    suspend fun getConfiguration(): MetadataResult = execute("GET", "/v1/subscriber/configuration")

    /**
     * Gets the data this SIM sent (stored in Harvest), newest first.
     *
     * The main API's `/v1/subscribers/{imsi}/data` accepts `from`/`to`/`sort`/`last_evaluated_key`, but the
     * metadata service **looks only at `limit`** (measured: with the others added, it always returns the same
     * list from the newest). So going further back means increasing [limit] and fetching again.
     *
     * @param limit How many to fetch. Soracom's maximum is 1000.
     */
    suspend fun getData(limit: Int = DEFAULT_DATA_LIMIT): MetadataResult =
        execute("GET", "/v1/subscriber/data?limit=${limit.coerceIn(1, MAX_DATA_LIMIT)}")

    /**
     * Session history.
     *
     * Each session has `Created` and `Deleted` as separate elements. **The order is by session, not by time**,
     * and the console shows it in this order too. See
     * [com.olibrauma.dipteracore.engine.sim.SessionEvent].
     */
    suspend fun getSessionEvents(): MetadataResult =
        execute("GET", "/v1/subscriber/events/sessions")

    /**
     * GET on any path. Not every path the metadata service exposes is documented, so this is used for
     * connectivity checks and reads that have no wrapper. Cannot be used for writes (always GET).
     */
    suspend fun get(path: String): MetadataResult = execute("GET", path)

    // -------------------------------------------------------- Writes (reversible)

    /** Adds or updates tags. Existing tags with the same name are overwritten; tags not given are kept. */
    suspend fun putTags(tags: List<Tag>): MetadataResult {
        val array = JSONArray()
        tags.forEach { tag ->
            array.put(
                JSONObject().apply {
                    put("tagName", tag.name)
                    put("tagValue", tag.value)
                },
            )
        }
        return execute("PUT", "/v1/subscriber/tags", array.toString())
    }

    /** Deletes one tag. */
    suspend fun deleteTag(tagName: String): MetadataResult {
        return execute("DELETE", "/v1/subscriber/tags/${pathSegment(tagName)}")
    }

    /** Has Soracom ping this SIM. Nothing about the SIM changes. */
    suspend fun downlinkPing(): MetadataResult =
        execute("POST", "/v1/subscriber/downlink/ping")

    /**
     * Checks whether writes are allowed, without changing anything.
     *
     * Ping is a POST, so in a read-only group it is refused with 405 before running. It changes nothing about
     * the SIM, so there is no need to try a real write to find out. On success it even returns the round trip
     * time (measured: `{"success":true, "rtt":"... 9.645 ..."}`), which also shows the tunnel is alive as seen
     * from Soracom.
     */
    suspend fun probeWritable(): MetadataResult = downlinkPing()

    /** Enables termination protection (makes the SIM unable to be terminated). The safe direction. */
    suspend fun disableTermination(): MetadataResult =
        execute("POST", "/v1/subscriber/disable_termination")

    /** Removes the expiry. */
    suspend fun unsetExpiryTime(): MetadataResult =
        execute("POST", "/v1/subscriber/unset_expiry_time")

    // ------------------------------------------------- Writes (interrupt the connection / reversible)

    /**
     * Deletes the current session. Called through the Arc tunnel, it cuts this device's own connection.
     *
     * **Measured (2026-09-11, twice with the same vSIM).**
     *
     * - **No response comes back.** It cuts the very route the request travels, so it always looks like a
     *   timeout here (10 seconds). The response cannot tell success from failure.
     * - It succeeds on Soracom's side. The history shows `Deleted` and the `Created` of a new session timestamped
     *   **60 to 180 ms earlier** (the reversal is a quirk of this API; see
     *   [com.olibrauma.dipteracore.engine.sim.SessionEvent]).
     * - **Reconnection is automatic; nothing needs to be done here.** `ueIpAddress`, `arcServerEndpoint`, the
     *   server and client public keys, and `vpgId` all came back unchanged, so the saved WireGuard config can be
     *   used as is.
     * - The tunnel interface does not stop ([ArcConnectionState] does not change). In the second measurement,
     *   ICMP kept working through the switch, and **only HTTP failed** (the request in flight and the TCP
     *   connection right after it). It could read normally again tens of seconds later.
     *
     * Soracom's docs list three conditions under which the connection config is updated (VPG IP address
     * mapping, starting or stopping use of a VPG with a different rendezvous point, and a failure on Soracom's
     * side). **In those cases, nothing gets through until the WireGuard config is rebuilt.** The measurements
     * above are for cases that match none of them.
     * https://users.soracom.io/ja-jp/docs/arc/reset-virtual-sim-session/
     */
    suspend fun deleteSession(): MetadataResult =
        execute("POST", "/v1/subscriber/delete_session")

    // ------------------------------------------------------ Writes (destructive)

    /**
     * Sets the expiry time and the action on expiry.
     *
     * With [ExpiryAction.TERMINATE], **the SIM is terminated** when it expires, so this is treated as a
     * destructive operation. To use `terminate`, termination protection must first be removed with
     * [enableTermination].
     *
     * @param expiryTimeMillis Expiry time (UNIX time, ms)
     */
    @DestructiveMetadataOperation
    suspend fun setExpiryTime(
        expiryTimeMillis: Long,
        expiryAction: ExpiryAction? = null,
    ): MetadataResult = execute("POST", "/v1/subscriber/set_expiry_time") {
        put("expiryTime", expiryTimeMillis)
        if (expiryAction != null) put("expiryAction", expiryAction.value)
    }

    /**
     * Removes termination protection (makes the SIM able to be terminated).
     * This itself can be undone with [disableTermination], but it satisfies the precondition of [terminate],
     * so it is treated as destructive.
     */
    @DestructiveMetadataOperation
    suspend fun enableTermination(): MetadataResult =
        execute("POST", "/v1/subscriber/enable_termination")

    /**
     * **Terminates the SIM. Cannot be undone.**
     *
     * Requires [enableTermination] first. After termination, this SIM can no longer communicate, and the same
     * SIM cannot be restored.
     */
    @DestructiveMetadataOperation
    suspend fun terminate(): MetadataResult = execute("POST", "/v1/subscriber/terminate")

    /**
     * **Leaves the current group.**
     *
     * All group settings (metadata service, Unified Endpoint, Harvest and so on) are removed, so this metadata
     * service itself stops working the moment it leaves. It cannot be undone from the device. Recovery needs the
     * Soracom console, or an API client with credentials doing the equivalent of [setGroup].
     */
    @DestructiveMetadataOperation
    suspend fun unsetGroup(): MetadataResult = execute("POST", "/v1/subscriber/unset_group")

    /**
     * Changes the group.
     *
     * If the metadata service is off in the destination group, this API can no longer be called. It can be a
     * one-way trip like [unsetGroup], so it is treated as destructive.
     */
    @DestructiveMetadataOperation
    suspend fun setGroup(groupId: String): MetadataResult =
        execute("POST", "/v1/subscriber/set_group") { put("groupId", groupId) }

    // ------------------------------------------------- Any operation (for the list screen)

    /**
     * Sends one request with the given method and path.
     *
     * Used from the metadata service list screen. **No safety judgment lives here.** Which operations may be
     * called is held by the operation catalog ([com.olibrauma.dipteracore.ui.settings.SimOperation]), and the
     * screen asks for confirmation before running. This function sends exactly what it is given.
     *
     * [jsonBody] is **sent as is, without validation.** What a broken body returns is also something this screen
     * should show (400 `Error decoding json body: …`), so it is not tidied here.
     */
    suspend fun call(method: String, path: String, jsonBody: String? = null): MetadataResult =
        execute(method, path, jsonBody)

    // ------------------------------------------------------------------ Internal

    private suspend fun execute(
        method: String,
        path: String,
        buildBody: (JSONObject.() -> Unit),
    ): MetadataResult = execute(method, path, JSONObject().apply(buildBody).toString())

    private suspend fun execute(
        method: String,
        path: String,
        jsonBody: String? = null,
    ): MetadataResult = transport.send(method, path, jsonBody)

    companion object {
        /** The metadata service's host name. Also shown on screen as the destination. */
        const val HOST = "metadata.soracom.io"

        /** Fixed address of [HOST]. Inside Soracom's network, and inside Arc's AllowedIPs. */
        const val ADDRESS = "100.127.100.127"

        /**
         * Default. **Plain HTTP.**
         *
         * This traffic travels only inside Arc's WireGuard tunnel and never leaves it in plain text (the
         * destination 100.127.100.127 is inside Soracom's network and inside AllowedIPs). Adding TLS would put a
         * handshake round trip and certificates on every short GET every 10 seconds, which on a usage-billed vSIM
         * is larger than the payload.
         *
         * Destructive APIs (such as termination) go through the same endpoint. The device runs them only when the
         * user confirms and taps on the termination screen.
         */
        const val BASE_URL_HTTP = "http://$HOST"

        /** For adding TLS, when protection beyond the tunnel is wanted. */
        const val BASE_URL_HTTPS = "https://$HOST"

        /** For environments without DNS. The fixed address of metadata.soracom.io. */
        const val BASE_URL_IP = "http://$ADDRESS"

        /** The maximum count Soracom accepts. */
        const val MAX_DATA_LIMIT = 1000

        /** Default count for [getData]. A little more than one screen. */
        const val DEFAULT_DATA_LIMIT = 30
    }
}

/**
 * One round trip to the metadata service. **Every [MetadataClient] call goes through here.**
 *
 * The real one is [HttpMetadataTransport]. Tests replace it with a fake that returns responses by path.
 */
fun interface MetadataTransport {
    /** For POST/PUT with a null [jsonBody], sends empty JSON. */
    suspend fun send(method: String, path: String, jsonBody: String?): MetadataResult
}

/**
 * A [MetadataTransport] that sends over HTTP.
 *
 * @param baseUrl Defaults to plain HTTP ([MetadataClient.BASE_URL_HTTP]).
 *   Passing [MetadataClient.BASE_URL_HTTPS] uses TLS (which then needs the cleartext permission in
 *   network_security_config.xml).
 */
class HttpMetadataTransport(
    /**
     * The current tunnel's network. **Requests are bound to it** ([TunnelNetwork]). Names resolve to fixed addresses ([com.olibrauma.dipteracore.engine.tunnel.TunnelDns]).
     * Without it, nothing is sent (never sent in plain text over the regular network).
     */
    private val tunnel: () -> Network?,
    private val baseUrl: String = MetadataClient.BASE_URL_HTTP,
    client: OkHttpClient = SharedHttpClient,
) : MetadataTransport {

    /** The client bound to the tunnel's network. Reuses connections ([BoundClients]). */
    private val clients = BoundClients(client, mapOf(MetadataClient.HOST to MetadataClient.ADDRESS))

    /**
     * **Does not throw; returns a failure result instead.** Every request goes through here, so an exception
     * escaping here would leave the caller stuck at "requesting" (for example, a hand-typed path on the send
     * screen that is not a valid URL).
     */
    override suspend fun send(method: String, path: String, jsonBody: String?): MetadataResult =
        withContext(BackgroundDispatcher) {
            try {
                sendOrThrow(method, path, jsonBody)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                MetadataResult.Failure(e.message ?: e.javaClass.simpleName)
            }
        }

    private fun sendOrThrow(method: String, path: String, jsonBody: String?): MetadataResult {
        val body: RequestBody? = when {
            jsonBody != null -> jsonBody.toRequestBody(JSON_MEDIA_TYPE)
            // POST/PUT require a body, so send empty JSON for operations without values
            method == "POST" || method == "PUT" -> EMPTY_JSON.toRequestBody(JSON_MEDIA_TYPE)
            else -> null
        }

        val request = Request.Builder()
            .url(baseUrl + path)
            .method(method, body)
            .build()

        val network = tunnel() ?: return MetadataResult.Failure(NO_TUNNEL)
        return clients.on(network).newCall(request).execute().use { response ->
            val text = response.body?.stringAtMost().orEmpty().trim()
            if (response.isSuccessful) {
                MetadataResult.Success(text)
            } else {
                // The body holds the reason, such as metadata service off or read only
                MetadataResult.Failure(
                    message = httpFailureText(response.code, text),
                    httpStatusCode = response.code,
                )
            }
        }
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
        const val EMPTY_JSON = "{}"

        /** Not sent because there was no tunnel. Treated the same as no response (unreachable). */
        const val NO_TUNNEL = "No tunnel network"
    }
}

/**
 * Encodes for one segment of a URL path (RFC 3986). **Tag names can contain anything**, so `/` is encoded too.
 *
 * [URLEncoder] does HTML form encoding and turns spaces into `+`. A `+` in a path is a literal character, so
 * deleting "my tag" would try to delete "my+tag". Spaces become `%20`.
 */
fun pathSegment(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
