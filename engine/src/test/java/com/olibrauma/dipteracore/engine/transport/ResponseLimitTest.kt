package com.olibrauma.dipteracore.engine.transport

import java.io.IOException
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** Response bodies are read up to the limit. Whatever the peer returns, it never uses up the device's memory. */
class ResponseLimitTest {

    @Test
    fun `a body within the limit is read`() {
        assertEquals("abcd", "abcd".toResponseBody().stringAtMost(maxBytes = 4))
    }

    @Test
    fun `a body over the limit fails without reading`() {
        assertThrows(IOException::class.java) { "abcde".toResponseBody().stringAtMost(maxBytes = 4) }
    }
}
