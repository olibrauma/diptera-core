package com.olibrauma.dipteracore.engine.harvest

import com.olibrauma.dipteracore.engine.decision.canLoad
import com.olibrauma.dipteracore.engine.problem.Problem
import com.olibrauma.dipteracore.engine.settle
import com.olibrauma.dipteracore.engine.decision.Link
import com.olibrauma.dipteracore.engine.sim.SimKnowledge
import com.olibrauma.dipteracore.engine.metadata.FakeMetadataTransport
import com.olibrauma.dipteracore.engine.metadata.MetadataClient
import com.olibrauma.dipteracore.engine.metadata.MetadataResult
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sent data list. **Read only when reachable, and never mixed with the previous SIM's data.** */
class HarvestRepositoryTest {

    private class Fixture(test: TestScope) {
        val transport = FakeMetadataTransport()
        val known = SimKnowledge()
        var link = Link.UP
        val harvest = HarvestRepository(
            client = MetadataClient(transport),
            known = known,
            scope = test.backgroundScope,
            canLoad = { link.canLoad },
            default = StandardTestDispatcher(test.testScheduler),
        )
    }

    private fun page(vararg times: Long) = MetadataResult.Success(
        times.joinToString(",", "[", "]") { """{"time":$it,"content":"{}","contentType":"application/json"}""" },
    )

    private val firstPage = "GET /v1/subscriber/data?limit=30"
    private val latest = "GET /v1/subscriber/data?limit=1"

    @Test
    fun `when unreachable, neither sends nor shows loading`() = runTest {
        val f = Fixture(this)
        f.link = Link.DOWN
        f.harvest.load()
        assertFalse(f.harvest.loading.value)
        assertTrue(f.transport.calls.isEmpty())
    }

    @Test
    fun `fewer than requested is everything`() = runTest {
        val f = Fixture(this)
        f.transport.respond(firstPage, page(30, 20, 10))
        f.harvest.load()
        assertTrue(f.harvest.loading.value)
        settle()
        assertEquals(listOf(30L, 20L, 10L), f.harvest.entries.value.map { it.timeMillis })
        assertTrue(f.harvest.atEnd.value)
        assertFalse(f.harvest.loading.value)
    }

    @Test
    fun `a read failure is shown inside the list`() = runTest {
        val f = Fixture(this)
        f.transport.respond(firstPage, MetadataResult.Failure("HTTP 403", 403))
        f.harvest.load()
        settle()
        assertEquals(Problem.Soracom("HTTP 403", 403), f.harvest.error.value)
        assertFalse(f.harvest.loading.value)
    }

    @Test
    fun `if the endpoint changes before the reply, that data is not mixed in`() = runTest {
        val f = Fixture(this)
        f.transport.respond(firstPage, page(30))
        f.transport.hold(firstPage)
        f.harvest.load()
        runCurrent()
        f.known.forget()
        f.harvest.clear()
        f.transport.release(firstPage)
        settle()
        assertTrue(f.harvest.entries.value.isEmpty())
        assertFalse(f.harvest.loading.value)
    }

    @Test
    fun `the one entry after sending is added at the top`() = runTest {
        val f = Fixture(this)
        f.transport.respond(firstPage, page(20, 10))
        f.harvest.load()
        settle()
        f.transport.respond(latest, page(30))
        f.harvest.pollLatest()
        settle()
        assertEquals(listOf(30L, 20L, 10L), f.harvest.entries.value.map { it.timeMillis })
    }

    @Test
    fun `an empty list does not go back further`() = runTest {
        val f = Fixture(this)
        f.harvest.loadMore()
        assertTrue(f.transport.calls.isEmpty())
    }
}
