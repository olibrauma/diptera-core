package com.olibrauma.dipteracore.engine.sensors

/**
 * A snapshot of sensor values. **Raw values, not adapted to any model.**
 *
 * Which key names and steps to send differ by model, so [HarvestPayload] decides that by looking at
 * [DeviceModel]. This holds what the phone provides as is (battery as a percentage, acceleration in m/s²).
 *
 * Smartphones have no ambient temperature sensor, so temp uses the battery temperature instead.
 * humi (humidity) cannot be obtained, so it is never sent, whichever model is chosen.
 */
data class SensorSnapshot(
    val lat: Double? = null,
    val lon: Double? = null,
    /** Battery level. **A percentage.** [HarvestPayload] converts it to each model's steps. */
    val bat: Int? = null,
    /** Whether it is charging. Depends on the model (-1 or 128), so it is kept raw. */
    val charging: Boolean? = null,
    val rs: Int? = null,
    val temp: Double? = null,
    val x: Double? = null,
    val y: Double? = null,
    val z: Double? = null,
    /** Altitude (m). Height above the WGS84 ellipsoid, not above sea level. */
    val alt: Double? = null,
    /** Speed (m/s). */
    val speed: Double? = null,
    /** Bearing (degrees). 0 is north, clockwise. */
    val bearing: Double? = null,
    /** Illuminance (lx). */
    val lux: Double? = null,
    /** Fix accuracy radius (m). A 68% circle. */
    val accuracy: Double? = null,
    /** When the location was measured (UNIX time, ms). Not the same as when it was sent. */
    val fixTimeMillis: Long? = null,
    /**
     * Time since boot when the location was measured (ms, on the `SystemClock.elapsedRealtime` clock).
     * **Not sent.** Used to compare how old the location is ([fixAgeMillis]) regardless of drift in the device clock.
     */
    val fixElapsedMillis: Long? = null,
    val type: Int = 0,
) {

    /**
     * Whether it has at least one measured value.
     *
     * Right after subscribing, no sensor has delivered anything, so sending these defaults would give a body of
     * only `{"type":0}`. `type` is a constant this side always adds, not a measurement, so that is just "a record
     * with no content".
     */
    val hasReading: Boolean
        get() = listOf(lat, lon, alt, speed, bearing, lux, bat, rs, temp, x, y, z).any { it != null }

    /**
     * Whether acceleration has arrived.
     *
     * Other values can be filled by querying when the subscription starts, but there is no API to ask for the
     * "current" acceleration; the only way is to wait for the first event (a few hundred ms). Used to decide
     * what to wait for right after starting.
     */
    val hasAcceleration: Boolean
        get() = x != null || y != null || z != null
}

/**
 * One fix. **Values it does not have are null.** Copied from Android's `Location`; how it is copied (missing
 * values never become 0.0) is decided by [SensorRepository].
 */
data class Fix(
    val lat: Double,
    val lon: Double,
    val accuracy: Double? = null,
    /** When it was measured (UNIX time, ms). Null if unknown. */
    val timeMillis: Long? = null,
    /** Time since boot when it was measured (ms). Null if unknown. When present, age is compared with this. */
    val elapsedMillis: Long? = null,
    val alt: Double? = null,
    val speed: Double? = null,
    val bearing: Double? = null,
)

// Layers what the sensors delivered onto the current snapshot. **Each only returns a new value.**
// The receiver ([SensorRepository]) passes it to the state update.

/** Replaces the location. Keeps nothing from the previous fix (never an altitude left over from before). */
fun SensorSnapshot.withFix(fix: Fix): SensorSnapshot = copy(
    lat = fix.lat,
    lon = fix.lon,
    accuracy = fix.accuracy,
    fixTimeMillis = fix.timeMillis,
    fixElapsedMillis = fix.elapsedMillis,
    alt = fix.alt,
    speed = fix.speed,
    bearing = fix.bearing,
)

/** Accelerometer values (x, y, z in order). Missing axes are null. */
fun SensorSnapshot.withAcceleration(values: FloatArray): SensorSnapshot = copy(
    x = values.getOrNull(0)?.toDouble(),
    y = values.getOrNull(1)?.toDouble(),
    z = values.getOrNull(2)?.toDouble(),
)

/** Light sensor values. The first is illuminance. */
fun SensorSnapshot.withLight(values: FloatArray): SensorSnapshot =
    copy(lux = values.getOrNull(0)?.toDouble())

internal fun SensorSnapshot.withBattery(reading: BatteryReading): SensorSnapshot =
    copy(bat = reading.percent, temp = reading.temp, charging = reading.charging)

/** Signal level. Null if it cannot be read. */
fun SensorSnapshot.withSignal(level: Int?): SensorSnapshot = copy(rs = level)

/**
 * The oldest a location may be to be used. **Sending the last place as the current place is worse than no location.**
 * A few minutes counts as "still the same place". Used both for filling in before a fix ([freshestFix]) and just before sending ([withoutStaleFix]).
 */
internal const val MAX_FIX_AGE_MILLIS = 5 * 60 * 1000L

/**
 * The current time. Used to compare how old a location is ([fixAgeMillis]).
 *
 * @property wallMillis Wall clock (UNIX time, ms).
 * @property elapsedMillis Time since boot (ms, `SystemClock.elapsedRealtime`).
 */
internal data class FixClock(val wallMillis: Long, val elapsedMillis: Long)

/**
 * How old the fix is (ms). Null if unknown.
 *
 * **Compared with time since boot when available.** The fix time (`Location.time`) is set by GPS and so on, not by
 * the device clock, so if the device clock is off, even a fresh location would be judged old. The wall clock is
 * used only when the elapsed time is unknown.
 */
internal fun fixAgeMillis(timeMillis: Long?, elapsedMillis: Long?, now: FixClock): Long? = when {
    elapsedMillis != null -> now.elapsedMillis - elapsedMillis
    timeMillis != null -> now.wallMillis - timeMillis
    else -> null
}

/**
 * Removes a location older than [maxAgeMillis] (including ones whose fix time is unknown), so the last location is
 * not sent over and over after positioning stops (going indoors, for example). Everything else is kept.
 */
internal fun SensorSnapshot.withoutStaleFix(now: FixClock, maxAgeMillis: Long): SensorSnapshot {
    if (lat == null && lon == null) return this
    val age = fixAgeMillis(fixTimeMillis, fixElapsedMillis, now)
    if (age != null && age <= maxAgeMillis) return this
    return copy(
        lat = null, lon = null, accuracy = null, fixTimeMillis = null, fixElapsedMillis = null,
        alt = null, speed = null, bearing = null,
    )
}

/**
 * Of the most recent known locations, the one that may fill in until a fix comes.
 * **The newest one; null if older than [maxAgeMillis].**
 *
 * Sending the last place as the current place is worse than no location. Fixes whose time is unknown are not used.
 */
internal fun freshestFix(fixes: List<Fix>, now: FixClock, maxAgeMillis: Long): Fix? = fixes
    .mapNotNull { fix -> fixAgeMillis(fix.timeMillis, fix.elapsedMillis, now)?.let { fix to it } }
    .minByOrNull { (_, age) -> age }
    ?.takeIf { (_, age) -> age <= maxAgeMillis }
    ?.first
