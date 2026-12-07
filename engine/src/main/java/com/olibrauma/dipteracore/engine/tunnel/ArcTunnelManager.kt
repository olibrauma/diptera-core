package com.olibrauma.dipteracore.engine.tunnel

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.olibrauma.dipteracore.engine.concurrent.BackgroundDispatcher
import android.util.Log
import com.wireguard.config.Config
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

enum class ArcConnectionState {
    DISCONNECTED,
    CONNECTING,

    /** The tunnel is up and has a handshake with the peer. */
    CONNECTED,

    /**
     * The interface is up, but the peer has never replied.
     *
     * WireGuard has no "connected" state; with keys and a destination, the interface comes up even if the peer does
     * not exist. Calling that connected would show a config that reaches nothing as connected.
     */
    NO_HANDSHAKE,

    /**
     * The config is incomplete, so no connection was started ([com.olibrauma.dipteracore.engine.vsim.isComplete]).
     *
     * It settles without connecting. Connecting would always end in [NO_HANDSHAKE], and bringing up the VPN for that
     * would show the key icon without connecting and keep the process alive.
     */
    INCOMPLETE,

    /**
     * A connected tunnel was disconnected outside the app: the user disconnected it in device settings, another VPN
     * took over, and so on. **It does not reconnect on its own** (it does not fight the user's action or other VPNs).
     * It reconnects when the user pulls to refresh.
     */
    REVOKED,

    /**
     * Not connected because there is no permission to use VPN: not yet granted, declined, or the permission moved to
     * another VPN app (Android remembers VPN permission for only one app). **It does not connect until permitted.**
     * Asking for permission is the screen's job.
     */
    NOT_PERMITTED,

    ERROR,
}

/**
 * Whether connecting failed or disconnecting failed. **Turning it into words is the screen's job.**
 *
 * [detail] is the exception's message. It may be missing (NetworkOnMainThreadException and so on).
 */
sealed interface TunnelProblem {
    /** Connecting threw an exception. */
    data class ConnectFailed(val detail: String?) : TunnelProblem

    /** Dropped right after every connection, and used up the set number of attempts. */
    data object Unstable : TunnelProblem

    /** Disconnecting threw an exception. */
    data class DisconnectFailed(val detail: String?) : TunnelProblem
}

/**
 * Connects and disconnects the WireGuard tunnel to Soracom Arc.
 *
 * The real work is in [TunnelBackend], which can be replaced together with the clock ([clock]). Transitions such as
 * being disconnected right after connecting, or getting no reply, are checked in unit tests.
 */
class ArcTunnelManager(
    private val backend: TunnelBackend,
    /** The clock that measures elapsed time (ms). The real one is `SystemClock.elapsedRealtime`. */
    private val clock: () -> Long,
    /** Where blocking calls run. Tests pass a dispatcher on the same clock. */
    private val io: CoroutineDispatcher = BackgroundDispatcher,
) {

    private val _connectionState = MutableStateFlow(ArcConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ArcConnectionState> = _connectionState.asStateFlow()

    private val _interfaceKey = MutableStateFlow<String?>(null)

    /**
     * **Which config [connectionState] is about.** The public key (Base64) of that config's interface, the same value as
     * the vSIM's id ([com.olibrauma.dipteracore.engine.vsim.ArcProfile.id]). Written when connecting starts and reset
     * to null on disconnect.
     *
     * Connecting and selecting run independently, so the tunnel of a vSIM that is not selected may be up. Looking at
     * the state alone would mistake it for the selected vSIM's connection. Which vSIM's view it is, is decided by
     * [com.olibrauma.dipteracore.engine.decision.connectionFor].
     */
    val interfaceKey: StateFlow<String?> = _interfaceKey.asStateFlow()

    /** Whether it is disconnecting on its own. A drop during that time is as requested. */
    @Volatile
    private var closing = false

    init {
        backend.onStateChange = { up ->
            _connectionState.value = when {
                // The interface being up does not mean it is connected.
                // Until the handshake is confirmed, it stays "connecting".
                up -> ArcConnectionState.CONNECTING
                // It had settled as connected, and dropped without a disconnect. Disconnected outside the app.
                // (A disconnect while connecting is caught by the reconnect watch.)
                !closing && _connectionState.value.isSettledUp -> ArcConnectionState.REVOKED
                else -> ArcConnectionState.DISCONNECTED
            }
        }
    }

    /**
     * The generation of connection requests. **A later request (connect or disconnect) invalidates the earlier
     * connection's result.** Written only on the main thread. Read from IO during the watch, so reads and writes are volatile.
     */
    @Volatile
    private var latestRequest = 0L

    /**
     * Puts connects and disconnects in a single line. **The next one does not start until the previous finishes.**
     *
     * The connect call waits for name resolution and VpnService startup, and a disconnect can come in the meantime.
     * Without ordering, the earlier connect would come up after the disconnect finished, and the tunnel that should
     * have been cut would be connected (after reselecting a vSIM, the new vSIM's screens would run on the previous
     * vSIM's tunnel). With ordering, the earlier connect checks [latestRequest] after each wait and, if stale, steps
     * down without writing a result. What was connected is disconnected or reconnected by the next queued operation.
     */
    private val order = Mutex()

    private val _lastError = MutableStateFlow<TunnelProblem?>(null)
    val lastError: StateFlow<TunnelProblem?> = _lastError.asStateFlow()

    /**
     * Connects the tunnel and watches until the peer replies.
     *
     * Whether it connected is asked of the backend, not assumed. Moreover, WireGuard has no "connected" state and
     * the interface comes up even if the peer does not exist, so it becomes [ArcConnectionState.CONNECTED] only once a
     * handshake succeeds. If no reply comes, [ArcConnectionState.NO_HANDSHAKE].
     *
     * If disconnected right after connecting, it reconnects. This disconnect happens when reconnecting while the
     * process survives. GoBackend brings the old tunnel DOWN before UP, but DOWN calls `VpnService.stopSelf()`, and the
     * service actually dies later. The tunnel is connected on the dying service, and the `onDestroy` that runs right
     * after takes the newly connected tunnel down with it. The second time there is no service left to reuse, so it
     * connects cleanly.
     *
     * The connect call involves resolving the Endpoint's name and starting the VpnService, so calling it on the main
     * thread throws NetworkOnMainThreadException.
     *
     * **True if no connect or disconnect was requested after this request.** If true, the tunnel state is this
     * request's result, and the caller may disconnect. If false, a later request decides the tunnel, so leave it.
     */
    suspend fun connect(config: Config): Boolean {
        val request = ++latestRequest
        order.withLock { connectInOrder(config, request) }
        return request == latestRequest
    }

    private suspend fun connectInOrder(config: Config, request: Long) {
        // A newer request came while waiting in line.
        if (request != latestRequest) return
        // Written before the state, so when the state changes, which config it is about is already known.
        _interfaceKey.value = config.getInterface().keyPair.publicKey.toBase64()
        _connectionState.value = ArcConnectionState.CONNECTING
        _lastError.value = null

        repeat(MAX_CONNECT_ATTEMPTS) { attempt ->
            try {
                withContext(io) { backend.up(config) }
            } catch (e: CancellationException) {
                // Cancellation is not a failure. Return it to the caller.
                throw e
            } catch (e: VpnNotPermittedException) {
                if (request != latestRequest) return
                _connectionState.value = ArcConnectionState.NOT_PERMITTED
                return
            } catch (e: Exception) {
                if (request != latestRequest) return
                _connectionState.value = ArcConnectionState.ERROR
                _lastError.value = TunnelProblem.ConnectFailed(e.describe())
                return
            }
            // A new request came while connecting. Leave what was connected to the next operation.
            if (request != latestRequest) return

            val settled = awaitSettled(request)
            if (request != latestRequest) return
            when (settled) {
                Settled.LIVE -> {
                    _connectionState.value = ArcConnectionState.CONNECTED
                    return
                }
                Settled.SILENT -> {
                    _connectionState.value = ArcConnectionState.NO_HANDSHAKE
                    return
                }
                Settled.DROPPED -> Unit // Reconnect
            }

            Log.w(TAG, "Tunnel dropped right after connecting; reconnecting (attempt ${attempt + 1})")
            _connectionState.value = ArcConnectionState.CONNECTING
        }

        _connectionState.value = ArcConnectionState.ERROR
        _lastError.value = TunnelProblem.Unstable
    }

    private enum class Settled { LIVE, SILENT, DROPPED }

    /**
     * Watches where it settles after connecting.
     *
     * If the interface drops, DROPPED. If a handshake comes, LIVE. But the disconnect happens right after connecting,
     * so even with an early handshake it keeps watching for [DROP_GRACE_MILLIS]. If no reply comes before the time
     * runs out, SILENT.
     *
     * The whole watch runs on IO. Each query to the backend goes over UAPI with a wait, repeated every 250ms for up to
     * 8 seconds until a reply comes. On the main thread, a screen transition started meanwhile would proceed with its
     * first few hundred ms never drawn.
     */
    private suspend fun awaitSettled(request: Long): Settled = withContext(io) { settleLoop(request) }

    private suspend fun settleLoop(request: Long): Settled {
        val start = clock()
        var handshake = false
        while (true) {
            // Stop watching if a new request comes (the result is discarded).
            if (request != latestRequest) return Settled.DROPPED
            if (!backend.isUp()) return Settled.DROPPED
            if (!handshake) {
                // Resend every time until it succeeds, because the tunnel's route may be installed after the connect
                // call returns. Too early, and it goes out the original network instead of the tunnel, so a single
                // attempt can miss.
                backend.provokeHandshake()
                handshake = backend.hasHandshake()
            }

            val elapsed = clock() - start
            if (handshake && elapsed >= DROP_GRACE_MILLIS) return Settled.LIVE
            if (elapsed >= HANDSHAKE_TIMEOUT_MILLIS) {
                if (!handshake) Log.w(TAG, "No handshake after ${elapsed}ms")
                return if (handshake) Settled.LIVE else Settled.SILENT
            }
            delay(POLL_MILLIS)
        }
    }

    /**
     * Settles as incomplete config without connecting ([ArcConnectionState.INCOMPLETE]).
     * Disconnects if connected.
     */
    suspend fun settleIncomplete() {
        disconnect()
        _connectionState.value = ArcConnectionState.INCOMPLETE
    }

    suspend fun disconnect() {
        // Make the running connect stale (it steps down without writing a result once its wait ends).
        latestRequest++
        order.withLock { disconnectInOrder() }
    }

    private suspend fun disconnectInOrder() {
        // Discard the previous failure's reason here. **Once disconnected, it is history.**
        // If the only trigger to clear it were "the next connect", it would stay on screen even after the endpoint
        // to connect is gone (after deleting every vSIM, for example).
        _lastError.value = null
        closing = true
        try {
            withContext(io) { backend.down() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _lastError.value = TunnelProblem.DisconnectFailed(e.describe())
        } finally {
            closing = false
            _connectionState.value = ArcConnectionState.DISCONNECTED
            _interfaceKey.value = null
        }
    }

    /** After starting to connect, it has settled with the interface up (whether or not a reply came). */
    private val ArcConnectionState.isSettledUp: Boolean
        get() = this == ArcConnectionState.CONNECTED || this == ArcConnectionState.NO_HANDSHAKE

    /** Keeps the type name even for exceptions with a null message (NetworkOnMainThreadException and so on). */
    private fun Throwable.describe(): String {
        val detail = message?.takeIf { it.isNotBlank() } ?: cause?.message?.takeIf { it.isNotBlank() }
        return if (detail != null) "${javaClass.simpleName}: $detail" else javaClass.simpleName
    }

    companion object {
        private const val TAG = "ArcTunnelManager"
        private const val MAX_CONNECT_ATTEMPTS = 3

        /** How long to watch for the collateral disconnect right after connecting. Measured: it drops around 300ms. */
        const val DROP_GRACE_MILLIS = 1_200L

        /** The longest wait for a handshake. */
        const val HANDSHAKE_TIMEOUT_MILLIS = 8_000L
        private const val POLL_MILLIS = 250L
    }
}
