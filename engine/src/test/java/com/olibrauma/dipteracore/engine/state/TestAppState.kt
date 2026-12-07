package com.olibrauma.dipteracore.engine.state

import com.olibrauma.dipteracore.engine.payload.SensorSelection
import com.olibrauma.dipteracore.engine.decision.VsimRules
import com.olibrauma.dipteracore.engine.payload.TestDevices
import com.olibrauma.dipteracore.engine.sim.MetadataAccess
import com.olibrauma.dipteracore.engine.tunnel.ArcConnectionState
import com.olibrauma.dipteracore.engine.vsim.ArcProfile
import com.olibrauma.dipteracore.engine.vsim.VsimHoldings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * An [AppState] for tests, and its inputs. **Decisions go through the real ones** (tests do not rewrite decisions).
 * Starts with one vSIM with id `p1`, which [removeVsim] can remove.
 */
class TestAppState(
    connection: StateFlow<ArcConnectionState>,
    access: StateFlow<MetadataAccess>,
    scope: CoroutineScope,
    /** Which config the connection state is about. Defaults to the selected vSIM (`p1`). */
    interfaceKey: StateFlow<String?> = MutableStateFlow("p1"),
) {
    private val one = ArcProfile(id = "p1", configText = "", simName = null, simId = null, imsi = null, operatorId = null, addedAtMillis = 0)
    private val holdings = MutableStateFlow(VsimHoldings(null, listOf(one), emptyList(), "p1"))

    val state = AppState(
        holdings = holdings,
        vsimRules = VsimRules.Capacity,
        models = listOf(TestDevices.THIS_DEVICE),
        chosenModel = MutableStateFlow(TestDevices.THIS_DEVICE),
        lockedModels = MutableStateFlow(emptySet()),
        selection = MutableStateFlow(SensorSelection.All),
        intervalMillis = MutableStateFlow(10_000L),
        shownConnection = connection,
        connection = connection,
        interfaceKey = interfaceKey,
        access = access,
        scope = scope,
    )

    /** Removes the vSIM (only rewrites the input; [state] decides the same way as production). */
    fun removeVsim() {
        holdings.value = VsimHoldings(null, emptyList(), emptyList(), null)
    }
}
