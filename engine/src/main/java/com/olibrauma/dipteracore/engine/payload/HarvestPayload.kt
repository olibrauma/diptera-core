package com.olibrauma.dipteracore.engine.payload

import com.olibrauma.dipteracore.engine.sensors.SensorSnapshot
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToLong
import org.json.JSONObject

/**
 * Builds JSON with the same key names and value steps as the chosen model ([DeviceModel]).
 *
 * **A field without a value is omitted, key and all** (Harvest accepts missing keys). Kinds turned off are
 * omitted too. Sending an empty value would be indistinguishable from "could not measure".
 *
 * Key names and value steps are written in the model's definition file (`assets/devices/`). This only lays
 * them out in the definition's order and has no per-model branches.
 */
object HarvestPayload {

    /** [sentAt] is the send time (UNIX time, ms). Used only by models with a time field. */
    fun toJson(
        snapshot: SensorSnapshot,
        selection: SensorSelection = SensorSelection.All,
        model: DeviceModel,
        sentAt: Long = System.currentTimeMillis(),
    ): JSONObject {
        val on = model.effective(selection)
        return JSONObject().apply {
            model.fields.forEach { field ->
                field.read(snapshot, on, sentAt)?.let { put(field.key, it) }
            }
        }
    }

    /**
     * A sample of what the model sends.
     *
     * **Goes through the same building as sending.** A separate hand-written example would go stale when the
     * shape changes, and no one would notice. The values are made up ([Sample] below), but the key names and
     * steps come from the same place as the real thing.
     *
     * **Built with the settings and time at that moment.** The kinds included are the current sensor selection
     * ([selection]) applied to the model, and the time is [now]. The values are made up, so no sensor or
     * location is read (opening the sample never asks for location permission).
     */
    fun sample(model: DeviceModel, selection: SensorSelection, now: Long = System.currentTimeMillis()): String {
        val snapshot = Sample.copy(fixTimeMillis = now - SAMPLE_FIX_AGE_MILLIS)
        return toJson(snapshot, selection, model, now).toString(SAMPLE_INDENT)
    }

    /**
     * Values used for the sample. **Chosen so every field of every model is filled.**
     *
     * Location is Tokyo Station, a phone lying flat (gravity only on z), and the battery at 80% and not
     * charging. They are not measured, so they are deliberately not round numbers.
     */
    private val Sample = SensorSnapshot(
        lat = 35.681236,
        lon = 139.767125,
        bat = 80,
        charging = false,
        rs = 3,
        temp = 24.5,
        x = 0.06,
        y = -0.13,
        z = 9.79,
        alt = 41.2,
        speed = 1.4,
        bearing = 92.5,
        lux = 320.0,
        accuracy = 12.4,
        type = 0,
    )

    /** Time between measuring and sending. So the sample shows that fix time and send time are different. */
    private const val SAMPLE_FIX_AGE_MILLIS = 1_500L

    private const val SAMPLE_INDENT = 2
}

/**
 * Converts a percentage into levels 1 to 3.
 *
 * The spec does not say how the steps are set, so it splits into thirds. **The caller checks charging first:**
 * depending on the model, it is -1 or 128.
 */
internal fun batteryStep(s: SensorSnapshot): Int? = s.bat?.let { percent ->
    when {
        percent >= 67 -> 3
        percent >= 34 -> 2
        else -> 1
    }
}

/**
 * Converts m/s² to mG.
 *
 * Android's accelerometer returns m/s², but some models send mG (1/1000 of gravity). **The sign is not
 * changed:** axis orientation differs by model and cannot be read from the specs, so deciding it here would
 * be invention.
 */
internal fun milliG(value: Double): Long = (value / STANDARD_GRAVITY * 1000).roundToLong()

private const val STANDARD_GRAVITY = 9.80665

/** Formats the time in [zone] with [pattern]. */
internal fun stamp(pattern: String, zone: String, at: Long): String =
    java.text.SimpleDateFormat(pattern, Locale.US)
        .apply { timeZone = TimeZone.getTimeZone(zone) }
        .format(at)

/**
 * Two digits of hundredths of a second. Some timestamps end in hundredths of a second, like `hhmm**ssss**`.
 *
 * When a public spec has those digits, always writing `00` would be laziness, not emulation. Milliseconds are
 * available locally, so divide by 10.
 */
internal fun hundredths(at: Long): String = String.format(Locale.ROOT, "%02d", (at % 1000) / 10)
