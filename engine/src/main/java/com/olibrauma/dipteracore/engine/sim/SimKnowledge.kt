package com.olibrauma.dipteracore.engine.sim

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What is known about the current vSIM. **Responses are accepted in exchange for an epoch.**
 *
 * Everything here is known only by asking Soracom. Requests go through the tunnel, and wait 10 seconds when
 * unreachable. Switching vSIMs in the meantime would **bring in responses about the previous endpoint as knowledge
 * about the current endpoint.** Only the name used to be checked against the id at request time and rejected; the
 * group, metadata service and Harvest Data passed straight through, so after switching away and back, the
 * previous SIM's "missing" remained and the badge on the home gear stayed on.
 *
 * There is only one rule. **Take the current epoch with [currentEpoch] before sending, and write with that epoch.**
 * When the endpoint changes, [forget] invalidates every epoch, so late responses are silently discarded.
 */
class SimKnowledge {

    private val _epoch = MutableStateFlow(0)

    /** The generation of which vSIM is being talked about. Advances by one each time the endpoint changes. */
    val epoch: StateFlow<Int> = _epoch.asStateFlow()

    private val _reachable = MutableStateFlow(false)

    /**
     * Whether the metadata service was actually reached.
     *
     * Even after the tunnel reports "connected", the route can start working a little later (measured: the first
     * request right after connecting waited 10 seconds and failed, and the same destination responded seconds later).
     * Screens that fetch right after connecting wait for this.
     */
    val reachable: StateFlow<Boolean> = _reachable.asStateFlow()

    private val _access = MutableStateFlow(MetadataAccess.UNKNOWN)

    /** How far the metadata service can be reached right now. */
    val access: StateFlow<MetadataAccess> = _access.asStateFlow()

    private val _info = MutableStateFlow<SimInfo?>(null)

    /** The SIM's own details (name, group, expiry and so on). */
    val info: StateFlow<SimInfo?> = _info.asStateFlow()

    private val _imsi = MutableStateFlow<String?>(null)

    /**
     * This SIM's IMSI. **The only identifier known even when not in a group.**
     *
     * Measured: when not in a group, the metadata service returns `400 Group Configuration for {imsi} not found` for
     * every path, and neither `/v1/subscriber` nor `/v1/subscriber.simId` can be read. The SIM ID cannot be
     * obtained, but the refusal names the IMSI, so it can be captured from there.
     */
    val imsi: StateFlow<String?> = _imsi.asStateFlow()

    private val _connection = MutableStateFlow<ArcConnectionInfo?>(null)

    /** The values Soracom returns about the Arc tunnel. Built from the same response as [info]. */
    val connection: StateFlow<ArcConnectionInfo?> = _connection.asStateFlow()

    private val _harvestEnabled = MutableStateFlow<Boolean?>(null)

    /**
     * Whether Harvest Data is on in the group settings. Null if not checked yet.
     *
     * **Not judged by whether sent data could be read.** Data already stored can be read even after turning it off,
     * and with it on, zero records returns empty. The only source is the group settings
     * ([com.olibrauma.dipteracore.engine.sim.GroupConfiguration]).
     */
    val harvestEnabled: StateFlow<Boolean?> = _harvestEnabled.asStateFlow()

    private val _groupConfiguration = MutableStateFlow<GroupConfiguration?>(null)

    /**
     * The group settings themselves. Null if not read yet.
     *
     * Kept to check the binary parser's presence and format before sending.
     */
    val groupConfiguration: StateFlow<GroupConfiguration?> = _groupConfiguration.asStateFlow()

    /** The epoch noted before sending a request. Checked for validity when the response returns. */
    fun currentEpoch(): Int = _epoch.value

    /** Whether that epoch still belongs to the current endpoint. */
    fun isCurrent(epoch: Int): Boolean = epoch == _epoch.value

    /**
     * The endpoint changed. **Discard everything known, and invalidate the epochs handed out.**
     *
     * Reconnecting with it all kept would make the settings screen's steps judge "can" for an endpoint nothing has
     * been checked on yet. Start from unknown and fill in again once responses arrive.
     */
    fun forget() {
        _epoch.value++
        _reachable.value = false
        _access.value = MetadataAccess.UNKNOWN
        _info.value = null
        _imsi.value = null
        _connection.value = null
        _harvestEnabled.value = null
        _groupConfiguration.value = null
    }

    /** Known to have reached it. Even a refusal means it was reached, since the endpoint responded. */
    fun setReachable(epoch: Int) = write(epoch) { _reachable.value = true }

    fun setAccess(epoch: Int, value: MetadataAccess) = write(epoch) { _access.value = value }

    /** The SIM's details. The tunnel information comes from the same response, so it goes in together. */
    fun setInfo(epoch: Int, info: SimInfo?, connection: ArcConnectionInfo?) = write(epoch) {
        _info.value = info
        info?.imsi?.takeIf { it.isNotBlank() }?.let { _imsi.value = it }
        _connection.value = connection
    }

    /** The IMSI captured from the refusal. If it could not be read, the previous value is kept. */
    fun setImsi(epoch: Int, value: String?) = write(epoch) {
        value?.takeIf { it.isNotBlank() }?.let { _imsi.value = it }
    }

    fun setGroupConfiguration(epoch: Int, value: GroupConfiguration?) = write(epoch) {
        _groupConfiguration.value = value
        _harvestEnabled.value = value?.harvestEnabled
    }

    /** Writes only when the epoch is valid. If invalid, silently drops it (the screen does not show that it was discarded). */
    private inline fun write(epoch: Int, apply: () -> Unit): Boolean {
        if (!isCurrent(epoch)) return false
        apply()
        return true
    }
}
