package com.olibrauma.dipteracore.engine.decision

import com.olibrauma.dipteracore.engine.payload.DeviceModel
import com.olibrauma.dipteracore.engine.payload.SensorGroup
import com.olibrauma.dipteracore.engine.payload.SensorKind
import com.olibrauma.dipteracore.engine.payload.SensorSelection
import com.olibrauma.dipteracore.engine.sensors.SensorFeed
import com.olibrauma.dipteracore.engine.sensors.SensorNeeds

/**
 * What to subscribe to while sending ([SensorNeeds]). **Only the sensors of the fields being sent.** With
 * location turned off, GPS does not run.
 *
 * **Location is subscribed continuously if the interval is at most [CONTINUOUS_LOCATION_MAX_INTERVAL_MILLIS],
 * and measured once just before sending if longer.** Running GPS every 5 seconds through a long interval (up to
 * 24 hours) wastes battery, and the fix would be too old by sending time and get discarded
 * ([com.olibrauma.dipteracore.engine.sensors.MAX_FIX_AGE_MILLIS]).
 */
fun sensorNeeds(model: DeviceModel, selection: SensorSelection, intervalMillis: Long): SensorNeeds = SensorNeeds(
    feeds = model.effective(selection).enabled.mapTo(mutableSetOf(), ::feedOf),
    continuousLocation = intervalMillis <= CONTINUOUS_LOCATION_MAX_INTERVAL_MILLIS,
)

/** The longest sending interval at which location is subscribed continuously. */
const val CONTINUOUS_LOCATION_MAX_INTERVAL_MILLIS = 60_000L

private fun feedOf(kind: SensorKind): SensorFeed = when {
    kind.group == SensorGroup.FIX -> SensorFeed.LOCATION
    kind == SensorKind.BATTERY || kind == SensorKind.TEMPERATURE -> SensorFeed.BATTERY
    kind == SensorKind.SIGNAL -> SensorFeed.SIGNAL
    kind == SensorKind.ACCELERATION -> SensorFeed.ACCELERATION
    else -> SensorFeed.LIGHT
}
