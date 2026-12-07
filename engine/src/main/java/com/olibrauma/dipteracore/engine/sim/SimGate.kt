package com.olibrauma.dipteracore.engine.sim

import com.olibrauma.dipteracore.engine.problem.EditState

/**
 * The results of the decisions on whether to send requests to this SIM. **[SimRepository] makes no decisions.**
 * The decisions live in `engine.decision`, and `engine.state` passes only the results here (recomputing them in
 * each place would judge the same state differently in different places).
 */
interface SimGate {
    /** Whether there is a vSIM that can connect. */
    fun hasVsim(): Boolean

    /** The state to use instead of sending a read, or null if it may be sent. */
    fun heldBack(): EditState?

    /** Whether a call the user tapped may be sent. */
    fun canCall(): Boolean

    /** Whether the connection check may be sent. */
    fun canProbe(): Boolean
}
