package com.olibrauma.dipteracore.ui.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.olibrauma.dipteracore.ui.R

/**
 * Turns errors Soracom returns into the reader's words. Known ones are rephrased; for unknown ones, only the body's
 * message is extracted. The metadata service list screen shows raw responses, so it does not go through this.
 */
object SoracomErrors {
    private val byCode = mapOf(
        // A nonexistent group ID was passed to set_group.
        "SEM0095" to R.string.soracom_error_group_not_found,
        // Internal error. Sending an empty group ID returns this, so it also mentions invalid input.
        "SEM0002" to R.string.soracom_error_internal,
    )

    private val codePattern = Regex("\"code\"\\s*:\\s*\"([A-Za-z0-9]+)\"")
    private val messagePattern = Regex("\"message\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")

    /** The rephrased text if it is a known kind of refusal; null if unknown. */
    @StringRes
    fun known(raw: String): Int? {
        codePattern.find(raw)?.groupValues?.get(1)?.let { code ->
            byCode[code]?.let { return it }
        }

        // vSIMs do not support deactivate, suspend or delete session.
        if (raw.contains("not supported on a virtual subscriber")) return R.string.soracom_error_not_for_virtual

        if (raw.contains("Termination protection is enabled")) return R.string.soracom_error_protected

        // In a group with the metadata service disabled, every path is refused with 403 like this.
        // The body names nothing, so without rephrasing, what to fix is unclear.
        if (raw.contains("not allowed to access Metadata Server")) return R.string.soracom_error_metadata_disabled

        // Not in a group, every path returns 400 "Group Configuration for {imsi} not found".
        if (raw.contains("Group Configuration for") && raw.contains("not found")) return R.string.soracom_error_no_group

        // 405 when read only. Points to where it is set.
        if (raw.contains("not allowed to execute")) return R.string.soracom_error_read_only

        return null
    }

    @Composable
    fun humanize(raw: String): String {
        known(raw)?.let { return stringResource(it) }

        // For unknown errors, only the JSON's message part. If not JSON, as is.
        messagePattern.find(raw)?.groupValues?.get(1)?.let { return it.replace("\\\"", "\"") }
        return raw
    }
}
