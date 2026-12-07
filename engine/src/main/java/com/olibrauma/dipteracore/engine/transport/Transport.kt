package com.olibrauma.dipteracore.engine.transport

import com.olibrauma.dipteracore.engine.prefs.Identified

/**
 * The format. **Only the outer encoding differs.** Keys and steps inside are the same for all three.
 *
 * For anything but [JSON], **Soracom turns it back into JSON**, so the group's binary parser must be on with a
 * matching format. Otherwise Harvest stores something unreadable.
 */
enum class PayloadFormat(
    override val id: String,
    /**
     * The `Content-Type` when sending over HTTP. Binary and CBOR are meant for Soracom's parser, so they carry that
     * type. CBOR's is registered by RFC 8949. MessagePack was registered with IANA in 2024 as
     * `application/vnd.msgpack`, but this keeps `application/msgpack`, widely used since before registration.
     * Switch only after confirming Soracom handles it the same.
     */
    val mediaType: String,
) : Identified {

    /**
     * Bytes in a fixed layout ([com.olibrauma.dipteracore.engine.payload.BinaryPayload]).
     *
     * **Only layouts copied from what a model actually sends.** The content does not describe its own format, so it
     * cannot be read unless the same layout is pasted as the group's format string. It is not worth inventing a
     * layout for, so it can be chosen only when the model's definition has one.
     */
    BINARY("binary", "application/octet-stream"),

    /**
     * RFC 8949 CBOR. **The same tree as [JSON]**, just written compactly
     * ([com.olibrauma.dipteracore.engine.payload.CborPayload]). The group needs only the five characters `@cbor`, with
     * no per-model agreement.
     */
    CBOR("cbor", "application/cbor"),

    /**
     * MessagePack. **Same story as [CBOR], only the encoding differs**
     * ([com.olibrauma.dipteracore.engine.payload.MsgpackPayload]). The group needs `@msgpack`. Which to choose is only
     * a matter of the receiving side's needs.
     */
    MSGPACK("msgpack", "application/msgpack"),

    /** The built JSON as is. It skips the parser, so no group setting is needed. */
    JSON("json", "application/json"),
    ;

    companion object {
        val Default = JSON
    }
}

/**
 * The protocol. **Unified Endpoint has three endpoints.**
 *
 * They differ in more than the port. **Only [HTTP] looks at `Content-Type`.** [UDP] and [TCP] have nowhere to state
 * the format, so Soracom treats the content as binary. That is, JSON sent over UDP is fed to the group's binary parser
 * if it is on. Format ([PayloadFormat]) and protocol are chosen independently, but the combination changes how the
 * server receives it.
 *
 * Real devices exist that send JSON to the UDP endpoint.
 *
 * https://users.soracom.io/ja-jp/docs/unified-endpoint/entry-points/
 */
enum class Protocol(override val id: String, val port: Int) : Identified {

    /**
     * The lightest. **No reply.**
     *
     * Fire and forget: there is no way to know whether it arrived or whether the server accepted it. A recorded
     * "success" only means **it left the device.**
     */
    UDP("udp", UNIFIED_STREAM_PORT),

    /** Connects, then sends. A one-line reply tells whether Soracom accepted it. */
    TCP("tcp", UNIFIED_STREAM_PORT),

    /** The reply has a readable status code. The only protocol that can carry `Content-Type`. */
    HTTP("http", UNIFIED_HTTP_PORT),
    ;

    /** Where requests actually go. Also shown on screen in this form. */
    val endpoint: String get() = "$UNIFIED_HOST:$port"

    companion object {
        /** Default. The reply is readable, so the reason for a failure can be known. */
        val Default = HTTP
    }
}

/**
 * Unified Endpoint's host name. **All three protocols point to the same name;** only the port differs.
 *
 * https://users.soracom.io/ja-jp/docs/unified-endpoint/entry-points/
 */
const val UNIFIED_HOST = "uni.soracom.io"

/** The fixed address of [UNIFIED_HOST]. Inside Arc's AllowedIPs (100.127.64.0/18). */
const val UNIFIED_ADDRESS = "100.127.69.42"

/** The UDP and TCP endpoint. **A different port from HTTP.** */
const val UNIFIED_STREAM_PORT = 23080

/**
 * The HTTP endpoint.
 *
 * The spec lists both 80 and 8888, but **this calls 80.** The screen shows the one actually called.
 */
const val UNIFIED_HTTP_PORT = 80
