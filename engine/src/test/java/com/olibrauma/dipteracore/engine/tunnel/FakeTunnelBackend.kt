package com.olibrauma.dipteracore.engine.tunnel

import com.wireguard.config.Config

/** A script, one step taken per connect. */
internal sealed interface TunnelPlan {
    /** A reply comes. */
    data object Live : TunnelPlan

    /** Up, but no reply comes. */
    data object Silent : TunnelPlan

    /** Drops after the given time once connected. */
    data class DropAfter(val millis: Long) : TunnelPlan

    /** The connect call throws. */
    data object Throw : TunnelPlan

    /** No permission to use VPN. */
    data object NotPermitted : TunnelPlan
}

/**
 * A fake backend. Uses [fallback] when the script runs out.
 *
 * [events] records `up:<destination host>` and `down` in order, so the order of connects and disconnects can be checked.
 */
internal class FakeTunnelBackend(
    private val now: () -> Long,
    vararg plans: TunnelPlan,
    private val fallback: TunnelPlan = TunnelPlan.Live,
) : TunnelBackend {
    private val script = ArrayDeque(plans.toList())
    private var plan: TunnelPlan = TunnelPlan.Silent
    private var upAt = 0L
    private var up = false
    var ups = 0
    val events = mutableListOf<String>()
    override var onStateChange: (up: Boolean) -> Unit = {}

    override fun up(config: Config) {
        plan = script.removeFirstOrNull() ?: fallback
        if (plan == TunnelPlan.Throw) throw IllegalStateException("boom")
        if (plan == TunnelPlan.NotPermitted) throw VpnNotPermittedException()
        ups++
        up = true
        upAt = now()
        events += "up:" + config.peers.firstOrNull()?.endpoint?.orElse(null)?.host
        onStateChange(true)
    }

    override fun down() {
        up = false
        events += "down"
        onStateChange(false)
    }

    /** Disconnected outside the app (the user disconnected in device settings, for example). */
    fun revoke() {
        up = false
        onStateChange(false)
    }

    override fun isUp(): Boolean {
        val p = plan
        if (p is TunnelPlan.DropAfter && now() - upAt >= p.millis) up = false
        return up
    }

    override fun hasHandshake(): Boolean = up && plan == TunnelPlan.Live
    override fun provokeHandshake() = Unit
}
