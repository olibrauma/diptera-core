package com.olibrauma.dipteracore.ui.viewmodel

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import com.olibrauma.dipteracore.engine.decision.canLoad
import com.olibrauma.dipteracore.engine.state.AppState
import com.olibrauma.dipteracore.ui.common.EditStateHolder
import com.olibrauma.dipteracore.engine.edition.Edition
import com.olibrauma.dipteracore.engine.concurrent.BackgroundDispatcher
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.SharingStarted
import androidx.lifecycle.viewModelScope
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.olibrauma.dipteracore.engine.Diptera
import com.olibrauma.dipteracore.engine.harvest.HarvestRepository
import com.olibrauma.dipteracore.engine.payload.DeviceModel
import com.olibrauma.dipteracore.engine.payload.SensorKind
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.problem.ScannerFailure
import com.olibrauma.dipteracore.engine.transport.PayloadFormat
import com.olibrauma.dipteracore.engine.transport.Protocol
import com.olibrauma.dipteracore.engine.sending.BackgroundAccess
import com.olibrauma.dipteracore.engine.sending.Reporter
import com.olibrauma.dipteracore.engine.sending.SendingSettings
import com.olibrauma.dipteracore.engine.sending.UploadResult
import com.olibrauma.dipteracore.engine.sensors.SensorRepository
import com.olibrauma.dipteracore.engine.session.VsimSession
import com.olibrauma.dipteracore.engine.decision.Link
import com.olibrauma.dipteracore.engine.sim.servesGroup
import com.olibrauma.dipteracore.engine.sim.MetadataConsole
import com.olibrauma.dipteracore.engine.sim.SimEditor
import com.olibrauma.dipteracore.engine.sim.SimRepository
import com.olibrauma.dipteracore.engine.metadata.ExpiryAction
import com.olibrauma.dipteracore.engine.vsim.VsimRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map

/*
 * Screen ViewModels. Each only reads :engine's repositories and passes actions through. State is held by the
 * repositories (one per process), so nothing accumulates here.
 */

/** Home: connection, sending, the sent data list, and current sensor values. */
class HomeViewModel(
    /** Decision results ([AppState]). **Whether there is a vSIM and whether it can connect are read only from here.** */
    private val state: AppState,
    private val session: VsimSession,
    private val vsim: VsimRepository,
    private val sim: SimRepository,
    private val harvest: HarvestRepository,
    private val reporter: Reporter,
    private val sensors: SensorRepository,
    private val settings: SendingSettings,
) : ViewModel() {
    companion object {
        /** How screens create it (`viewModel(factory = HomeViewModel.Factory)`). The contents come from :engine's single instance ([Diptera]). */
        val Factory = viewModelFactory {
            initializer {
                val d = Diptera.get()
                HomeViewModel(d.state, d.session, d.vsim, d.sim, d.harvest, d.reporter, d.sensors, d.sendingSettings)
            }
        }
    }

    // The one that does not flip back and forth while reconnecting.
    val connectionState = state.activeConnection
    val connectionProblem = session.connectionProblem
    val sensorSnapshot = sensors.snapshot
    val activeProfile = state.active
    val hasVsim = state.hasVsim
    val vsimsKnown = state.vsimsKnown
    val vsimProblem = session.problem
    val simInfo = sim.info
    val metadataAccess = sim.access
    val metadataChecking = sim.metadataChecking
    val metadataReachable = sim.reachable
    val link = state.link
    val reach = state.reach
    val harvestEnabled = sim.harvestEnabled

    val isReporting = reporter.isRunning
    val lastLog = reporter.lastLog
    val nextReportAtMillis = reporter.nextDueAtMillis
    val reportIntervalMillis = settings.interval.millis

    val harvestEntries = harvest.entries
    val harvestLoading = harvest.loading
    val harvestAtEnd = harvest.atEnd
    val harvestError = harvest.error
    val harvestLoadedOnce = harvest.loadedOnce

    fun startReporting() = reporter.start()

    /** Whether location is sent with the current model and selection. If so, location permission is asked before sending starts. */
    fun sendsLocation(): Boolean = settings.current().sendsLocation

    /** Whether there is anything to send with the current model and selection. If not, sending does not start. */
    fun hasSomethingToSend(): Boolean = settings.current().sendsAnything

    /** Whether there is anything else to send when location cannot be sent (no permission). */
    fun hasSomethingToSendWithoutLocation(): Boolean = settings.current().sendsAnythingWithoutLocation

    /** When location permission is granted. If subscribed, the location subscription is reacquired. */
    fun onLocationPermissionGranted() = sensors.retryLocation()
    fun stopReporting() = reporter.stop()


    fun loadMoreHarvestData() = harvest.loadMore()

    /** Runs while the sent data list is shown ([HarvestRepository.follow]). */
    suspend fun followHarvest() = harvest.follow(
        reachable = sim.reachable,
        served = sim.access.map { it.servesGroup },
        linkUp = state.link.map { it.canLoad },
        uploaded = reporter.lastLog.filterNotNull().filter { it.result is UploadResult.Success },
    )

    /**
     * Called on pull-to-refresh on the home screen. If not connected, it reconnects first.
     *
     * @return Whether it went to fetch the list. Decides whether the indicator spins.
     */
    fun refreshHarvest(): Boolean {
        session.reconnectIfDown()
        sim.checkMetadataAccess()
        harvest.load()
        return harvest.loading.value
    }

}

/** The vSIM list and registration, and the saved connection config. */
class VsimViewModel(
    /** Decision results ([AppState]). */
    private val state: AppState,
    private val session: VsimSession,
    private val vsim: VsimRepository,
    private val vpnConsentIntent: () -> Intent?,
    private val edition: Edition,
    /** The background sending mechanism could not start ([com.olibrauma.dipteracore.engine.sending.Reporter.backgroundUnavailable]). */
    val backgroundUnavailable: Flow<Unit>,
) : ViewModel(), EditStateHolder {
    companion object {
        /** How screens create it (`viewModel(factory = VsimViewModel.Factory)`). The contents come from :engine's single instance ([Diptera]). */
        val Factory = viewModelFactory {
            initializer {
                val d = Diptera.get()
                VsimViewModel(d.state, d.session, d.vsim, d::vpnConsentIntent, d.edition, d.reporter.backgroundUnavailable)
            }
        }
    }


    /** The list of vSIMs on the device ([com.olibrauma.dipteracore.engine.decision.VsimInventory]). Whether there are any, and how many, is decided by this. */
    val inventory = state.inventory

    /** The current vSIM, or null. */
    val activeProfile = state.active

    /**
     * The current vSIM's saved connection config, parsed. **Parsed only once, here**; the connection config, public key
     * and AllowedIPs screens read this. Parsing is heavy (measured ~100ms), so it runs in the background.
     */
    val storedPeer: StateFlow<StoredPeer?> = state.active
        .map { profile -> profile?.let(StoredPeer::from) }
        .flowOn(BackgroundDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)
    /** Whether one more new vSIM can be added ([com.olibrauma.dipteracore.engine.decision.Availability]). */
    val addAvailability = state.addAvailability
    val hasVsim = state.hasVsim
    val vsimsKnown = state.vsimsKnown
    val keepsVsims = vsim.persistent
    override val editState = session.editState
    val problem = session.problem

    /** Messages that need to be shown only once. Shown in a snackbar. */
    val notices = session.notices

    fun onQrScanned(content: String) = session.onQrScanned(content)

    /**
     * The result of a scan started from the drawer. If registered, it connects, so an event to close the drawer is sent to
     * [drawerCloseRequests]. **Even if the Activity is recreated during scanning**, the recreated Activity's drawer closes.
     */
    fun onQrScannedFromDrawer(content: String) {
        if (onQrScanned(content)) _drawerCloseRequests.trySend(Unit)
    }

    private val _drawerCloseRequests = Channel<Unit>(Channel.CONFLATED)

    /** The event that closes the drawer. A one-time event, delivered once via `Channel(CONFLATED)`. */
    val drawerCloseRequests: Flow<Unit> = _drawerCloseRequests.receiveAsFlow()

    fun onScanFailed(reason: ScannerFailure) = session.onScanFailed(reason)
    fun selectProfile(id: String) = session.select(id)
    fun removeProfile(id: String) = session.remove(id)
    fun removeLockedProfile(id: String) = edition.removeLockedProfile(id)
    fun disconnectTunnel() = session.disconnect()
    fun connectIfDown() = session.connectIfDown()
    private val _vpnConsentExplaining = MutableStateFlow(false)

    /**
     * Whether the explanation before asking for VPN permission ([com.olibrauma.dipteracore.ui.common.VpnConsentDialog])
     * is shown. Held by the ViewModel, so it stays shown even if the Activity is recreated by a rotation and so on.
     */
    val vpnConsentExplaining: StateFlow<Boolean> = _vpnConsentExplaining.asStateFlow()

    private val _vpnConsentDenied = Channel<Unit>(Channel.CONFLATED)

    /** VPN permission was declined. **A one-time event.** Shows that it cannot connect. */
    val vpnConsentDenied: Flow<Unit> = _vpnConsentDenied.receiveAsFlow()

    /**
     * There is now a vSIM. **If permission is not granted yet, the explanation is shown only once for this instance.**
     * The Activity is recreated by rotations and so on, so remembering it on the screen side would ask again on its own
     * after another VPN took over. From the second time on, it asks when the user presses [Allow VPN] ([requestVpnConsent]).
     */
    fun onVsimAvailable() {
        if (vpnConsentOffered) return
        vpnConsentOffered = true
        if (vpnConsentIntent() != null) _vpnConsentExplaining.value = true
    }

    private var vpnConsentOffered = false

    /** The user asked for VPN permission. If already granted (after granting by another route, for example), reconnect without the explanation. */
    fun requestVpnConsent() {
        if (vpnConsentIntent() == null) connectIfDown() else _vpnConsentExplaining.value = true
    }

    fun dismissVpnConsent() {
        _vpnConsentExplaining.value = false
    }

    /** Read the explanation and continued. Returns Android's permission screen, or null if already granted, and reconnects. */
    fun continueVpnConsent(): Intent? {
        _vpnConsentExplaining.value = false
        return vpnConsentIntent().also { if (it == null) connectIfDown() }
    }

    /** Returned from Android's permission screen. If granted, retries the connection that failed before permission. */
    fun onVpnConsentResult(granted: Boolean) {
        if (granted) connectIfDown() else _vpnConsentDenied.trySend(Unit)
    }

    fun createBlankProfile() = session.createBlank()
    fun regenerateKeyPair() = session.regenerateKeyPair()
    fun editServerPeer(
        publicKey: String? = null,
        endpoint: String? = null,
        allowedIps: List<String>? = null,
    ) = session.editServerPeer(publicKey, endpoint, allowedIps)
    fun updateServerPeer() = session.updateServerPeer()
    fun editInterfaceAddress(addresses: String) = session.editInterfaceAddress(addresses)
    fun setAutoAllowedIps(enabled: Boolean) = session.setAutoAllowedIps(enabled)
    override fun resetEditState() = session.resetEditState()
}

/** The current SIM. What is learned by asking Soracom, and operations on the SIM. */
class SimViewModel(
    /** Decision results ([AppState]). */
    private val state: AppState,
    private val session: VsimSession,
    private val vsim: VsimRepository,
    private val sim: SimRepository,
    private val editor: SimEditor,
    private val console: MetadataConsole,
    private val sensors: SensorRepository,
) : ViewModel(), EditStateHolder {
    companion object {
        /** How screens create it (`viewModel(factory = SimViewModel.Factory)`). The contents come from :engine's single instance ([Diptera]). */
        val Factory = viewModelFactory {
            initializer {
                val d = Diptera.get()
                SimViewModel(d.state, d.session, d.vsim, d.sim, d.simEditor, d.metadataConsole, d.sensors)
            }
        }
    }

    val connectionState = state.activeConnection
    val hasVsim = state.hasVsim
    val sensorSnapshot = sensors.snapshot

    val simInfo = sim.info
    val simInfoState = sim.simInfoState
    val arcConnection = sim.connection
    val metadataAccess = sim.access
    val metadataChecking = sim.metadataChecking
    val metadataReachable = sim.reachable

    /** Whether the connection is through. */
    val link = state.link

    /** Whether it can read. Reads are called again whenever this changes, and screens decide what to show instead of the content. */
    val reach = state.reach
    val harvestEnabled = sim.harvestEnabled
    val groupSettings = sim.groupSettings
    val groupConfiguration = sim.groupConfiguration
    val groupConfigurationState = sim.groupConfigurationState
    val sessionEvents = sim.sessionEvents
    val sessionEventsState = sim.sessionEventsState
    override val editState = editor.editState
    val metadataResults = console.metadataResults

    fun checkMetadataAccess() = sim.checkMetadataAccess()
    fun loadSimInfo() = sim.loadSimInfo()
    fun loadSessionEvents() = sim.loadSessionEvents()
    fun loadGroupConfiguration() = sim.loadGroupConfiguration()

    /** Whether something is being fetched. Checked right after a pull to see whether anything started. */
    fun isBusy(): Boolean = sim.isBusy()

    fun refreshSettings() {
        session.reconnectIfDown()
        sim.checkMetadataAccess()
        sim.loadSimInfo()
    }

    fun updateName(newName: String) = editor.updateName(newName)
    fun putTag(key: String, value: String) = editor.putTag(key, value)
    fun deleteTag(key: String) = editor.deleteTag(key)
    fun updateGroup(groupId: String) = editor.updateGroup(groupId)
    fun leaveGroup() = editor.leaveGroup()
    fun deleteSession() = editor.deleteSession()
    fun updateExpiry(millis: Long, action: ExpiryAction?) = editor.updateExpiry(millis, action)
    fun clearExpiryTime() = editor.clearExpiryTime()
    fun setTerminationProtection(protect: Boolean) = editor.setTerminationProtection(protect)
    fun terminateSubscriber() = editor.terminateSubscriber()
    override fun resetEditState() = editor.resetEditState()

    fun runMetadataOperation(id: String, method: String, path: String, body: String?) =
        console.runMetadataOperation(id, method, path, body)

    /** For the settings screen's signal strength. Does not wake location or acceleration. */
    fun startSignalPreview() = sensors.startSignal()
    fun stopSignalPreview() = sensors.stopSignal()
}

/** Settings for how to send: model, items, interval, format, protocol. */
class TelemetryViewModel(
    private val sim: SimRepository,
    private val settings: SendingSettings,
    state: AppState,
    /** What background sending uses that the user grants. If none, the settings screen does not show that section. */
    val backgroundAccess: StateFlow<Set<BackgroundAccess>>,
) : ViewModel() {
    companion object {
        /** How screens create it (`viewModel(factory = TelemetryViewModel.Factory)`). The contents come from :engine's single instance ([Diptera]). */
        val Factory = viewModelFactory {
            initializer {
                val d = Diptera.get()
                TelemetryViewModel(d.sim, d.sendingSettings, d.state, d.reporter.backgroundAccess)
            }
        }
    }

    /** The model used for sending (if the chosen model is not usable now, a usable one). */
    val deviceModel = state.model
    val deviceModels = settings.model.models

    /** Whether each model can be chosen now ([com.olibrauma.dipteracore.engine.decision.Availability]). Looked up by model id. */
    val modelAvailability = state.modelAvailability
    val sensorSelection = settings.selection.selection
    val reportIntervalMillis = settings.interval.millis
    val payloadFormat = settings.format.format
    val protocol = settings.protocol.protocol
    val groupSettings = sim.groupSettings
    val metadataAccess = sim.access

    fun setDeviceModel(model: DeviceModel) = settings.model.set(model)

    /** Toggles one kind to send. Only the content from the next send changes. */
    fun setSensorEnabled(kind: SensorKind, enabled: Boolean) = settings.selection.set(kind, enabled)
    fun setReportInterval(millis: Long) = settings.interval.set(millis)
    fun setPayloadFormat(value: PayloadFormat) = settings.format.set(value)
    fun setProtocol(value: Protocol) = settings.protocol.set(value)
}

/** How long after the screen is no longer visible until the subscription stops. Not stopped for recreation like rotation. */
private const val STOP_TIMEOUT_MILLIS = 5_000L
