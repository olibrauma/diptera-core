package com.olibrauma.dipteracore.engine.sim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A late response must not become the state of the vSIM switched to.
 *
 * A request takes time to return (10 seconds when unreachable). Switching vSIMs in the meantime lets a response about
 * the previous endpoint arrive later. This was an actual bug: after switching to a vSIM with no name yet and back, the
 * previous SIM's "no group" remained and the home gear's badge did not go away.
 */
class SimKnowledgeTest {

    /** Two settings differing only in Harvest. Other values are not checked in this test. */
    private val harvestOn = GroupConfiguration(
        harvestEnabled = true,
        metadataEnabled = true,
        metadataReadOnly = false,
        binaryParserEnabled = false,
        binaryParserFormat = null,
        groupId = null,
    )
    private val harvestOff = harvestOn.copy(harvestEnabled = false)

    @Test
    fun `when the endpoint changes, everything known is discarded`() {
        val known = SimKnowledge()
        val epoch = known.currentEpoch()
        known.setReachable(epoch)
        known.setAccess(epoch, MetadataAccess.OK)
        known.setGroupConfiguration(epoch, harvestOn)

        known.forget()

        assertFalse(known.reachable.value)
        assertEquals(MetadataAccess.UNKNOWN, known.access.value)
        assertNull(known.info.value)
        assertNull(known.connection.value)
        assertNull(known.harvestEnabled.value)
    }

    @Test
    fun `a previous SIM's response arriving after switching is discarded`() {
        val known = SimKnowledge()
        // A request was sent to a vSIM with no name yet.
        val stale = known.currentEpoch()

        // While waiting for the reply, it switched to another vSIM, which has everything.
        known.forget()
        val fresh = known.currentEpoch()
        known.setReachable(fresh)
        known.setAccess(fresh, MetadataAccess.OK)
        known.setGroupConfiguration(fresh, harvestOn)

        // The previous SIM's response arrives here.
        assertFalse(known.setAccess(stale, MetadataAccess.NO_GROUP))
        assertFalse(known.setGroupConfiguration(stale, harvestOff))
        assertFalse(known.setInfo(stale, null, null))

        assertEquals(MetadataAccess.OK, known.access.value)
        assertEquals(true, known.harvestEnabled.value)
    }

    @Test
    fun `an epoch obtained again after discarding is valid`() {
        val known = SimKnowledge()
        known.currentEpoch()
        known.forget()
        val epoch = known.currentEpoch()

        assertTrue(known.setAccess(epoch, MetadataAccess.READ_ONLY))
        assertEquals(MetadataAccess.READ_ONLY, known.access.value)
    }
}
