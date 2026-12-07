package com.olibrauma.dipteracore.ui.settings

import com.olibrauma.dipteracore.ui.common.InlineIconSize
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.IconAvatar
import com.olibrauma.dipteracore.ui.common.InfoTooltip
import com.olibrauma.dipteracore.ui.common.MonoMedium
import com.olibrauma.dipteracore.ui.common.MonoSmall
import com.olibrauma.dipteracore.ui.common.RemoveButton
import com.olibrauma.dipteracore.ui.common.emptyValue
import com.olibrauma.dipteracore.ui.common.rememberCopyOnLongClick
import com.olibrauma.dipteracore.ui.theme.contentSurface

/*
 * Settings screen rows. The group ([SettingsGroup]) and each row in it. Screens the edition adds are built from the
 * same components.
 */

@Composable
fun SettingsGroup(vararg rows: SettingsRow) = SettingsGroup(rows.asList())

/** Material's grouped list. Corner shapes and row gaps use Material's values as is. */
@Composable
fun SettingsGroup(rows: List<SettingsRow>) {
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        rows.forEachIndexed { index, row ->
            row(ListItemDefaults.segmentedShapes(index = index, count = rows.size))
        }
    }
}

/** One row in a group. Its shape depends on its position, so it takes the shape and draws with it. */
typealias SettingsRow = @Composable (ListItemShapes) -> Unit

/** Makes a [ValueRow] as a [SettingsRow]. */
fun valueRow(
    title: String,
    value: String?,
    loading: Boolean,
    monospace: Boolean = false,
    onEdit: (() -> Unit)? = null,
    maxLines: Int = Int.MAX_VALUE,
    onClick: (() -> Unit)? = null,
): SettingsRow = { ValueRow(it, title, value, loading, monospace, onEdit, maxLines, onClick) }

/**
 * Makes a [SwitchRow] as a [SettingsRow]. **Switch rows are made with this.** With [help], an (i) is placed left of the
 * switch, and pressing it shows the text in a tooltip ([WithHelp]).
 */
fun switchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    onLocked: (() -> Unit)? = null,
    subtitle: String? = null,
    help: String? = null,
): SettingsRow = { shapes ->
    WithHelp(title, help) { infoButton ->
        SwitchRow(
            shapes = shapes,
            title = title,
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            onLocked = onLocked,
            subtitle = subtitle,
            help = infoButton,
        )
    }
}

/**
 * Adds an (i) to a row. With [help], the whole row anchors the tooltip ([InfoTooltip]) and the (i) is passed to [row].
 * Otherwise null is passed. **Row (i)s are added with this** (both chevron rows and switch rows).
 */
@Composable
internal fun WithHelp(title: String, help: String?, row: @Composable (infoButton: (@Composable () -> Unit)?) -> Unit) {
    if (help == null) {
        row(null)
    } else {
        InfoTooltip(
            contentDescription = stringResource(R.string.info_about_format, title),
            body = help,
        ) { infoButton -> row(infoButton) }
    }
}

/**
 * Row colors. A group's content is lighter than the screen background. An on row (the selected look) does not change
 * color either (see [SwitchRow]).
 *
 * @param locked A row that is untouchable but shows the reason when pressed. As faint as an untouchable row
 *   (`enabled = false`). The row itself is not disabled (disabled, a press would return nothing), so color disables it.
 */
@Composable
internal fun rowColors(locked: Boolean = false): ListItemColors {
    val base = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.contentSurface)
    val content = if (locked) base.disabledContentColor else base.contentColor
    val supporting = if (locked) base.disabledSupportingContentColor else base.supportingContentColor
    return ListItemDefaults.segmentedColors(
        containerColor = base.containerColor,
        contentColor = content,
        supportingContentColor = supporting,
        selectedContainerColor = base.containerColor,
        selectedContentColor = content,
        selectedSupportingContentColor = supporting,
    )
}

/** A row's second-line value. */
@Composable
internal fun RowValue(text: String, monospace: Boolean, maxLines: Int) {
    Text(
        text,
        style = if (monospace) MonoSmall else MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The one row placed when there is no content. Shown as a row to keep the group's shape. */
@Composable
internal fun EmptyRow(shapes: ListItemShapes, text: String) {
    SegmentedListItem(shapes = shapes, colors = rowColors()) {
        RowValue(text, monospace = false, maxLines = Int.MAX_VALUE)
    }
}

/**
 * A row that edits when pressed and removes with the ✕ at the end (tags, AllowedIPs).
 *
 * @param onEdit If null, the row cannot be edited. The text is faint.
 * @param onLocked Shows the reason when a non-editable row is pressed. A press never does nothing.
 * @param monospace Makes the title monospace. When the title itself is verbatim text (CIDR).
 */
@Composable
internal fun RemovableRow(
    shapes: ListItemShapes,
    title: String,
    value: String?,
    onEdit: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onLocked: (() -> Unit)? = null,
    monospace: Boolean = false,
) {
    // Even looking non-editable, it shows the reason when pressed. The row itself is not disabled; only the text is faint.
    SegmentedListItem(
        onClick = onEdit ?: onLocked ?: {},
        enabled = onEdit != null || onLocked != null,
        shapes = shapes,
        colors = rowColors(locked = onEdit == null),
        supportingContent = value?.let { { RowValue(it, monospace = false, maxLines = Int.MAX_VALUE) } },
        trailingContent = onDelete?.let {
            { RemoveButton(onClick = it, contentDescription = stringResource(R.string.action_delete_format, title)) }
        },
    ) {
        Text(title, style = if (monospace) MonoMedium else MaterialTheme.typography.bodyLarge)
    }
}

/**
 * A toggle row. The whole row is the press target; the switch only reflects the state.
 *
 * On does not change shape or color. A toggle-shaped list item takes the "selected" shape and color when on, but that
 * is for selection lists; here it would make only the on rows float out of the section.
 */
@Composable
internal fun SwitchRow(
    shapes: ListItemShapes,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    /** Shows the reason when an untouchable row ([enabled] is false) is pressed. A press never does nothing. */
    onLocked: (() -> Unit)? = null,
    subtitle: String? = null,
    /** The entry point for a note placed left of the switch ([com.olibrauma.dipteracore.ui.common.InfoButton]). */
    help: (@Composable () -> Unit)? = null,
) {
    // Rows that can show a reason are not disabled themselves (still pressable; only the switch and text are faint).
    // Pressing shows the reason without toggling.
    val explains = !enabled && onLocked != null
    SegmentedListItem(
        checked = checked,
        onCheckedChange = if (explains) ({ _: Boolean -> onLocked?.invoke(); Unit }) else onCheckedChange,
        enabled = enabled || explains,
        shapes = shapes.copy(selectedShape = shapes.shape),
        supportingContent = subtitle?.let { { Text(it) } },
        colors = rowColors(locked = explains),
        trailingContent = {
            // Elements are separated by the inner spacing of Material's interactive list items (12 dp), from the edge of
            // the (i)'s touch target to the switch. Closer, the (i) looks like part of the switch.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // On an untouchable row, the (i) is faint like the text (read as part of the row: "not available now").
                // It stays pressable; pressing turns it to the fill color and shows the note (like restricted items in Pixel's Settings).
                help?.let {
                    if (enabled) {
                        it()
                    } else {
                        CompositionLocalProvider(LocalContentColor provides rowColors(locked = true).disabledHeadlineColor, content = it)
                    }
                }
                Switch(checked = checked, onCheckedChange = null, enabled = enabled, thumbContent = { SwitchThumbIcon(checked) })
            }
        },
    ) {
        // On an untouchable row the text is faint too (left to the row color). The switch color alone cannot tell off from untouchable.
        Text(title, style = MaterialTheme.typography.bodyLarge)
    }
}

/** A value row. With [onEdit], a pencil is added and pressing edits. A long press copies the value. */
@Composable
fun ValueRow(
    shapes: ListItemShapes,
    title: String,
    value: String?,
    loading: Boolean,
    monospace: Boolean = false,
    onEdit: (() -> Unit)? = null,
    maxLines: Int = Int.MAX_VALUE,
    /** When the row is pressed. [onEdit] takes precedence if present. */
    onClick: (() -> Unit)? = null,
) {
    SegmentedListItem(
        onClick = { (onEdit ?: onClick)?.invoke() },
        onLongClick = rememberCopyOnLongClick(title, value),
        onLongClickLabel = stringResource(R.string.action_copy),
        shapes = shapes,
        colors = rowColors(),
        supportingContent = {
            RowValue(
                value ?: if (loading) stringResource(R.string.state_loading) else emptyValue,
                monospace,
                maxLines,
            )
        },
        trailingContent = onEdit?.let {
            {
                IconButton(onClick = it) {
                    Icon(
                        painter = painterResource(R.drawable.ic_edit),
                        contentDescription = stringResource(R.string.action_edit_format, title),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(InlineIconSize),
                    )
                }
            }
        },
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
    }
}

/** An action button ([StageScope.button], the drawer's add, and so on). A full-width outlined button. **The only action button.** */
@Composable
internal fun ActionButton(
    label: String,
    onClick: () -> Unit,
    destructive: Boolean,
    @DrawableRes icon: Int?,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth(),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
        border = if (destructive) BorderStroke(1.dp, color) else ButtonDefaults.outlinedButtonBorder(enabled),
    ) {
        icon?.let {
            Icon(
                painter = painterResource(it),
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        }
        Text(label)
    }
}

/**
 * A row that goes one level down when pressed. The value (subtitle) is fixed to one line. With [icon], a round icon
 * ([IconAvatar]) is placed at the start (settings top destinations).
 *
 * Material's list items move the arrow to the top once taller than three lines. Wrapping due to translation length
 * would move the arrow from row to row, so every language fits a two-line item.
 */
@Composable
internal fun ChevronRow(
    shapes: ListItemShapes,
    title: String,
    value: String?,
    onClick: () -> Unit,
    monospace: Boolean = false,
    @DrawableRes icon: Int? = null,
    /** The entry point for a note placed left of the arrow ([com.olibrauma.dipteracore.ui.common.InfoButton]). */
    help: (@Composable () -> Unit)? = null,
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        colors = rowColors(),
        leadingContent = icon?.let { { IconAvatar(it) } },
        supportingContent = value?.let { { RowValue(it, monospace, maxLines = 1) } },
        trailingContent = {
            // The (i) and arrow are separated by the same gap as a toggle row's ([SwitchRow]) (i) and switch.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                help?.invoke()
                Icon(
                    painter = painterResource(R.drawable.ic_keyboard_arrow_right),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
    }
}

/** The icon inside the switch's thumb. ✓ when on, ✕ when off. Not relying on color alone. */
@Composable
internal fun SwitchThumbIcon(checked: Boolean) {
    Icon(
        painter = painterResource(if (checked) R.drawable.ic_check else R.drawable.ic_close),
        contentDescription = null,
        modifier = Modifier.size(SwitchDefaults.IconSize),
    )
}
