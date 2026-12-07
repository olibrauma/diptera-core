package com.olibrauma.dipteracore.ui.common

import com.olibrauma.dipteracore.ui.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SoracomErrorsTest {

    @Test
    fun `if the metadata service is disabled, it says to enable it`() {
        // The body received on a real device on 2026-11-04, with the group's metadata service turned off.
        assertEquals(
            R.string.soracom_error_metadata_disabled,
            SoracomErrors.known("HTTP 403 You are not allowed to access Metadata Server."),
        )
    }

    @Test
    fun `if not in a group, it says to join one`() {
        assertEquals(
            R.string.soracom_error_no_group,
            SoracomErrors.known("HTTP 400 Group Configuration for 001010000000000 not found"),
        )
    }

    @Test
    fun `unknown refusals are not rephrased`() {
        assertNull(SoracomErrors.known("""{"code":"XXX0000","message":"Something else"}"""))
    }
}
