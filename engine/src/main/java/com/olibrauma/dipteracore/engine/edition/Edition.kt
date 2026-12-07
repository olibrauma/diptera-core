package com.olibrauma.dipteracore.engine.edition

import com.olibrauma.dipteracore.engine.decision.VsimRules
import com.olibrauma.dipteracore.engine.sending.BackgroundSending
import com.olibrauma.dipteracore.engine.vsim.VsimSource
import kotlinx.coroutines.flow.StateFlow

/**
 * What differs between app editions. **:engine only receives this and does not judge its contents.**
 *
 * An edition provides only these four kinds of things. **Core owns the screen flow and drawing; editions cannot replace them.**
 *
 * - **Facts** ([state]): what this edition can do now. How that is decided is up to the decisions of the
 *   implementing side (the app module).
 * - **Rules** ([vsimRules]): replace part of Core's decisions with the edition's.
 * - **Mechanisms** ([EditionState.background]): such as sending in the background.
 * - **Actions** ([removeLockedProfile]): change what the edition holds, on the user's request.
 *
 * What is added to the screens (settings rows, prompt text and so on) is in interfaces on the :ui side. With
 * nothing provided, it behaves the same as Core alone.
 */
interface Edition {

    /**
     * Facts the edition passes to :engine. **Passed together as one value**, so things that change together, such
     * as switching storage and unusable vSIMs, are never seen in an inconsistent in-between combination.
     */
    val state: StateFlow<EditionState>

    /** Rules for whether a vSIM can be added ([VsimRules]). Defaults to Core's own rule ([VsimRules.Capacity]). */
    val vsimRules: VsimRules get() = VsimRules.Capacity

    /** Removes one unusable vSIM ([VsimSource.locked]) from the device (when the user removes it). */
    fun removeLockedProfile(id: String) {}
}

/**
 * Facts the edition passes to :engine. A read-only value.
 *
 * @property vsims The vSIM storage, plus unusable vSIMs kept outside it ([VsimSource]).
 * @property background The mechanism that keeps sending after the app moves to the background. If null, sending
 *   does not continue (it pauses in the background and resumes in the foreground).
 * @property lockedModels Ids of device models not usable now. **The chosen value is kept.** While an unusable
 *   model is chosen, :engine sends as the first usable model
 *   ([com.olibrauma.dipteracore.engine.decision.usableModel]).
 */
data class EditionState(
    val vsims: VsimSource,
    val background: BackgroundSending? = null,
    val lockedModels: Set<String> = emptySet(),
)
