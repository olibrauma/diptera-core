package com.olibrauma.dipteracore.engine.sim

import com.olibrauma.dipteracore.engine.settle
import com.olibrauma.dipteracore.engine.metadata.FakeMetadataTransport
import com.olibrauma.dipteracore.engine.metadata.MetadataClient
import com.olibrauma.dipteracore.engine.metadata.MetadataResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Operations called from the Metadata service screen in settings. **Only the current endpoint's results are shown.** */
@OptIn(ExperimentalCoroutinesApi::class)
class MetadataConsoleTest {

    private class Fixture(test: TestScope) {
        val transport = FakeMetadataTransport()
        val known = SimKnowledge()
        var canSend = true
        val console = MetadataConsole(MetadataClient(transport), known, test.backgroundScope) { canSend }
    }

    @Test
    fun `shows the result as received`() = runTest {
        val f = Fixture(this)
        f.transport.respond("GET /v1/subscriber", MetadataResult.Success("{\"a\": 1}"))
        f.console.runMetadataOperation("sub", "GET", "/v1/subscriber", null)
        settle()
        assertEquals(MetadataCallState.Success("{\"a\": 1}"), f.console.metadataResults.value["sub"])
    }

    @Test
    fun `when it cannot send, it does not send and says so`() = runTest {
        val f = Fixture(this)
        f.canSend = false
        f.console.runMetadataOperation("sub", "GET", "/v1/subscriber", null)
        settle()
        assertEquals(MetadataCallState.NotSent, f.console.metadataResults.value["sub"])
        assertTrue(f.transport.calls.isEmpty())
    }

    @Test
    fun `when the endpoint changes, the previous result is cleared`() = runTest {
        val f = Fixture(this)
        f.transport.respond("GET /v1/subscriber", MetadataResult.Success("{}"))
        f.console.runMetadataOperation("sub", "GET", "/v1/subscriber", null)
        settle()

        f.known.forget()
        settle()
        assertTrue(f.console.metadataResults.value.isEmpty())
    }
}
