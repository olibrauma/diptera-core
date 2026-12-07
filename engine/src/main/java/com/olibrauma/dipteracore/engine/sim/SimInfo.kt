package com.olibrauma.dipteracore.engine.sim

import org.json.JSONException
import org.json.JSONObject

/**
 * The SIM's basic information shown on the settings screen. Built from the metadata service's `/v1/subscriber`.
 *
 * The name is not a separate field; it is the `name` in `tags`.
 * (The "Name" in the Soracom console is the same thing.)
 */
data class SimInfo(
    /** The Soracom account's identifier. Refers to the owner, not the SIM. */
    val operatorId: String?,
    val simId: String,
    val imsi: String,
    val groupId: String?,
    val status: String?,
    val type: String?,
    val subscription: String?,
    val tags: Map<String, String>,
    // Items shown on the "Details" screen
    val msisdn: String?,
    val moduleType: String?,
    val ipAddress: String?,
    val speedClass: String?,
    /**
     * The APN.
     *
     * The response returns the same value in two ways, `apn` and `apns` (the latter is
     * `[{"apn": "...", "isDefault": true}]`). Arc returns only one, but the form that picks the default is kept.
     */
    val apn: String?,
    val serialNumber: String?,
    val expiryTimeMillis: Long?,
    val expiryAction: String?,
    val imei: String?,
    /**
     * Whether it can be terminated. **True means "termination protection removed"**, the dangerous side.
     *
     * Soracom's API names (enableTermination / disableTermination) follow this direction too, so "enable" is the
     * side that removes protection. The UI shows it the other way around, as "Protection" on/off, so do not mix
     * them up here.
     */
    val terminationEnabled: Boolean?,
) {
    val name: String? get() = tags[NAME_TAG]

    /**
     * What is shown to the user as "tags".
     *
     * Soracom implements the name as a `name` tag, but that is an implementation detail; to the user it is a
     * separate concept, so it is excluded from the tag list.
     */
    val userTags: Map<String, String> get() = tags - NAME_TAG

    companion object {
        const val NAME_TAG = "name"

        fun parse(json: String): SimInfo? = try {
            val o = JSONObject(json)
            val tagsObject = o.optJSONObject("tags")
            val tags = buildMap {
                tagsObject?.keys()?.forEach { key -> put(key, tagsObject.optString(key)) }
            }
            val session = o.optJSONObject("sessionStatus")
            SimInfo(
                operatorId = o.nullableString("operatorId"),
                simId = o.optString("simId").ifBlank { o.optString("iccid") },
                imsi = o.optString("imsi"),
                groupId = o.nullableString("groupId"),
                status = o.nullableString("status"),
                type = o.nullableString("type"),
                subscription = o.nullableString("subscription"),
                tags = tags,
                msisdn = o.nullableString("msisdn"),
                moduleType = o.nullableString("moduleType"),
                // On Arc, ipAddress is null, and the value actually assigned is in the session
                ipAddress = o.nullableString("ipAddress") ?: session?.nullableString("ueIpAddress"),
                speedClass = o.nullableString("speedClass"),
                apn = o.nullableString("apn") ?: o.optJSONArray("apns")?.let { apns ->
                    (0 until apns.length()).mapNotNull { apns.optJSONObject(it) }
                        .let { list -> list.firstOrNull { it.optBoolean("isDefault") } ?: list.firstOrNull() }
                        ?.nullableString("apn")
                },
                serialNumber = o.nullableString("serialNumber"),
                expiryTimeMillis = o.nullableLong("expiryTime"),
                expiryAction = o.nullableString("expiryAction"),
                imei = session?.nullableString("imei"),
                terminationEnabled = if (o.isNull("terminationEnabled")) {
                    null
                } else {
                    o.optBoolean("terminationEnabled")
                },
            )
        } catch (e: JSONException) {
            null
        }
    }
}
