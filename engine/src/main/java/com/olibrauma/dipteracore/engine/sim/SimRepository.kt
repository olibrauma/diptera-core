package com.olibrauma.dipteracore.engine.sim

import com.olibrauma.dipteracore.engine.concurrent.BackgroundDispatcher
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.problem.Problem
import com.olibrauma.dipteracore.engine.metadata.MetadataClient
import com.olibrauma.dipteracore.engine.metadata.MetadataResult
import com.olibrauma.dipteracore.engine.tunnel.ArcConnectionState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What is known about the current SIM by asking Soracom. **Name, group, connection information, the status
 * list, sessions.** Writes to the SIM are [SimEditor]; arbitrary calls are [MetadataConsole].
 *
 * Requests go only to the metadata service through the tunnel. Responses are written back in exchange for a
 * [SimKnowledge] epoch, so responses for the previous SIM that arrive after switching vSIMs are discarded.
 * [com.olibrauma.dipteracore.engine.session.VsimSession] reports the switch, and [forget] is called then.
 */
class SimRepository(
    private val client: MetadataClient,
    /** Where epochs come from. Shared with the sent data list ([com.olibrauma.dipteracore.engine.harvest.HarvestRepository]). */
    val known: SimKnowledge,
    private val scope: CoroutineScope,
    /** The results of the decisions on whether to send requests ([SimGate]). **No decisions are made here.** */
    private val gate: SimGate,
    /** The current vSIM's id, or null. **The endpoint noted before a request.** */
    private val activeProfileId: () -> String?,
    /** Where response parsing runs. */
    private val default: CoroutineDispatcher = BackgroundDispatcher,
) {

    /**
     * There is no vSIM at all. **There is no endpoint to ask, so no request is sent.**
     *
     * The metadata service exists only through the tunnel, so without a vSIM every endpoint waits 10 seconds and
     * fails. During those 10 seconds the screen spins "Loading", and after the wait the result is null anyway.
     * **Return null now, without the wait.**
     */
    private val noVsim: Boolean get() = !gate.hasVsim()

    /**
     * Whether a call the user tapped may be sent. **If disconnected, refuse before sending** (faster than waiting 10
     * seconds and showing "Can't connect"). While connecting, send it (the user tapped it, so it is worth the wait).
     */
    fun canCall(): Boolean = gate.canCall()

    private val _observations = MutableSharedFlow<SimObservation>(extraBufferCapacity = OBSERVATION_BUFFER)

    /**
     * What was read and learned about a vSIM. **Not written here.** Reflecting it in the vSIM list is the job of the
     * receiver ([com.olibrauma.dipteracore.engine.session.VsimSession]).
     */
    val observations: SharedFlow<SimObservation> = _observations.asSharedFlow()

    val reachable: StateFlow<Boolean> = known.reachable

    val access: StateFlow<MetadataAccess> = known.access
    val info: StateFlow<SimInfo?> = known.info
    val imsi: StateFlow<String?> = known.imsi

    /** The values Soracom returns about the Arc tunnel. Built from the same response as [info]. */
    val connection: StateFlow<ArcConnectionInfo?> = known.connection

    /**
     * Whether Harvest Data is on in the group settings. Null = not checked yet.
     *
     * Whether sent data could be read is a separate matter (stored data can be read even when off, and with it on,
     * zero records returns empty). See [GroupConfiguration].
     */
    val harvestEnabled: StateFlow<Boolean?> = known.harvestEnabled

    /**
     * A copy of the group settings. Used to check the binary parser.
     *
     * Not the same as [groupConfiguration], which shows the raw response. That one is for the settings screen to show
     * "exactly what arrived"; this one holds only the values used for decisions.
     */
    val groupSettings: StateFlow<GroupConfiguration?> = known.groupConfiguration

    /**
     * Discards everything known about the previous vSIM.
     *
     * If the previous SIM's state remained after reconnecting, the settings screen's five statuses would judge
     * "can" for an endpoint nothing has been checked on yet. Start from unknown and fill in one by one once
     * responses arrive.
     */
    fun forget() {
        // Stop the check on the previous SIM. If the flag set while waiting for its reply remained, the new SIM's
        // check ([checkMetadataAccess]) would see "checking" and not start (the previous result is discarded by the epoch).
        checkJob?.cancel()
        checkJob = null
        _metadataChecking.value = false
        known.forget()
        _simInfoState.value = EditState.Idle
        _sessionEvents.value = null
        _sessionEventsState.value = EditState.Idle
        _groupConfiguration.value = null
        _groupConfigurationState.value = EditState.Idle
    }

    /**
     * Right after connecting, fetches the SIM's name.
     *
     * The name is not in the QR code; it is known only by connecting the tunnel and asking the metadata service.
     * Even if already known, it may have been changed on Soracom's side, so it is fetched every time.
     */
    suspend fun probeAfterConnect(profileId: String) {
        // Keep trying a little until the route works. A response with the name is also proof the route works, so
        // no other connectivity check is added.
        val epoch = known.currentEpoch()
        repeat(METADATA_PROBE_ATTEMPTS) { attempt ->
            if (!gate.canProbe()) return
            // If the endpoint changes, stop all this retrying. With a new tunnel connected, looking at the connection
            // state alone would not notice.
            if (!known.isCurrent(epoch)) return
            val result = client.getSubscriber()
            if (result is MetadataResult.Success) {
                val info = withContext(default) { SimInfo.parse(result.body) }
                if (!known.isCurrent(epoch)) return
                applyName(profileId, info)
                known.setReachable(epoch)
                // What is missing is needed even without opening settings (the badge on the home gear).
                // Check it just this once, when it is known to be reachable.
                checkMetadataAccess()
                return
            }
            // A refusal means it was reached. Since the endpoint responds (with 400 when not in a group, for example),
            // the route works. Give up on the name and check the reason for the refusal instead (further waiting
            // would be pointless).
            if (result is MetadataResult.Failure && result.httpStatusCode != null) {
                if (!known.isCurrent(epoch)) return
                known.setReachable(epoch)
                checkMetadataAccess()
                return
            }
            if (attempt < METADATA_PROBE_ATTEMPTS - 1) delay(METADATA_PROBE_INTERVAL_MILLIS)
        }
    }

    /**
     * [profileId] is the vSIM **at the time of the request.** If it switched before the response returned, the
     * response is from another tunnel and is discarded. Writing to "the current vSIM" without checking this would
     * learn a neighboring vSIM's name by mistake.
     */
    private fun applyName(profileId: String, info: SimInfo?) {
        if (profileId != activeProfileId()) return
        val name = info?.name?.takeIf { it.isNotBlank() } ?: return
        _observations.tryEmit(SimObservation.Name(profileId, name))
    }

    /**
     * Whether anything is being fetched. **Checked right after pull to refresh.**
     *
     * When disconnected, every load returns without sending, so pulling starts nothing. Spinning the indicator when
     * nothing started would spin forever, since no end signal would come. Each one sets its flag immediately when
     * called, so checking right after calling tells.
     */
    fun isBusy(): Boolean = _metadataChecking.value ||
        listOf(_simInfoState, _sessionEventsState, _groupConfigurationState)
            .any { it.value is EditState.Running }

    /** Whether a check is in progress. Used for the pull-to-refresh indicator. */
    private val _metadataChecking = MutableStateFlow(false)
    val metadataChecking: StateFlow<Boolean> = _metadataChecking.asStateFlow()

    /** The running check ([checkMetadataAccess]). Cancelled when the endpoint changes ([forget]). */
    private var checkJob: Job? = null

    /**
     * Checks how far the metadata service can be reached. Called when the settings screen opens.
     *
     * Reads are checked with [MetadataClient.getSubscriber], and writes with a probe that changes nothing. A real
     * write cannot be used just to find out whether writes are allowed.
     */
    fun checkMetadataAccess() {
        if (_metadataChecking.value) return
        // Neither reachable nor unreachable. Leave it UNKNOWN (the status list shows "?").
        if (noVsim) return
        // **No request unless the tunnel is up** ([SimGate.canProbe]). Once it is up, the check right after
        // connecting ([probeAfterConnect]) calls this.
        if (!gate.canProbe()) return
        val epoch = known.currentEpoch()
        // Note who the request is for before sending.
        val asked = activeProfileId()
        // Set the flag immediately when called, before sending. The puller checks it right after calling to know
        // whether anything started ([isBusy]).
        _metadataChecking.value = true
        checkJob = scope.launch {
            try {
                // If the endpoint changed while waiting, this is the previous SIM's response.
                known.setAccess(epoch, determineAccess(epoch, asked))
                // The group settings are read in the same "check". Whether Harvest Data is on is written only there
                // (see GroupConfiguration).
                known.setGroupConfiguration(epoch, readGroupConfiguration())
            } finally {
                // If it was cancelled and a new check started, do not clear that one's flag.
                if (checkJob === coroutineContext[Job]) {
                    _metadataChecking.value = false
                    checkJob = null
                }
            }
        }
    }

    /**
     * Reads the group settings to see whether Harvest Data is on.
     *
     * Null if they cannot be read. With the metadata service off or not in a group they naturally cannot, but the
     * earlier step has already reported that, so here it counts as "unknown".
     */
    private suspend fun readGroupConfiguration(): GroupConfiguration? {
        val result = client.getConfiguration()
        if (result !is MetadataResult.Success) return null
        return withContext(default) { GroupConfiguration.parse(result.body) }
    }

    private suspend fun determineAccess(epoch: Int, asked: String?): MetadataAccess =
        when (val read = client.getSubscriber()) {
            is MetadataResult.Success -> {
                // The same response contains all of the SIM's details. Unless captured here, just opening the
                // settings screen would leave the Group ID and name unknown, and the same thing would be fetched
                // again.
                val info = absorbSubscriber(epoch, asked, read.body)
                when {
                    info == null -> MetadataAccess.UNKNOWN
                    info.groupId == null -> MetadataAccess.NO_GROUP
                    isReadOnly() -> MetadataAccess.READ_ONLY
                    else -> MetadataAccess.OK
                }
            }
            is MetadataResult.Failure -> refusedAccess(read.message, read.httpStatusCode).also { access ->
                if (access == MetadataAccess.NO_GROUP) {
                    // The refusal names the IMSI. When not in a group, neither /v1/subscriber nor
                    // /v1/subscriber.simId can be read (every path returns the same 400; measured), so this is the
                    // only identifier.
                    val imsi = imsiInRefusal(read.message)
                    known.setImsi(epoch, imsi)
                    publishIdentity(asked, simId = null, imsi = imsi, operatorId = null)
                }
            }
        }

    /** In a read-only group, writes are refused with 405 before they run. */
    private suspend fun isReadOnly(): Boolean {
        val result = client.probeWritable()
        return result is MetadataResult.Failure &&
            result.httpStatusCode == HTTP_METHOD_NOT_ALLOWED
    }

    private val _sessionEvents = MutableStateFlow<List<SessionEvent>?>(null)

    /**
     * Session history, newest first. **Null if not read yet.**
     *
     * Kept apart from an empty list. If "read, but none" and "not read yet" had the same shape, the screen could not
     * tell whether to show "none" or "Loading" while fetching again.
     */
    val sessionEvents: StateFlow<List<SessionEvent>?> = _sessionEvents.asStateFlow()

    private val _sessionEventsState = MutableStateFlow<EditState>(EditState.Idle)
    val sessionEventsState: StateFlow<EditState> = _sessionEventsState.asStateFlow()

    /**
     * Fetches the session history. **When the history screen opens, and on pull.**
     *
     * It affects neither the home gear badge nor the five items in the status list, so failures are shown within the screen.
     */
    fun loadSessionEvents() = load(_sessionEventsState, { client.getSessionEvents() }) { body ->
        _sessionEvents.value = withContext(default) { SessionEvent.parseList(body) }
        EditState.Idle
    }

    private val _groupConfiguration = MutableStateFlow<String?>(null)

    /**
     * The body `/v1/subscriber/configuration` returned, as is. Null if not read yet.
     *
     * Unlike the interpreted [GroupConfiguration], it is kept **raw.** This response changes shape with what is set on
     * the group (unused namespaces lack the key entirely), and once copied into our types, the difference between "not
     * set" and "not captured" would be lost. The screen shows exactly what arrived.
     */
    val groupConfiguration: StateFlow<String?> = _groupConfiguration.asStateFlow()

    private val _groupConfigurationState = MutableStateFlow<EditState>(EditState.Idle)
    val groupConfigurationState: StateFlow<EditState> = _groupConfigurationState.asStateFlow()

    /** Fetches the group settings. When the group screen opens, and on pull. */
    fun loadGroupConfiguration() = load(_groupConfigurationState, { client.getConfiguration() }) { body ->
        _groupConfiguration.value = body
        EditState.Idle
    }

    private val _simInfoState = MutableStateFlow<EditState>(EditState.Idle)
    val simInfoState: StateFlow<EditState> = _simInfoState.asStateFlow()

    /** Called when the About screen opens. Naturally fails if the tunnel is not up. */
    fun loadSimInfo() {
        // Note who the request is for before sending
        val asked = activeProfileId()
        val epoch = known.currentEpoch()
        load(_simInfoState, { client.getSubscriber() }) { body ->
            val parsed = absorbSubscriber(epoch, asked, body) ?: return@load EditState.Failure(Problem.Unreadable)
            // This also runs right after renaming in the settings screen, so the display name follows
            asked?.let { applyName(it, parsed) }
            EditState.Idle
        }
    }

    /**
     * Reads the `/v1/subscriber` response and records the SIM's details and connection information. **If it cannot
     * be read, writes nothing and returns null.** [asked] is the vSIM at the time of the request, and the details are
     * recorded as that vSIM's.
     */
    private suspend fun absorbSubscriber(epoch: Int, asked: String?, body: String): SimInfo? {
        val (info, connection) = withContext(default) { SimInfo.parse(body) to ArcConnectionInfo.parse(body) }
        if (info == null) return null
        known.setInfo(epoch, info, connection)
        publishIdentity(asked, info.simId, info.imsi, info.operatorId)
        return info
    }

    /** [profileId] is the vSIM at the time of the request. If none (read without a vSIM), nothing is reported. */
    private fun publishIdentity(profileId: String?, simId: String?, imsi: String?, operatorId: String?) {
        if (profileId == null) return
        _observations.tryEmit(SimObservation.Identity(profileId, simId, imsi, operatorId))
    }

    /**
     * Sends one request to the metadata service and reports progress in [state]. **The fixed steps for loading.**
     *
     * - Does not overlap while one is running.
     * - Does not send with no vSIM, when unreachable, while connecting, or when blocked by the group settings ([heldBack]).
     * - If the endpoint changed before the response returned, it is the previous SIM's response. Discard it (writing
     *   it here would drag along everything from group membership to the home gear badge).
     * - [onSuccess] decides what to do with what arrived and returns the next state.
     */
    private fun load(
        state: MutableStateFlow<EditState>,
        request: suspend () -> MetadataResult,
        onSuccess: suspend (body: String) -> EditState,
    ) {
        if (state.value is EditState.Running) return
        gate.heldBack()?.let {
            state.value = it
            // Do not stay stuck on an earlier response that found it blocked. If the user fixed the settings and came
            // back, rechecking lifts the block, and the screen reloads on seeing the reachability change.
            if (it is EditState.Failure && it.problem == Problem.NotServed) checkMetadataAccess()
            return
        }
        state.value = EditState.Running
        val epoch = known.currentEpoch()
        scope.launch {
            val result = request()
            if (!known.isCurrent(epoch)) {
                state.value = EditState.Idle
                return@launch
            }
            state.value = when (result) {
                is MetadataResult.Success -> onSuccess(result.body)
                is MetadataResult.Failure -> result.asEditState()
            }
        }
    }

    private companion object {
        const val HTTP_METHOD_NOT_ALLOWED = 405

        /** How many times to call the metadata service until the route works. */
        const val METADATA_PROBE_ATTEMPTS = 5

        /** The interval between them. The fetch's own connection wait (10 seconds) comes in between, so short is enough. */
        const val METADATA_PROBE_INTERVAL_MILLIS = 2_000L

        /** How many to buffer until the receiver catches up. Each is emitted one at a time. */
        const val OBSERVATION_BUFFER = 16
    }
}

/** What was read and learned about a vSIM ([SimRepository.observations]). */
sealed interface SimObservation {
    /** The vSIM at the time of the request. */
    val profileId: String

    /** SIM ID, IMSI, operator ID. Null for what could not be read. **Kept on the device.** */
    data class Identity(
        override val profileId: String,
        val simId: String?,
        val imsi: String?,
        val operatorId: String?,
    ) : SimObservation

    /** The SIM's name. **Not kept** (it can change on Soracom's side, so it is fetched on every connection). */
    data class Name(override val profileId: String, val name: String) : SimObservation
}

/** Turns a refusal into a form the screen can show. */
internal fun MetadataResult.Failure.asEditState(): EditState = EditState.Failure(toProblem())
