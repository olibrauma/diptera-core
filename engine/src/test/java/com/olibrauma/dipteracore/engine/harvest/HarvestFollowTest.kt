package com.olibrauma.dipteracore.engine.harvest

import com.olibrauma.dipteracore.engine.problem.Problem
import com.olibrauma.dipteracore.engine.settle
import com.olibrauma.dipteracore.engine.decision.Link
import com.olibrauma.dipteracore.engine.sim.SimKnowledge
import com.olibrauma.dipteracore.engine.metadata.FakeMetadataTransport
import com.olibrauma.dipteracore.engine.metadata.MetadataClient
import com.olibrauma.dipteracore.engine.metadata.MetadataResult
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** How it reads while the home screen is shown ([HarvestRepository.follow]). */
class HarvestFollowTest {

    private class Fixture(test: TestScope) {
        val transport = FakeMetadataTransport()
        val reachable = MutableStateFlow(false)
        val served = MutableStateFlow(true)
        val linkUp = MutableStateFlow(true)
        val uploaded = MutableSharedFlow<Any>()
        val harvest = HarvestRepository(
            client = MetadataClient(transport),
            known = SimKnowledge(),
            scope = test.backgroundScope,
            canLoad = { linkUp.value },
            default = StandardTestDispatcher(test.testScheduler),
        )

        init {
            test.backgroundScope.launch { harvest.follow(reachable, served, linkUp, uploaded) }
            test.runCurrent()
        }

        fun calls(key: String) = transport.calls.count { it == key }
    }

    private fun page(vararg times: Long) = MetadataResult.Success(
        times.joinToString(",", "[", "]") { """{"time":$it,"content":"{}","contentType":"application/json"}""" },
    )

    private val firstPage = "GET /v1/subscriber/data?limit=30"
    private val latest = "GET /v1/subscriber/data?limit=1"

    @Test
    fun `does not read until reachable, then reads once and marks done`() = runTest {
        val f = Fixture(this)
        f.transport.respond(firstPage, page(10))
        settle()
        assertEquals(0, f.calls(firstPage))
        assertFalse(f.harvest.loadedOnce.value)

        f.reachable.value = true
        settle()
        assertEquals(1, f.calls(firstPage))
        assertTrue(f.harvest.loadedOnce.value)
    }

    @Test
    fun `repeated failures stop at 3 attempts, then it keeps the failure and marks done`() = runTest {
        val f = Fixture(this)
        f.transport.respond(firstPage, MetadataResult.Failure("HTTP 500", 500))
        f.reachable.value = true
        settle()
        assertEquals(3, f.calls(firstPage))
        assertTrue(f.harvest.loadedOnce.value)
        assertEquals(Problem.Soracom("HTTP 500", 500), f.harvest.error.value)
    }

    @Test
    fun `does not fetch without a group`() = runTest {
        val f = Fixture(this)
        f.served.value = false
        f.reachable.value = true
        settle()
        assertEquals(0, f.calls(firstPage))
        assertFalse(f.harvest.loadedOnce.value)
    }

    @Test
    fun `becomes unread when unreachable, and reads again when reachable again`() = runTest {
        val f = Fixture(this)
        f.transport.respond(firstPage, page(10))
        f.reachable.value = true
        settle()
        f.reachable.value = false
        settle()
        assertFalse(f.harvest.loadedOnce.value)
        f.reachable.value = true
        settle()
        assertEquals(2, f.calls(firstPage))
        assertTrue(f.harvest.loadedOnce.value)
    }

    @Test
    fun `after sending, fetches one entry after a short wait only when already loaded`() = runTest {
        val f = Fixture(this)
        f.transport.respond(firstPage, page(10))
        f.transport.respond(latest, page(20))

        f.uploaded.emit(Unit)
        settle()
        assertEquals(0, f.calls(latest))

        f.reachable.value = true
        settle()
        f.uploaded.emit(Unit)
        settle(millis = 1_000L)
        assertEquals(0, f.calls(latest))
        settle()
        assertEquals(1, f.calls(latest))
        assertEquals(listOf(20L, 10L), f.harvest.entries.value.map { it.timeMillis })
    }
}
