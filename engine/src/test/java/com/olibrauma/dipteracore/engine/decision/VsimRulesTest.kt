package com.olibrauma.dipteracore.engine.decision

import com.olibrauma.dipteracore.engine.vsim.ArcProfile
import com.olibrauma.dipteracore.engine.vsim.ProfileStore
import com.olibrauma.dipteracore.engine.vsim.VsimHoldings
import com.olibrauma.dipteracore.engine.vsim.testProfile
import org.junit.Assert.assertEquals
import org.junit.Test

/** Core's own rules ([VsimRules.Capacity]). Decided only by the storage's capacity. */
class VsimRulesTest {

    /** Storage with only a capacity. */
    private class Store(override val capacity: Int?) : ProfileStore {
        override fun list(): List<ArcProfile> = emptyList()
        override fun upsert(profile: ArcProfile) = Unit
        override fun remove(id: String) = Unit
        override fun clearAll() = Unit
        override var activeId: String? = null
    }

    private val a = testProfile("192.0.2.1:11010")
    private val b = testProfile("192.0.2.2:11010")

    private fun holding(store: ProfileStore?, vararg profiles: ArcProfile) =
        VsimHoldings(store, profiles.toList(), emptyList(), profiles.firstOrNull()?.id)

    private fun availability(h: VsimHoldings, id: String? = null) = VsimRules.Capacity.availability(h, id)

    @Test
    fun `can add before the storage is decided`() {
        assertEquals(Availability.AVAILABLE, availability(holding(null)))
    }

    @Test
    fun `can add when there is room`() {
        assertEquals(Availability.AVAILABLE, availability(holding(Store(capacity = 2), a)))
        assertEquals(Availability.AVAILABLE, availability(holding(Store(capacity = null), a, b)))
    }

    @Test
    fun `at capacity, unlocking does not make it fit`() {
        assertEquals(Availability.UNAVAILABLE, availability(holding(Store(capacity = 1), a)))
        assertEquals(Availability.UNAVAILABLE, availability(holding(Store(capacity = 1), a), b.id))
    }

    @Test
    fun `rescanning a vSIM already held is an overwrite, so it can be added at capacity`() {
        assertEquals(Availability.AVAILABLE, availability(holding(Store(capacity = 1), a), a.id))
    }
}
