package com.olibrauma.dipteracore.engine.decision

import com.olibrauma.dipteracore.engine.vsim.ArcProfile
/**
 * The vSIMs on the device. **Whether there are vSIMs, and how many, is decided from this everywhere, in screens and the engine.**
 * If each screen counted `profiles` or the selected vSIM itself, screens would judge the same state differently
 * (with only unusable vSIMs left, one screen would treat them as present and another as absent).
 *
 * @property usable vSIMs usable now (read from storage).
 * @property locked vSIMs still on the device but not usable now. The edition decides what they are and why
 *   ([com.olibrauma.dipteracore.engine.vsim.VsimSource.locked]).
 * @property activeId The id of the selected vSIM.
 */
data class VsimInventory(
    val usable: List<ArcProfile>,
    val locked: List<ArcProfile>,
    val activeId: String?,
    /**
     * Whether the list has been read from storage. **Before reading, it is "not known yet", not "none".** The list
     * is empty before reading, so deciding with [hasUsable] or [isEmpty] without checking this would mean there are
     * no vSIMs (the no-vSIM screen would show right after startup).
     */
    val known: Boolean,
) {
    /** The selected vSIM. Only among usable vSIMs. */
    val active: ArcProfile? = usable.firstOrNull { it.id == activeId }

    /**
     * Whether there is a vSIM that can connect. **Home, connecting, sending and the settings status are decided from this.**
     * Unusable vSIMs are not counted (it behaves as if there were none).
     */
    val hasUsable: Boolean get() = active != null

    /** Whether the device has no vSIM at all (including unusable ones). The drawer's empty state is decided from this. */
    val isEmpty: Boolean get() = usable.isEmpty() && locked.isEmpty()

    companion object {
        val Empty = VsimInventory(emptyList(), emptyList(), null, known = true)
    }
}
