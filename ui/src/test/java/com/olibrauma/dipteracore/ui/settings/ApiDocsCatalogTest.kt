package com.olibrauma.dipteracore.ui.settings

import com.olibrauma.dipteracore.engine.metadata.ApiDocs
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Catches the miss of adding an operation to the catalog but forgetting to copy its description.
 *
 * Descriptions are bundled in :engine (written by Soracom). The catalog is in :ui.
 */
class ApiDocsCatalogTest {

    @Test
    fun `every name the catalog looks up exists in the Japanese version`() {
        val docs = ApiDocs.parse(File("../engine/src/main/res/raw/api_docs_ja.json").readText())

        assertEquals(emptySet<String>(), SettingsCatalog.documentedOperationIds - docs.keys)
    }
}
