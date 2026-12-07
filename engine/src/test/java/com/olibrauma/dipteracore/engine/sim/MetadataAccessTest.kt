package com.olibrauma.dipteracore.engine.sim

import com.olibrauma.dipteracore.engine.decision.Reachability
import com.olibrauma.dipteracore.engine.decision.heldBack
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.problem.Problem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MetadataAccessTest {

    private val noGroup = "Group Configuration for 999999999999999 not found"

    @Test
    fun `no group is recognized by the message`() {
        assertEquals(MetadataAccess.NO_GROUP, refusedAccess(noGroup, 400))
    }

    @Test
    fun `403 is disabled`() {
        assertEquals(
            MetadataAccess.DISABLED,
            refusedAccess("You are not allowed to access Metadata Server.", 403),
        )
    }

    @Test
    fun `not HTTP means unreachable`() {
        assertEquals(MetadataAccess.UNREACHABLE, refusedAccess("timeout", null))
    }

    @Test
    fun `anything else stays unknown`() {
        assertEquals(MetadataAccess.UNKNOWN, refusedAccess("Too Many Requests", 429))
    }

    @Test
    fun `captures the IMSI from the refusal message`() {
        assertEquals("999999999999999", imsiInRefusal(noGroup))
        assertNull(imsiInRefusal("You are not allowed to access Metadata Server."))
    }

    @Test
    fun `may send only when it can read`() {
        assertNull(heldBack(Reachability.OPEN))
        assertEquals(EditState.Idle, heldBack(Reachability.NO_VSIM))
        assertEquals(EditState.Idle, heldBack(Reachability.CONNECTING))
        assertEquals(EditState.Offline, heldBack(Reachability.UNREACHABLE))
        assertEquals(EditState.Offline, heldBack(Reachability.REVOKED))
        assertEquals(EditState.Failure(Problem.NotServed), heldBack(Reachability.NOT_SERVED))
    }
}
