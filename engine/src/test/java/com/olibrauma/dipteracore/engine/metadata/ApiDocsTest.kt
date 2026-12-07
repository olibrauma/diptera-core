package com.olibrauma.dipteracore.engine.metadata

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bundled descriptions.
 *
 * The content is written by Soracom, so only **completeness** is checked here. Matching against the catalog is on the
 * :ui side, which owns the catalog.
 */
class ApiDocsTest {

    private fun bundled(language: String): Map<String, ApiDoc> =
        ApiDocs.parse(File("src/main/res/raw/api_docs_$language.json").readText())

    @Test
    fun `the English version has the same names`() {
        assertEquals(bundled("ja").keys, bundled("en").keys)
    }

    /** An empty description cannot be told apart from a missed copy. */
    @Test
    fun `no operation has an empty description`() {
        listOf("ja", "en").forEach { language ->
            bundled(language).forEach { (id, doc) ->
                assertTrue("$language: $id has an empty description", doc.description.isNotBlank())
                assertTrue("$language: $id has an empty summary", doc.summary.isNotBlank())
            }
        }
    }

    @Test
    fun `the language is chosen by the screen's language`() {
        assertEquals(ApiDocs.Language.JAPANESE, ApiDocs.Language.of("ja-JP"))
        assertEquals(ApiDocs.Language.ENGLISH, ApiDocs.Language.of("en-US"))
    }
}
