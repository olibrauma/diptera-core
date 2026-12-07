package com.olibrauma.dipteracore.ui.common

import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.problem.Problem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IfConfirmedTest {

    @Test
    fun `if it could not be read, the previous value is not shown`() {
        assertNull("old".ifConfirmed(EditState.Failure(Problem.Unreadable)))
    }

    @Test
    fun `if disconnected and not asked, the previous value is not shown`() {
        assertNull("old".ifConfirmed(EditState.Offline))
    }

    @Test
    fun `after reading and while rereading, it is shown as is`() {
        assertEquals("v", "v".ifConfirmed(EditState.Idle))
        assertEquals("v", "v".ifConfirmed(EditState.Running))
    }

    @Test
    fun `rereading does not show loading`() {
        // So a row known to have no value (no expiry) does not change when another screen reads.
        assertFalse(EditState.Running.isFirstRead(known = "SIM information read"))
    }

    @Test
    fun `loading is shown only while never read`() {
        assertTrue(EditState.Running.isFirstRead(known = null))
        assertFalse(EditState.Idle.isFirstRead(known = null))
    }
}
