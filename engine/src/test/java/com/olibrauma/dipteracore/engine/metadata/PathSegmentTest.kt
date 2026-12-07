package com.olibrauma.dipteracore.engine.metadata

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Encoding one path segment ([pathSegment]). Per RFC 3986, a space is `%20`. */
class PathSegmentTest {

    @Test
    fun `a space is %20, and separators and + are encoded too`() {
        assertEquals("my%20tag", pathSegment("my tag"))
        assertEquals("a%2Fb", pathSegment("a/b"))
        assertEquals("a%2Bb", pathSegment("a+b"))
        assertEquals("%E8%BB%8A%E8%BC%89", pathSegment("車載"))
    }

    @Test
    fun `deleting a tag with a space sends to the %20 path`() = runTest {
        val transport = FakeMetadataTransport()
        MetadataClient(transport).deleteTag("my tag")
        assertEquals("DELETE /v1/subscriber/tags/my%20tag", transport.calls.single())
    }
}
