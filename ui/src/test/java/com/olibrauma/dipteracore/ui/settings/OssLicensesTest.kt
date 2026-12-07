package com.olibrauma.dipteracore.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * How the list generated at build time is read.
 *
 * Its content is written by oss-licenses-plugin, so only **how lines are parsed** is checked. The form is
 * `offset:length name`, and names can contain spaces and symbols.
 */
class OssLicensesTest {

    @Test
    fun `splits into offset, length and name`() {
        val license = OssLicenses.parse("0:46 Activity Compose")

        assertEquals("Activity Compose", license?.name)
    }

    /** Even if the name has spaces, the position is up to the first space. */
    @Test
    fun `does not split at spaces in the name`() {
        assertEquals(
            "Android Resource Inspection - Annotations",
            OssLicenses.parse("114240:11358 Android Resource Inspection - Annotations")?.name,
        )
    }

    @Test
    fun `unreadable lines are excluded`() {
        assertNull(OssLicenses.parse(""))
        assertNull(OssLicenses.parse("name only"))
        assertNull(OssLicenses.parse("0 name"))
        assertNull(OssLicenses.parse("a:b name"))
        assertNull(OssLicenses.parse("0:46 "))
    }
}
