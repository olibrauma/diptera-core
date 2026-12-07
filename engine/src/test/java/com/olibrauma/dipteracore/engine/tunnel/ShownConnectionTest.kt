package com.olibrauma.dipteracore.engine.tunnel

import com.olibrauma.dipteracore.engine.tunnel.ArcConnectionState.CONNECTED
import com.olibrauma.dipteracore.engine.tunnel.ArcConnectionState.CONNECTING
import com.olibrauma.dipteracore.engine.tunnel.ArcConnectionState.DISCONNECTED
import com.olibrauma.dipteracore.engine.tunnel.ArcConnectionState.ERROR
import com.olibrauma.dipteracore.engine.tunnel.ArcConnectionState.NO_HANDSHAKE
import com.olibrauma.dipteracore.engine.tunnel.ShownConnection.Companion.shownProblem
import com.olibrauma.dipteracore.engine.tunnel.ShownConnection.Companion.shownState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShownConnectionTest {

    private val failed = ShownConnection.RetainedResult(NO_HANDSHAKE, TunnelProblem.Unstable)

    @Test
    fun `when not held, the reported state as is`() {
        assertEquals(CONNECTING, shownState(CONNECTING, null))
        assertEquals(TunnelProblem.Unstable, shownProblem(ERROR, TunnelProblem.Unstable, null))
    }

    @Test
    fun `while reconnecting, the previous failure stays shown`() {
        listOf(DISCONNECTED, CONNECTING, ERROR).forEach { raw ->
            assertEquals(NO_HANDSHAKE, shownState(raw, failed))
            assertEquals(TunnelProblem.Unstable, shownProblem(raw, null, failed))
        }
    }

    @Test
    fun `when connected, it always reports connected`() {
        assertEquals(CONNECTED, shownState(CONNECTED, failed))
        assertEquals(null, shownProblem(CONNECTED, null, failed))
    }

    @Test
    fun `failures are only no handshake and error`() {
        assertTrue(NO_HANDSHAKE.isFailure)
        assertTrue(ERROR.isFailure)
        assertFalse(CONNECTING.isFailure)
        assertFalse(DISCONNECTED.isFailure)
        assertFalse(CONNECTED.isFailure)
    }
}
