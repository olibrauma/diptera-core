package com.olibrauma.dipteracore.engine.payload

import android.content.Context
import com.olibrauma.dipteracore.engine.prefs.Preference
import com.olibrauma.dipteracore.engine.sensors.SensorSnapshot
import com.olibrauma.dipteracore.engine.transport.PayloadFormat
import com.olibrauma.dipteracore.engine.transport.Protocol
import kotlinx.coroutines.flow.StateFlow

/**
 * A device model to emulate. **Key names and value steps differ by model.**
 *
 * Even "battery" is sent as levels 1 to 3 by some models, as a 0 to 100 percentage by others, and as a fixed set
 * of values by others. So turning kinds ([SensorKind]) on and off cannot emulate the shape; the user chooses
 * the model itself.
 *
 * **The content is read from definition files** ([DeviceCatalog]): one model is one JSON file in
 * `assets/devices/`. Model names are not brought into the code. How to write them: `docs/device-definitions.md`.
 * Diptera Core ships only the definition for this device itself (custom); definitions that emulate real products
 * are added by apps using Core, in their own `assets/devices/`.
 */
class DeviceModel internal constructor(
    val id: String,
    /** The name written in the definition. **On screen, go through [displayName]** (this device is called by its model name). */
    internal val name: LocalizedText,
    /**
     * The heading this model is grouped under when choosing. Null means no heading, listed first. How to
     * position it ("Emulation" for reproducing a product) is up to the app that adds the definition.
     */
    val group: LocalizedText?,
    /** Whether the user can choose the kinds. While emulating a model, they follow what that model has. */
    val choosable: Boolean,
    /** Formats it can send. **The first is the default.** What the real device cannot do is not offered. */
    val formats: List<PayloadFormat>,
    /** Protocols it can use. **The first is the default.** */
    val protocols: List<Protocol>,
    /** Destinations other than the plain endpoint ([Protocol.endpoint]). Only HTTP can have them. */
    val endpoints: Map<Protocol, String>,
    /** The parser recommended for JSON over UDP or TCP. Null means `@json`. */
    val jsonParser: String?,
    private val hints: Map<String, LocalizedText>,
    /** Fields included in the JSON. **Included in this order.** */
    internal val fields: List<DeviceField>,
    /** The layout for sending binary. Only when [formats] includes [PayloadFormat.BINARY]. */
    internal val binary: BinaryLayout?,
) {
    /**
     * The sensor kinds the model has. Kinds it does not have are not sent. On the send screen, this directly
     * sets the switches (which cannot be changed while emulating).
     */
    val kinds: Set<SensorKind> = fields.mapNotNullTo(linkedSetOf()) { it.kind }

    /** Keys included in the JSON. **Included in this order.** */
    val keys: List<String> = fields.map { it.key }

    /** Things in the body that are not measured values. They cannot be removed, so the screen only shows that they are included. */
    val extras: Set<PayloadExtra> = fields.mapNotNullTo(linkedSetOf()) { it.extra }

    /**
     * The kinds actually sent.
     *
     * **While a model is chosen, the user's selection is ignored.** "Emulating" means sending every sensor the
     * model has; if some could be removed, it would not be emulation. The selection is kept, not cleared, and
     * applies again when switching back to a model that allows choosing.
     *
     * With a model that allows choosing, turning location off also stops everything derived from positioning.
     */
    fun effective(selection: SensorSelection): SensorSelection {
        if (!choosable) return SensorSelection(kinds)
        val chosen = selection.enabled intersect kinds
        return SensorSelection(
            if (SensorKind.LOCATION in chosen) chosen else chosen.filterNotTo(linkedSetOf()) { it.group == SensorGroup.FIX },
        )
    }

    /** Whether the kind can be turned on or off under the current selection. Things derived from positioning only when location is sent. */
    fun canChoose(kind: SensorKind, selection: SensorSelection): Boolean =
        choosable && (kind == SensorKind.LOCATION || kind.group != SensorGroup.FIX || SensorKind.LOCATION in selection)

    /**
     * Whether any kind can be in the body under the current selection, whether or not values are available.
     *
     * If none, nothing would be sent, so sending is not allowed to start. [hasReading] decides each time; this
     * decides before starting.
     */
    fun sendsAnything(selection: SensorSelection): Boolean = effective(selection).enabled.isNotEmpty()

    /**
     * Whether any measured value goes into the body. **Looks at the fields actually built.**
     *
     * If none, nothing is sent. An empty record makes it impossible to tell later whether it "did not arrive"
     * or "could not measure". The kinds alone cannot decide this: with location off and only accuracy chosen,
     * there is an accuracy value but no field.
     */
    fun hasReading(snapshot: SensorSnapshot, selection: SensorSelection): Boolean {
        val on = effective(selection)
        return fields.any { it.kind != null && it.read(snapshot, on, sentAt = 0L) != null }
    }

    /** The key name and possible values shown with that kind's row. None for kinds the model does not have. */
    fun hint(kind: SensorKind): LocalizedText? = hints[kind.id]

    fun hint(extra: PayloadExtra): LocalizedText? = hints[extra.id]

    /**
     * The name shown on screen. **Every display name goes through this.** The definition that sends as this
     * device itself ([THIS_DEVICE_ID]) uses [thisDeviceName] (the device's model name); others use the definition's name (in the [tag] language).
     */
    fun displayName(tag: String, thisDeviceName: String): String =
        if (id == THIS_DEVICE_ID) thisDeviceName else name.resolve(tag)

    override fun toString(): String = id

    companion object {
        /**
         * Id of the definition Diptera Core ships (`this_device.json`). Sends as **this device itself**. On screen,
         * it is called by the device's model name, not the definition's name. Used for saving.
         */
        const val THIS_DEVICE_ID = "this_device"
    }
}

/**
 * Text written in a device definition file. **Only the model's name and description live in the definition, so
 * adding a model does not touch strings.xml.** The caller decides which language to show
 * (`:ui` uses `R.string.locale_tag`).
 */
class LocalizedText internal constructor(private val byTag: Map<String, String>) {
    /** The text in [tag]. English if the definition lacks that language. */
    fun resolve(tag: String): String = byTag[tag] ?: byTag.getValue(FALLBACK_TAG)

    internal companion object {
        const val FALLBACK_TAG = "en"
    }
}

/**
 * Storage for the chosen model.
 *
 * Like [SensorSelectionStore], a device-local setting that has nothing to do with the vSIM or Soracom.
 * **Saved by model id**, so a definition file's `id` must never change once set. If a saved id no longer has a
 * definition, it falls back to the default model.
 *
 * **Holds the value as chosen.** Even if an unusable model is chosen, it is kept. The model used for sending is
 * decided by the decision ([com.olibrauma.dipteracore.engine.decision.usableModel], result in `AppState.model`).
 */
class DeviceModelStore(
    context: Context,
    catalog: DeviceCatalog = DeviceCatalog.load(context),
) {
    /** Models that can be chosen, in display order. */
    val models: List<DeviceModel> = catalog.models

    private val pref = Preference(
        context,
        file = "device_model",
        load = { catalog.byId(getString(KEY, null)) ?: catalog.default },
        store = { putString(KEY, it.id) },
    )

    /** The chosen model. May be one that is not usable now. */
    val chosen: StateFlow<DeviceModel> = pref.value

    fun set(model: DeviceModel) = pref.set(model)

    private companion object {
        const val KEY = "model"
    }
}
