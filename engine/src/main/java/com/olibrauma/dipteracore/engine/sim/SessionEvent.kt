package com.olibrauma.dipteracore.engine.sim

import org.json.JSONArray
import org.json.JSONObject

/**
 * One session event. An element of the `/v1/subscriber/events/sessions` array.
 *
 * Each session has a `Created` when it was established and a `Deleted` when it ended, as separate elements (both
 * with the same `sessionId`).
 *
 * **The response is not in time order (measured).** **It is grouped by session start (`createdTime`), descending,
 * with `Deleted` → `Created` within a session.**
 *
 * ```
 * Created  09-07 21:25:15.761   session C (started 09-07)  ← not ended yet
 * Deleted  09-07 21:25:15.812   session B (started 08-16)
 * Created  08-17 01:07:12.397   session B
 * Deleted  08-17 01:07:12.488   session A (started 08-14)
 * Created  08-14 21:21:14.719   session A
 * ```
 *
 * Times go back and forth only at session boundaries. In the example above, the previous session ended 51 ms
 * after the next one was established, and the `Deleted` with the later time is lower in the array.
 *
 * **Shown in this order,** to match the session history in the Soracom console. Sorting by time would make the
 * order differ when the same SIM is viewed on both screens. The order also makes sense: one session's established
 * and ended events are adjacent, so "this session ran from X to Y" can be read. The millisecond reversals do not
 * show on a screen that shows only seconds.
 *
 * ```json
 * { "time": 1786896432397, "sessionId": "01M0…", "event": "Created",
 *   "ueIpAddress": "10.0.0.2", "gatewayPublicIpAddress": "203.0.113.1",
 *   "apn": "soracom.io", "dns0": "100.127.0.53", "dns1": "100.127.1.53", … }
 * ```
 *
 * **Only values the session decides are kept.** The response also has `imsi` / `simId` / `operatorId` (decided by
 * the SIM and its owner), `apn` / `subscription` (decided by the plan and group) and `imei` (always null, since
 * Arc is a virtual SIM), but they are the same in every element. On a screen of cards stacked vertically, a column
 * with the same string on every card does not help reading. **Keys not picked up are not discarded either** ([raw]).
 *
 * The exception is `dns0` / `dns1`. In measurements they are the same in every element, but they are **what you
 * want to check when names do not resolve**, and they are given per session, so they are captured so a card can
 * show a change (the same reason as [ueIpAddress]).
 */
data class SessionEvent(
    /** When the event happened. */
    val timeMillis: Long?,
    val sessionId: String?,
    /** `Created` / `Deleted`. Unknown values are shown as is. */
    val event: String?,
    /**
     * The IP assigned to this vSIM. **It does not move while healthy. If it moves, something is broken.**
     *
     * WireGuard does not negotiate this value. It is written statically in the client's `[Interface] Address`, and
     * the server, with cryptokey routing, drops anything but "the source allowed for this peer". Return traffic
     * goes only to that address too. So if Soracom reassigns a different IP, the saved config completes the
     * handshake but delivers nothing.
     *
     * So on the stacked cards the same value usually repeats, but **one card where it changed explains the
     * problem**, so it is not dropped. Unlike the other "always the same" columns.
     *
     * **When it changes.** Just reconnecting the session does not change it. Soracom's docs list only three cases
     * (https://users.soracom.io/ja-jp/docs/arc/reset-virtual-sim-session/):
     *
     * 1. Starting or stopping use of a VPG **with IP address mapping configured**
     * 2. Starting or stopping use of a VPG that uses a rendezvous point other than the subscription's own
     * 3. A problem on Soracom's side
     *
     * **Measurements (2026-09-09) agree.** Across 4 sessions and 7 elements from 8/14 to 9/9, there was only one
     * `ueIpAddress`. Meanwhile the first half of case 1 happened twice: on 9/7 a `vpgId` appeared and the outbound
     * side moved from `gatewayPublicIpAddress` to `gatewayPrivateIpAddress`, and on 9/9 `vpgId` changed from
     * `PrivateGarden` to `PublicGate` and the gateway (inside 100.64.0.0/10) moved to another address. **Even so,
     * the IP did not move** (meaning neither VPG has IP address mapping). The gateway itself also changed at the
     * 8/17 boundary, so everything else that moves did move; only the IP did not.
     */
    val ueIpAddress: String?,
    /**
     * The outbound IP as seen by Soracom. **Changes when the session reconnects.**
     *
     * Not present for sessions through a VPG; [gatewayPrivateIpAddress] comes instead (measured: in the same SIM's
     * history, elements with only one of them appeared side by side).
     *
     * In the docs it corresponds to "the VPG's global IP address" = "the IP address on the VPG's internet egress
     * side". That is, **the source as seen from the internet**, not a LAN / WAN naming of device ports.
     * https://users.soracom.io/ja-jp/docs/vpg/ip-address-assignment/
     */
    val gatewayPublicIpAddress: String?,
    /**
     * The internal IP of the gateway on the VPG side. **Not present for sessions that do not go through a VPG.**
     *
     * Measured (2026-09-09, 7 elements of the same SIM's history compared by key): only elements with a VPG have
     * `gatewayPrivateIpAddress` and `vpgId`, and only elements without a VPG have `gatewayPublicIpAddress`. Not
     * empty and not null: **the key itself is missing.** The same goes for `sessionStatus` in `/v1/subscriber`.
     *
     * So **without a VPG, "the gateway IP as seen from inside" cannot be read anywhere.** That reads as there being
     * no private network for that address to belong to (WireGuard's counterpart is a peer, not a LAN gateway, and
     * the peer's tunnel-side address appears in neither the config nor the responses).
     *
     * **This is the VPG's address as seen from the customer's system.** The docs' "VPG IP address" = "the source IP
     * address of packets the VPG sends to the customer's system over a private connection", in the range
     * 100.64.0.0/10 (RFC 6598). The measured value falls inside it. The private connection (Canal) is L3: on the
     * customer side, a route toward the VPG's address range is added to the VPC route table. The IPs given to
     * devices are in a different range (10.128.0.0/9 by default), so **it is not the gateway's LAN-side address.**
     * https://users.soracom.io/ja-jp/docs/vpg/ip-address-assignment/
     *
     * **It cannot be reached from the device (measured 2026-09-10).** Every AllowedIPs route is `scope link` with no
     * next hop, so there is no readable "gateway address" in the first place. Adding 100.64.0.0/10 to AllowedIPs and
     * pointing it at the tunnel, neither this address nor addresses near the start of that range respond to ICMP
     * (100.127.0.53, tried at the same time, responded in 9ms). Raising TTL from 1 returns no time-exceeded.
     * **There is no way to know it other than reading the metadata service's response.**
     */
    val gatewayPrivateIpAddress: String?,
    /**
     * The VPG that terminated this session.
     *
     * Measured: newer sessions had `"PrivateGarden"`, and older ones lacked the key entirely. **Elements with and
     * without it mix within the same SIM's history**, so it is not an "always the same" column.
     */
    val vpgId: String?,
    /**
     * When the session was established, in ISO 8601.
     *
     * `Deleted` cards also carry the **established** time, so next to the card heading (the end time) it shows how
     * long that session lasted.
     */
    val createdTime: String?,
    /** The DNS servers given to this session. In `dns0` / `dns1` order; missing ones are dropped. */
    val dnsServers: List<String>,
    /** The element as received. The source of the JSON shown by swiping sideways. */
    val raw: String,
) {
    /**
     * Indented so it reads as JSON.
     *
     * Not reordered (`JSONObject` keeps insertion order). What matters here is exactly "what arrived"; adding our
     * own interpretation would even hide the existence of keys not picked up.
     */
    val prettyContent: String by lazy {
        runCatching { JSONObject(raw).toString(JSON_INDENT) }.getOrDefault(raw)
    }

    companion object {
        /** Indent width. Nesting is never deep, so keep it narrow to avoid overflowing sideways. */
        private const val JSON_INDENT = 2

        const val CREATED = "Created"
        const val DELETED = "Deleted"

        /** **In the order received.** Why it is not reordered is in the class description. */
        fun parseList(json: String): List<SessionEvent> = try {
            val array = JSONArray(json)
            (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let(::parse) }
        } catch (_: Exception) {
            emptyList()
        }

        private fun parse(o: JSONObject) = SessionEvent(
            timeMillis = o.nullableLong("time"),
            sessionId = o.nullableString("sessionId"),
            event = o.nullableString("event"),
            ueIpAddress = o.nullableString("ueIpAddress"),
            gatewayPublicIpAddress = o.nullableString("gatewayPublicIpAddress"),
            gatewayPrivateIpAddress = o.nullableString("gatewayPrivateIpAddress"),
            vpgId = o.nullableString("vpgId"),
            createdTime = o.nullableString("createdTime"),
            dnsServers = listOfNotNull(o.nullableString("dns0"), o.nullableString("dns1")),
            raw = o.toString(),
        )
    }
}
