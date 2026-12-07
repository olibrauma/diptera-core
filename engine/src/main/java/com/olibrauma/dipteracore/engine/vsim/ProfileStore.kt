package com.olibrauma.dipteracore.engine.vsim

/**
 * Storage for registered vSIMs. **The edition decides what it is** ([com.olibrauma.dipteracore.engine.edition.Edition]).
 *
 * The capacity limit ([capacity]) is enforced by the storage itself, not by a screen decision. Only hiding "Add" on
 * screen could be bypassed through another entry point (registration from adb, for example).
 */
interface ProfileStore {

    /** How many it can hold. Null means unlimited. */
    val capacity: Int?

    /**
     * How many more fit when holding [count]. **Every capacity calculation goes through this** (whether one can be added
     * ([com.olibrauma.dipteracore.engine.decision.VsimRules]), and how many fit when moving from another storage).
     */
    fun roomFor(count: Int): Int = capacity?.let { (it - count).coerceAtLeast(0) } ?: Int.MAX_VALUE

    /** Whether it survives closing or reinstalling the app. For storage that does not, the screen refuses accordingly. */
    val persistent: Boolean get() = true

    /** In registration order (oldest first). */
    fun list(): List<ArcProfile>

    /**
     * Replaces the one with the same id if present; otherwise adds it.
     *
     * What happens at capacity is up to the storage (one that holds only one swaps it with the previous one). **To refuse,
     * throw [ProfileRejected].** Any other exception means "could not write", and the registration itself stays valid
     * for this run ([VsimRepository.commit]).
     */
    fun upsert(profile: ArcProfile)

    fun remove(id: String)

    fun clearAll()

    /** The selected vSIM. Null if empty. */
    var activeId: String?
}

/**
 * The storage refused the registration ([ProfileStore.upsert]). **Not a failure to write: it must not be registered**
 * (at capacity, capacity cannot be checked, and so on). It is not registered for this run either.
 */
class ProfileRejected(message: String) : Exception(message)
