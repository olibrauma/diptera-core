package com.olibrauma.dipteracore.ui.settings

import com.olibrauma.dipteracore.engine.metadata.pathSegment
import com.olibrauma.dipteracore.engine.decision.Reachability
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.engine.sim.MetadataCallState
import com.olibrauma.dipteracore.engine.metadata.ApiDoc
import com.olibrauma.dipteracore.engine.metadata.ApiDocs
import com.olibrauma.dipteracore.engine.metadata.ApiSchemas
import com.olibrauma.dipteracore.engine.metadata.BodyInput
import com.olibrauma.dipteracore.engine.metadata.BodyShape
import com.olibrauma.dipteracore.engine.metadata.FieldKind
import com.olibrauma.dipteracore.engine.metadata.SchemaField
import com.olibrauma.dipteracore.engine.metadata.missing
import com.olibrauma.dipteracore.engine.metadata.toJson
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.IconAvatar
import com.olibrauma.dipteracore.ui.common.CodeBlock
import com.olibrauma.dipteracore.ui.common.rememberCodeCopy
import com.olibrauma.dipteracore.ui.common.ConfirmDialog
import com.olibrauma.dipteracore.ui.common.NoticeOnce
import com.olibrauma.dipteracore.ui.common.rememberNotice
import com.olibrauma.dipteracore.ui.common.FormCheck
import com.olibrauma.dipteracore.ui.common.FieldError
import com.olibrauma.dipteracore.ui.common.focusOn
import com.olibrauma.dipteracore.ui.common.missingText
import com.olibrauma.dipteracore.ui.common.rememberFormCheck
import com.olibrauma.dipteracore.ui.common.RemoveButton
import com.olibrauma.dipteracore.ui.common.Hint
import com.olibrauma.dipteracore.ui.common.MonoSmall
import com.olibrauma.dipteracore.ui.common.SettingsSheet
import com.olibrauma.dipteracore.ui.viewmodel.SimViewModel
import org.json.JSONArray
import org.json.JSONObject
import androidx.compose.foundation.layout.Box
import com.olibrauma.dipteracore.ui.common.Spinner

/**
 * The list of what can be seen from the metadata service.
 *
 * This screen checks "can this operation be called from the device", so it has no hierarchy; headings and rows are
 * stacked vertically to see it all at once.
 */
@Composable
fun MetadataServiceScreen(viewModel: SimViewModel = viewModel(factory = SimViewModel.Factory), onBack: () -> Unit) {
    // The open operation's id is saved with rememberSaveable (stays open across configuration changes).
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = selectedId?.let { id -> SettingsCatalog.roots.firstNotNullOfOrNull { node -> node.operations.firstOrNull { it.id == id } } }
    val results by viewModel.metadataResults.collectAsStateWithLifecycle()
    val reach by viewModel.reach.collectAsStateWithLifecycle()
    // Descriptions and body fields are the bundled ones in the screen's language: Japanese if Japanese, English otherwise.
    val context = LocalContext.current
    val languageTag = stringResource(R.string.locale_tag)
    val docs = remember(languageTag) { ApiDocs.load(context, ApiDocs.Language.of(languageTag)) }
    val schemas = remember(languageTag) {
        ApiSchemas.load(context, ApiSchemas.Language.of(languageTag))
    }

    SettingsPage(title = stringResource(R.string.term_metadata_service), onBack = onBack) {
        // 25 items are stacked, so they do not slide in. Later sections would come out too late.
        SettingsCatalog.roots.forEachIndexed { index, node ->
            stage(index, key = node.id, entrance = false) {
                section(stringResource(node.title)) {
                    node.operations.forEach { op ->
                        row { shapes -> OperationRow(shapes, op, results[op.id], onClick = { selectedId = op.id }) }
                    }
                }
            }
        }
    }

    selected?.let { op ->
        OperationSheet(
            op = op,
            doc = op.docKey?.let { docs[it] },
            shape = op.docKey?.let { schemas[it] },
            state = results[op.id],
            blocked = runBlocked(reach),
            onRun = { path, body ->
                // Only POST and PUT carry a body. If empty, an empty JSON is sent.
                val sent = body?.takeIf { it.isNotBlank() && op.takesBody }
                viewModel.runMetadataOperation(op.id, op.method, path, sent)
            },
            onDismiss = { selectedId = null },
        )
    }
}

/**
 * The row for one operation. A per-operation icon at the start, the API's official name as the heading, and below it
 * the method and path when called from the device.
 *
 * Names are not paraphrased into Japanese. Paraphrases vary by person, but the spelling is unique, so it is easier to
 * search. What the operation does is shown in the sheet it opens.
 */
@Composable
private fun OperationRow(
    shapes: ListItemShapes,
    op: SimOperation,
    state: MetadataCallState?,
    onClick: () -> Unit,
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        colors = rowColors(),
        leadingContent = { OperationAvatar(op = op, running = state is MetadataCallState.Running) },
        supportingContent = {
            // The path is long, so only this row scrolls horizontally. For operations the metadata service has no
            // endpoint for, the API's path is used instead.
            // **The chip and path align on the baseline.** ListItem treats it as multiline if the first and last
            // baselines of the second line differ, and takes a three-line height. Centering two things of different
            // text sizes misaligns the baselines and leaves space below a single line.
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                MethodChip(op.method, Modifier.alignByBaseline())
                Text(op.metadataPath ?: op.apiPath, style = MonoSmall, maxLines = 1, modifier = Modifier.alignByBaseline())
            }
        },
    ) {
        Text(op.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * An operation's description. Both the entry point for running it and the exit for its result.
 *
 * Responses run to dozens of lines, so this is a bottom sheet, not a dialog. Operations that cannot be called from the
 * device open too: why it cannot be called is something one wants to know when curious about that one.
 */
@Composable
private fun OperationSheet(
    op: SimOperation,
    doc: ApiDoc?,
    shape: BodyShape?,
    state: MetadataCallState?,
    /** Why it cannot be sent in the current vSIM state ([runBlocked]). Null if it can. */
    blocked: String?,
    onRun: (path: String, body: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val running = state is MetadataCallState.Running
    // Pressed when it cannot be sent, the reason is shown in a snackbar (a precondition is missing, so it does not run; shown above the sheet).
    val showBlockedNotice = blocked?.let { rememberNotice(it) }
    // It could be sent when pressed, but the connection dropped before sending. Shown as a one-time failure.
    NoticeOnce(happened = state is MetadataCallState.NotSent, text = stringResource(R.string.op_blocked_offline))
    // Input is per-operation state (keyed by op.id). Not carried over when another operation opens. Saved across configuration changes.
    var pathValues by rememberSaveable(op.id) { mutableStateOf(mapOf<String, String>()) }
    var input by rememberSaveable(op.id, stateSaver = BodyInputSaver) { mutableStateOf(shape?.initial() ?: BodyInput()) }
    var confirming by rememberSaveable(op.id) { mutableStateOf(false) }
    val check = rememberFormCheck(op.id)

    // The body is JSON in the schema's shape. Null for operations without a schema.
    val body = shape?.toJson(input)
    // Values are made URL-safe before insertion (tag names can contain anything).
    val resolvedPath = op.pathParams.fold(op.metadataPath.orEmpty()) { path, name ->
        path.replace("{$name}", pathSegment(pathValues[name].orEmpty()))
    }
    // Required fields not filled, top to bottom in screen order.
    val missing = op.pathParams.filter { pathValues[it].isNullOrBlank() }.map { "path:$it" } +
        shape?.missingKeys(input).orEmpty()

    // The response fits the sheet's remaining height and scrolls inside its frame. [Run] / [Close] are fixed at the
    // bottom so they are not hidden even with a long response.
    SettingsSheet(
        title = op.displayName,
        onDismiss = onDismiss,
        flexible = {
            when {
                // It usually returns quickly, so the spinner shows only when the wait is long.
                state is MetadataCallState.Running -> Box(
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Spinner()
                }
                state is MetadataCallState.Success -> ResponseBlock(prettyJson(state.body), isError = false)
                state is MetadataCallState.Failure -> ResponseBlock(state.message, isError = true)
                else -> Unit
            }
        },
        footer = { close ->
            if (op.runnableFromDevice) {
                Spacer(Modifier.height(12.dp))
                // Once done, it becomes a close button. Pressing again would only show the same thing.
                val done = state is MetadataCallState.Success
                val action: () -> Unit = when {
                    done -> ({ close { onDismiss() } })
                    // Refuse before confirming. Confirming and then failing to send would waste the pause.
                    showBlockedNotice != null -> showBlockedNotice
                    // Mark missing fields red and move to the first. No gray button silently making the user wait.
                    missing.isNotEmpty() -> ({ check.pass(missing) })
                    // A pause only for operations that may need the console to undo ([SimRisks]).
                    op.needsConfirmation -> ({ confirming = true })
                    else -> ({ onRun(resolvedPath, body) })
                }
                // The main action alone in the sheet's flow, so full-width and filled (the table in Metrics).
                Button(
                    onClick = action,
                    enabled = !running,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(if (done) R.string.action_close else R.string.op_run))
                }
            }
        },
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // The description is the API reference's. Not written here.
            val text = doc?.description?.takeIf { it.isNotBlank() }
                ?: doc?.summary?.takeIf { it.isNotBlank() }
            text?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium)
            }

            if (!op.runnableFromDevice) {
                Hint(stringResource(R.string.op_no_endpoint))
            } else {
                // What is sent is shown before sending, so it can be fixed. The template has only the items the API
                // reference marks as required, and values are not decided here.
                op.pathParams.forEach { name ->
                    val key = "path:$name"
                    val error = check.error(key, missing)
                    OutlinedTextField(
                        value = pathValues[name].orEmpty(),
                        onValueChange = { pathValues = pathValues + (name to it) },
                        label = { Text(stringResource(R.string.op_field_required, name)) },
                        supportingText = missingText(error),
                        isError = error,
                        singleLine = true,
                        enabled = !running,
                        modifier = Modifier.fillMaxWidth().focusOn(check, key),
                    )
                }
                if (shape != null) {
                    BodyForm(
                        shape = shape,
                        input = input,
                        enabled = !running,
                        check = check,
                        missing = missing,
                        onChange = { input = it },
                    )
                }
            }
        }
    }

    if (confirming) {
        RunConfirmDialog(
            op = op,
            onConfirm = {
                confirming = false
                onRun(resolvedPath, body)
            },
            onDismiss = { confirming = false },
        )
    }
}

/**
 * The confirmation before running. The title is the severity and the body one sentence on what may happen
 * ([SimOperation.risk]). What is sent (method, path, body) is in the sheet behind the confirmation, so it is not repeated.
 */
@Composable
private fun RunConfirmDialog(op: SimOperation, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val risk = op.risk ?: return
    ConfirmDialog(
        risk = risk,
        confirmLabel = stringResource(R.string.op_run),
        edit = null,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

/** The response frame. Fits the sheet's remaining height and scrolls inside if long ([SettingsSheet]'s flexible). */
@Composable
private fun ResponseBlock(text: String, isError: Boolean) {
    CodeBlock(
        text.ifBlank { stringResource(R.string.metadata_empty_response) },
        modifier = Modifier.padding(top = 20.dp),
        isError = isError,
        scrollWithin = true,
        // When empty there is nothing to copy. Responses contain the IMSI and so on, so treat them as identifying a person or SIM.
        copy = if (text.isNotBlank()) {
            rememberCodeCopy(stringResource(R.string.metadata_response), text, sensitive = true)
        } else {
            null
        },
    )
}

/** Indentation for reading. No reordering. If it cannot be read as JSON, as received. */
private fun prettyJson(body: String): String = runCatching {
    JSONObject(body).toString(JSON_INDENT)
}.recoverCatching {
    JSONArray(body).toString(JSON_INDENT)
}.getOrDefault(body)

private const val JSON_INDENT = 2

/**
 * The leading avatar of a row. The icon differs per operation and the background is achromatic (only the method chip
 * has color). A progress indicator while running. No accessibility label (it would say the same as the name beside it).
 */
@Composable
private fun OperationAvatar(op: SimOperation, running: Boolean) =
    IconAvatar(op.icon, neutral = true, busy = running)

/** The method chip. The only thing with color in the row. */
@Composable
private fun MethodChip(method: String, modifier: Modifier = Modifier) {
    val (bg, fg) = methodColors(method)
    Surface(shape = MaterialTheme.shapes.small, color = bg, modifier = modifier) {
        Text(
            method,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = fg,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
        )
    }
}

/** The method chip's background and text colors. The hues are used up by the four methods, so unknown ones are achromatic. */
@Composable
private fun methodColors(method: String): Pair<Color, Color> = with(MaterialTheme.colorScheme) {
    when (method) {
        "GET" -> secondaryContainer to onSecondaryContainer
        "POST" -> primaryContainer to onPrimaryContainer
        "PUT" -> tertiaryContainer to onTertiaryContainer
        "DELETE" -> errorContainer to onErrorContainer
        else -> surfaceContainerHighest to onSurfaceVariant
    }
}


/**
 * The initial state with default values. Only fields whose schema has a `default` are filled. Shapes that take rows get
 * one empty row (so the screen is not one where nothing can be written without pressing "Add").
 */
/** Converts the request body input to types rememberSaveable can save (LinkedHashMap and ArrayList). */
@Suppress("UNCHECKED_CAST")
private val BodyInputSaver = listSaver<BodyInput, Any>(
    save = {
        listOf(
            LinkedHashMap(it.fields),
            ArrayList(it.rows.map(::LinkedHashMap)),
            LinkedHashSet(it.choices),
            LinkedHashMap(it.pairs.mapValues { (_, pairs) -> ArrayList(pairs) }),
        )
    },
    restore = {
        BodyInput(
            fields = it[0] as Map<String, String>,
            rows = it[1] as List<Map<String, String>>,
            choices = it[2] as Set<String>,
            pairs = it[3] as Map<String, List<Pair<String, String>>>,
        )
    },
)

private fun BodyShape.initial(): BodyInput = when (this) {
    is BodyShape.Fields -> BodyInput(
        fields = fields.mapNotNull { field -> field.default?.let { field.name to it } }.toMap(),
    )
    is BodyShape.Rows -> BodyInput(rows = listOf(emptyMap()))
    is BodyShape.Choices -> BodyInput()
}

/**
 * The body fields. The schema's shape becomes the screen's shape: a single object stacks fields vertically, a list of
 * objects adds and removes rows, and a list of fixed values selects chips.
 */
@Composable
private fun BodyForm(
    shape: BodyShape,
    input: BodyInput,
    enabled: Boolean,
    check: FormCheck,
    /** Required fields not filled ([missingKeys]). */
    missing: List<String>,
    onChange: (BodyInput) -> Unit,
) {
    when (shape) {
        is BodyShape.Fields -> shape.fields.forEach { field ->
            val key = "field:${field.name}"
            SchemaInput(
                field = field,
                value = input.fields[field.name].orEmpty(),
                pairs = input.pairs[field.name].orEmpty(),
                enabled = enabled,
                error = check.error(key, missing),
                modifier = Modifier.focusOn(check, key),
                onValue = { onChange(input.copy(fields = input.fields + (field.name to it))) },
                onPairs = { onChange(input.copy(pairs = input.pairs + (field.name to it))) },
            )
        }

        is BodyShape.Rows -> {
            input.rows.forEachIndexed { index, row ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        shape.fields.forEach { field ->
                            val key = "row:$index:${field.name}"
                            SchemaInput(
                                field = field,
                                value = row[field.name].orEmpty(),
                                pairs = emptyList(),
                                enabled = enabled,
                                error = check.error(key, missing),
                                modifier = Modifier.focusOn(check, key),
                                onValue = {
                                    val rows = input.rows.toMutableList()
                                    rows[index] = row + (field.name to it)
                                    onChange(input.copy(rows = rows))
                                },
                                onPairs = {},
                            )
                        }
                    }
                    RemoveRowButton(enabled) { onChange(input.copy(rows = input.rows - row)) }
                }
            }
            AddRowButton(enabled) { onChange(input.copy(rows = input.rows + mapOf())) }
        }

        is BodyShape.Choices -> {
            shape.description?.lineSequence()?.firstOrNull()?.trim()?.let { Hint(it) }
            // There are many options (16 bundles), so they are laid out wrapping.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                shape.options.forEach { option ->
                    val on = option in input.choices
                    FilterChip(
                        selected = on,
                        onClick = {
                            val next = if (on) input.choices - option else input.choices + option
                            onChange(input.copy(choices = next))
                        },
                        label = { Text(option) },
                        enabled = enabled,
                    )
                }
            }
        }
    }
}

/** One field. How it is entered is decided by [FieldKind], that is, the schema's type and enum. */
@Composable
private fun SchemaInput(
    field: SchemaField,
    value: String,
    pairs: List<Pair<String, String>>,
    enabled: Boolean,
    /** Required, but run was pressed while empty. */
    error: Boolean,
    modifier: Modifier,
    onValue: (String) -> Unit,
    onPairs: (List<Pair<String, String>>) -> Unit,
) {
    when (field.kind) {
        FieldKind.CHOICE -> ChoiceField(field, value, enabled, error, modifier, onValue)
        FieldKind.PAIRS -> PairsField(field, pairs, enabled, error, modifier, onPairs)
        else -> SchemaTextField(field, value, enabled, error, modifier, onValue)
    }
}

/**
 * A text or number field. For numbers it shows the number keyboard and turns red outside the schema's bounds. It does
 * not refuse; what comes back when sending out-of-range values is also something to see on this screen.
 */
@Composable
private fun SchemaTextField(
    field: SchemaField,
    value: String,
    enabled: Boolean,
    error: Boolean,
    modifier: Modifier,
    onValue: (String) -> Unit,
) {
    val number = field.kind == FieldKind.NUMBER
    val parsed = value.trim().toLongOrNull()
    val outOfRange = number && value.isNotBlank() && (
        parsed == null ||
            field.maximum?.let { parsed > it } == true ||
            field.minimum?.let { parsed < it } == true
        )

    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        label = { Text(field.label()) },
        supportingText = missingText(error) ?: field.hint?.let { { Text(it) } },
        isError = outOfRange || error,
        singleLine = true,
        enabled = enabled,
        keyboardOptions = if (number) {
            KeyboardOptions(keyboardType = KeyboardType.Number)
        } else {
            KeyboardOptions.Default
        },
        modifier = modifier.fillMaxWidth(),
    )
}

/** An enum field. Only selection, so it cannot be misspelled. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceField(
    field: SchemaField,
    value: String,
    enabled: Boolean,
    error: Boolean,
    modifier: Modifier,
    onValue: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { if (enabled) open = it }) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(field.label()) },
            supportingText = missingText(error) ?: field.hint?.let { { Text(it) } },
            isError = error,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            enabled = enabled,
            modifier = modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            // Non-required fields can be reset to empty. Empty fields are not sent, so the server's default applies.
            if (!field.required) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.op_choice_unset)) },
                    onClick = { onValue(""); open = false },
                )
            }
            field.options.forEach { option ->
                DropdownMenuItem(text = { Text(option) }, onClick = { onValue(option); open = false })
            }
        }
    }
}

/** A field with free keys and values (`additionalProperties`). Rows are added and filled in. */
@Composable
private fun PairsField(
    field: SchemaField,
    pairs: List<Pair<String, String>>,
    enabled: Boolean,
    error: Boolean,
    modifier: Modifier,
    onPairs: (List<Pair<String, String>>) -> Unit,
) {
    field.hint?.let { Hint(it) }
    pairs.forEachIndexed { index, pair ->
        fun set(next: Pair<String, String>) =
            onPairs(pairs.toMutableList().also { it[index] = next })
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = pair.first,
                onValueChange = { set(it to pair.second) },
                label = { Text(field.label()) },
                isError = error,
                singleLine = true,
                enabled = enabled,
                modifier = (if (index == 0) modifier else Modifier).weight(1f),
            )
            OutlinedTextField(
                value = pair.second,
                onValueChange = { set(pair.first to it) },
                singleLine = true,
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )
            RemoveRowButton(enabled) { onPairs(pairs - pair) }
        }
    }
    // With no rows, there are no fields to fill. Shown above the entry point for adding.
    if (error && pairs.isEmpty()) FieldError()
    AddRowButton(enabled) { onPairs(pairs + ("" to "")) }
}

/** Each field version in [missing]. Row fields are split down to the row number (only that row's field turns red). */
private fun BodyShape.missingKeys(input: BodyInput): List<String> = when (this) {
    is BodyShape.Choices -> emptyList()
    is BodyShape.Rows -> input.rows.flatMapIndexed { index, row ->
        fields.filter { it.required && row[it.name].isNullOrBlank() }.map { "row:$index:${it.name}" }
    }
    is BodyShape.Fields -> missing(input).map { "field:$it" }
}

@Composable
private fun RemoveRowButton(enabled: Boolean, onClick: () -> Unit) = RemoveButton(
    onClick = onClick,
    contentDescription = stringResource(R.string.op_row_remove),
    enabled = enabled,
)

@Composable
private fun AddRowButton(enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled) { Text(stringResource(R.string.op_row_add)) }
}

/** The label. The schema's name as is. Only required ones get a *. */
@Composable
private fun SchemaField.label(): String =
    if (required) stringResource(R.string.op_field_required, name) else name

/**
 * Why it cannot be sent in the current vSIM state, or null if it can. **The only gate for the run button.**
 *
 * It stops only when the vSIM is not connected (sending would not reach the server). When connected, it sends even if
 * the metadata service is disabled or read only, and shows the server's response as is. This screen checks how the
 * endpoint behaves, and how it refuses is one of the things to check.
 */
@Composable
private fun runBlocked(reach: Reachability): String? = when (reach) {
    Reachability.NO_VSIM -> stringResource(R.string.op_blocked_no_vsim)
    Reachability.OPEN, Reachability.NOT_SERVED -> null
    else -> stringResource(R.string.op_blocked_offline)
}
