package com.olibrauma.dipteracore.engine.harvest

import com.olibrauma.dipteracore.engine.metadata.MetadataClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HarvestMergeTest {

    private fun entry(time: Long) = HarvestEntry(time, "{}", "application/json")

    @Test
    fun `new entries go first`() {
        val merged = mergeEntries(listOf(entry(20), entry(10)), listOf(entry(30)))
        assertEquals(listOf(30L, 20L, 10L), merged?.map { it.timeMillis })
    }

    @Test
    fun `the same time is merged into one`() {
        val merged = mergeEntries(listOf(entry(20), entry(10)), listOf(entry(30), entry(20)))
        assertEquals(listOf(30L, 20L, 10L), merged?.map { it.timeMillis })
    }

    @Test
    fun `no replacement if nothing was added`() {
        assertNull(mergeEntries(listOf(entry(20), entry(10)), listOf(entry(20))))
        assertNull(mergeEntries(listOf(entry(20)), emptyList()))
    }

    @Test
    fun `fewer than requested is the end`() {
        assertTrue(isAtEnd(received = 29, requested = 30))
        assertFalse(isAtEnd(received = 30, requested = 30))
    }

    @Test
    fun `reaching the limit is the end`() {
        val max = MetadataClient.MAX_DATA_LIMIT
        assertTrue(isAtEnd(received = max, requested = max))
    }
}
