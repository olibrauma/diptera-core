package com.olibrauma.dipteracore.engine.payload

import android.content.Context
import com.olibrauma.dipteracore.engine.transport.PayloadFormat
import com.olibrauma.dipteracore.engine.transport.Protocol
import java.text.SimpleDateFormat
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToLong
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * The list of device models. **Reads each JSON file in `assets/devices/` as one model.**
 *
 * Adding a file adds a model. Android merges the assets of dependencies, so an app using this module can add
 * its own to its `assets/devices/`.
 *
 * **Mistakes throw at load time.** Silently ignoring an unknown key or kind would go unnoticed until records
 * missing a field had been sent for a while. How to write them: `docs/device-definitions.md`.
 */
class DeviceCatalog internal constructor(
    /** In display order (ascending `order`). */
    val models: List<DeviceModel>,
) {
    /** The model used the first time. The head of the list. */
    val default: DeviceModel = models.first()

    fun byId(id: String?): DeviceModel? = models.firstOrNull { it.id == id }

    companion object {
        private const val DIRECTORY = "devices"
        private const val EXTENSION = ".json"

        /** The loaded list. Assets do not change within the app, so it is read once per process. */
        @Volatile
        private var loaded: DeviceCatalog? = null

        /**
         * Reads from `assets/devices/`. **Read once per process; later calls return the same list**
         * (both Core and editions that add models use it, so assets are not re-read each time).
         */
        fun load(context: Context): DeviceCatalog =
            loaded ?: synchronized(this) { loaded ?: read(context).also { loaded = it } }

        private fun read(context: Context): DeviceCatalog {
            val assets = context.assets
            val names = assets.list(DIRECTORY).orEmpty().filter { it.endsWith(EXTENSION) }
            return parse(
                names.associateWith { name ->
                    assets.open("$DIRECTORY/$name").bufferedReader().use { it.readText() }
                },
            )
        }

        /** Builds from file name → content. Throws `IllegalArgumentException` on a bad definition. */
        fun parse(files: Map<String, String>): DeviceCatalog {
            require(files.isNotEmpty()) { "No device definitions" }
            val parsed = files.map { (name, text) ->
                try {
                    parseDefinition(name, JSONObject(text))
                } catch (e: JSONException) {
                    throw IllegalArgumentException("$name: ${e.message}", e)
                } catch (e: IllegalArgumentException) {
                    throw IllegalArgumentException("$name: ${e.message}", e)
                }
            }
            return DeviceCatalog(parsed.sortedWith(compareBy({ it.order }, { it.model.id })).map { it.model })
        }
    }
}

private class Definition(val model: DeviceModel, val order: Int)

private val TopKeys = setOf(
    "id", "order", "choosable", "name", "group", "formats", "protocols",
    "endpoints", "jsonParser", "hints", "fields", "binary",
)
private val FieldKeys = setOf(
    "key", "kind", "extra", "whenPresent", "value", "const", "fallback", "whenCharging",
    "convert", "min", "max", "sign", "time",
)
private val BinaryFieldKeys = FieldKeys - "extra" + setOf("type", "default")
private val TimeKeys = setOf("pattern", "zone", "hundredths")

private fun parseDefinition(fileName: String, json: JSONObject): Definition {
    json.requireOnly(TopKeys)
    val id = json.getString("id")
    require("$id.json" == fileName) { "id ($id) does not match the file name" }

    val fields = json.getJSONArray("fields").objects().map(::parseField)
    requireUnique(fields.map { it.key }, "fields")

    val binary = json.optJSONArray("binary")?.objects()?.map(::parseBinaryField)?.also { list ->
        requireUnique(list.map { it.key }, "binary")
    }?.let(::BinaryLayout)

    val formats = json.getJSONArray("formats").strings().map { lookup(it, "formats", PayloadFormat.entries, PayloadFormat::id) }
    require(formats.isNotEmpty()) { "formats is empty" }
    require((PayloadFormat.BINARY in formats) == (binary != null)) {
        "binary in formats and the binary layout must be written as a pair"
    }
    val protocols = json.getJSONArray("protocols").strings().map { lookup(it, "protocols", Protocol.entries, Protocol::id) }
    require(protocols.isNotEmpty()) { "protocols is empty" }

    val endpoints = json.optJSONObject("endpoints")?.let { endpoints ->
        endpoints.keyList().associate { key ->
            val protocol = lookup(key, "endpoints", Protocol.entries, Protocol::id)
            // UDP and TCP have no way to choose a destination. It could be written but would have no effect; only the screen would change.
            require(protocol == Protocol.HTTP) { "Only http can be written in endpoints: $key" }
            require(protocol in protocols) { "$key in endpoints is not in protocols" }
            protocol to endpoints.getString(key)
        }
    }.orEmpty()

    val hintsJson = json.getJSONObject("hints")
    val hints = hintsJson.keyList().associateWith { localized(hintsJson.getJSONObject(it), "hints.$it") }
    val expected = fields.mapNotNull { it.kind?.id ?: it.extra?.id }.toSet()
    require(hints.keys == expected) {
        "hints must cover exactly the kinds that appear in fields: missing ${expected - hints.keys}, extra ${hints.keys - expected}"
    }

    return Definition(
        model = DeviceModel(
            id = id,
            name = localized(json.getJSONObject("name"), "name"),
            group = json.optJSONObject("group")?.let { localized(it, "group") },
            choosable = json.optBoolean("choosable", false),
            formats = formats,
            protocols = protocols,
            endpoints = endpoints,
            jsonParser = if (json.has("jsonParser")) json.getString("jsonParser") else null,
            hints = hints,
            fields = fields,
            binary = binary,
        ),
        order = json.getInt("order"),
    )
}

private fun parseField(json: JSONObject): DeviceField {
    json.requireOnly(FieldKeys)
    val key = json.getString("key")
    val where = "fields.$key"
    require(json.has("kind") != json.has("extra")) { "$where: write exactly one of kind or extra" }
    listOf("const", "whenCharging").filter(json::has).forEach { name ->
        val value = json.get(name)
        require(value is String || value is Number || value is Boolean) {
            "$where.$name: write a string, number or boolean ($value)"
        }
    }
    return DeviceField(
        key = key,
        extra = json.optionalString("extra")?.let { lookup(it, "$where.extra", PayloadExtra.entries, PayloadExtra::id) },
        condition = parseCondition(json, where),
        value = parseValue(json, where),
    )
}

private fun parseBinaryField(json: JSONObject): BinaryField {
    json.requireOnly(BinaryFieldKeys)
    val key = json.getString("key")
    val where = "binary.$key"
    val type = BinaryType.parse(json.getString("type"))
    listOf("const", "default", "whenCharging").filter(json::has).forEach { name ->
        val value = json.get(name)
        require(type.accepts(value)) { "$where.$name: value does not fit ${type.spec} ($value)" }
    }
    return BinaryField(
        key = key,
        type = type,
        condition = parseCondition(json, where),
        value = parseValue(json, where),
        default = if (json.has("default")) json.get("default") else null,
    )
}

private fun parseCondition(json: JSONObject, where: String) = FieldCondition(
    kind = json.optionalString("kind")?.let { sensorKind(it, "$where.kind") },
    whenPresent = json.optJSONArray("whenPresent")?.strings()
        ?.map { valueSource(it, "$where.whenPresent") }.orEmpty(),
)

private fun parseValue(json: JSONObject, where: String): FieldValue {
    require(json.has("value") != json.has("const")) { "$where: write exactly one of value or const" }
    val shapers = listOf("convert", "time", "sign").filter(json::has)
    require(shapers.size <= 1) { "$where: $shapers cannot be written together" }
    require(!json.has("fallback") || json.has("value")) { "$where: write fallback together with value" }
    return FieldValue(
        constant = if (json.has("const")) json.get("const") else null,
        source = json.optionalString("value")?.let { valueSource(it, "$where.value") },
        fallback = json.optionalString("fallback")?.let { valueSource(it, "$where.fallback") },
        whenCharging = if (json.has("whenCharging")) json.get("whenCharging") else null,
        transform = parseShaper(json, where).then(parseClamp(json, where)),
    )
}

/** Changes the value's shape. One of `convert`, `time` or `sign`. */
private fun parseShaper(json: JSONObject, where: String): (Any) -> Any = when {
    json.has("convert") -> when (val name = json.getString("convert")) {
        "abs" -> { value -> abs((value as Number).toDouble()) }
        "round" -> { value -> (value as Number).toDouble().roundToLong() }
        "milli_g" -> { value -> milliG((value as Number).toDouble()) }
        else -> throw IllegalArgumentException("$where.convert: unknown conversion $name")
    }
    json.has("time") -> parseTime(json.getJSONObject("time"), "$where.time")
    json.has("sign") -> {
        val sign = json.getJSONArray("sign").strings()
        require(sign.size == 2) { "$where.sign: write two values, [zero or more, negative]" }
        val (positive, negative) = sign
        val shaper: (Any) -> Any = { value -> if ((value as Number).toDouble() >= 0) positive else negative }
        shaper
    }
    else -> { value -> value }
}

private fun parseTime(json: JSONObject, where: String): (Any) -> Any {
    json.requireOnly(TimeKeys)
    val pattern = json.getString("pattern")
    val zone = json.getString("zone")
    require(zone in TimeZone.getAvailableIDs()) { "$where.zone: unknown time zone $zone" }
    SimpleDateFormat(pattern, java.util.Locale.US) // Rejects an unreadable pattern here
    val withHundredths = json.optBoolean("hundredths", false)
    return { value ->
        val at = (value as Number).toLong()
        stamp(pattern, zone, at) + if (withHundredths) hundredths(at) else ""
    }
}

/** Clamps to `min` and `max`. */
private fun parseClamp(json: JSONObject, where: String): (Any) -> Any {
    if (!json.has("min") && !json.has("max")) return { it }
    require(json.has("min") && json.has("max")) { "$where: write min and max as a pair" }
    val min = json.getLong("min")
    val max = json.getLong("max")
    require(min <= max) { "$where: min is greater than max" }
    return { value ->
        if (value is Double) value.coerceIn(min.toDouble(), max.toDouble()) else (value as Number).toLong().coerceIn(min, max)
    }
}

private fun ((Any) -> Any).then(next: (Any) -> Any): (Any) -> Any = { next(this(it)) }

private fun localized(json: JSONObject, where: String): LocalizedText {
    val byTag = json.keyList().associateWith(json::getString)
    require(LocalizedText.FALLBACK_TAG in byTag) { "$where: ${LocalizedText.FALLBACK_TAG} is missing" }
    return LocalizedText(byTag)
}

private fun sensorKind(id: String, where: String) = lookup(id, where, SensorKind.entries, SensorKind::id)

private fun valueSource(id: String, where: String) = lookup(id, where, ValueSource.entries, ValueSource::id)

private fun <T> lookup(id: String, where: String, entries: List<T>, idOf: (T) -> String): T =
    requireNotNull(entries.firstOrNull { idOf(it) == id }) {
        "$where: unknown value $id (allowed: ${entries.map(idOf)})"
    }

private fun requireUnique(keys: List<String>, where: String) {
    val repeated = keys.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
    require(repeated.isEmpty()) { "$where: duplicate keys $repeated" }
}

private fun JSONObject.requireOnly(allowed: Set<String>) {
    val unknown = keyList().toSet() - allowed
    require(unknown.isEmpty()) { "Unknown keys $unknown (allowed: $allowed)" }
}

private fun JSONObject.keyList(): List<String> = keys().asSequence().toList()

private fun JSONObject.optionalString(key: String): String? = if (has(key)) getString(key) else null

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map(::getJSONObject)

private fun JSONArray.strings(): List<String> = (0 until length()).map(::getString)
