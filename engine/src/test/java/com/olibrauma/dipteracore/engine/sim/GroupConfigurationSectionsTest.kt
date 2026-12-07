package com.olibrauma.dipteracore.engine.sim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Flattening group settings into sections and rows.
 *
 * The content comes in a different shape per group (unused namespaces have no key at all), so this checks it can be
 * read without relying on names known here. All values are made up.
 *
 * **Order is not checked.** The device's `JSONObject` keeps keys in insertion order, but the JVM version unit tests
 * use does not (measured: the order changes). Check order on a device.
 */
class GroupConfigurationSectionsTest {

    @Test
    fun `top-level keys become section headings, and nested keys are joined with dots`() {
        val sections = GroupConfiguration.sections(
            """{"SoracomHarvest":{"enabled":true,"category":{"type":"static"}}}"""
        )

        assertEquals(listOf("Soracom Harvest"), sections?.map { it.title })
        assertEquals(
            mapOf(
                "enabled" to "true",
                "category.type" to "static",
            ),
            sections?.single()?.rows?.toMap(),
        )
    }

    /** Values the response merely attaches. They are not feature settings, so they go in the last section. */
    @Test
    fun `values outside a namespace go to the other section`() {
        val sections = GroupConfiguration.sections(
            """{"SoracomAir":{"metadata":{"enabled":true}},"someNewKey":"v"}"""
        )

        assertEquals(listOf("Soracom Air", null), sections?.map { it.title })
        assertEquals(mapOf("someNewKey" to "v"), sections?.last()?.rows?.toMap())
    }

    /** Both can be checked on other screens. They are not mixed into the settings list. */
    @Test
    fun `operatorId and groupId are not shown`() {
        val sections = GroupConfiguration.sections(
            """{"SoracomAir":{"metadata":{"enabled":true}},"operatorId":"OP0","groupId":"g-1"}"""
        )

        assertEquals(listOf("Soracom Air"), sections?.map { it.title })
    }

    /** "There is a setting but it is empty" is a setting too. Removing the row would mix it up with no key at all. */
    @Test
    fun `empty objects, arrays and null stay as leaves`() {
        val sections = GroupConfiguration.sections(
            """{"UnifiedEndpoint":{"success":{},"paths":["a","b"],"pointer":null}}"""
        )

        assertEquals(
            mapOf(
                "success" to "{}",
                "paths" to """["a","b"]""",
                "pointer" to "null",
            ),
            sections?.single()?.rows?.toMap(),
        )
    }

    /** A blank row looks like "no value". Make it visible that it is an empty string. */
    @Test
    fun `empty strings are shown quoted`() {
        val sections = GroupConfiguration.sections("""{"SoracomHarvest":{"pointer":""}}""")

        assertEquals(mapOf("pointer" to "\"\""), sections?.single()?.rows?.toMap())
    }

    /** Not left to the response's order. Soracom features first, sorted by name within. */
    @Test
    fun `sections are ordered Soracom first, then by name`() {
        val sections = GroupConfiguration.sections(
            """{"UnifiedEndpoint":{"a":1},"SoracomHarvest":{"a":1},"SoracomAir":{"a":1}}"""
        )

        assertEquals(
            listOf("Soracom Air", "Soracom Harvest", "Unified Endpoint"),
            sections?.map { it.title },
        )
    }

    /** Its shape is not fixed, so it is not a section row. It is shown on a screen one level down. */
    @Test
    fun `user data is not shown in section rows`() {
        val sections = GroupConfiguration.sections(
            """{"SoracomAir":{"userdata":{"a":"b"},"metadata":{"enabled":true}}}"""
        )

        assertEquals(mapOf("metadata.enabled" to "true"), sections?.single()?.rows?.toMap())
    }

    /** A section with only userdata has no rows left. A heading alone is not shown. */
    @Test
    fun `sections with no rows left are not shown`() {
        val sections = GroupConfiguration.sections("""{"SoracomAir":{"userdata":"hello"}}""")

        assertEquals(emptyList<String>(), sections?.map { it.title })
    }

    /** Told apart by type, not content. JSON written in a string is still a string. */
    @Test
    fun `user data's storage form becomes its type`() {
        assertEquals(
            GroupConfiguration.UserData.Structured("""{"a":"b"}""", array = false),
            GroupConfiguration.userData("""{"SoracomAir":{"userdata":{"a":"b"}}}"""),
        )
        assertEquals(
            GroupConfiguration.UserData.Text("hello"),
            GroupConfiguration.userData("""{"SoracomAir":{"userdata":"hello"}}"""),
        )
        assertEquals(
            GroupConfiguration.UserData.Text("""{"a":"b"}"""),
            GroupConfiguration.userData("""{"SoracomAir":{"userdata":"{\"a\":\"b\"}"}}"""),
        )
        assertNull(GroupConfiguration.userData("""{"SoracomAir":{"metadata":{}}}"""))
    }

    @Test
    fun `null if the shape is unreadable`() {
        assertNull(GroupConfiguration.sections("not json"))
    }
}
