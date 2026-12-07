package com.olibrauma.dipteracore.engine.metadata

import com.olibrauma.dipteracore.engine.problem.Problem

/**
 * Marks metadata operations that cannot be undone, or cannot be undone from the device.
 *
 * Callers do not compile without an explicit `@OptIn(DestructiveMetadataOperation::class)`. A compile-time
 * stop against accidentally terminating a SIM or leaving a group.
 */
@RequiresOptIn(
    level = RequiresOptIn.Level.ERROR,
    message = "This operation cannot be undone, such as terminating the SIM or leaving the group. Check the impact before calling it.",
)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.FUNCTION)
annotation class DestructiveMetadataOperation

sealed class MetadataResult {
    /** 2xx. [body] is the body the metadata service returned (may be empty). */
    data class Success(val body: String) : MetadataResult()

    /**
     * Non-2xx or a network failure. [message] includes the reason the server returned. When no response came,
     * [httpStatusCode] is null and [message] is the exception's message.
     */
    data class Failure(val message: String, val httpStatusCode: Int? = null) : MetadataResult() {
        /** The form shown on screen. Distinguishes no response from a refusal. */
        fun toProblem(): Problem = if (httpStatusCode == null) Problem.Unreachable else Problem.Soracom(message, httpStatusCode)
    }
}

data class Tag(val name: String, val value: String)

/** The action on expiry. */
enum class ExpiryAction(val value: String) {
    /** Do nothing. */
    DO_NOTHING("doNothing"),

    /** Delete the session. */
    DELETE_SESSION("deleteSession"),

    /** Standby. */
    DEACTIVATE("deactivate"),

    /** Suspend. */
    SUSPEND("suspend"),

    /** Terminate. Cannot be undone. Termination protection must be removed first. */
    TERMINATE("terminate"),
}
