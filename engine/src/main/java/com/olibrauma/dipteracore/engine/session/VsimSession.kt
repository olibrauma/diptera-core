package com.olibrauma.dipteracore.engine.session

import com.olibrauma.dipteracore.engine.concurrent.BackgroundDispatcher
import com.olibrauma.dipteracore.engine.harvest.HarvestRepository
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.problem.Problem
import com.olibrauma.dipteracore.engine.problem.ScannerFailure
import com.olibrauma.dipteracore.engine.problem.VsimProblem
import com.olibrauma.dipteracore.engine.problem.launchEdit
import com.olibrauma.dipteracore.engine.sim.SimObservation
import com.olibrauma.dipteracore.engine.sim.SimRepository
import com.olibrauma.dipteracore.engine.tunnel.ArcConfigParser
import com.olibrauma.dipteracore.engine.tunnel.ArcConnectionState
import com.olibrauma.dipteracore.engine.tunnel.ArcTunnelManager
import com.olibrauma.dipteracore.engine.tunnel.ShownConnection
import com.olibrauma.dipteracore.engine.tunnel.TunnelProblem
import com.olibrauma.dipteracore.engine.vsim.ArcProfile
import com.olibrauma.dipteracore.engine.vsim.CommitResult
import com.olibrauma.dipteracore.engine.vsim.VsimRepository
import com.olibrauma.dipteracore.engine.vsim.isComplete
import com.olibrauma.dipteracore.engine.vsim.keepingDeviceFieldsOf
import com.wireguard.config.Config
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The **steps to connect** the current vSIM: registering, reselecting, removing, rewriting the config, reconnecting.
 *
 * Each layer below knows only its own part: the list and storage are [VsimRepository], the tunnel is
 * [ArcTunnelManager], what is known about the SIM is [SimRepository], the sent data is [HarvestRepository], and
 * sending is [com.olibrauma.dipteracore.engine.sending.Reporter]. **This runs them in a fixed order.**
 *
 * When the endpoint changes (reselecting, registering, removing), what was known about the SIM
 * ([SimRepository.forget]) and the sent data list ([HarvestRepository.clear]) are discarded, so the previous
 * endpoint's responses do not remain as the current endpoint's.
 */
class VsimSession(
    private val vsim: VsimRepository,
    /** The selected vSIM ([com.olibrauma.dipteracore.engine.state.AppState.active]). */
    private val active: StateFlow<ArcProfile?>,
    private val tunnel: ArcTunnelManager,
    private val shown: ShownConnection,
    private val sim: SimRepository,
    private val harvest: HarvestRepository,
    /** Stops sending ([com.olibrauma.dipteracore.engine.sending.Reporter.stop]). Called when leaving the endpoint. */
    private val stopSending: () -> Unit,
    /**
     * Whether the vSIM with that id can be added ([com.olibrauma.dipteracore.engine.state.AppState.canAdd]). Null is
     * a new vSIM not known yet.
     */
    private val canAdd: (id: String?) -> Boolean,
    /**
     * Whether the tunnel reports it is connected
     * ([com.olibrauma.dipteracore.engine.state.AppState.isTunnelEstablished]).
     */
    private val isEstablished: () -> Boolean,
    private val scope: CoroutineScope,
    /** Where heavy computation runs, such as parsing configs and generating keys. */
    private val default: CoroutineDispatcher = BackgroundDispatcher,
) {
    private var autoAllowedIpsJob: Job? = null

    /** The last reason connecting failed, shown on screen. */
    val connectionProblem: StateFlow<TunnelProblem?> = shown.problem

    private val _problem = MutableStateFlow<VsimProblem?>(null)

    /**
     * Ongoing problems. **Only an unreadable saved config ([VsimProblem.StoredConfigUnreadable]).** It happens just
     * by launching, without the user doing anything, so showing it once and clearing it would let it be missed. The
     * screen keeps showing it near the scan entry point.
     */
    val problem: StateFlow<VsimProblem?> = _problem.asStateFlow()

    private val _notices = Channel<VsimProblem>(Channel.BUFFERED)

    /**
     * Notices that need showing only once: scan results, and registered but not saved.
     * **Not kept on screen.** Keeping something fixed by scanning again would show the failure even after the fix.
     * Received in only one place (whoever receives it consumes it).
     */
    val notices: Flow<VsimProblem> = _notices.receiveAsFlow()

    private val _editState = MutableStateFlow<EditState>(EditState.Idle)

    /** Progress of rewriting the saved connection config and of creating key pairs. */
    val editState: StateFlow<EditState> = _editState.asStateFlow()

    /** The connection job. A guard against connecting twice ([connectIfDown]). */
    private var connectJob: Job? = null

    /** The vSIM [connectJob] is connecting. */
    private var connectingId: String? = null

    /**
     * Starts connecting [profile]. **If already connecting the same vSIM, does nothing.** If connecting another vSIM,
     * stops that and reconnects (so even if the previous vSIM's job remains after reselecting, the new vSIM gets
     * connected). The tunnel side keeps the connection order.
     */
    private fun launchConnect(profile: ArcProfile, block: suspend () -> Unit = { connectTo(profile) }) {
        if (connectJob?.isActive == true && connectingId == profile.id) return
        connectJob?.cancel()
        connectingId = profile.id
        connectJob = scope.launch { block() }
    }

    /** Call after assembly is complete ([com.olibrauma.dipteracore.engine.Diptera]). */
    fun start() {
        // Write what was read about the SIM to that vSIM. **The reading side ([SimRepository]) does not know the vSIM
        // list.** Which vSIM it is about is decided by the id at the time of the request.
        scope.launch {
            sim.observations.collect { observations ->
                when (observations) {
                    is SimObservation.Identity -> vsim.rememberIdentity(
                        observations.profileId, observations.simId, observations.imsi, observations.operatorId,
                    )
                    is SimObservation.Name -> vsim.applyName(observations.profileId, observations.name)
                }
            }
        }
        // **Read after the storage is decided.** Before that the storage is empty, so reading without waiting
        // would mean there are no vSIMs. Also re-read when it switches.
        scope.launch {
            vsim.awaitStore()
            vsim.reload()
            vsim.current()?.let { launchConnect(it) }
            vsim.followStore()
        }
        scope.launch { watchAllowedIps() }
    }

    /** A QR code was scanned. If it parses as a config, registers and connects it, and returns true. */
    fun onQrScanned(content: String): Boolean {
        // An empty QR code is not a readable config. Passing it to the parser would create an empty config.
        if (content.isBlank()) {
            _notices.trySend(VsimProblem.NotAConfig)
            return false
        }
        return when (val result = ArcConfigParser.parse(content)) {
            is ArcConfigParser.Result.Success -> {
                _problem.value = null
                addAndConnect(result.config)
            }
            is ArcConfigParser.Result.Failure -> {
                _notices.trySend(VsimProblem.NotAConfig)
                false
            }
        }
    }

    /** The scan failed (component downloading, unsupported device and so on). Not called when the user just closed it. */
    fun onScanFailed(reason: ScannerFailure) {
        _notices.trySend(VsimProblem.ScannerFailed(reason))
    }

    /**
     * Call before adding a vSIM. **If it cannot be added, reports it and returns false** ([VsimProblem.Full]).
     * A null [id] is a new vSIM not known yet (before scanning, or when creating one from a key pair).
     *
     * The screen checks first and shows the unlock prompt (`ui.settings.UnlockGate`). This guards against the
     * state changing in between, and against entry points that do not go through the screen.
     */
    fun requestAdd(id: String? = null): Boolean {
        if (canAdd(id)) return true
        _notices.trySend(VsimProblem.Full)
        return false
    }

    /**
     * Registers the scanned config and connects. True if registered.
     *
     * Scanning the same vSIM's QR code again matches its id, so it overwrites. Whether an overwrite counts as an
     * addition is up to the rules ([requestAdd]). If it cannot be added, reports it without registering.
     */
    private fun addAndConnect(config: Config): Boolean {
        val scanned = ArcProfile.from(config)
        val known = vsim.find(scanned.id)
        if (!requestAdd(scanned.id)) return false
        val profile = scanned.keepingDeviceFieldsOf(known)

        launchConnect(profile) {
            // **Registration cannot be cancelled.** Only the connection can ([disconnect], or connecting another
            // vSIM). Stopping in the middle of saving would make the storage and the on-screen list disagree.
            val result = withContext(NonCancellable) {
                leaveCurrent()
                vsim.commit(profile, activate = true)
            }
            when (result) {
                CommitResult.SAVED -> connectTo(profile)
                // The tunnel can be connected even if it could not be written. This session works, but the next one
                // needs a rescan, so report that and go on to connect.
                CommitResult.NOT_SAVED -> {
                    _notices.trySend(VsimProblem.NotSaved)
                    connectTo(profile)
                }
                // Not registered, so the current vSIM has not changed. Restore the connection that was dropped.
                CommitResult.REJECTED -> {
                    _notices.trySend(VsimProblem.Rejected)
                    vsim.current()?.let { connectTo(it) }
                }
            }
        }
        return true
    }

    /**
     * Reconnects the current vSIM.
     *
     * Called from [reconnectIfDown] when the screen is pulled and the tunnel is not up. The endpoint does not
     * change, so unlike reselecting ([select]), it keeps the Harvest list and so on and only reconnects the tunnel.
     */
    fun reconnect() {
        val profile = vsim.current() ?: return
        // **If already connecting the same vSIM, do nothing** ([launchConnect]).
        if (connectJob?.isActive == true && connectingId == profile.id) return
        // For an endpoint that failed, keep showing the previous failure until there is a result ([connection]).
        shown.hold()
        launchConnect(profile) {
            try {
                tunnel.disconnect()
                connectTo(profile)
            } finally {
                shown.release()
            }
        }
    }

    /**
     * Before pull to refresh. **If not connected, reconnect first.**
     *
     * **Pulling is the only way to reconnect.** If it only asked an unreachable endpoint the same thing again,
     * nothing on screen could reconnect after a disconnect.
     *
     * When connected, it does nothing. Disconnecting the tunnel on every refresh would interrupt sending.
     * Automatic loading (the first load when the screen opens) does not call this. That is not a user gesture,
     * so there is no reason to reconnect the tunnel on its own.
     */
    fun reconnectIfDown() {
        if (!isEstablished()) reconnect()
    }

    /**
     * Reselects a vSIM in the drawer. **Only selects; does not connect.** Leaves the current endpoint.
     *
     * While the drawer is open, it is offline ([disconnect]). It connects when the drawer closes ([connectIfDown]).
     * Connecting on every selection would bring the tunnel up each time the user reselects with the drawer open,
     * and run sending and sessions each time.
     */
    fun select(id: String) {
        if (id == vsim.activeId()) return
        vsim.find(id) ?: return
        scope.launch {
            leaveCurrent()
            vsim.activate(id)
        }
    }

    /**
     * Removes a vSIM's registration. When the selected one is removed, one of the rest is selected (the storage
     * decides which). **Does not connect.** Removal happens in the drawer, so it connects when the drawer closes ([connectIfDown]).
     */
    fun remove(id: String) {
        scope.launch {
            if (id == vsim.activeId()) leaveCurrent()
            vsim.remove(id)
        }
    }

    /** Deletes all registered vSIMs. */
    fun clearAll() {
        scope.launch {
            leaveCurrent()
            vsim.clearAll()
        }
    }

    /**
     * Leaves the current endpoint. **Stops sending, discards what was known and the list, and disconnects the tunnel.**
     */
    private suspend fun leaveCurrent() {
        // The endpoint changes. There is no longer a reason to keep showing the previous endpoint's failure.
        shown.release()
        stopSending()
        harvest.clear()
        sim.forget()
        tunnel.disconnect()
    }

    /**
     * Disconnects the tunnel. **Reconnects when the drawer closes** ([connectIfDown]).
     *
     * Called when the vSIM drawer opens. Reselecting there would reconnect anyway, and staying connected while it
     * is open would keep the session and sending going on the vSIM from before the switch.
     *
     * **Also cancels a connection job in progress.** If it remained, [connectIfDown] on close would judge it
     * "already connecting the same vSIM" and do nothing. That job, with the disconnect coming after it, would end
     * without connecting and stay disconnected after the drawer closes.
     */
    fun disconnect() {
        connectJob?.cancel()
        connectJob = null
        connectingId = null
        shown.release()
        stopSending()
        scope.launch { tunnel.disconnect() }
    }

    /**
     * Reconnects if still disconnected. **Called when the drawer closes.**
     *
     * Right after reselecting, [select] is already connecting, so it does nothing while connecting or connected.
     * **Disconnect on open, connect on close** must be a pair, or it stays disconnected after closing.
     */
    fun connectIfDown() {
        if (isEstablished()) return
        val profile = vsim.current() ?: return
        // If already connecting the same vSIM, leave it. If it is the previous vSIM's job, stop it and reconnect
        // ([launchConnect]). Looking only at the state (connecting) would mistake the previous vSIM's job for the
        // new vSIM's.
        launchConnect(profile)
    }

    private suspend fun connectTo(profile: ArcProfile) {
        // Parsing the config is not fast (measured ~100ms). Right after launch it runs at the same time the screen
        // starts up, so do not run it on the main thread.
        val config = withContext(default) { profile.parseConfig() }
        if (config == null) {
            _problem.value = VsimProblem.StoredConfigUnreadable
            return
        }
        // **Do not start connecting with an incomplete config** ([isComplete]). A vSIM being built by hand
        // ([ArcProfile.blank]) has an empty destination and peer key, so it cannot connect. Returning silently would
        // leave the state "disconnected", which the home screen reads as "still waiting", and the indicator would spin
        // forever. So settle it as incomplete.
        //
        // **Do not connect unless it is the current vSIM.** Reconnecting after a rewrite ([runEdit], which the
        // automatic AllowedIPs update also goes through) runs alongside reselecting in the drawer. Connecting the
        // previous vSIM's tunnel after reselecting would send requests for the selected vSIM (the destination is the
        // same metadata service for every vSIM) to the previous SIM, and save that SIM ID as the selected vSIM's.
        if (vsim.current()?.id != profile.id) return
        sim.forget()
        if (!config.isComplete()) {
            tunnel.settleIncomplete()
            return
        }
        val latest = tunnel.connect(config)
        if (vsim.current()?.id != profile.id) {
            // Another vSIM was selected while connecting. If no disconnect or other connection was requested after this
            // one (the reselect's disconnect finished first), disconnect without leaving the tunnel up. If a request came
            // later, that request decides the tunnel (disconnecting here would cut the selected vSIM's connection too).
            if (latest) tunnel.disconnect()
            return
        }
        if (isEstablished()) sim.probeAfterConnect(profile.id)
    }

    /**
     * Reconnects after matching only the server (peer) side of the saved WireGuard config to the values the
     * metadata service returns.
     *
     * Only the config saved on the device is rewritten; nothing is written to Soracom (it works even if the
     * metadata service is read only). The device's keys are not touched, so the vSIM's identity (= id) does not change.
     */
    fun updateServerPeer() {
        val info = sim.connection.value ?: return
        editServerPeer(
            publicKey = info.serverPublicKey,
            endpoint = info.serverEndpoint,
            // Empty may mean "could not read". Do not rewrite to a config that lets nothing through.
            allowedIps = info.allowedIps.takeIf { it.isNotEmpty() },
        )
    }

    /**
     * Decides whether to **keep overwriting AllowedIPs with the values the metadata service returns.**
     *
     * **Turning it on replaces the whole list at once.** Whatever is there now stops belonging to the owner once
     * it is left to automatic. Keeping one entry added by hand would leave a half-way list with only that one
     * mixed in until the response comes.
     *
     * The content is the response's value if it has been read; otherwise just the one
     * [ArcProfile.BOOTSTRAP_ALLOWED_IPS]. The response can be read only through the tunnel, so with an empty list
     * nothing would get through, and the response could not be read either. In the same order as soratun's authkey
     * startup, it connects with this one and then receives the real list (following it afterwards is [watchAllowedIps]).
     */
    fun setAutoAllowedIps(enabled: Boolean) {
        val id = vsim.activeId() ?: return
        autoAllowedIpsJob?.cancel()
        autoAllowedIpsJob = scope.launch {
            // **Wait for the switch to finish moving.** Saving and reconnecting update a large part of the screen,
            // so overlapping with the animation causes jank. With repeated taps, only the last one takes effect.
            delay(UI_SETTLE_MILLIS)
            if (vsim.find(id)?.autoAllowedIps == enabled) return@launch
            // Write the destinations after the automatic setting is saved. In the reverse order, the settings-only save
            // would come later and roll back the destinations.
            vsim.update(id) { it.copy(autoAllowedIps = enabled) } ?: return@launch
            if (enabled) {
                val named = sim.connection.value?.allowedIps.orEmpty()
                editServerPeer(allowedIps = named.ifEmpty { listOf(ArcProfile.BOOTSTRAP_ALLOWED_IPS) })
            }
        }
    }

    /**
     * Matches the AllowedIPs of a vSIM with the automatic setting to the returned `arcAllowedIPs`.
     *
     * An empty response does not rewrite it. It cannot tell "could not read" from truly empty, and a config that
     * lets nothing through could not even read the next time. After matching, the local state and the response
     * agree, so it does not run repeatedly.
     */
    private suspend fun watchAllowedIps() {
        combine(sim.connection, active) { info, profile -> info to profile }
            .filter { (_, profile) -> profile?.autoAllowedIps == true }
            .collect { (info, profile) ->
                val named = info?.allowedIps.orEmpty()
                if (named.isEmpty() || profile == null) return@collect
                val stored = withContext(default) { profile.allowedIps() }
                if (named.toSet() != stored.toSet()) editServerPeer(allowedIps = named)
            }
    }

    /**
     * Rewrites the endpoint side (Arc server) of the saved WireGuard config.
     *
     * Nothing is sent to Soracom. After rewriting, it reconnects (after showing the result). Items not given keep
     * their current values.
     */
    fun editServerPeer(
        publicKey: String? = null,
        endpoint: String? = null,
        allowedIps: List<String>? = null,
    ) = rewrite { it.withServerPeer(publicKey, endpoint, allowedIps) }

    /**
     * Rewrites the device's IP address.
     *
     * Nothing is sent to Soracom. After rewriting, it reconnects.
     */
    fun editInterfaceAddress(addresses: String) = rewrite { it.withAddresses(addresses) }

    private fun rewrite(change: (ArcProfile) -> ArcProfile?) {
        val profile = vsim.current() ?: return
        runEdit(Problem.ConfigNotEditable, Problem.ReconnectedNotSaved) {
            val updated = withContext(default) { change(profile) } ?: return@runEdit null
            // Even if saving fails, it can reconnect. It reverts on the next launch, so show it as a failure and
            // go on to connect.
            //
            // **The result returns once saving is done.** Watching the reconnect can take the whole handshake wait
            // (8 seconds) for an unreachable destination. There is no reason to hold the dialog that long. The
            // connection display shows whether it connected.
            val result = vsim.commit(updated, activate = false)
            tunnel.disconnect()
            Edited(result, connectAfter = updated)
        }
    }

    /**
     * **Creates a vSIM with only a key pair and makes it the current vSIM.**
     *
     * The entry point for building a connection config without a QR code. Right after creation, everything but
     * the key pair is empty; the endpoint settings and the device IP address are filled in on the connection config screen.
     */
    fun createBlank() {
        if (!requestAdd()) return
        runEdit(Problem.KeysNotSaved, Problem.KeysNotSaved) {
            val profile = withContext(default) { ArcProfile.blank() }
            leaveCurrent()
            Edited(vsim.commit(profile, activate = true), connectAfter = profile)
        }
    }

    /**
     * **Regenerates the key pair.** The entry point for reusing, on this device, a vSIM whose private key was lost.
     *
     * It does not connect until the new public key is registered with Soracom, but it starts connecting anyway.
     * Handshakes before registration always fail ([ArcConnectionState.NO_HANDSHAKE]).
     *
     * The id (= the interface's public key) changes, so saving removes the old registration and adds it again. It
     * is the same vSIM, so the SIM ID, IMSI and name carry over.
     */
    fun regenerateKeyPair() {
        val profile = vsim.current() ?: return
        runEdit(Problem.KeyPairFailed, Problem.KeysNotSaved) {
            val updated = withContext(default) { profile.withNewKeyPair() } ?: return@runEdit null
            tunnel.disconnect()
            Edited(vsim.commit(updated, activate = true, replacing = profile.id), connectAfter = updated)
        }
    }

    /**
     * The result of a rewrite. [result] is whether it was saved ([CommitResult]). [connectAfter] is the endpoint to
     * start connecting after the result is shown (watching takes seconds, so the result does not wait). No connection if refused.
     */
    private class Edited(val result: CommitResult, val connectAfter: ArcProfile? = null)

    /**
     * The fixed steps of a config rewrite ([launchEdit]).
     *
     * If [block] cannot produce one, it returns null (and [unchanged] returns a failure). If saving fails, it returns
     * a failure with [notSaved]; if the storage refuses, with [Problem.VsimRejected].
     */
    private fun runEdit(unchanged: Problem, notSaved: Problem, block: suspend () -> Edited?) =
        _editState.launchEdit(
            scope,
            work = block,
            stateOf = { edited ->
                when {
                    edited == null -> EditState.Failure(unchanged)
                    edited.result == CommitResult.REJECTED -> EditState.Failure(Problem.VsimRejected)
                    edited.result == CommitResult.NOT_SAVED -> EditState.Failure(notSaved)
                    else -> EditState.Success
                }
            },
            then = { edited ->
                when {
                    edited == null -> Unit
                    // Not registered, so go back to the current vSIM (unchanged).
                    edited.result == CommitResult.REJECTED -> vsim.current()?.let { connectTo(it) }
                    else -> edited.connectAfter?.let { connectTo(it) }
                }
            },
        )

    /** Keeps the previous result from carrying over when a dialog closes or opens. */
    fun resetEditState() {
        _editState.value = EditState.Idle
    }
}

/** The expected time until the switch animation finishes. */
private const val UI_SETTLE_MILLIS = 350L
