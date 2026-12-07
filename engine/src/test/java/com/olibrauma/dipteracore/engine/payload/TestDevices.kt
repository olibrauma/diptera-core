package com.olibrauma.dipteracore.engine.payload

import java.io.File

/**
 * Models for unit tests. Unit tests run in the module's directory, so the files are read directly.
 *
 * - [catalog] is the definitions actually shipped (`src/main/assets/devices`). Diptera Core ships only this device.
 * - [fixtures] is fictional models for tests only (`src/test/devices`). Definitions that emulate real models are not in
 *   Diptera Core, so the general mechanisms (binary, timestamps, signs, stepped battery and so on) are checked here.
 */
internal object TestDevices {
    val catalog: DeviceCatalog = read("src/main/assets/devices")
    val fixtures: DeviceCatalog = read("src/test/devices")

    val all: List<DeviceModel> = catalog.models + fixtures.models
    val THIS_DEVICE: DeviceModel = get(catalog, "this_device")

    /** A model without kind selection. Stepped battery, send type, HTTP destination, a custom JSON parser name. */
    val FIXED: DeviceModel = get(fixtures, "fixed")

    /** A binary model. Timestamps, sign splitting, rounding and ranges, constants. */
    val STAMPED: DeviceModel = get(fixtures, "stamped")

    private fun read(directory: String): DeviceCatalog = DeviceCatalog.parse(
        File(directory).listFiles().orEmpty()
            .filter { it.extension == "json" }
            .associate { it.name to it.readText() },
    )

    private fun get(from: DeviceCatalog, id: String): DeviceModel =
        checkNotNull(from.byId(id)) { "No definition: $id" }
}
