package com.olibrauma.dipteracore.engine.decision

import com.olibrauma.dipteracore.engine.vsim.VsimHoldings

/**
 * Rules for whether a vSIM can be added. **Provided by the edition**
 * ([com.olibrauma.dipteracore.engine.edition.Edition.vsimRules]). Core alone uses [Capacity].
 *
 * The [Add vSIM] screen, [Scan] on home, the registration step, and whether the edition's storage refuses a
 * registration all go through this. Do not rewrite the same rule in each place.
 */
fun interface VsimRules {

    /**
     * Whether the vSIM [id] can be added when the device holds [holdings]. A null [id] is a new vSIM not known
     * yet (before scanning, or when creating one from a key pair).
     */
    fun availability(holdings: VsimHoldings, id: String?): Availability

    companion object {
        /** Core's own rule. Decided only by the storage's capacity ([com.olibrauma.dipteracore.engine.vsim.ProfileStore.capacity]). */
        val Capacity: VsimRules = VsimRules(::capacityAvailability)
    }
}

/**
 * Decided only by the storage's capacity ([VsimRules.Capacity]).
 *
 * - Before the storage is known, adding is allowed (the registration entry points stay closed until it is).
 * - Scanning the QR code of a vSIM already held is an overwrite, so the capacity is not checked.
 * - At capacity, it is not available. A vSIM must be deleted before another can be added.
 */
fun capacityAvailability(holdings: VsimHoldings, id: String?): Availability {
    val store = holdings.store ?: return Availability.AVAILABLE
    return when {
        id != null && holdings.profiles.any { it.id == id } -> Availability.AVAILABLE
        store.roomFor(holdings.profiles.size) == 0 -> Availability.UNAVAILABLE
        else -> Availability.AVAILABLE
    }
}
