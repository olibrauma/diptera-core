package com.olibrauma.dipteracore.engine.sending

import android.content.Context
import com.olibrauma.dipteracore.engine.payload.DeviceModel
import com.olibrauma.dipteracore.engine.payload.DeviceModelStore
import com.olibrauma.dipteracore.engine.payload.SensorKind
import com.olibrauma.dipteracore.engine.payload.SensorSelection
import com.olibrauma.dipteracore.engine.payload.SensorSelectionStore
import com.olibrauma.dipteracore.engine.transport.PayloadFormat
import com.olibrauma.dipteracore.engine.transport.Protocol

/**
 * Sending settings. **Device-local, nothing to do with Soracom.** Screens read and write each storage, and the
 * sending loop re-reads [current] every time.
 */
class SendingSettings(
    context: Context,
    /**
     * The model used for sending (`AppState.model`). If the chosen model is not usable now, a usable one.
     * **Which one is used is up to the decision**, so it is not chosen again here.
     */
    private val usedModel: () -> DeviceModel,
) {
    /** The chosen model to emulate. Decides the key names and steps of the JSON sent. */
    val model = DeviceModelStore(context)

    /** The chosen kinds to send. */
    val selection = SensorSelectionStore(context)

    /** The send interval. */
    val interval = ReportIntervalStore(context)

    /** The format. */
    val format = PayloadFormatStore(context)

    /** The protocol. */
    val protocol = ProtocolStore(context)

    /** A snapshot of the current settings. */
    fun current(): SendingConfig = SendingConfig(
        model = usedModel(),
        selection = selection.selection.value,
        intervalMillis = interval.millis.value,
        format = format.format.value,
        protocol = protocol.protocol.value,
    )
}

/**
 * A snapshot of the sending settings ([SendingSettings.current]). The model is the one used for sending. The rest
 * are **values as chosen**; correcting them for the model is up to the user of this value.
 */
data class SendingConfig(
    val model: DeviceModel,
    val selection: SensorSelection = SensorSelection.All,
    val intervalMillis: Long = ReportIntervalStore.DEFAULT_INTERVAL_MILLIS,
    val format: PayloadFormat = PayloadFormat.Default,
    val protocol: Protocol = Protocol.Default,
) {
    /** Whether location is sent with this model and selection. If so, ask for location permission before sending starts. */
    val sendsLocation: Boolean get() = SensorKind.LOCATION in model.effective(selection)

    /** Whether there is anything to send with this model and selection. If not, sending does not start. */
    val sendsAnything: Boolean get() = model.sendsAnything(selection)

    /** Whether there is anything else to send when location cannot be (no permission). Turning location off also removes what comes from the fix. */
    val sendsAnythingWithoutLocation: Boolean get() = model.sendsAnything(selection.with(SensorKind.LOCATION, false))
}
