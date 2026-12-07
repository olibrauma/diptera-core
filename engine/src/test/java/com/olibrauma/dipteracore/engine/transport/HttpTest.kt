package com.olibrauma.dipteracore.engine.transport

import org.junit.Assert.assertEquals
import org.junit.Test

class HttpTest {

    @Test
    fun `the failure body is the reason, so it is kept`() {
        assertEquals("HTTP 400 Harvest is disabled", httpFailureText(400, " Harvest is disabled\n"))
    }

    @Test
    fun `without a body, only the status`() {
        assertEquals("HTTP 405", httpFailureText(405, "  "))
    }
}
