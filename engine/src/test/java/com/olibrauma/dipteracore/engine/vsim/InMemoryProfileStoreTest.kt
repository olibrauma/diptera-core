package com.olibrauma.dipteracore.engine.vsim

import org.junit.Assert.assertEquals
import org.junit.Test

/** The free storage holds only one. **Adding a second removes the first.** */
class InMemoryProfileStoreTest {

    private fun profile(id: String) = ArcProfile(
        id = id,
        configText = "[Interface]\n",
        simName = null,
        simId = null,
        imsi = null,
        operatorId = null,
        addedAtMillis = 0L,
    )

    @Test
    fun `adding a second swaps it with the first`() {
        val store = InMemoryProfileStore()
        store.upsert(profile("a"))
        store.upsert(profile("b"))

        assertEquals(listOf("b"), store.list().map { it.id })
        assertEquals("b", store.activeId)
        assertEquals(1, store.capacity)
    }

    @Test
    fun `removing the current one leaves it empty`() {
        val store = InMemoryProfileStore()
        store.upsert(profile("a"))
        store.remove("other")
        assertEquals(1, store.list().size)
        store.remove("a")
        assertEquals(emptyList<ArcProfile>(), store.list())
    }
}
