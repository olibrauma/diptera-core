package com.olibrauma.dipteracore.engine.payload

import com.olibrauma.dipteracore.engine.sensors.SensorSnapshot

/** The value pointed to by `value` in a definition file: what the phone measured, and the send time. */
internal enum class ValueSource(val id: String, val read: (SensorSnapshot, Long) -> Any?) {
    LAT("lat", { s, _ -> s.lat }),
    LON("lon", { s, _ -> s.lon }),
    ALT("alt", { s, _ -> s.alt }),
    SPEED("speed", { s, _ -> s.speed }),
    BEARING("bearing", { s, _ -> s.bearing }),
    LUX("lux", { s, _ -> s.lux }),
    RS("rs", { s, _ -> s.rs }),
    TEMP("temp", { s, _ -> s.temp }),
    X("x", { s, _ -> s.x }),
    Y("y", { s, _ -> s.y }),
    Z("z", { s, _ -> s.z }),
    ACCURACY("accuracy", { s, _ -> s.accuracy }),
    FIX_TIME("fix_time", { s, _ -> s.fixTimeMillis }),
    BATTERY_PERCENT("battery_percent", { s, _ -> s.bat }),
    BATTERY_STEP("battery_step", { s, _ -> batteryStep(s) }),
    REPORT_TYPE("report_type", { s, _ -> s.type }),
    SENT_AT("sent_at", { _, sentAt -> sentAt }),
}

/**
 * How to make one field's value. [transform] is built from the definition's `convert`, `time` or `sign`.
 */
internal class FieldValue(
    private val constant: Any?,
    private val source: ValueSource?,
    /** What to read instead when [source] is null. */
    private val fallback: ValueSource?,
    /** The value while charging. Depends on the model: -1 for some, 128 for others. */
    private val whenCharging: Any?,
    private val transform: (Any) -> Any,
) {
    fun read(snapshot: SensorSnapshot, sentAt: Long): Any? {
        if (whenCharging != null && snapshot.charging == true) return whenCharging
        val raw = constant
            ?: source?.read(snapshot, sentAt)
            ?: fallback?.read(snapshot, sentAt)
            ?: return null
        return transform(raw)
    }
}

/** When the field is included. */
internal class FieldCondition(
    val kind: SensorKind?,
    /** Values that should come together. For example, latitude and longitude are never sent one without the other. */
    private val whenPresent: List<ValueSource>,
) {
    fun holds(snapshot: SensorSnapshot, on: SensorSelection, sentAt: Long): Boolean =
        (kind == null || kind in on) &&
            whenPresent.all { it.read(snapshot, sentAt) != null }
}

/**
 * One JSON field. **A field without a value is omitted, key and all** (Harvest accepts missing keys). The same
 * goes for kinds that are turned off. Sending an empty value would be indistinguishable from "could not measure".
 */
internal class DeviceField(
    val key: String,
    val extra: PayloadExtra?,
    private val condition: FieldCondition,
    private val value: FieldValue,
) {
    val kind: SensorKind? get() = condition.kind

    fun read(snapshot: SensorSnapshot, on: SensorSelection, sentAt: Long): Any? =
        if (condition.holds(snapshot, on, sentAt)) value.read(snapshot, sentAt) else null
}
