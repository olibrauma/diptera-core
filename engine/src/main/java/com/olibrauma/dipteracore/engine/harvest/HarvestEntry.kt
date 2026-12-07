package com.olibrauma.dipteracore.engine.harvest

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * One sent record stored in Harvest.
 *
 * The `/v1/subscriber/data` response is an array of these, newest first.
 *
 * ```json
 * {"content":"{\"lat\":35.68,…}","contentType":"application/json","time":1786840471576}
 * ```
 *
 * @param timeMillis When Soracom received it (UNIX time, ms). This is the list's sort order.
 * @param content The body that was sent. For JSON, the string contains JSON (double encoded).
 * @param category The data category. **Not included** in this response (the console and other APIs include it,
 *   so it looks like an omission on Soracom's side). Missing stays missing.
 */
data class HarvestEntry(
    val timeMillis: Long,
    val content: String,
    val contentType: String,
    val category: String? = null,
) {

    /**
     * Reads the body as "key: value" pairs. Empty if it is not JSON.
     *
     * Used for the icon summary shown instead of the raw JSON.
     */
    val fields: List<Pair<String, String>> by lazy {
        val json = runCatching { JSONObject(content) }.getOrNull() ?: return@lazy emptyList()
        json.keys().asSequence().map { key -> key to json.get(key).toString() }.toList()
    }

    /**
     * The body shown on screen. JSON is indented to be readable.
     *
     * Values are not extracted or reordered. What matters here is exactly "what arrived"; adding our own
     * interpretation would hide differences from what the sender assumed. Anything that does not parse as JSON
     * is shown as it arrived.
     */
    val prettyContent: String by lazy {
        runCatching { JSONObject(content).toString(JSON_INDENT) }
            .recoverCatching { JSONArray(content).toString(JSON_INDENT) }
            .getOrDefault(content)
    }

    companion object {

        /** Indent width. Nesting is never deep, so keep it narrow to avoid overflowing sideways. */
        private const val JSON_INDENT = 2

        /** Parses the response array. Broken elements are discarded. */
        fun parseList(body: String): List<HarvestEntry> = try {
            val array = JSONArray(body)
            (0 until array.length()).mapNotNull { i ->
                array.optJSONObject(i)?.let { obj ->
                    HarvestEntry(
                        timeMillis = obj.optLong("time"),
                        content = obj.optString("content"),
                        contentType = obj.optString("contentType"),
                        category = obj.optString("category").ifBlank { null },
                    )
                }
            }
        } catch (e: JSONException) {
            emptyList()
        }
    }
}
