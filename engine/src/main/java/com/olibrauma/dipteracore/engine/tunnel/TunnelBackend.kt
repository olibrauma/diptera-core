package com.olibrauma.dipteracore.engine.tunnel

import android.content.Context
import android.util.Log
import com.wireguard.android.backend.BackendException
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import java.net.InetAddress

/**
 * What actually brings up the tunnel. **The whole world [ArcTunnelManager] sees.**
 *
 * Narrowed to four things: connect, disconnect, whether it is up, and whether a reply came. The real one is
 * [GoTunnelBackend]; unit tests pass a fake to reproduce transitions such as being disconnected right after
 * connecting, or getting no reply.
 *
 * All are blocking calls, so call them from IO.
 */
interface TunnelBackend {

    /** Where to report the interface coming up or going down. */
    var onStateChange: (up: Boolean) -> Unit

    /** Connects. Throws if it does not connect. [VpnNotPermittedException] if there is no permission to use VPN. */
    fun up(config: Config)

    /** Disconnects. Throws if it cannot. */
    fun down()

    /** Whether the interface is up now. */
    fun isUp(): Boolean

    /** Whether the peer has ever replied. */
    fun hasHandshake(): Boolean

    /**
     * Sends one packet into the tunnel to trigger a handshake.
     *
     * With nothing to send, WireGuard does not start a handshake. Whether it arrives does not matter; it only needs to
     * be **a destination that goes into the tunnel.**
     */
    fun provokeHandshake()
}

/** Cannot connect because there is no permission to use VPN ([ArcConnectionState.NOT_PERMITTED]). */
class VpnNotPermittedException(cause: Throwable? = null) : Exception("VPN not permitted", cause)

/**
 * wireguard-android's [GoBackend] (userspace WireGuard; no root needed).
 */
class GoTunnelBackend(context: Context) : TunnelBackend {

    private val appContext = context.applicationContext

    /**
     * Created on the first connect.
     *
     * [GoBackend]'s constructor loads libwg-go.so. Holding it where it is created on the main thread at startup
     * freezes the screen for about 400ms at the start of launch (measured as a StrictMode DiskReadViolation).
     * Connecting happens on IO, so it can wait until then.
     */
    private val backend by lazy { GoBackend(appContext) }

    override var onStateChange: (up: Boolean) -> Unit = {}

    private val tunnel = object : Tunnel {
        override fun getName(): String = TUNNEL_NAME

        override fun onStateChange(newState: Tunnel.State) {
            Log.i(TAG, "onStateChange: $newState")
            when (newState) {
                Tunnel.State.UP -> onStateChange(true)
                Tunnel.State.DOWN -> onStateChange(false)
                Tunnel.State.TOGGLE -> Unit
            }
        }
    }

    /** Connects so that **only this app goes through** ([onlyFor]). */
    override fun up(config: Config) {
        // Connecting without permission makes GoBackend fail for the same reason. Check first to make the reason clear.
        if (!isVpnPermitted(appContext)) throw VpnNotPermittedException()
        try {
            backend.setState(tunnel, Tunnel.State.UP, config.onlyFor(appContext.packageName))
        } catch (e: BackendException) {
            if (e.reason == BackendException.Reason.VPN_NOT_AUTHORIZED) throw VpnNotPermittedException(e)
            throw e
        }
    }

    override fun down() {
        backend.setState(tunnel, Tunnel.State.DOWN, null)
    }

    override fun isUp(): Boolean = backend.getState(tunnel) == Tunnel.State.UP

    override fun hasHandshake(): Boolean = runCatching {
        val stats = backend.getStatistics(tunnel)
        stats.peers().any { (stats.peer(it)?.latestHandshakeEpochMillis ?: 0L) > 0L }
    }.onFailure { Log.w(TAG, "Failed to get statistics", it) }.getOrDefault(false)

    override fun provokeHandshake() {
        runCatching { InetAddress.getByName(PROBE_HOST).isReachable(PROBE_TIMEOUT_MILLIS) }
            .onFailure { Log.i(TAG, "Failed to trigger a handshake: ${it.message}") }
    }

    private companion object {
        const val TAG = "GoTunnelBackend"
        const val TUNNEL_NAME = "diptera-arc"

        /**
         * The destination that triggers the handshake. An endpoint Soracom publishes for connectivity checks, reached
         * through Arc's WireGuard interface.
         * https://users.soracom.io/ja-jp/docs/arc/connect-to-soracom/
         */
        const val PROBE_HOST = "pong.soracom.io"

        /** The wait per trigger. It repeats until it succeeds, so it can be short. */
        const val PROBE_TIMEOUT_MILLIS = 400
    }
}
