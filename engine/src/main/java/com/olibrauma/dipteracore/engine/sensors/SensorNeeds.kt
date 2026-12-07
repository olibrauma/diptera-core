package com.olibrauma.dipteracore.engine.sensors

/** A source of sensor values to subscribe. One source yields several kinds (the battery gives level and temperature, for example). */
enum class SensorFeed {
    /** Positioning. Location, plus altitude, speed, bearing, accuracy and fix time. */
    LOCATION,
    ACCELERATION,
    LIGHT,

    /** Battery. Level, charging, temperature. */
    BATTERY,
    SIGNAL,
}

/**
 * What to subscribe. **Decided by the decision** (`engine.decision.sensorNeeds`). [SensorRepository] subscribes accordingly.
 *
 * @property feeds Sources to subscribe. Only those of the fields being sent.
 * @property continuousLocation Whether to subscribe to location continuously. If false, measured once just before sending ([SensorSource.beforeReport]).
 */
data class SensorNeeds(
    val feeds: Set<SensorFeed>,
    val continuousLocation: Boolean,
)
