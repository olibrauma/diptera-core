package com.olibrauma.dipteracore.engine.metadata

import android.content.Context
import androidx.annotation.RawRes
import com.olibrauma.dipteracore.engine.R
import org.json.JSONArray
import org.json.JSONObject

/**
 * How one field takes input. **Decided by the schema's type and enum.**
 *
 * Do not add kinds here. Adding them would mean the screen knows things the schema does not say, and it would
 * silently drift when the spec changes.
 */
enum class FieldKind {
    /** `type: string`. */
    TEXT,

    /** `type: integer`. */
    NUMBER,

    /** Has an `enum`. Choose from fixed values. */
    CHOICE,

    /** Has `additionalProperties`. Free keys and values. */
    PAIRS,
}

/** The spec for one value in the body. */
data class SchemaField(
    val name: String,
    val kind: FieldKind,
    val required: Boolean = false,
    val options: List<String> = emptyList(),
    val default: String? = null,
    val maximum: Long? = null,
    val minimum: Long? = null,
    val description: String? = null,
) {
    /**
     * A short hint for the field.
     *
     * Some descriptions run to hundreds of characters (the speed class includes the whole per-plan list), so
     * **only the first sentence** is taken. A sentence rather than a line, because some, like `expiryAction`,
     * write five lines' worth before a line break. The full text is in the API reference, alongside the
     * operation's description.
     */
    val hint: String?
        get() {
            val head = description?.lineSequence()?.firstOrNull()?.trim().orEmpty()
            if (head.isEmpty()) return null
            val stop = Sentence.find(head)?.range?.last ?: return head
            return head.substring(0, stop + 1).trim()
        }
}

/** Sentence boundaries: the Japanese full stop, and an English period plus whitespace. */
private val Sentence = Regex("""。|\.\s""")

/**
 * The body's shape. **There are only three because only three appear among the operations on this screen.**
 *
 * Shapes that do not appear (nested objects, arrays of arrays of objects, and so on) are not read by [ApiSchemas].
 * If an unreadable shape comes, that operation is treated as unable to build a body.
 */
sealed interface BodyShape {
    /** One object. Fields are stacked vertically. */
    data class Fields(val fields: List<SchemaField>) : BodyShape

    /** An array of objects. Rows of the same set of fields are added and removed. */
    data class Rows(val fields: List<SchemaField>) : BodyShape

    /** An array of fixed values. Just choose. */
    data class Choices(val options: List<String>, val description: String?) : BodyShape
}

/**
 * What the fields hold.
 *
 * The screen holds it, and [toJson] builds the body from it. Which container is used depends on [BodyShape],
 * so they are never filled at the same time.
 */
data class BodyInput(
    /** Fields of [BodyShape.Fields]. The key is the field name. */
    val fields: Map<String, String> = emptyMap(),
    /** Rows of [BodyShape.Rows]. Each row maps "field name → value". */
    val rows: List<Map<String, String>> = emptyList(),
    /** What was chosen in [BodyShape.Choices]. */
    val choices: Set<String> = emptySet(),
    /** Fields of [FieldKind.PAIRS]. The key is the field name; the content is a list of keys and values. */
    val pairs: Map<String, List<Pair<String, String>>> = emptyMap(),
)

/**
 * The one entry in an enum that **is not a value**.
 *
 * `setExpiryTime`'s `expiryAction` lists it as a choice. It means "send null", not a string to send. The schema's
 * `nullable: true` is what really says so; the enum lists it only for the docs.
 */
const val NULL_CHOICE = "(null value)"

/** Names of required fields that are empty. Empty means it may be sent. */
fun BodyShape.missing(input: BodyInput): List<String> = when (this) {
    // An empty array is still a valid body (it sends "set nothing"),
    // so zero rows does not by itself count as missing.
    is BodyShape.Choices -> emptyList()
    is BodyShape.Rows -> fields.filter { field ->
        field.required && input.rows.any { it[field.name].isNullOrBlank() }
    }.map { it.name }
    is BodyShape.Fields -> fields.filter { field ->
        field.required && when (field.kind) {
            FieldKind.PAIRS -> input.pairs[field.name].orEmpty().none { it.first.isNotBlank() }
            else -> input.fields[field.name].isNullOrBlank()
        }
    }.map { it.name }
}

/** Builds the body from the fields. **Empty fields are not sent** (Soracom holds the defaults). */
fun BodyShape.toJson(input: BodyInput): String = when (this) {
    is BodyShape.Choices -> JSONArray(options.filter { it in input.choices }).toString()
    is BodyShape.Rows -> JSONArray().apply {
        input.rows.forEach { row -> put(assemble(fields, row, emptyMap())) }
    }.toString()
    is BodyShape.Fields -> assemble(fields, input.fields, input.pairs).toString()
}

private fun assemble(
    fields: List<SchemaField>,
    values: Map<String, String>,
    pairs: Map<String, List<Pair<String, String>>>,
): JSONObject = JSONObject().apply {
    fields.forEach { field ->
        val value = values[field.name]?.trim()
        when (field.kind) {
            FieldKind.PAIRS -> {
                val entries = pairs[field.name].orEmpty().filter { it.first.isNotBlank() }
                if (entries.isNotEmpty()) {
                    put(field.name, JSONObject().apply { entries.forEach { put(it.first, it.second) } })
                }
            }
            // Sent as a number. The field does not accept anything that cannot be parsed.
            FieldKind.NUMBER -> value?.toLongOrNull()?.let { put(field.name, it) }
            FieldKind.CHOICE -> when {
                value.isNullOrEmpty() -> Unit
                value == NULL_CHOICE -> put(field.name, JSONObject.NULL)
                else -> put(field.name, value)
            }
            FieldKind.TEXT -> value?.takeIf { it.isNotEmpty() }?.let { put(field.name, it) }
        }
    }
}

/**
 * The body schemas. **Bundled with the app.**
 *
 * Same source and update process as [ApiDocs] (soracom-cli's `generators/assets/soracom-api.{ja,en}.yaml`).
 * Where that copies the operations' descriptions, this converts each `requestBody`'s `application/json` schema
 * into a form this screen can build from.
 *
 * **How to update.** Fetch the YAML above again and rewrite `res/raw/api_schemas_{ja,en}.json` from the
 * `requestBody` of the nine operations that take a body (`setGroup`, `putSubscriberTags`, `setExpiryTime`,
 * `subscriberDownlinkPingToUserEquipment`, `putBundles`, `updateSpeedClass`, `setImeiLock`, `registerSubscriber`,
 * `sendSms`).
 *
 * **Do not decide the fields here.** The fields on screen, their order, their choices and whether they are
 * required all come from here. There used to be hand-written templates, but their author did not know that
 * `downlink/ping` takes a count and a timeout, or that `expiryAction` has five values.
 */
object ApiSchemas {

    enum class Language(@RawRes val resId: Int) {
        JAPANESE(R.raw.api_schemas_ja),
        ENGLISH(R.raw.api_schemas_en),
        ;

        companion object {
            /** Follows the screen language. English for anything but Japanese. */
            fun of(languageTag: String): Language =
                if (languageTag.startsWith("ja")) JAPANESE else ENGLISH
        }
    }

    private val cache = mutableMapOf<Language, Map<String, BodyShape>>()

    /** Reads the schemas. Cached once read (a few KB, and they do not change). */
    fun load(context: Context, language: Language): Map<String, BodyShape> =
        cache.getOrPut(language) {
            runCatching {
                val text = context.resources.openRawResource(language.resId)
                    .bufferedReader()
                    .use { it.readText() }
                parse(text)
            }.getOrDefault(emptyMap())
        }

    /** `{"operationId": {"shape": "fields"|"rows"|"choices", ...}}`. */
    fun parse(json: String): Map<String, BodyShape> {
        val root = JSONObject(json)
        return buildMap {
            root.keys().forEach { id ->
                shape(root.getJSONObject(id))?.let { put(id, it) }
            }
        }
    }

    private fun shape(node: JSONObject): BodyShape? = when (node.optString("shape")) {
        "fields" -> BodyShape.Fields(fields(node.optJSONArray("fields")))
        "rows" -> BodyShape.Rows(fields(node.optJSONArray("fields")))
        "choices" -> BodyShape.Choices(
            options = node.optJSONArray("options").strings(),
            description = node.optString("description").takeIf { it.isNotEmpty() },
        )
        // Unknown shape. It is not read, so that operation cannot build a body.
        else -> null
    }

    private fun fields(array: JSONArray?): List<SchemaField> =
        (0 until (array?.length() ?: 0)).map { index ->
            val node = array!!.getJSONObject(index)
            SchemaField(
                name = node.getString("name"),
                kind = when (node.optString("kind")) {
                    "number" -> FieldKind.NUMBER
                    "choice" -> FieldKind.CHOICE
                    "pairs" -> FieldKind.PAIRS
                    else -> FieldKind.TEXT
                },
                required = node.optBoolean("required"),
                options = node.optJSONArray("options").strings(),
                default = node.optString("default").takeIf { it.isNotEmpty() },
                maximum = if (node.has("maximum")) node.getLong("maximum") else null,
                minimum = if (node.has("minimum")) node.getLong("minimum") else null,
                description = node.optString("description").takeIf { it.isNotEmpty() },
            )
        }

    private fun JSONArray?.strings(): List<String> =
        (0 until (this?.length() ?: 0)).map { this!!.getString(it) }
}
