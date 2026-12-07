package com.olibrauma.dipteracore.engine.sim

/** The state of running one operation on the settings screen. */
sealed class MetadataCallState {
    data object Running : MetadataCallState()

    /** [body] is the body as received. Not reformatted. */
    data class Success(val body: String) : MetadataCallState()

    /** [message] is the refusal body or the exception's message. Also left as is. */
    data class Failure(val message: String) : MetadataCallState()

    /**
     * Not sent because there is no vSIM or it is unreachable ([Link.DOWN]). Shown before sending, rather than
     * waiting 10 seconds and showing "Can't connect".
     */
    data object NotSent : MetadataCallState()
}
