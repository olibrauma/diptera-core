package com.olibrauma.dipteracore.engine

import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.StateFlow
import com.olibrauma.dipteracore.engine.edition.EditionState
import com.olibrauma.dipteracore.engine.state.AppState
import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler
import com.olibrauma.dipteracore.engine.tunnel.ArcConnectionState
import com.olibrauma.dipteracore.engine.metadata.HttpMetadataTransport
import com.olibrauma.dipteracore.engine.tunnel.TunnelNetwork
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.SystemClock
import com.olibrauma.dipteracore.engine.edition.Edition
import com.olibrauma.dipteracore.engine.harvest.HarvestRepository
import com.olibrauma.dipteracore.engine.sending.HarvestUploader
import com.olibrauma.dipteracore.engine.sending.Reporter
import com.olibrauma.dipteracore.engine.sending.SendingSettings
import com.olibrauma.dipteracore.engine.sending.ReportingLoop
import com.olibrauma.dipteracore.engine.sensors.SensorRepository
import com.olibrauma.dipteracore.engine.session.VsimSession
import com.olibrauma.dipteracore.engine.sim.MetadataConsole
import com.olibrauma.dipteracore.engine.sim.SimEditor
import com.olibrauma.dipteracore.engine.sim.SimKnowledge
import com.olibrauma.dipteracore.engine.sim.SimRepository
import com.olibrauma.dipteracore.engine.metadata.MetadataClient
import com.olibrauma.dipteracore.engine.tunnel.ArcTunnelManager
import com.olibrauma.dipteracore.engine.tunnel.GoTunnelBackend
import com.olibrauma.dipteracore.engine.tunnel.ShownConnection
import com.olibrauma.dipteracore.engine.vsim.VsimRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Assembles :engine. **One per process.** No DI framework; it is wired by hand here.
 *
 * The app module calls [init] in `Application.onCreate` and passes its [Edition]. The screens, the
 * background sending, and the debug receivers driven from adb all get the same instance with [get].
 *
 * State is touched on the main thread. Blocking calls (tunnel, HTTP, storage) move to IO inside
 * each of them.
 */
class Diptera private constructor(context: Context, val edition: Edition) {

    private val appContext = context.applicationContext

    /**
     * A lifecycle not tied to the screens or the background mechanism. Only explicit actions stop it.
     *
     * **An uncaught exception does not crash the app.** By default, an uncaught failure (such as a storage
     * error) crashes the whole process. Here it is logged and only that job ends (other jobs continue).
     */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + LogUncaught)

    val tunnel = ArcTunnelManager(GoTunnelBackend(appContext), clock = SystemClock::elapsedRealtime)
    val sensors = SensorRepository(appContext)

    /** The tunnel's network. Traffic to Soracom, including name resolution, is bound to it. */
    val tunnelNetwork = TunnelNetwork(appContext)

    // Creating it sends no requests (every method is an explicit suspend call)
    val metadataClient = MetadataClient(HttpMetadataTransport(tunnelNetwork::network))

    /** Sending settings. Local to the device; nothing to do with Soracom. */
    val sendingSettings: SendingSettings = SendingSettings(appContext, usedModel = { state.model.value })

    /** The sending loop. **Only one per process** ([ReportingLoop]). */
    private val loop = ReportingLoop(
        sensors = sensors,
        uploader = HarvestUploader(tunnelNetwork::network),
        config = sendingSettings::current,
        // Whether it may send is the same decision as for metadata service requests ([AppState.canSend]).
        connected = { state.canSend() },
    )

    /** Connection status shown on screen. Keeps showing the last failure while reconnecting. */
    private val shownConnection = ShownConnection(tunnel.connectionState, tunnel.lastError, scope)

    val vsim = VsimRepository(editionFact { it.vsims }, scope)

    private val known = SimKnowledge()

    /**
     * Results of the decisions that branch behavior ([AppState]). **Screens and the engine read decision results only from here.**
     */
    val state: AppState = AppState(
        holdings = vsim.holdings,
        vsimRules = edition.vsimRules,
        models = sendingSettings.model.models,
        chosenModel = sendingSettings.model.chosen,
        lockedModels = editionFact { it.lockedModels },
        selection = sendingSettings.selection.selection,
        intervalMillis = sendingSettings.interval.millis,
        shownConnection = shownConnection.state,
        connection = tunnel.connectionState,
        interfaceKey = tunnel.interfaceKey,
        access = known.access,
        scope = scope,
    )

    /** Starts and stops sending. The sensors to subscribe follow the decision ([AppState.sensorNeeds]). */
    val reporter = Reporter(appContext, loop, sensors, state.sensorNeeds, editionFact { it.background }, scope)

    val sim = SimRepository(
        client = metadataClient,
        known = known,
        scope = scope,
        gate = state.simGate,
        activeProfileId = vsim::activeId,
    )

    /** Writes to the SIM. */
    val simEditor = SimEditor(metadataClient, sim, scope)

    /** Calls operations one at a time from the "Metadata service" screen in settings. */
    val metadataConsole = MetadataConsole(metadataClient, known, scope, canSend = sim::canCall)

    val harvest = HarvestRepository(metadataClient, known, scope, canLoad = state::canLoad)

    /** Steps to connect the current vSIM. Runs all of the above in a fixed order. */
    val session = VsimSession(
        vsim = vsim,
        active = state.active,
        tunnel = tunnel,
        shown = shownConnection,
        sim = sim,
        harvest = harvest,
        stopSending = reporter::stop,
        canAdd = state::canAdd,
        isEstablished = state::isTunnelEstablished,
        scope = scope,
    )

    init {
        session.start()
    }

    /** One of the edition's facts ([EditionState]). **Facts come in only through one value from the edition.** */
    private fun <T> editionFact(pick: (EditionState) -> T): StateFlow<T> =
        edition.state.map(pick).stateIn(scope, SharingStarted.Eagerly, pick(edition.state.value))

    /** The Intent to get consent when VPN permission is needed. Null if already permitted. */
    fun vpnConsentIntent(): Intent? = VpnService.prepare(appContext)

    companion object {
        @Volatile
        private var instance: Diptera? = null

        /** Call once from `Application.onCreate`. Later calls return the first instance. */
        fun init(context: Context, edition: Edition): Diptera =
            instance ?: synchronized(this) {
                instance ?: Diptera(context, edition).also { instance = it }
            }

        fun get(): Diptera = checkNotNull(instance) { "Diptera.init has not been called" }
    }
}

/** Logs uncaught exceptions (used by the [Diptera] lifecycle and the edition's lifecycle). */
val LogUncaught = CoroutineExceptionHandler { _, e -> Log.e("Diptera", "Uncaught exception", e) }
