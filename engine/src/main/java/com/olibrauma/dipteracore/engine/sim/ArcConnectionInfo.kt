package com.olibrauma.dipteracore.engine.sim

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * The values Soracom returns about the Arc tunnel. Built from `arcSessionStatus` and `sessionStatus` in
 * `/v1/subscriber`.
 *
 * The WireGuard config on the device is from when the QR code was scanned, and does not follow on its own if
 * Soracom replaces the server's public key or endpoint. These values are compared with it, and if they differ,
 * the saved config is rewritten.
 */
data class ArcConnectionInfo(
    /** The IP assigned to this vSIM. For Arc, it is in the session, not in `ipAddress`. */
    val ueIpAddress: String?,
    val dnsServers: List<String>,
    /** The current session's ID. The key that ties which entry in the history is "now". */
    val sessionId: String?,
    /**
     * This device's outbound IP as seen by Soracom.
     *
     * **Not present for sessions through a VPG.** [gatewayPrivateIpAddress] comes instead (measured: in the same
     * SIM's history, elements with only one of them appeared side by side).
     */
    val gatewayPublicIpAddress: String?,
    /** The internal IP of the gateway on the VPG side. Not present for sessions that do not go through a VPG. */
    val gatewayPrivateIpAddress: String?,
    /** The VPG that terminated this session. */
    val vpgId: String?,
    val region: String?,
    /**
     * Whether the session is alive on Soracom's side. **Not shown on screen.**
     *
     * The `sessionStatus` that has this value comes from the metadata service, whose endpoint exists only inside the
     * tunnel. **Being able to read it means the session is alive**, so there is no situation where it returns
     * `false`. Showing it would always say "Online".
     *
     * It is kept to mirror the shape of the response. If you want to add it as a row, first check whether `false`
     * can ever be observed.
     */
    val online: Boolean?,
    /**
     * The session's `lastUpdatedAt`.
     *
     * The name says "updated", but it does not move. Measured: it stayed at the value from 134 ms after the session
     * started and did not change once in nearly two days (`lastUpdatedAt` = 21:25:15.895, history `Created` =
     * 21:25:15.761, checked two days later). Not a heartbeat; effectively the session's start time. **The same as
     * [Started] on the card.**
     *
     * When the current session falls out of the history window (32 days), this is shown as the start time
     * ([SessionRun.current]).
     */
    val lastUpdatedAtMillis: Long?,
    val serverEndpoint: String?,
    val serverPublicKey: String?,
    val clientPublicKey: String?,
    /** Destinations routed through the tunnel. Covers Soracom's services. */
    val allowedIps: List<String>,
    /**
     * A JSON array of the captured `sessionStatus` and `arcSessionStatus`, as received. Shown on the back of the
     * card when making a card for a current session not in the history ([SessionRun.current]).
     */
    val sessionRaw: String = "[]",
    /**
     * The previous session (`previousSession`). Null if none.
     *
     * The history returns only the last 32 days, so the one that fell out of it is captured from here
     * ([SessionRun.withSubscriber]).
     */
    val previousSession: SessionRun? = null,
) {
    companion object {
        fun parse(json: String): ArcConnectionInfo? = try {
            val o = JSONObject(json)
            val session = o.optJSONObject("sessionStatus")
            val arc = o.optJSONObject("arcSessionStatus")
            // Without arcSessionStatus, it is not an Arc vSIM (= there are no values to show on this screen)
            if (arc == null && session == null) {
                null
            } else {
                ArcConnectionInfo(
                    ueIpAddress = session?.nullableString("ueIpAddress")
                        ?: arc?.nullableString("arcClientPeerIpAddress"),
                    dnsServers = session?.stringList("dnsServers").orEmpty(),
                    sessionId = arc?.nullableString("sessionId")
                        ?: session?.nullableString("sessionId"),
                    gatewayPublicIpAddress = arc?.nullableString("gatewayPublicIpAddress")
                        ?: session?.nullableString("gatewayPublicIpAddress"),
                    gatewayPrivateIpAddress = arc?.nullableString("gatewayPrivateIpAddress")
                        ?: session?.nullableString("gatewayPrivateIpAddress"),
                    vpgId = arc?.nullableString("vpgId") ?: session?.nullableString("vpgId"),
                    region = arc?.optJSONObject("placement")?.nullableString("region")
                        ?: session?.optJSONObject("placement")?.nullableString("region"),
                    online = session?.let { if (it.isNull("online")) null else it.optBoolean("online") },
                    lastUpdatedAtMillis = arc?.nullableLong("lastUpdatedAt")
                        ?: session?.nullableLong("lastUpdatedAt"),
                    serverEndpoint = arc?.nullableString("arcServerEndpoint"),
                    serverPublicKey = arc?.nullableString("arcServerPeerPublicKey"),
                    clientPublicKey = arc?.nullableString("arcClientPeerPublicKey")
                        ?: o.nullableString("arcClientPeerPublicKey"),
                    allowedIps = arc?.stringList("arcAllowedIPs").orEmpty(),
                    sessionRaw = JSONArray(listOfNotNull(session, arc)).toString(),
                    previousSession = o.optJSONObject("previousSession")?.let(::previousRun),
                )
            }
        } catch (e: JSONException) {
            null
        }

        /** `previousSession` is one ended session. Has the creation and deletion times (ms). */
        private fun previousRun(o: JSONObject): SessionRun? {
            val id = o.nullableString("sessionId") ?: return null
            return SessionRun(
                sessionId = id,
                startedAtMillis = o.nullableLong("createdTime"),
                endedAtMillis = o.nullableLong("deletedTime"),
                createdTime = null,
                ueIpAddress = o.nullableString("ueIpAddress"),
                gatewayPublicIpAddress = o.nullableString("gatewayPublicIpAddress"),
                gatewayPrivateIpAddress = o.nullableString("gatewayPrivateIpAddress"),
                vpgId = o.nullableString("vpgId"),
                dnsServers = o.stringList("dnsServers"),
                raw = JSONArray(listOf(o)).toString(),
            )
        }

        private fun JSONObject.stringList(key: String): List<String> {
            val array: JSONArray = optJSONArray(key) ?: return emptyList()
            return (0 until array.length()).mapNotNull { i ->
                array.optString(i).takeIf { it.isNotBlank() }
            }
        }
    }
}
