package com.olibrauma.dipteracore.ui.common

import com.olibrauma.dipteracore.engine.problem.EditState
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.olibrauma.dipteracore.engine.payload.DeviceModel
import com.olibrauma.dipteracore.engine.payload.LocalizedText
import android.os.Build
import com.olibrauma.dipteracore.engine.payload.PayloadExtra
import com.olibrauma.dipteracore.engine.payload.SensorKind
import com.olibrauma.dipteracore.engine.transport.PayloadFormat
import com.olibrauma.dipteracore.engine.transport.Protocol
import com.olibrauma.dipteracore.engine.tunnel.ArcConnectionState
import com.olibrauma.dipteracore.ui.R

/* Screen names for :engine's enums. :engine has no text, so they are looked up here. */

/** Text written in the model's definition file. The screen language is decided by `locale_tag`. */
@Composable
fun LocalizedText.text(): String = resolve(stringResource(R.string.locale_tag))

/**
 * The model's name as called on screen. The definition that sends as this device itself ([DeviceModel.THIS_DEVICE_ID])
 * is called by the device's model name ("Pixel 8a"). If unavailable, "This device".
 */
@Composable
fun DeviceModel.label(): String = displayName(
    tag = stringResource(R.string.locale_tag),
    thisDeviceName = Build.MODEL?.trim()?.takeIf { it.isNotEmpty() } ?: stringResource(R.string.this_device),
)

/** A line added below the name on the selection screen. Only the definition that sends as this device itself has it. */
@Composable
fun DeviceModel.summary(): String? =
    if (id == DeviceModel.THIS_DEVICE_ID) stringResource(R.string.this_device_summary) else null

/**
 * Inserts a half-width space where Latin text and Japanese touch directly. Lets text with an inserted name use one
 * format both when the name ends in Latin characters ("… SORACOM Edition では") and when it does not ("この端末では").
 */
internal fun String.withLatinGaps(): String = replace(LatinJapaneseBoundary, " ")

private val LatinJapaneseBoundary =
    Regex("(?<=[A-Za-z0-9])(?=[\\u3040-\\u30FF\\u4E00-\\u9FFF])|(?<=[\\u3040-\\u30FF\\u4E00-\\u9FFF])(?=[A-Za-z0-9])")

@get:StringRes
val SensorKind.labelRes: Int
    get() = when (this) {
        SensorKind.LOCATION -> R.string.sensor_location
        SensorKind.ALTITUDE -> R.string.sensor_altitude
        SensorKind.SPEED -> R.string.sensor_speed
        SensorKind.BEARING -> R.string.sensor_bearing
        SensorKind.FIX_TIME -> R.string.sensor_fix_time
        SensorKind.ACCURACY -> R.string.sensor_accuracy
        SensorKind.BATTERY -> R.string.sensor_battery
        SensorKind.SIGNAL -> R.string.sensor_signal
        SensorKind.TEMPERATURE -> R.string.sensor_temperature
        SensorKind.ACCELERATION -> R.string.sensor_acceleration
        SensorKind.LIGHT -> R.string.sensor_light
    }

/** A note for kinds easily confused by name alone. Null if none. */
@get:StringRes
val SensorKind.helpRes: Int?
    get() = when (this) {
        // Shown as "temperature", it would be read as air temperature. A phone has only a battery thermometer.
        SensorKind.TEMPERATURE -> R.string.sensor_temperature_help_body
        else -> null
    }

@get:StringRes
val PayloadExtra.labelRes: Int
    get() = when (this) {
        PayloadExtra.TIME -> R.string.payload_extra_time
        PayloadExtra.KIND -> R.string.payload_extra_kind
    }

@get:StringRes
val PayloadFormat.labelRes: Int
    get() = when (this) {
        PayloadFormat.BINARY -> R.string.payload_format_binary
        PayloadFormat.CBOR -> R.string.payload_format_cbor
        PayloadFormat.MSGPACK -> R.string.payload_format_msgpack
        PayloadFormat.JSON -> R.string.payload_format_json
    }

@get:StringRes
val Protocol.labelRes: Int
    get() = when (this) {
        Protocol.UDP -> R.string.protocol_udp
        Protocol.TCP -> R.string.protocol_tcp
        Protocol.HTTP -> R.string.protocol_http
    }

@Composable
internal fun ArcConnectionState.toLabel(): String = when (this) {
    ArcConnectionState.DISCONNECTED -> stringResource(R.string.connection_disconnected)
    ArcConnectionState.CONNECTING -> stringResource(R.string.connection_connecting)
    ArcConnectionState.CONNECTED -> stringResource(R.string.connection_connected)
    // The peer is not responding. The config is readable but no one is at the destination (a vSIM that does not exist).
    ArcConnectionState.NO_HANDSHAKE -> stringResource(R.string.connection_no_handshake)
    ArcConnectionState.INCOMPLETE -> stringResource(R.string.connection_incomplete)
    ArcConnectionState.REVOKED -> stringResource(R.string.connection_revoked)
    ArcConnectionState.NOT_PERMITTED -> stringResource(R.string.connection_not_permitted)
    ArcConnectionState.ERROR -> stringResource(R.string.connection_error)
}

/** The display for no value. This is not copied. */
internal val emptyValue: String
    @Composable get() = stringResource(R.string.value_empty)

/** Takes one item from the values read. [emptyValue] if the item is missing, null if not read yet. */
@Composable
internal inline fun <T : Any> T?.valueOrEmpty(select: T.() -> String?): String? =
    this?.let { it.select() ?: emptyValue }

/**
 * Whether the value was confirmed by the last read. Null if it could not be read ([EditState.Failure]) or was not
 * requested because disconnected ([EditState.Offline]). The local state holds a value read before, and any change
 * since is unknown. Listing it as the current value would look read when it was not.
 *
 * **Not for values that never change.** A vSIM's SIM ID and IMSI stay the same from issue to termination, so the value
 * read before is still correct. While reading again ([EditState.Running]), the previous value stays.
 */
internal fun <T : Any> T?.ifConfirmed(state: EditState): T? =
    takeIf { state !is EditState.Failure && state !is EditState.Offline }

/**
 * Whether this is the first read in progress. **Value rows' "Loading" is decided by this.**
 *
 * The loading state is shared across screens, so another screen's read (the screen below being composed for predictive
 * back, for example) also makes it [EditState.Running]. A null value means not only "not read yet" but also "read, and
 * there is none", so showing "Loading" on every reread would make rows known to be empty flicker. [known] is the value
 * the read fills in.
 */
internal fun EditState.isFirstRead(known: Any?): Boolean = this is EditState.Running && known == null
