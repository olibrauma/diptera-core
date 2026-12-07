package com.olibrauma.dipteracore.engine.tunnel

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * The connection status **shown on screen.** Usually the state the tunnel reports, as is.
 *
 * **It differs only while reconnecting an endpoint that failed (from [hold] to [release]).** A reconnect disconnects
 * and then connects, so the reported state goes "failed → disconnected → connecting → failed". Showing that as is
 * would, on every pull with an unreachable vSIM, turn the (!) into the waiting illustration and back, and flash the
 * gear's count for a moment. Until there is a result, the previous failure stays shown; once connected, it reports connected.
 *
 * For decisions, use the state the tunnel reports ([ArcTunnelManager.connectionState]). This one lags because it is
 * collected and redistributed, so read right after connecting it is still old.
 */
class ShownConnection(
    private val raw: StateFlow<ArcConnectionState>,
    private val lastError: StateFlow<TunnelProblem?>,
    scope: CoroutineScope,
) {
    /** The previous result kept on screen while reconnecting. */
    data class RetainedResult(val state: ArcConnectionState, val problem: TunnelProblem?)

    private val retained = MutableStateFlow<RetainedResult?>(null)

    val state: StateFlow<ArcConnectionState> = combine(raw, retained, ::shownState)
        .stateIn(scope, SharingStarted.Eagerly, raw.value)

    /** The last reason connecting failed, shown on screen. Like [state], the previous one while reconnecting. */
    val problem: StateFlow<TunnelProblem?> = combine(raw, lastError, retained, ::shownProblem)
        .stateIn(scope, SharingStarted.Eagerly, lastError.value)

    /** If the currently reported state is a failure, keeps showing it until there is a result. Otherwise does nothing. */
    fun hold() {
        val now = raw.value
        if (now.isFailure) retained.value = RetainedResult(now, lastError.value)
    }

    /** Goes back to showing the reported state as is. */
    fun release() {
        retained.value = null
    }

    companion object {
        /** The connection status to show. When connected, it always reports connected. */
        fun shownState(raw: ArcConnectionState, retained: RetainedResult?): ArcConnectionState =
            if (retained != null && raw != ArcConnectionState.CONNECTED) retained.state else raw

        /** The failure reason to show. Decided the same way as [shownState]. */
        fun shownProblem(raw: ArcConnectionState, error: TunnelProblem?, retained: RetainedResult?): TunnelProblem? =
            if (retained != null && raw != ArcConnectionState.CONNECTED) retained.problem else error
    }
}

/** Whether it is a failure it settled on after starting to connect. */
val ArcConnectionState.isFailure: Boolean
    get() = this == ArcConnectionState.NO_HANDSHAKE ||
        this == ArcConnectionState.INCOMPLETE ||
        this == ArcConnectionState.REVOKED ||
        this == ArcConnectionState.NOT_PERMITTED ||
        this == ArcConnectionState.ERROR
