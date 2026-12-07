package com.olibrauma.dipteracore.engine.decision

import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.sim.MetadataAccess
import com.olibrauma.dipteracore.engine.tunnel.ArcConnectionState
import org.junit.Assert.assertEquals
import org.junit.Test

/** How reachability is decided. Checked from the top down. */
class ReachabilityTest {

    @Test
    fun `with no vSIM, nothing else is checked`() {
        assertEquals(Reachability.NO_VSIM, reachabilityOf(false, ArcConnectionState.ERROR, MetadataAccess.DISABLED))
    }

    @Test
    fun `failing to connect or no reply from the peer is unreachable`() {
        assertEquals(Reachability.UNREACHABLE, reachabilityOf(true, ArcConnectionState.NO_HANDSHAKE, MetadataAccess.UNKNOWN))
        assertEquals(Reachability.UNREACHABLE, reachabilityOf(true, ArcConnectionState.INCOMPLETE, MetadataAccess.UNKNOWN))
        // Even if the tunnel reports connected, a response that did not come back as HTTP did not reach.
        assertEquals(Reachability.UNREACHABLE, reachabilityOf(true, ArcConnectionState.CONNECTED, MetadataAccess.UNREACHABLE))
    }

    @Test
    fun `disconnected outside the app is shown separately from unreachable`() {
        assertEquals(Reachability.REVOKED, reachabilityOf(true, ArcConnectionState.REVOKED, MetadataAccess.OK))
    }

    @Test
    fun `no VPN permission is shown separately from unreachable`() {
        assertEquals(Reachability.NOT_PERMITTED, reachabilityOf(true, ArcConnectionState.NOT_PERMITTED, MetadataAccess.UNKNOWN))
        assertEquals(EditState.Offline, heldBack(Reachability.NOT_PERMITTED))
        assertEquals(Link.DOWN, linkOf(Reachability.NOT_PERMITTED, ArcConnectionState.NOT_PERMITTED))
    }

    @Test
    fun `waits while connecting and before connecting`() {
        assertEquals(Reachability.CONNECTING, reachabilityOf(true, ArcConnectionState.CONNECTING, MetadataAccess.UNKNOWN))
        assertEquals(Reachability.CONNECTING, reachabilityOf(true, ArcConnectionState.DISCONNECTED, MetadataAccess.OK))
    }

    @Test
    fun `connected but blocked by the group settings cannot read`() {
        assertEquals(Reachability.NOT_SERVED, reachabilityOf(true, ArcConnectionState.CONNECTED, MetadataAccess.DISABLED))
        assertEquals(Reachability.NOT_SERVED, reachabilityOf(true, ArcConnectionState.CONNECTED, MetadataAccess.NO_GROUP))
    }

    @Test
    fun `connected and not blocked can read`() {
        assertEquals(Reachability.OPEN, reachabilityOf(true, ArcConnectionState.CONNECTED, MetadataAccess.UNKNOWN))
        assertEquals(Reachability.OPEN, reachabilityOf(true, ArcConnectionState.CONNECTED, MetadataAccess.READ_ONLY))
    }

    @Test
    fun `the tunnel state of a vSIM that is not selected is not the selected vSIM's connection`() {
        assertEquals(ArcConnectionState.DISCONNECTED, connectionFor("b", ArcConnectionState.CONNECTED, "a"))
        assertEquals(ArcConnectionState.DISCONNECTED, connectionFor("b", ArcConnectionState.CONNECTING, "a"))
        assertEquals(ArcConnectionState.DISCONNECTED, connectionFor(null, ArcConnectionState.CONNECTED, "a"))
    }

    @Test
    fun `the selected vSIM's tunnel, or no tunnel up, keeps the tunnel state`() {
        assertEquals(ArcConnectionState.CONNECTED, connectionFor("a", ArcConnectionState.CONNECTED, "a"))
        assertEquals(ArcConnectionState.NO_HANDSHAKE, connectionFor("a", ArcConnectionState.NO_HANDSHAKE, "a"))
        assertEquals(ArcConnectionState.INCOMPLETE, connectionFor("a", ArcConnectionState.INCOMPLETE, null))
        assertEquals(ArcConnectionState.DISCONNECTED, connectionFor("a", ArcConnectionState.DISCONNECTED, null))
    }
}
