package com.olibrauma.dipteracore.engine.vsim

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** While the storage switches, usable and unusable vSIMs are never seen in an inconsistent combination. */
@OptIn(ExperimentalCoroutinesApi::class)
class VsimHoldingsTest {

    @Test
    fun `while the storage is read again, the same vSIM is never listed as both usable and unusable`() = runTest {
        val a = testProfile("192.0.2.1:11010")
        val b = testProfile("192.0.2.2:11010")
        val saved = MapProfileStore(a, b)
        val source = MutableStateFlow(VsimSource(saved))
        val io = StandardTestDispatcher(testScheduler)
        val vsim = VsimRepository(source, backgroundScope, io = io)
        val seen = mutableListOf<VsimHoldings>()
        backgroundScope.launch { vsim.holdings.collect { seen += it } }
        backgroundScope.launch { vsim.followStore() }
        runCurrent()
        assertEquals(listOf(a.id, b.id), vsim.holdings.value.profiles.map { it.id })

        // The edition switched the storage: a moved to the new storage, b to the unusable side. Storage and list change together.
        val memory = MapProfileStore(a)
        source.value = VsimSource(memory, locked = listOf(b))
        runCurrent()
        assertEquals(listOf(a.id), vsim.holdings.value.profiles.map { it.id })
        assertEquals(listOf(b.id), vsim.holdings.value.locked.map { it.id })
        assertTrue(vsim.holdings.value.store === memory)

        seen.forEach { h ->
            val usable = h.profiles.map { it.id }.toSet()
            assertTrue("Listed in both: $h", h.locked.none { it.id in usable })
            // The storage read and the list read from it are also from the same moment.
            assertTrue("Storage and list disagree: $h", h.store == null || h.profiles.map { it.id } == h.store!!.list().map { it.id })
        }
    }
}
