package com.olibrauma.dipteracore.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettledValueTest {

    @Test
    fun `when settled, the current value`() {
        assertEquals("now", settledValue(last = "before", current = "now", settling = false))
        assertNull(settledValue(last = "before", current = null, settling = false))
    }

    @Test
    fun `while rechecking, the last settled value`() {
        // Even if the failure disappears during a refresh, the previous failure stays shown.
        assertEquals("before", settledValue(last = "before", current = null, settling = true))
        assertEquals("before", settledValue(last = "before", current = "now", settling = true))
    }

    @Test
    fun `without a last settled value, the current value even while rechecking`() {
        assertEquals("now", settledValue(last = null, current = "now", settling = true))
    }
}
