package com.olibrauma.dipteracore.engine.vsim

/**
 * Holds only in process memory, and only one.
 *
 * It is gone when the app process ends, and the QR code is scanned again on the next launch. Registering a new one
 * removes the previous one.
 */
class InMemoryProfileStore : ProfileStore {

    private var current: ArcProfile? = null

    override val capacity: Int = 1

    override val persistent: Boolean = false

    override var activeId: String?
        get() = current?.id
        // It holds only one, so there is nothing to choose
        set(value) = Unit

    override fun list(): List<ArcProfile> = listOfNotNull(current)

    override fun upsert(profile: ArcProfile) {
        current = profile
    }

    override fun remove(id: String) {
        if (current?.id == id) current = null
    }

    override fun clearAll() {
        current = null
    }
}
