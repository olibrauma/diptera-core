package com.olibrauma.dipteracore.engine.payload

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.cbor.databind.CBORMapper
import com.olibrauma.dipteracore.engine.sensors.SensorSnapshot
import org.json.JSONArray
import org.json.JSONObject
import org.msgpack.jackson.dataformat.MessagePackFactory

/**
 * The content when sending CBOR. **The same as the JSON, just written compactly.**
 *
 * The main difference from binary ([BinaryPayload]) is that the layout is not decided here. Soracom's binary
 * parser has a **predefined format** `@cbor` that turns RFC 8949 CBOR back into JSON as is. So the string set
 * on the group is just the five characters `@cbor`, with no per-model format and no byte positions to manage.
 *
 * The content copies what [HarvestPayload] built. **Keys and steps are the same as the JSON**, so the record
 * stored in Harvest does not depend on how it was sent.
 *
 * Some real devices do the same: they choose CBOR as the transfer format in their configuration tool and set
 * `@cbor` as the group's binary parser. Emulating them follows those steps.
 *
 * **No tags.** `@cbor` does not support CBOR tag extensions (date-time types, big integers). Only numbers,
 * strings and booleans are sent here, so it does not matter, but take care when adding more.
 *
 * https://users.soracom.io/ja-jp/docs/binary-parser/predefined-format/
 */
object CborPayload {

    /** The string to set as the group's binary parser. **That is all.** */
    const val FORMAT = "@cbor"

    private val mapper = CBORMapper()

    fun encode(
        snapshot: SensorSnapshot,
        selection: SensorSelection = SensorSelection.All,
        model: DeviceModel,
        sentAt: Long = System.currentTimeMillis(),
    ): ByteArray = mapper.pack(snapshot, selection, model, sentAt)
}

/**
 * The content when sending MessagePack. **Same story as [CborPayload].**
 *
 * Soracom's binary parser has a predefined format `@msgpack`. Like CBOR, it describes its own format, so no
 * format string needs to be built here. The content copies the tree [HarvestPayload] built.
 *
 * CBOR and MessagePack are both "the same tree as the JSON, written compactly", and the only reason to choose
 * one is **the receiving side's needs**. Both exist because Soracom can read both.
 *
 * https://users.soracom.io/ja-jp/docs/binary-parser/predefined-format/
 */
object MsgpackPayload {

    /** The string to set as the group's binary parser. **That is all.** */
    const val FORMAT = "@msgpack"

    private val mapper = ObjectMapper(MessagePackFactory())

    fun encode(
        snapshot: SensorSnapshot,
        selection: SensorSelection = SensorSelection.All,
        model: DeviceModel,
        sentAt: Long = System.currentTimeMillis(),
    ): ByteArray = mapper.pack(snapshot, selection, model, sentAt)
}

/** Writes the built JSON tree compactly, as is. */
private fun ObjectMapper.pack(
    snapshot: SensorSnapshot,
    selection: SensorSelection,
    model: DeviceModel,
    sentAt: Long,
): ByteArray = writeValueAsBytes(HarvestPayload.toJson(snapshot, selection, model, sentAt).toPlain())

/**
 * Converts an `org.json` tree into plain Kotlin containers.
 *
 * Jackson does not know `JSONObject`, so passing it directly would write out **the container's shape**
 * (apparent properties such as `names` and `length`) instead of its content.
 */
private fun JSONObject.toPlain(): Map<String, Any?> = buildMap {
    keys().forEach { key -> put(key, this@toPlain.opt(key).toPlain()) }
}

private fun JSONArray.toPlain(): List<Any?> = (0 until length()).map { opt(it).toPlain() }

private fun Any?.toPlain(): Any? = when (this) {
    JSONObject.NULL -> null
    is JSONObject -> toPlain()
    is JSONArray -> toPlain()
    else -> this
}
