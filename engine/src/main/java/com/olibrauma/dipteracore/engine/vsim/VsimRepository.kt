package com.olibrauma.dipteracore.engine.vsim

import android.util.Log
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Registered vSIMs. **The list, which one is selected, and saving them.**
 *
 * Touches neither the tunnel nor Soracom. Connecting, disconnecting and cleaning up when the endpoint changes are the job
 * of the layer above ([com.olibrauma.dipteracore.engine.session.VsimSession]); this only rewrites the local state and
 * the storage as instructed.
 *
 * The edition provides the storage and the unusable vSIMs ([VsimSource]). When they switch, this only reads again; what
 * to do with the previous storage's content is the replacer's job.
 */
class VsimRepository(
    /** The storage and the unusable vSIMs ([com.olibrauma.dipteracore.engine.edition.EditionState.vsims]). */
    private val source: StateFlow<VsimSource>,
    private val scope: CoroutineScope,
    /** Where storage reads and writes run. */
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    // Usable vSIMs start empty until the storage is decided and read.
    private val _holdings = MutableStateFlow(VsimHoldings(null, emptyList(), source.value.locked, null))

    /** The vSIMs on the device ([VsimHoldings]). Storage, usable and unusable vSIMs, held as one consistent combination. */
    val holdings: StateFlow<VsimHoldings> = _holdings.asStateFlow()

    /** Whether registered vSIMs survive closing or reinstalling the app ([ProfileStore.persistent]). */
    val persistent: StateFlow<Boolean> = source
        .map { it.store?.persistent ?: true }
        .stateIn(scope, SharingStarted.Eagerly, true)

    /** The selected vSIM's id, or null. */
    fun activeId(): String? = _holdings.value.activeId

    /** The current vSIM, or null. */
    fun current(): ArcProfile? = find(activeId())

    fun find(id: String?): ArcProfile? = _holdings.value.profiles.firstOrNull { it.id == id }

    private fun setProfiles(change: (List<ArcProfile>) -> List<ArcProfile>) =
        _holdings.update { it.copy(profiles = change(it.profiles)) }

    /**
     * Reads again from storage.
     *
     * **Names carry over.** Names are not saved (they are fetched on every connection), so what is read from storage
     * lacks them. Replacing as is would erase the names fetched on connecting every time it reads again.
     */
    suspend fun reload() {
        val src = source.value
        val s = src.store ?: return
        // If the storage cannot be read temporarily (a temporary key problem, for example), leave the local state
        // unchanged. Treating it as empty would mean there are no vSIMs.
        val (list, activeId) = try {
            withContext(io) { s.list() to s.activeId }
        } catch (e: IOException) {
            Log.w(TAG, "Could not read the storage", e)
            return
        }
        // Replace the storage, the usable and the unusable vSIMs together, using the list from the same moment as the storage read.
        _holdings.update { VsimHoldings(s, list.keepingSessionNames(it.profiles), src.locked, activeId) }
    }

    /** Waits until the storage is decided. */
    suspend fun awaitStore() {
        source.first { it.store != null }
    }

    /** Reads again whenever the storage switches. If only the unusable vSIM list changed, replaces just that. Never returns. */
    suspend fun followStore() {
        var read: ProfileStore? = null
        source.collect { src ->
            if (src.store !== read) {
                read = src.store
                reload()
            } else {
                // Same storage, so only the unusable vSIM list changed (one was removed, for example).
                _holdings.update { it.copy(locked = src.locked) }
            }
        }
    }

    /**
     * Saves [profile]. If [activate], makes it the current vSIM. [replacing] is an old id removed at the same time.
     *
     * **Even if it cannot be written, the local state is updated**, so it can be used for this run. Even if the storage
     * cannot remember activeId (one that holds only one, for example), the current endpoint is [profile]. **If the storage
     * refuses ([ProfileRejected]), it is not registered locally either.** Adding a refused one locally would let the
     * on-screen list exceed the limit the storage enforces.
     *
     * **[replacing] is put back if the new one cannot be added.** It is removed first so that even storage that holds only
     * one can swap. If it cannot be put back, it stays locally for this run (only the old one is not lost).
     */
    suspend fun commit(profile: ArcProfile, activate: Boolean, replacing: String? = null): CommitResult {
        var old: ArcProfile? = null
        var restored = true
        val saved = save {
            old = replacing?.let { id -> list().firstOrNull { it.id == id } }
            old?.let { remove(it.id) }
            try {
                upsert(profile)
            } catch (e: Exception) {
                old?.let { restored = runCatching { upsert(it) }.isSuccess }
                throw e
            }
            if (activate) activeId = profile.id
        }
        reload()
        if (saved.exceptionOrNull() is ProfileRejected) {
            if (!restored) old?.let { kept -> setProfiles { it.upsert(kept) } }
            return CommitResult.REJECTED
        }
        if (saved.isFailure) {
            setProfiles { list -> list.filterNot { it.id == replacing }.upsert(profile) }
        }
        if (activate) _holdings.update { it.copy(activeId = profile.id) }
        return if (saved.isSuccess) CommitResult.SAVED else CommitResult.NOT_SAVED
    }

    /** Makes [id] the current vSIM. */
    suspend fun activate(id: String) {
        save { activeId = id }
        _holdings.update { it.copy(activeId = id) }
    }

    /** Removes a registration. Which one is selected after removing the selected one is up to the storage. */
    suspend fun remove(id: String) {
        save { remove(id) }
        reload()
    }

    /** Deletes everything. */
    suspend fun clearAll() {
        save { clearAll() }
        reload()
    }

    /**
     * Rewrites the local state and saves it. **Save failures are silent** (the local state is correct for this run).
     *
     * @return What was rewritten. Null if not found or unchanged.
     */
    suspend fun update(id: String, change: (ArcProfile) -> ArcProfile): ArcProfile? {
        val current = find(id) ?: return null
        val updated = change(current)
        if (updated == current) return null
        setProfiles { it.upsert(updated) }
        save { upsert(updated) }
        return updated
    }

    /**
     * Uses the name read as that vSIM's display name. **Not saved** (the name is fetched on every connection, since it
     * can change on Soracom's side).
     */
    internal fun applyName(profileId: String, name: String) {
        val current = find(profileId) ?: return
        if (current.simName == name) return
        setProfiles { it.upsert(current.copy(simName = name)) }
    }

    /**
     * **Saves** the SIM ID, IMSI and operator ID read, as that vSIM's.
     *
     * Unlike the name, these stay on the device. The SIM ID and IMSI are fixed to the SIM, so they cannot go stale. The
     * operator ID can change when a SIM is transferred, but it is overwritten whenever read, so it follows. Without them,
     * the SIM cannot be identified when the group's metadata service is off (a 403 does not name the SIM).
     *
     * [profileId] is the vSIM **at the time of the request.** If it switched before the response returned, the response
     * belongs to a neighboring SIM and is not written.
     */
    internal fun rememberIdentity(profileId: String?, simId: String?, imsi: String?, operatorId: String?) {
        if (profileId == null || profileId != activeId()) return
        scope.launch { update(profileId) { it.withIdentity(simId, imsi, operatorId) } }
    }

    /** If the storage is not decided yet, counts as not saved (the local state is still updated). */
    private suspend fun save(block: ProfileStore.() -> Unit): Result<Unit> =
        withContext(io) { runCatching { checkNotNull(source.value.store) { "Storage is not decided yet" }.block() } }
}

/** The result of registering ([VsimRepository.commit]). */
enum class CommitResult {
    /** Saved. */
    SAVED,

    /** Could not write. Usable only for this run. */
    NOT_SAVED,

    /** The storage refused it ([ProfileRejected]). Not registered. */
    REJECTED,
}

/** Fills in the identifiers read. Empty or null means "could not read", so the current values are kept. */
internal fun ArcProfile.withIdentity(simId: String?, imsi: String?, operatorId: String?): ArcProfile = copy(
    simId = simId?.takeIf { it.isNotBlank() } ?: this.simId,
    imsi = imsi?.takeIf { it.isNotBlank() } ?: this.imsi,
    operatorId = operatorId?.takeIf { it.isNotBlank() } ?: this.operatorId,
)

/**
 * When the same vSIM's QR code is scanned again. **Only the connection config ([ArcProfile.configText]) comes from the
 * QR code**, so everything else carries over from the device: identifiers (name, SIM ID, IMSI, operator ID) so they are
 * not lost until fetched again, a config with automatic AllowedIPs turned off so it does not silently revert, and the
 * registration time so the list order does not change.
 */
fun ArcProfile.keepingDeviceFieldsOf(previous: ArcProfile?): ArcProfile =
    previous?.copy(configText = configText) ?: this

/** Puts back the names fetched during this run (from [held]) into the list read from storage. */
internal fun List<ArcProfile>.keepingSessionNames(held: List<ArcProfile>): List<ArcProfile> {
    val names = held.associate { it.id to it.simName }
    return map { p -> if (p.simName == null) p.copy(simName = names[p.id]) else p }
}

/** Replaces in place if the same id exists; otherwise appends. */
internal fun List<ArcProfile>.upsert(profile: ArcProfile): List<ArcProfile> {
    val at = indexOfFirst { it.id == profile.id }
    return if (at < 0) this + profile else toMutableList().apply { this[at] = profile }
}

private const val TAG = "VsimRepository"
