package com.olibrauma.dipteracore.engine.sim

import org.json.JSONObject

/** Treats a missing value, JSON null and an empty string all as null. */
internal fun JSONObject.nullableString(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

/** Treats a missing value, JSON null and 0 or less all as null. */
internal fun JSONObject.nullableLong(key: String): Long? =
    if (isNull(key)) null else optLong(key).takeIf { it > 0L }
