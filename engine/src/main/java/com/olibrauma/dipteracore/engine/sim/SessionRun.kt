package com.olibrauma.dipteracore.engine.sim

import org.json.JSONArray

/**
 * One session. **Merges the established [SessionEvent] and the ended [SessionEvent] into one.**
 *
 * The history response is an array of events, and one session comes split into two elements, `Created` and
 * `Deleted`. Almost all their values are the same (same `sessionId`, same `ueIpAddress`, same `createdTime`); only
 * `time` and `event` differ. **Two cards side by side would show nearly the same thing twice.**
 *
 * Merging costs two things. First, the JSON on the back is no longer "the one element received" (here it returns
 * an **array** of the merged elements, to show what was merged). Second, unpaired elements are normal: a live
 * session has no `Deleted`, and at the edge of the array there may be only a `Deleted` with its `Created` outside
 * the window. **Even one side alone counts as one session.**
 *
 * Values from the established element take priority. They describe the session itself, so the start side is
 * authoritative. If they disagree, both appear in the array on the back, so it can be seen there.
 */
data class SessionRun(
    val sessionId: String?,
    /** When it was established. Null if `Created` is outside the window. */
    val startedAtMillis: Long?,
    /** When it ended. Null if still alive. */
    val endedAtMillis: Long?,
    /** The session start in ISO 8601. Also present on `Deleted` elements. */
    val createdTime: String?,
    val ueIpAddress: String?,
    val gatewayPublicIpAddress: String?,
    val gatewayPrivateIpAddress: String?,
    val vpgId: String?,
    /** The DNS servers given to this session. */
    val dnsServers: List<String>,
    /** An array of the merged elements as received. The screen indents it when showing it. */
    val raw: String,
) {
    /** Whether it has not ended yet. */
    val running: Boolean get() = endedAtMillis == null

    /** The merged elements as a JSON array. */
    val prettyContent: String by lazy {
        runCatching { JSONArray(raw).toString(JSON_INDENT) }.getOrDefault(raw)
    }

    companion object {
        private const val JSON_INDENT = 2

        /**
         * Groups the events by session. **In the order received.**
         *
         * The response comes grouped by session start, descending (see [SessionEvent]), so ordering by where each
         * `sessionId` first appears gives the same order as the console.
         */
        fun of(events: List<SessionEvent>): List<SessionRun> =
            events.filter { it.sessionId != null }
                .groupBy { it.sessionId }
                .map { (_, sameSession) -> fold(sameSession) }

        /**
         * The current session as one entry. **If it can be found in the history, that one; otherwise built from the
         * `/v1/subscriber` response ([info]).** Null if there is no session ID.
         *
         * The history (`/v1/subscriber/events/sessions`) returns only the last 32 days. An Arc session continues as
         * the same one even when the tunnel reconnects (measured: one established 54 days earlier was still the
         * current session, and the history was empty), so with long use, the current one falls out of the history
         * window. The response, on the other hand, has the current session's values.
         */
        fun current(runs: List<SessionRun>, info: ArcConnectionInfo?): SessionRun? {
            val id = info?.sessionId ?: return null
            return runs.firstOrNull { it.sessionId == id } ?: SessionRun(
                sessionId = id,
                // The name says "updated", but it stays at the value from right after establishment ([ArcConnectionInfo.lastUpdatedAtMillis]).
                startedAtMillis = info.lastUpdatedAtMillis,
                endedAtMillis = null,
                createdTime = null,
                ueIpAddress = info.ueIpAddress,
                gatewayPublicIpAddress = info.gatewayPublicIpAddress,
                gatewayPrivateIpAddress = info.gatewayPrivateIpAddress,
                vpgId = info.vpgId,
                dnsServers = info.dnsServers,
                // Not a history element, so use the captured source (the session values from `/v1/subscriber`).
                raw = info.sessionRaw,
            )
        }

        /**
         * The history plus the sessions `/v1/subscriber` knows about. The current one and the previous one
         * ([ArcConnectionInfo.previousSession]) are added **only when they are not in the history.**
         *
         * Newest first. The current one is the newest and the previous one comes next, so it goes right after the
         * current one.
         */
        fun withSubscriber(runs: List<SessionRun>, info: ArcConnectionInfo?): List<SessionRun> {
            val now = current(runs, info) ?: return runs
            val all = runs.toMutableList()
            if (all.none { it.sessionId == now.sessionId }) all.add(0, now)
            val previous = info?.previousSession
            if (previous != null && all.none { it.sessionId == previous.sessionId }) {
                all.add(all.indexOfFirst { it.sessionId == now.sessionId } + 1, previous)
            }
            return all
        }

        private fun fold(events: List<SessionEvent>): SessionRun {
            val created = events.firstOrNull { it.event == SessionEvent.CREATED }
            val deleted = events.firstOrNull { it.event == SessionEvent.DELETED }
            // The start side is authoritative; if missing, capture from the end side.
            val source = created ?: deleted ?: events.first()
            return SessionRun(
                sessionId = source.sessionId,
                startedAtMillis = created?.timeMillis,
                endedAtMillis = deleted?.timeMillis,
                createdTime = source.createdTime,
                ueIpAddress = source.ueIpAddress,
                gatewayPublicIpAddress = source.gatewayPublicIpAddress,
                gatewayPrivateIpAddress = source.gatewayPrivateIpAddress,
                vpgId = source.vpgId,
                dnsServers = source.dnsServers,
                raw = events.joinToString(",", prefix = "[", postfix = "]") { it.raw },
            )
        }
    }
}
