package com.olibrauma.dipteracore.engine.sending

import android.content.Context
import com.olibrauma.dipteracore.engine.payload.BinaryPayload
import com.olibrauma.dipteracore.engine.payload.CborPayload
import com.olibrauma.dipteracore.engine.payload.DeviceModel
import com.olibrauma.dipteracore.engine.payload.MsgpackPayload
import com.olibrauma.dipteracore.engine.prefs.enumPreference
import com.olibrauma.dipteracore.engine.transport.PayloadFormat
import com.olibrauma.dipteracore.engine.transport.Protocol
import kotlinx.coroutines.flow.StateFlow

/** Storage for the format. A device-local setting. */
class PayloadFormatStore(context: Context) {
    private val pref = enumPreference(context, file = "payload_format", key = "format", PayloadFormat.Default)

    val format: StateFlow<PayloadFormat> = pref.value

    fun set(value: PayloadFormat) = pref.set(value)
}

/** Storage for the protocol. A device-local setting. */
class ProtocolStore(context: Context) {
    private val pref = enumPreference(context, file = "protocol", key = "protocol", Protocol.Default)

    val protocol: StateFlow<Protocol> = pref.value

    fun set(value: Protocol) = pref.set(value)
}

/**
 * Corrects the chosen format to the one this model actually sends.
 *
 * **The choice is kept.** Even if unusable while another model is chosen, it applies again when switching back
 * to a model that allows it. The same as for sensor kinds ([DeviceModel.effective]).
 */
fun PayloadFormat.effectiveFor(model: DeviceModel): PayloadFormat =
    model.formats.let { if (this in it) this else it.first() }

/** Corrects the chosen protocol to the one this model actually uses. */
fun Protocol.effectiveFor(model: DeviceModel): Protocol =
    model.protocols.let { if (this in it) this else it.first() }

/** Where requests actually go. If the model's definition has another destination, that one. */
fun endpointFor(model: DeviceModel, protocol: Protocol): String =
    model.endpoints[protocol] ?: protocol.endpoint

// --------------------------------------------- Checking against the group

/**
 * What should be set in the group's binary parser to send with this combination.
 * **Null means "no parser needed (turn it off)".**
 *
 * When the parser is on, everything sent goes through it, **except HTTP with a `Content-Type`.** So:
 *
 * - [PayloadFormat.JSON] over [Protocol.HTTP]: `application/json` is set, so it skips the parser. Turning it off
 *   is simplest.
 * - [PayloadFormat.JSON] over UDP or TCP: there is nowhere to state the format, so it is treated as binary. A
 *   string that makes it read as JSON is needed.
 * - CBOR, MessagePack, binary: formats that assume the parser regardless, so each needs its string.
 */
fun parserNeed(
    model: DeviceModel,
    format: PayloadFormat,
    protocol: Protocol,
): ParserNeed? = when (format) {
    PayloadFormat.BINARY -> ParserNeed(BinaryPayload.format(model))
    PayloadFormat.CBOR -> ParserNeed(CborPayload.FORMAT)
    PayloadFormat.MSGPACK -> ParserNeed(MsgpackPayload.FORMAT)
    PayloadFormat.JSON -> when {
        protocol == Protocol.HTTP -> null
        // **When emulating a model, show the model's own name.** An owner of that device enters `@gpsmultiunit`
        // in the console, not `@json`.
        else -> (model.jsonParser ?: JSON_PARSER_FORMAT).let { recommended ->
            ParserNeed(recommended, alsoWorks = JsonReadingParsers - recommended)
        }
    }
}

/**
 * The string to set, plus **others that actually work too.**
 *
 * They are separate so the warning does not fire for nothing. Despite its name, `@gpsmultiunit` **reads JSON**
 * (measured: feeding it CBOR returns `is not valid JSON`), so as long as JSON is sent, the content comes out the
 * same as with `@json`. **Do not say "wrong" about something that is not broken.**
 */
data class ParserNeed(
    /** If nothing is set, ask for this one. */
    val recommended: String,
    /** Not worth changing. */
    val alsoWorks: Set<String> = emptySet(),
) {
    fun accepts(actual: String?): Boolean =
        actual?.trim().let { it == recommended || it in alsoWorks }
}

/** The predefined format that reads JSON received as binary as JSON. */
const val JSON_PARSER_FORMAT = "@json"

/**
 * The predefined format for GPS Multiunit SORACOM Edition.
 *
 * **It reads JSON** (measured). That device sends JSON, so only the name is the model's; it does the same as
 * [JSON_PARSER_FORMAT].
 */
const val MULTIUNIT_PARSER_FORMAT = "@gpsmultiunit"

/** A predefined format that reads JSON as is. */
private val JsonReadingParsers = setOf(JSON_PARSER_FORMAT, MULTIUNIT_PARSER_FORMAT)

/** Whether the group settings match what is about to be sent. */
enum class ParserMatch {
    /** They match. Nothing is shown. */
    OK,

    /** Needed but turned off. */
    DISABLED,

    /** Set, but different from what is sent. **The most dangerous:** it goes through, but the content comes out wrong. */
    MISMATCHED,
}

/**
 * The check before sending. **Returns nothing (null) if the group settings have not been read.**
 *
 * Warning about what is not known would turn a screen red just because it is not connected.
 *
 * @param enabled Whether the group's binary parser is on
 * @param actual The format string set on the group
 */
fun parserMatch(need: ParserNeed?, enabled: Boolean, actual: String?): ParserMatch = when {
    // Not needed (JSON over HTTP), so anything set is fine. **Measured:** with `@json` and with `@msgpack` set on the
    // group, JSON sent over HTTP arrived untouched, without the `binaryParserEnabled` flag that marks a pass through
    // the parser. A body with `Content-Type` does not go to the parser.
    need == null -> ParserMatch.OK
    !enabled -> ParserMatch.DISABLED
    !need.accepts(actual) -> ParserMatch.MISMATCHED
    else -> ParserMatch.OK
}
