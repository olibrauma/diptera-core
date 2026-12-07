package com.olibrauma.dipteracore.ui.settings

import androidx.annotation.DrawableRes
import com.olibrauma.dipteracore.ui.common.ActionRisk

/**
 * One operation callable from the metadata service.
 *
 * [metadataPath] is the path callable from the device itself. [apiPath] is the same operation on the Soracom API; the
 * metadata service exposes `/subscribers/{imsi}` as `/subscriber`.
 */
data class SimOperation(
    val id: String,
    val operationId: String,
    val method: String,
    val apiPath: String,
    /** The icon shown in the avatar. 25 are stacked vertically, so each operation gets a different one. */
    @param:DrawableRes val icon: Int,
    val metadataPath: String? = null,
    /**
     * The name descriptions are looked up by. Operations with no counterpart under `/subscriber` borrow from another
     * operation. If there is nothing to borrow from, null, and no description is shown.
     */
    val docId: String? = operationId,
    /**
     * What to confirm before running. **Only for operations that may need the console to undo.** Things easily undone
     * on this device run right away without confirming (trusting the user). The title is the severity ([Severity]),
     * the body one sentence on what may happen.
     */
    val risk: ActionRisk? = null,
) {

    /** Everything with a metadata service endpoint can be run from the device. */
    val runnableFromDevice: Boolean get() = metadataPath != null

    /** Whether to confirm before running ([risk]). */
    val needsConfirmation: Boolean get() = risk != null

    /** The names of the holes left in the path. It cannot run until they are filled. */
    val pathParams: List<String>
        get() = PathParam.findAll(metadataPath.orEmpty()).map { it.groupValues[1] }.toList()

    /** Whether the method sends a body. The metadata service requires a body for POST/PUT. */
    val takesBody: Boolean get() = method == "POST" || method == "PUT"

    /** The name shown in the item. The API's official name, or [id] for ones without a counterpart operation. */
    val displayName: String get() = if (operationId.startsWith("(")) id else operationId

    /** The key of the [com.olibrauma.dipteracore.engine.metadata.ApiDoc] holding the description. */
    val docKey: String? get() = docId?.takeIf { !it.startsWith("(") }
}

/** A hole like `/v1/subscriber/tags/{tag_name}`. */
private val PathParam = Regex("""\{(\w+)\}""")

/** A Subscriber API operation whose name is the operationId as is. [path] is under `/subscribers/{imsi}`. */
internal fun op(
    name: String,
    method: String,
    path: String,
    @DrawableRes icon: Int,
    risk: ActionRisk? = null,
): SimOperation {
    val tail = if (path.isEmpty()) "" else "/$path"
    return SimOperation(
        id = name,
        operationId = name,
        method = method,
        apiPath = "/subscribers/{imsi}$tail",
        icon = icon,
        metadataPath = "/v1/subscriber$tail",
        risk = risk,
    )
}
