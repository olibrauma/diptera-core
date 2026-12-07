package com.olibrauma.dipteracore.engine.state

import com.olibrauma.dipteracore.engine.decision.Availability
import com.olibrauma.dipteracore.engine.decision.Link
import com.olibrauma.dipteracore.engine.decision.Reachability
import com.olibrauma.dipteracore.engine.decision.VsimInventory
import com.olibrauma.dipteracore.engine.decision.VsimRules
import com.olibrauma.dipteracore.engine.decision.canCall
import com.olibrauma.dipteracore.engine.decision.canLoad
import com.olibrauma.dipteracore.engine.decision.canProbe
import com.olibrauma.dipteracore.engine.decision.canSend
import com.olibrauma.dipteracore.engine.decision.connectionFor
import com.olibrauma.dipteracore.engine.decision.heldBack
import com.olibrauma.dipteracore.engine.decision.isEstablished
import com.olibrauma.dipteracore.engine.decision.linkOf
import com.olibrauma.dipteracore.engine.decision.modelAvailability
import com.olibrauma.dipteracore.engine.decision.reachabilityOf
import com.olibrauma.dipteracore.engine.decision.sensorNeeds
import com.olibrauma.dipteracore.engine.decision.usableModel
import com.olibrauma.dipteracore.engine.payload.DeviceModel
import com.olibrauma.dipteracore.engine.payload.SensorSelection
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.sensors.SensorNeeds
import com.olibrauma.dipteracore.engine.sim.MetadataAccess
import com.olibrauma.dipteracore.engine.sim.SimGate
import com.olibrauma.dipteracore.engine.tunnel.ArcConnectionState
import com.olibrauma.dipteracore.engine.vsim.ArcProfile
import com.olibrauma.dipteracore.engine.vsim.VsimHoldings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * **The single source of truth (SSOT) for decision results that branch behavior, grouped by area. Read only.**
 *
 * Each input (fact) is written by its owner, one each; this only passes them through the `engine.decision`
 * decisions and publishes the results. Screens and the engine (sending, metadata service requests) read decision
 * results only from here. Computing the same judgment in different places from different inputs and formulas would
 * judge the same state differently in different places (with only unusable vSIMs, home and the drawer would
 * disagree about whether there are any, for example).
 *
 * Each area has its own [StateFlow] so only changed areas notify.
 */
class AppState internal constructor(
    /** The vSIMs on the device ([VsimHoldings]). Storage, usable and unusable vSIMs, received as one consistent combination. */
    private val holdings: StateFlow<VsimHoldings>,
    /** Rules for whether a vSIM can be added. Provided by the edition ([com.olibrauma.dipteracore.engine.edition.Edition.vsimRules]). */
    private val vsimRules: VsimRules,
    /** Models that can be chosen. */
    private val models: List<DeviceModel>,
    /** The chosen model (may be unusable). */
    private val chosenModel: StateFlow<DeviceModel>,
    /** Ids of models not usable now ([com.olibrauma.dipteracore.engine.edition.EditionState.lockedModels]). */
    private val lockedModels: StateFlow<Set<String>>,
    /** The chosen kinds to send. */
    private val selection: StateFlow<SensorSelection>,
    /** The send interval. */
    private val intervalMillis: StateFlow<Long>,
    /** The connection state shown on screen (keeps the previous failure while reconnecting). **Used only for on-screen results.** */
    private val shownConnection: StateFlow<ArcConnectionState>,
    /** The tunnel's reported connection state, without delay. **Used for decisions on whether to stop processing.** */
    private val connection: StateFlow<ArcConnectionState>,
    /**
     * Which config the connection state is about ([com.olibrauma.dipteracore.engine.tunnel.ArcTunnelManager.interfaceKey]).
     * The connection state is used only after converting it to the selected vSIM's view ([connectionFor]).
     */
    private val interfaceKey: StateFlow<String?>,
    private val access: StateFlow<MetadataAccess>,
    scope: CoroutineScope,
) {
    // ── vSIM ──────────────────────────────────────────────────────────────

    /** The vSIMs on the device ([VsimInventory]). **Whether there are any, and how many, is decided from this.** */
    val inventory: StateFlow<VsimInventory> = holdings.map(::inventoryOf)
        .stateIn(scope, SharingStarted.Eagerly, inventoryOf(holdings.value))

    /** The selected vSIM ([VsimInventory.active]). */
    val active: StateFlow<ArcProfile?> = inventory.map { it.active }
        .stateIn(scope, SharingStarted.Eagerly, inventory.value.active)

    /** Whether the vSIM list has been read from storage ([VsimInventory.known]). Before reading, whether there are vSIMs is unknown. */
    val vsimsKnown: StateFlow<Boolean> = inventory.map { it.known }
        .stateIn(scope, SharingStarted.Eagerly, inventory.value.known)

    /** Whether there is a vSIM that can connect ([VsimInventory.hasUsable]). */
    val hasVsim: StateFlow<Boolean> = inventory.map { it.hasUsable }
        .stateIn(scope, SharingStarted.Eagerly, inventory.value.hasUsable)

    /** Whether one more new vSIM can be added ([VsimRules]). */
    val addAvailability: StateFlow<Availability> = holdings.map { vsimRules.availability(it, null) }
        .stateIn(scope, SharingStarted.Eagerly, vsimRules.availability(holdings.value, null))

    // ── Model ─────────────────────────────────────────────────────────────

    /** The model used for sending ([usableModel]). If the chosen model is not usable now, a usable one. */
    val model: StateFlow<DeviceModel> = combine(chosenModel, lockedModels) { c, l -> usableModel(c, l, models) }
        .stateIn(scope, SharingStarted.Eagerly, usableModel(chosenModel.value, lockedModels.value, models))

    /** Whether each model can be chosen now ([modelAvailability]). Looked up by model id. */
    val modelAvailability: StateFlow<Map<String, Availability>> = lockedModels.map { modelAvailability(models, it) }
        .stateIn(scope, SharingStarted.Eagerly, modelAvailability(models, lockedModels.value))

    /** What to subscribe while sending ([sensorNeeds]). Decided by the model used, the selection and the interval. */
    val sensorNeeds: StateFlow<SensorNeeds> = combine(model, selection, intervalMillis, ::sensorNeeds)
        .stateIn(scope, SharingStarted.Eagerly, sensorNeeds(model.value, selection.value, intervalMillis.value))

    // ── Connection ────────────────────────────────────────────────────────

    /**
     * The selected vSIM's connection state shown on screen ([connectionFor]). Even if the tunnel of a vSIM that is not
     * selected is up, the selected vSIM is not connected.
     */
    val activeConnection: StateFlow<ArcConnectionState> =
        combine(holdings, shownConnection, interfaceKey) { h, c, k -> connectionFor(h.activeId, c, k) }
            .stateIn(scope, SharingStarted.Eagerly, connectionFor(holdings.value.activeId, shownConnection.value, interfaceKey.value))

    /** Whether the metadata service is reachable ([reachabilityOf]). Also decides what screens show instead of the content. */
    val reach: StateFlow<Reachability> = combine(hasVsim, activeConnection, access, ::reachabilityOf)
        .stateIn(scope, SharingStarted.Eagerly, reachabilityOf(hasVsim.value, activeConnection.value, access.value))

    /** Whether requests and sending may go out ([linkOf]). **Derived from [reach].** */
    val link: StateFlow<Link> = combine(reach, activeConnection, ::linkOf)
        .stateIn(scope, SharingStarted.Eagerly, linkOf(reach.value, activeConnection.value))

    // ── Decisions on whether to stop processing ───────────────────────────
    //
    // Decisions called right before processing are **computed from the inputs at call time, with the same decision
    // functions as above.** The StateFlows above are derived, so right after an input changes they can return a value
    // one step old. The connection state input is the tunnel's current reported value, not the on-screen one (which
    // keeps the previous failure). There is still one formula (engine.decision); only the time of computation and the
    // connection state input differ.

    private fun hasVsimNow(): Boolean = inventoryOf(holdings.value).hasUsable

    /** The connection state as seen by the selected vSIM, without delay ([connectionFor]). */
    private fun connectionNow(): ArcConnectionState =
        connectionFor(holdings.value.activeId, connection.value, interfaceKey.value)

    private fun reachNow(): Reachability = reachabilityOf(hasVsimNow(), connectionNow(), access.value)

    private fun linkNow(): Link = linkOf(reachNow(), connectionNow())

    /**
     * Whether the vSIM [id] can be added ([VsimRules]). Called right before registering. A null [id] is a new vSIM not
     * known yet (before scanning, or when creating one from a key pair).
     */
    fun canAdd(id: String?): Boolean = vsimRules.availability(holdings.value, id) == Availability.AVAILABLE

    /**
     * Whether the selected vSIM's tunnel reports it is connected ([isEstablished]). Called right before deciding whether
     * to reconnect. A tunnel of a vSIM that is not selected counts as not connected, so it reconnects to the selected vSIM.
     */
    fun isTunnelEstablished(): Boolean = isEstablished(connectionNow())

    /** Whether sensor values may be sent ([Link.canSend]). */
    fun canSend(): Boolean = linkNow().canSend

    /** Whether the sent data list may be loaded ([Link.canLoad]). */
    fun canLoad(): Boolean = linkNow().canLoad

    /** The decisions on whether to send metadata service requests ([SimGate]). */
    // The storage arrives together with the list when reading finishes ([com.olibrauma.dipteracore.engine.vsim.VsimRepository.reload]).
    private fun inventoryOf(h: VsimHoldings) = VsimInventory(h.profiles, h.locked, h.activeId, known = h.store != null)

    internal val simGate: SimGate = object : SimGate {
        override fun hasVsim(): Boolean = hasVsimNow()
        override fun heldBack(): EditState? = heldBack(reachNow())
        override fun canCall(): Boolean = linkNow().canCall
        override fun canProbe(): Boolean = canProbe(hasVsimNow(), connectionNow())
    }
}
