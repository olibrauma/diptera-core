package com.olibrauma.dipteracore.engine.decision

import com.olibrauma.dipteracore.engine.sim.MetadataAccess
import com.olibrauma.dipteracore.engine.tunnel.ArcConnectionState

/**
 * Whether the metadata service is reachable. **This is the "Connection" row of the status list in settings.**
 *
 * The status list, the gear icon and each screen's loading all use this one value. If each screen decided on
 * its own, the status list would show ✕ while a screen sent a request anyway and showed "Can't connect"
 * after waiting 10 seconds.
 */
enum class Link {
    /** The endpoint responds. Requests may be sent. */
    UP,

    /** Connecting. Soon settles to [UP] or [DOWN]. */
    CONNECTING,

    /** Not reachable. **A request would only fail after a wait, so do not send.** */
    DOWN,
}

/**
 * How [Link] is decided. **Reachability is decided only by [reachabilityOf]**; this only adds
 * "is a connection attempt in progress right now".
 *
 * - Reachable ([Reachability.OPEN], [Reachability.NOT_SERVED]) is [Link.UP]. Even when blocked,
 *   the metadata service is reachable.
 * - [Reachability.CONNECTING] also covers "not yet connected". Only while a connection attempt is in progress
 *   is it [Link.CONNECTING]. Staying disconnected (while the drawer is open, for example) is [Link.DOWN] (do not send).
 * - Everything else (no vSIM, unreachable, disconnected from outside, no VPN permission) is [Link.DOWN].
 */
fun linkOf(reach: Reachability, connection: ArcConnectionState): Link = when (reach) {
    Reachability.OPEN, Reachability.NOT_SERVED -> Link.UP
    Reachability.CONNECTING -> if (connection == ArcConnectionState.CONNECTING) Link.CONNECTING else Link.DOWN
    Reachability.NO_VSIM, Reachability.UNREACHABLE, Reachability.REVOKED, Reachability.NOT_PERMITTED -> Link.DOWN
}

/** Whether automatic reads may be sent. */
val Link.canLoad: Boolean get() = this == Link.UP

/**
 * Whether a call the user tapped may be sent. **If disconnected, refuse before sending** (faster than waiting
 * 10 seconds and showing "Can't connect"). While connecting, send it (the user tapped it, so it is worth the wait).
 */
val Link.canCall: Boolean get() = this != Link.DOWN

/** Whether sensor values may be sent. Like metadata service reads, only when reachable. */
val Link.canSend: Boolean get() = this == Link.UP
