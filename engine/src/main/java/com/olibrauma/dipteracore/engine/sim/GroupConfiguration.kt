package com.olibrauma.dipteracore.engine.sim

import org.json.JSONArray
import org.json.JSONObject

/**
 * **The configuration of the group** this SIM belongs to.
 *
 * It comes from the metadata service's `/v1/subscriber/configuration` (measured). The same content as
 * `configuration` returned by the Soracom API's `Group:getGroup` can be read as is through the tunnel, without an
 * API key. The only difference is that `operatorId` and `groupId` are added.
 *
 * ```json
 * {
 *   "SoracomHarvest": { "enabled": true, "batchWrite": {…}, "category": {…} },
 *   "SoracomAir": { "metadata": { "enabled": true, "readonly": false, … }, "userdata": {…} },
 *   "operatorId": "OP00…", "groupId": "75af…"
 * }
 * ```
 *
 * **Whether Harvest Data is on can be known only here.** Whether sent data can be read (`/v1/subscriber/data`) is
 * a separate matter: data already stored can be read even after turning it off, and with it on, zero records
 * returns empty. Treating a successful read as proof that it is on would be wrong in both directions.
 */
data class GroupConfiguration(
    /** Whether Soracom Harvest Data is on. */
    val harvestEnabled: Boolean,
    /** Whether the metadata service is on. */
    val metadataEnabled: Boolean,
    /** Whether the metadata service is read only. */
    val metadataReadOnly: Boolean,
    /**
     * Whether the binary parser is on.
     *
     * **When on, everything sent goes through it** (except HTTP with a `Content-Type`). If the format being sent
     * and [binaryParserFormat] disagree, Harvest stores something unreadable.
     */
    val binaryParserEnabled: Boolean,
    /** The binary parser's format string. Can also be a predefined name such as `@cbor`. */
    val binaryParserFormat: String?,
    /** The group it belongs to. */
    val groupId: String?,
) {
    companion object {

        /**
         * Keys that do not become sections. **Both can be checked on other screens.**
         *
         * `operatorId` is in About, and `groupId` is in the row at the top of this screen. They are not settings;
         * they are added only to show which group the response is for, so they are not mixed into the settings.
         */
        private val OMITTED = setOf("operatorId", "groupId")

        /** Prefix of the namespaces listed first. */
        private const val SORACOM = "Soracom"

        /** Where the user data is: inside `SoracomAir`. The row and screen are named after this key too. */
        private const val AIR = "SoracomAir"
        const val USER_DATA = "userdata"

        fun parse(json: String): GroupConfiguration? = try {
            val root = JSONObject(json)
            val harvest = root.optJSONObject("SoracomHarvest")
            val air = root.optJSONObject("SoracomAir")
            val metadata = air?.optJSONObject("metadata")
            GroupConfiguration(
                // The whole namespace missing = the feature was never configured = off.
                harvestEnabled = harvest?.optBoolean("enabled", false) == true,
                metadataEnabled = metadata?.optBoolean("enabled", false) == true,
                metadataReadOnly = metadata?.optBoolean("readonly", false) == true,
                // The whole namespace missing = never configured = off (the default).
                binaryParserEnabled = air?.optBoolean("binaryParserEnabled", false) == true,
                binaryParserFormat = air?.optString("binaryParserFormat")
                    ?.takeIf { it.isNotBlank() },
                groupId = root.optString("groupId").takeIf { it.isNotBlank() },
            )
        } catch (_: Exception) {
            null
        }

        /**
         * Splits the response into sections by top-level namespace. Null if the shape cannot be read.
         *
         * Top-level keys are feature names such as `SoracomHarvest` and `UnifiedEndpoint`, and **they become the
         * section headings.** Nested objects inside are flattened by joining names with dots (the settings tree is
         * shallow, and a section per level would produce a row of one-line sections).
         *
         * Only nested objects with content are expanded. **Empty objects and arrays are shown as leaves:** "a
         * setting with no content" is also part of the configuration, and dropping the row would make it
         * indistinguishable from the key not existing. Rows within a section are not reordered (on the device,
         * `JSONObject` keeps insertion order; the JVM edition used by unit tests does not, so row order cannot be
         * checked in tests).
         *
         * **Only the section order is not left to the response.** Those starting with `Soracom` come first, sorted by
         * name, and the rest follow. Soracom's features are the core and the others attach around them, so where to
         * look stays fixed.
         *
         * Top-level values that belong to no namespace are gathered last into a section with no heading
         * ([Section.title] is null). The screen calls it "Other". The two in [OMITTED] are excluded.
         *
         * **User data is not included here** ([userData]). Its length and shape cannot be decided here (it may be a
         * one-line string or nested JSON), so listing it alongside the other settings would let that one section grow
         * without limit.
         */
        fun sections(json: String): List<Section>? = try {
            val root = JSONObject(json)
            val loose = mutableListOf<Pair<String, String>>()
            val namespaces = mutableListOf<Pair<String, Section>>()
            root.keys().forEach { key ->
                if (key in OMITTED) return@forEach
                val value = root.get(key)
                if (value is JSONObject && value.length() > 0) {
                    val rows = buildList {
                        flattenInto(value, prefix = "", skip = if (key == AIR) USER_DATA else null)
                    }
                    if (rows.isNotEmpty()) namespaces += key to Section(title(key), rows)
                } else {
                    loose.leaf(key, value)
                }
            }
            buildList {
                namespaces
                    .sortedWith(compareBy({ if (it.first.startsWith(SORACOM)) 0 else 1 }, { it.first }))
                    .forEach { (_, section) -> add(section) }
                if (loose.isNotEmpty()) add(Section(null, loose))
            }
        } catch (_: Exception) {
            null
        }

        /** The heading's display form. `SoracomHarvest` → `Soracom Harvest`. */
        private fun title(key: String): String =
            key.replace(Regex("(?<=[a-z0-9])(?=[A-Z])"), " ")

        private fun MutableList<Pair<String, String>>.flattenInto(
            o: JSONObject,
            prefix: String,
            skip: String? = null,
        ) {
            o.keys().forEach { key ->
                if (key == skip) return@forEach
                val name = if (prefix.isEmpty()) key else "$prefix.$key"
                val value = o.get(key)
                if (value is JSONObject && value.length() > 0) {
                    flattenInto(value, name)
                } else {
                    leaf(name, value)
                }
            }
        }

        private fun MutableList<Pair<String, String>>.leaf(name: String, value: Any) {
            when (value) {
                is JSONObject -> add(name to "{}")
                is JSONArray -> add(name to value.toString())
                JSONObject.NULL -> add(name to "null")
                // An empty string would make the row blank and look like "no value". Add quotes so an empty value
                // that is set stays visible.
                else -> add(name to value.toString().ifEmpty { "\"\"" })
            }
        }

        /**
         * User data. Any value set on the group, which the SIM can read through this response.
         *
         * **How it was saved shows in the response.** The console lets you save it as JSON or as a plain string;
         * the former comes back nested and the latter as a string. A **string** written as `{"a":1}` also comes back
         * as a string, so they are told apart by type, not content. That is why it is not reinterpreted here.
         *
         * Null if there is none.
         */
        fun userData(json: String): UserData? = try {
            when (val value = JSONObject(json).optJSONObject(AIR)?.opt(USER_DATA)) {
                null, JSONObject.NULL -> null
                is JSONObject ->
                    if (value.length() == 0) null else UserData.Structured(value.toString(), array = false)
                is JSONArray ->
                    if (value.length() == 0) null else UserData.Structured(value.toString(), array = true)
                else -> value.toString().takeIf { it.isNotBlank() }?.let(UserData::Text)
            }
        } catch (_: Exception) {
            null
        }

        /**
         * Flattens any JSON into "name: value" pairs. Null if it is not an object.
         *
         * Used to show user data saved as JSON in the same rows as the group settings.
         */
        fun flatten(json: String): List<Pair<String, String>>? = try {
            buildList { flattenInto(JSONObject(json), prefix = "") }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * One section. [title] is the heading and [rows] are "name: value" pairs.
     */
    /** One section. A null [title] is the section that gathers values belonging to no namespace. */
    data class Section(val title: String?, val rows: List<Pair<String, String>>)

    /**
     * The content of user data. **How it was saved becomes the type.**
     *
     * It is told apart by the type in the response itself: if `SoracomAir.userdata` comes nested (`JSONObject` /
     * `JSONArray`), it was saved as JSON; if it comes as a string, it was saved as a string. The content is not looked at.
     */
    sealed interface UserData {
        /** Whether it is saved as JSON. The screen shows this as true / false. */
        val savedAsJson: Boolean

        /** Saved as JSON. [json] is the nested value as received. */
        data class Structured(val json: String, val array: Boolean) : UserData {
            override val savedAsJson: Boolean get() = true
        }

        /** Saved as a string. A string is a string, even if its content looks like JSON. */
        data class Text(val text: String) : UserData {
            override val savedAsJson: Boolean get() = false
        }
    }
}
