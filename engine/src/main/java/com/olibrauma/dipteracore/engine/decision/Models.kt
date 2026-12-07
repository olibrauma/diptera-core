package com.olibrauma.dipteracore.engine.decision

import com.olibrauma.dipteracore.engine.payload.DeviceModel

/**
 * The device model used for sending. [chosen] if it is not [locked]; otherwise the first usable model in [models].
 * The choice is kept, so it returns to the original model once that becomes usable. It assumes at least one is
 * usable; if none is, it stays [chosen].
 */
fun usableModel(chosen: DeviceModel, locked: Set<String>, models: List<DeviceModel>): DeviceModel =
    if (chosen.id !in locked) chosen else models.firstOrNull { it.id !in locked } ?: chosen

/** [Availability] for each model. The edition can unlock [locked] models. */
fun modelAvailability(models: List<DeviceModel>, locked: Set<String>): Map<String, Availability> =
    models.associate { it.id to if (it.id in locked) Availability.UNLOCKABLE else Availability.AVAILABLE }
