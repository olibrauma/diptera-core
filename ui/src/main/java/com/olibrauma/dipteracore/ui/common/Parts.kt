package com.olibrauma.dipteracore.ui.common

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.ScrollState
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.RichTooltip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.ListItem
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.olibrauma.dipteracore.ui.R

/** Small monospace type. Used where text is shown verbatim (keys, responses, samples). **The only monospace styles are this and [MonoMedium].** */
internal val MonoSmall: TextStyle
    @Composable get() = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)

/** Monospace type at body size. When the row's subject is the verbatim text itself (AllowedIPs CIDRs). */
internal val MonoMedium: TextStyle
    @Composable get() = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)

/** Small type that accompanies body text. */
@Composable
internal fun Hint(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = modifier)
}

/**
 * A monospace frame. **The only frame for showing received content or verbatim text** (responses, samples, user
 * data, public keys, strings to paste inside callouts).
 *
 * @param scrollable Long lines do not wrap and scroll horizontally (indented JSON, for example).
 * @param on When placed on a colored surface (a callout), that background's on-color. Building it from the background
 *   color would float, so like M3's state layers it lays a faint on-color to sink it one level.
 * @param copy When the whole frame is pressed to copy. A copy icon is added at the end.
 * @param height Sets the frame's height. The content scrolls vertically within it (the copy icon does not move). When
 *   the content changes the frame size stays and reading returns to the top. Null means the content's height.
 * @param scrollWithin When the position sets a maximum height (the sheet's remaining height, for example) and the
 *   content exceeds it, it scrolls vertically inside the frame. The frame shrinks to the content's height.
 */
@Composable
internal fun CodeBlock(
    text: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    scrollable: Boolean = false,
    on: Color? = null,
    copy: CodeCopy? = null,
    height: Dp? = null,
    scrollWithin: Boolean = false,
) {
    val color = when {
        on != null -> on.copy(alpha = CodeLayerAlpha)
        isError -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val contentColor = when {
        on != null -> on
        isError -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    // When scrolling vertically, the top and bottom padding go inside the scroll. Outside, the scrolled content would be
    // cut at the padding and not reach the frame's edge (same as the record JSON display).
    val scrollsDown = height != null || scrollWithin
    val inset = if (scrollsDown) Modifier.padding(vertical = CodeInset) else Modifier
    val body: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .then(if (height != null) Modifier.fillMaxHeight() else Modifier)
                .padding(horizontal = CodeInset)
                .then(if (scrollsDown) Modifier else Modifier.padding(vertical = CodeInset)),
        ) {
            // When the content changes, read from the top.
            val down = remember(text) { ScrollState(0) }
            Text(
                text,
                style = MonoSmall,
                softWrap = !scrollable,
                modifier = Modifier
                    .weight(1f)
                    .then(
                        when {
                            height != null -> Modifier.fillMaxHeight().verticalScroll(down).then(inset)
                            scrollWithin -> Modifier.verticalScroll(down).then(inset)
                            else -> Modifier
                        },
                    )
                    .then(if (scrollable) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
            )
            if (copy != null) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    painter = painterResource(if (copy.copied) R.drawable.ic_check else R.drawable.ic_content_copy),
                    contentDescription = if (copy.copied) copy.copiedLabel else copy.copyLabel,
                    // Placed at the top. With long content (responses, for example), the middle would be off screen.
                    modifier = Modifier.align(Alignment.Top).then(inset).size(SmallIconSize),
                )
            }
        }
    }
    val shape = MaterialTheme.shapes.medium
    val fixed = if (height != null) Modifier.height(height) else Modifier
    if (copy != null) {
        Surface(
            onClick = copy.onCopy,
            shape = shape,
            color = color,
            contentColor = contentColor,
            modifier = modifier.fillMaxWidth().then(fixed),
            content = body,
        )
    } else {
        Surface(shape = shape, color = color, contentColor = contentColor, modifier = modifier.fillMaxWidth().then(fixed), content = body)
    }
}

/** [CodeBlock]'s inner padding. */
private val CodeInset = 12.dp

/**
 * Copying a [CodeBlock]. **Every frame copy uses this** (pressing the frame copies, and the icon becomes ✓). The icon
 * also resets when the content changes.
 *
 * @param label What was copied (the clipboard label and the announcement after copying).
 * @param sensitive See [copyToClipboard].
 * @param copyLabel The copy icon's accessibility label. Defaults to "Copy".
 */
@Composable
internal fun rememberCodeCopy(
    label: String,
    text: String,
    sensitive: Boolean,
    copyLabel: String = stringResource(R.string.action_copy),
    copiedLabel: String = stringResource(R.string.copied_format, label),
): CodeCopy {
    val context = LocalContext.current
    val messages = LocalMessages.current
    var copied by remember(text) { mutableStateOf(false) }
    return CodeCopy(
        onCopy = {
            copyToClipboard(context, messages, label, text, sensitive)
            copied = true
        },
        copied = copied,
        copyLabel = copyLabel,
        copiedLabel = copiedLabel,
    )
}

/** The content for copying by pressing a [CodeBlock]. [copied] is whether copying finished (the icon becomes ✓). */
internal class CodeCopy(
    val onCopy: () -> Unit,
    val copied: Boolean,
    val copyLabel: String?,
    val copiedLabel: String?,
)

/** How dark a [CodeBlock] on a colored surface is. The same value M3's state layer uses for a pressed surface. */
private const val CodeLayerAlpha = 0.12f

/** The expand/collapse arrow. Points up when expanded. */
@Composable
internal fun ExpandChevron(expanded: Boolean, contentDescription: String? = null) {
    val turn by animateFloatAsState(targetValue = if (expanded) 180f else 0f, label = "chevron")
    Icon(
        painter = painterResource(R.drawable.ic_keyboard_arrow_down),
        contentDescription = contentDescription,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.rotate(turn),
    )
}

/**
 * One row of a single-choice list. **Material's selectable list item ([ListItem]'s selected version) itself.** The row
 * can be chosen by pressing anywhere, and ListItem decides the shape (rounded corners) and color of the pressed area.
 *
 * The row's surface extends outward by the horizontal inner padding ([RadioRowInset]). The radio button and text align
 * with the same edge as titles and buttons. The horizontal padding where it is placed (sheet, dialog) must be wider than this.
 *
 * @param padding Vertical inner padding. Made smaller to tighten it inside dialogs.
 * @param trailing Something added at the row's end (a badge on a locked option, for example).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RadioRow(
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    padding: Dp = 12.dp,
    trailing: (@Composable () -> Unit)? = null,
    /** A line added below the name. */
    supporting: String? = null,
    content: @Composable () -> Unit,
) {
    ListItem(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        // ListItem announces whether it is selected (adding a role would create a separate, unpressable node).
        modifier = Modifier.bleed(RadioRowInset),
        leadingContent = { RadioButton(selected = selected, onClick = null, enabled = enabled) },
        trailingContent = trailing,
        supportingContent = supporting?.let { { Text(it) } },
        // The background stays the color of where it is placed. A selected row does not change background either (the radio button shows selection).
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            selectedContainerColor = Color.Transparent,
        ),
        contentPadding = PaddingValues(horizontal = RadioRowInset, vertical = padding),
        content = content,
    )
}

/** [RadioRow]'s horizontal inner padding. The surface extends this much beyond the text's edge. */
private val RadioRowInset = 12.dp

/** Places it extending [amount] on each side. The content's edges stay aligned to the edges before extending; only the pressable surface widens. */
private fun Modifier.bleed(amount: Dp): Modifier = layout { measurable, constraints ->
    val extra = amount.roundToPx() * 2
    val placeable = measurable.measure(
        constraints.copy(minWidth = constraints.minWidth + extra, maxWidth = constraints.maxWidth + extra),
    )
    layout(placeable.width - extra, placeable.height) { placeable.place(-extra / 2, 0) }
}

/**
 * The ✕ that removes one item from a list (an input row, one AllowedIPs entry or tag, and so on). The same shape and
 * color as the "close icon" of Material's input chips. **For deletion that is easy to undo.** The trash can
 * ([DeleteButton]) is only for things that take effort to restore once deleted, like vSIMs (rescanning the QR code).
 */
@Composable
internal fun RemoveButton(onClick: () -> Unit, contentDescription: String, enabled: Boolean = true) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            painter = painterResource(R.drawable.ic_close),
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(InlineIconSize),
        )
    }
}

/** The trash can at a row's end. For things that take effort to restore once deleted (vSIMs). If easy to undo, [RemoveButton]. */
@Composable
internal fun DeleteButton(
    onClick: () -> Unit,
    contentDescription: String,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.error,
) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            painter = painterResource(R.drawable.ic_delete),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(InlineIconSize),
        )
    }
}

/**
 * The (i) that shows a note when pressed. **How it shows is decided by the content.** Short text in a tooltip; long
 * content like a JSON sample opens in a sheet. Only the entry point's look is unified here.
 *
 * @param open While the note is shown. Shown by fill and color (fill is used for state changes, Material Symbols).
 */
@Composable
internal fun InfoButton(
    contentDescription: String,
    open: Boolean,
    onClick: () -> Unit,
) {
    // It holds open/closed state, so it is Material's toggle icon button (whether it is open is also announced).
    IconToggleButton(checked = open, onCheckedChange = { onClick() }) {
        // Fill and color switch with a fade. Both shape and color change, so the two are layered and swapped.
        Crossfade(
            targetState = open,
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "info",
        ) { shown ->
            Icon(
                painter = painterResource(if (shown) R.drawable.ic_info_fill else R.drawable.ic_info_outline),
                contentDescription = contentDescription,
                tint = if (shown) MaterialTheme.colorScheme.primary else LocalContentColor.current,
            )
        }
    }
}

/**
 * Pressing (i) shows a note ([body]) in a tooltip. **The only tooltip note.** The tooltip anchors to all of [content]
 * (the row, bar, or full screen width); anchoring to an (i) at the edge would overflow and be cut off. Shown below
 * (above would run into the status bar for the top bar of the screen).
 *
 * @param content Draws the row or bar. Places the given (i) in its slot.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InfoTooltip(
    contentDescription: String,
    body: String,
    modifier: Modifier = Modifier,
    content: @Composable (infoButton: @Composable () -> Unit) -> Unit,
) {
    val state = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { RichTooltip { Text(body) } },
        state = state,
        // Pressing the row or bar is its action (toggle and so on). The (i) shows the tooltip.
        enableUserInput = false,
        // A tap while open only closes it. It reaches neither the row below nor the (i).
        focusable = true,
        modifier = modifier,
    ) {
        content {
            InfoButton(
                contentDescription = contentDescription,
                open = state.isVisible,
                onClick = { scope.launch { state.show() } },
            )
        }
    }
}

/**
 * A row of an icon column and values. The icon column has a fixed width, so the values' left edges align on every row.
 * Multiple values are spaced apart rather than joined with commas. [label] is the icon's accessibility label.
 */
@Composable
internal fun IconValueRow(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    values: List<String>,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(IconColumnWidth)) {
            Icon(
                painter = painterResource(icon),
                contentDescription = stringResource(label),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(SmallIconSize),
            )
        }
        // Even long values are not broken mid-number; the whole value moves to the next line.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            values.forEach { Text(it, style = style) }
        }
    }
}

private val IconColumnWidth = 36.dp
