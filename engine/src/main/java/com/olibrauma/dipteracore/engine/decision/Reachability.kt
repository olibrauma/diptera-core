package com.olibrauma.dipteracore.engine.decision

import com.olibrauma.dipteracore.engine.sim.servesGroup
import com.olibrauma.dipteracore.engine.problem.Problem
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.sim.MetadataAccess
import com.olibrauma.dipteracore.engine.tunnel.ArcConnectionState
import com.olibrauma.dipteracore.engine.tunnel.isFailure

/**
 * For the current SIM, **whether the metadata service can be read.** This alone decides whether to send reads
 * and what the screens show instead of the content.
 *
 * Whether each read succeeded is held separately, in that read's state.
 */
enum class Reachability {
    /** No vSIM. There is no endpoint to ask. */
    NO_VSIM,

    /** Connecting, or not yet connected. Will settle soon. Wait. */
    CONNECTING,

    /** Could not connect, or connected but the endpoint does not respond. */
    UNREACHABLE,

    /** Was connected but disconnected outside the app ([ArcConnectionState.REVOKED]). Pulling down reconnects. */
    REVOKED,

    /** No permission to use VPN ([ArcConnectionState.NOT_PERMITTED]). Connects once permitted. */
    NOT_PERMITTED,

    /** Reachable, but the group settings do not allow it (metadata service off, or not in a group). */
    NOT_SERVED,

    /** Can be read. */
    OPEN,
}

/**
 * How [Reachability] is decided, checking from the top.
 *
 * - The only proof of a connection is a response from the endpoint. If not even HTTP came back
 *   ([MetadataAccess.UNREACHABLE]), the measurement wins over the tunnel's report (as in [linkOf]).
 * - Whether it is blocked is known only once a request gets through.
 */
fun reachabilityOf(hasVsim: Boolean, connection: ArcConnectionState, access: MetadataAccess): Reachability = when {
    !hasVsim -> Reachability.NO_VSIM
    connection == ArcConnectionState.REVOKED -> Reachability.REVOKED
    connection == ArcConnectionState.NOT_PERMITTED -> Reachability.NOT_PERMITTED
    connection.isFailure || access == MetadataAccess.UNREACHABLE -> Reachability.UNREACHABLE
    connection != ArcConnectionState.CONNECTED -> Reachability.CONNECTING
    !access.servesGroup -> Reachability.NOT_SERVED
    else -> Reachability.OPEN
}

/**
 * The state to use instead of sending a read, or null if the read may be sent. Decided only by [Reachability].
 *
 * - With no vSIM, or while connecting, report nothing and wait. Screens call this again whenever [Reachability]
 *   changes, so they read as soon as it connects.
 * - If unreachable, do not send; return [EditState.Offline].
 * - If blocked by the group settings, do not send; return [Problem.NotServed]. Asking again would only return the
 *   same 403 or 400. When the user fixes the settings and comes back, the recheck (`SimRepository.checkMetadataAccess`)
 *   lifts the block.
 */
fun heldBack(reach: Reachability): EditState? = when (reach) {
    Reachability.NO_VSIM, Reachability.CONNECTING -> EditState.Idle
    Reachability.UNREACHABLE, Reachability.REVOKED, Reachability.NOT_PERMITTED -> EditState.Offline
    Reachability.NOT_SERVED -> EditState.Failure(Problem.NotServed)
    Reachability.OPEN -> null
}

/**
 * **The connection state as seen by the selected vSIM.** If the tunnel state ([connection]) is about a config
 * ([interfaceKey]) other than the selected vSIM's ([activeId]), the selected vSIM is not connected yet
 * ([ArcConnectionState.DISCONNECTED]).
 *
 * Connecting and selecting run independently, so the previous vSIM's tunnel can come up after a new selection.
 * Mistaking it for the selected vSIM's connection would send the selected vSIM's requests and data to the previous
 * vSIM's SIM, and save its responses (SIM ID and so on) as the selected vSIM's. **Everything decided from the
 * connection state is decided from this.** Since it counts as not connected, closing the drawer reconnects to the
 * selected vSIM.
 *
 * If [interfaceKey] is null, no config's tunnel is up (disconnected, or stopped with an incomplete config).
 * In that case the tunnel state is used as is.
 */
fun connectionFor(activeId: String?, connection: ArcConnectionState, interfaceKey: String?): ArcConnectionState =
    if (interfaceKey != null && interfaceKey != activeId) ArcConnectionState.DISCONNECTED else connection

/** Whether the tunnel reports it is connected. **Everything decided from the tunnel state goes through this.** */
fun isEstablished(connection: ArcConnectionState): Boolean = connection == ArcConnectionState.CONNECTED

/**
 * Whether to send the connection check (a probe to the metadata service). **Decided only from the tunnel's
 * report, not from [Link].** [Link] is DOWN even on [MetadataAccess.UNREACHABLE], and only this check can clear
 * that. Stopping it too would mean that once it shows ✕, it can never recover.
 */
fun canProbe(hasVsim: Boolean, connection: ArcConnectionState): Boolean = hasVsim && isEstablished(connection)
