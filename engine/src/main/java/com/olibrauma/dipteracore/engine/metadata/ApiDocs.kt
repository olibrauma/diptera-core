package com.olibrauma.dipteracore.engine.metadata

import android.content.Context
import androidx.annotation.RawRes
import com.olibrauma.dipteracore.engine.R
import org.json.JSONObject

/** Soracom's description of one operation. */
data class ApiDoc(val summary: String, val description: String)

/**
 * The API reference descriptions. **Bundled with the app.**
 *
 * The text is not ours; it is copied from Soracom's OpenAPI (`generators/assets/soracom-api.{ja,en}.yaml`
 * in `soracom-cli`, the same source the user site at https://users.soracom.io/ja-jp/tools/api/reference/
 * renders). Only the operations shown on this screen are extracted into `res/raw/api_docs_{ja,en}.json`.
 *
 * **How to update.** Fetch the YAML above again and copy `summary` and `description` for each operation whose
 * `operationId` is in [com.olibrauma.dipteracore.ui.settings.SettingsCatalog.documentedOperationIds].
 * Do not reword them.
 *
 * It is not fetched at runtime **so that being able to read the descriptions does not depend on the network.**
 * The spec changes no faster than the app is released.
 */
object ApiDocs {

    enum class Language(@RawRes val resId: Int) {
        JAPANESE(R.raw.api_docs_ja),
        ENGLISH(R.raw.api_docs_en),
        ;

        companion object {
            /** Follows the screen language. English for anything but Japanese. */
            fun of(languageTag: String): Language =
                if (languageTag.startsWith("ja")) JAPANESE else ENGLISH
        }
    }

    private val cache = mutableMapOf<Language, Map<String, ApiDoc>>()

    /** Reads the descriptions. Cached once read (a few KB, and they do not change). */
    fun load(context: Context, language: Language): Map<String, ApiDoc> =
        cache.getOrPut(language) {
            runCatching {
                val text = context.resources.openRawResource(language.resId)
                    .bufferedReader()
                    .use { it.readText() }
                parse(text)
            }.getOrDefault(emptyMap())
        }

    /** The JSON shape is `{"operationId": {"summary": "...", "description": "..."}}`. */
    fun parse(json: String): Map<String, ApiDoc> {
        val root = JSONObject(json)
        return buildMap {
            root.keys().forEach { id ->
                val entry = root.getJSONObject(id)
                put(id, ApiDoc(entry.optString("summary"), entry.optString("description")))
            }
        }
    }
}
