package com.olibrauma.dipteracore.engine.payload

import android.content.Context
import com.olibrauma.dipteracore.engine.prefs.Identified
import com.olibrauma.dipteracore.engine.prefs.Preference
import com.olibrauma.dipteracore.engine.prefs.byId
import kotlinx.coroutines.flow.StateFlow

/**
 * Sensor kinds to send. **One kind maps to one or more JSON keys.**
 *
 * Location and acceleration have several keys, but one alone is unreadable, so each is one kind. `type` belongs
 * to no kind: it is not a measured value but a constant that marks the record's kind for some models, so it is
 * always included.
 */
enum class SensorKind(override val id: String, val group: SensorGroup) : Identified {
    LOCATION("location", SensorGroup.FIX),
    /** Altitude. Comes with a fix, but some fixes do not have it (network location and so on). */
    ALTITUDE("altitude", SensorGroup.FIX),
    /** Speed. Also comes with a fix. */
    SPEED("speed", SensorGroup.FIX),
    /** Bearing. Not included while stationary. */
    BEARING("bearing", SensorGroup.FIX),
    /** When the location was measured. Not the same as when it was sent. */
    FIX_TIME("fix_time", SensorGroup.FIX),
    /** Fix accuracy. A 68% circle (for some models, the major and minor axes of an ellipse). */
    ACCURACY("accuracy", SensorGroup.FIX),
    BATTERY("battery", SensorGroup.DEVICE),
    SIGNAL("signal", SensorGroup.ENVIRONMENT),
    TEMPERATURE("temperature", SensorGroup.ENVIRONMENT),
    ACCELERATION("acceleration", SensorGroup.ENVIRONMENT),
    /** Illuminance. From the light sensor used for automatic screen brightness. */
    LIGHT("light", SensorGroup.ENVIRONMENT),
}

/** Where kinds come from. Kinds in the same group appear and disappear together. */
enum class SensorGroup {
    /** The device's own state. */
    DEVICE,

    /** Sensors that measure the device's surroundings. */
    ENVIRONMENT,

    /** Things that come from one fix. If location is not sent, they all go. */
    FIX,
    ;

    /** This group's kinds, in the order listed in [SensorKind]. */
    val kinds: List<SensorKind> get() = SensorKind.entries.filter { it.group == this }
}

/**
 * Things in the body that are not measured values. **Cannot be turned off.**
 *
 * Shown alongside the sensor kinds ([SensorKind]), but different in nature: the model defines them, and removing
 * them would break the emulation. The screen shows them as switches that stay on and cannot be touched, to
 * say "the model decides this".
 */
enum class PayloadExtra(override val id: String) : Identified {
    /**
     * The send time, such as `time` or `timestamp` depending on the model.
     *
     * Not the same as [SensorKind.FIX_TIME]. **There is a gap between measuring and sending:** measuring out of
     * coverage and sending later separates them, and even sending immediately differs by more than a second in practice.
     */
    TIME("time"),

    /** The report type, such as `type` (0 periodic, or 1 location, depending on the model). */
    KIND("report_type"),
}

/**
 * The set of kinds to send.
 *
 * **Can be empty.** Then there is nothing to send, so the loop sends nothing
 * (a record with only `type` would be indistinguishable from "could not measure").
 */
@JvmInline
value class SensorSelection(val enabled: Set<SensorKind>) {

    operator fun contains(kind: SensorKind): Boolean = kind in enabled

    fun with(kind: SensorKind, on: Boolean): SensorSelection =
        SensorSelection(if (on) enabled + kind else enabled - kind)

    companion object {
        /** Defaults to everything. */
        val All = SensorSelection(SensorKind.entries.toSet())
    }
}

/**
 * Storage for the selection.
 *
 * **A device-local setting**, so it is kept apart from the vSIM settings (Keystore / memory). It has nothing to do
 * with the edition or Soracom, and has no reason to be cleared.
 */
class SensorSelectionStore(context: Context) {
    private val pref = Preference(
        context,
        file = "sensor_selection",
        load = {
            getStringSet(KEY, null)
                ?.let { saved -> SensorSelection(saved.mapNotNull { byId<SensorKind>(it) }.toSet()) }
                ?: SensorSelection.All
        },
        // Written key by key so "everything" and "not set" are never confused.
        store = { putStringSet(KEY, it.enabled.map(SensorKind::id).toSet()) },
    )

    val selection: StateFlow<SensorSelection> = pref.value

    fun set(kind: SensorKind, on: Boolean) = pref.update { it.with(kind, on) }

    private companion object {
        const val KEY = "enabled"
    }
}
