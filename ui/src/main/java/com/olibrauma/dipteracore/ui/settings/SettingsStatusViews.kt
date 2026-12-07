package com.olibrauma.dipteracore.ui.settings

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.CardPadding
import com.olibrauma.dipteracore.ui.common.ExpandChevron
import com.olibrauma.dipteracore.ui.common.GroupDivider
import com.olibrauma.dipteracore.ui.status.StatusEntry
import com.olibrauma.dipteracore.ui.status.StatusItem
import com.olibrauma.dipteracore.ui.status.StatusState
import com.olibrauma.dipteracore.ui.theme.contentSurface
import com.olibrauma.dipteracore.ui.common.Spinner

/**
 * The status panel at the top of the settings screen. It watches five things: connection, group, metadata service,
 * write access and Harvest Data.
 *
 * Closed, it is one line (an ok/not-ok icon, a short phrase, how many are satisfied, and an expand arrow). Opened, five
 * icons and a description of the selected one drop down. The panel as a whole is not red when something is missing;
 * the icon's red shows that, and if even one is missing, it appears open.
 *
 * The caller holds whether it is open as one value ([open]). Collapsing or opening by scrolling and toggling by
 * pressing the line change the same value.
 *
 * @param onToggle When the line is pressed. Closes if open, opens if closed.
 */
@Composable
internal fun SettingsStatusStrip(
    entries: List<StatusEntry>,
    signalLevel: Int?,
    open: Boolean,
    onToggle: () -> Unit,
    checking: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(PanelCorner),
        color = MaterialTheme.colorScheme.contentSurface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            SummaryRow(entries = entries, checking = checking, expanded = open, onToggle = onToggle)
            AnimatedVisibility(
                visible = open,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                StatusTabs(
                    entries = entries,
                    signalLevel = signalLevel,
                    firstTrouble = entries.firstOrNull { it.state == StatusState.Off }?.item,
                )
            }
        }
    }
}

/** The one line visible when closed. The whole line is the toggle tap area. */
@Composable
private fun SummaryRow(
    entries: List<StatusEntry>,
    checking: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val summary = when {
        entries.any { it.state == StatusState.Off } -> StatusState.Off
        entries.any { it.state == StatusState.Unknown } -> StatusState.Unknown
        else -> StatusState.Ok
    }
    val done = entries.count { it.state == StatusState.Ok }
    val count = stringResource(R.string.status_summary_count, done, entries.size)
    val title = stringResource(
        when (summary) {
            StatusState.Ok -> R.string.status_summary_ok
            StatusState.Off -> R.string.status_summary_trouble
            StatusState.Unknown -> R.string.status_summary_unknown
        },
    )
    val toggleLabel = stringResource(if (expanded) R.string.status_collapse else R.string.status_expand)
    val spoken = stringResource(R.string.status_summary, title, count)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = toggleLabel, onClick = onToggle)
            .padding(horizontal = CardPadding, vertical = SummaryPadding)
            // Announced as one pressable tap area (the breakdown is shown when opened).
            .clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SummaryIcon(
            state = summary,
            checking = checking,
            size = with(LocalDensity.current) { MaterialTheme.typography.bodyLarge.fontSize.toDp() },
        )
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Text(count, style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.width(4.dp))
        ExpandChevron(expanded)
    }
}

/**
 * The opened content: five destinations and a description of the selected one. On opening, the first missing one is
 * selected. Causes flow from upstream to downstream, so where to fix is usually near the left end.
 *
 * It uses a navigation bar rather than tabs. A pill laid behind the selected icon shows "which one is being viewed"
 * without adding lines inside the panel.
 */
@Composable
private fun StatusTabs(
    entries: List<StatusEntry>,
    signalLevel: Int?,
    firstTrouble: StatusItem?,
) {
    var selected by remember(firstTrouble) { mutableStateOf(firstTrouble) }
    val current = entries.indexOfFirst { it.item == selected }.takeIf { it >= 0 } ?: 0
    Column {
        GroupDivider()
        // The background stays the panel's. It is inside the panel, so no padding for placement at the screen bottom.
        ShortNavigationBar(
            containerColor = Color.Transparent,
            contentColor = LocalContentColor.current,
            windowInsets = WindowInsets(0),
        ) {
            entries.forEachIndexed { index, tab ->
                val isSelected = index == current
                // The ripple when pressed is drawn in the color on top of the pill (Material's state layers use the "on"
                // color). The default is the icon color (onSurface, nearly black), which puts a black film over the pale
                // pill and makes the color look muddy right after selection.
                CompositionLocalProvider(
                    LocalRippleConfiguration provides RippleConfiguration(color = onIndicatorColor(tab.state)),
                ) {
                    ShortNavigationBarItem(
                        selected = isSelected,
                        onClick = { selected = tab.item },
                        // The pill and icon are the same combination as the round icons of settings list rows. Unsatisfied ones use the warning pair.
                        colors = ShortNavigationBarItemDefaults.colors(
                            selectedIndicatorColor = if (tab.state == StatusState.Ok) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            },
                            selectedIconColor = MaterialTheme.colorScheme.onSurface,
                            selectedTextColorTopIconPosition = MaterialTheme.colorScheme.onSurface,
                        ),
                        icon = {
                            // Only the selected one has color. The others are uniformly light gray.
                            Icon(
                                painter = painterResource(statusIcon(tab.item, tab.state, signalLevel, isSelected)),
                                contentDescription = null,
                                tint = if (isSelected) onIndicatorColor(tab.state) else faintColor(),
                                modifier = Modifier.size(TabIcon),
                            )
                        },
                        // No icons on the names. At the width of five side by side, the names would not fit.
                        label = {
                            Text(
                                stringResource(tab.name),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = LocalContentColor.current,
                            )
                        },
                    )
                }
            }
        }
        StatusDetail(entries[current])
    }
}

/**
 * The description of the selected one. Text only, with no tap area. Requerying works by pulling the screen, and the
 * row right below the panel leads to the connection config.
 */
@Composable
private fun StatusDetail(entry: StatusEntry) {
    val body = entry.message.bodyArgs
        .takeIf { it.isNotEmpty() }
        ?.let { stringResource(entry.message.body, *it.toTypedArray()) }
        ?: stringResource(entry.message.body)
    Text(
        body,
        style = MaterialTheme.typography.bodyMedium,
        color = LocalContentColor.current.copy(alpha = SupportingAlpha),
        modifier = Modifier.padding(CardPadding),
    )
}

/**
 * The leading icon of the collapsed line. The indicator spins only while there is no response yet. Not decided by
 * whether it is checking: an indicator spinning at the start of a line that already shows a response makes the
 * response look partial.
 */
@Composable
private fun SummaryIcon(state: StatusState, checking: Boolean, size: Dp) {
    val mark = @Composable {
        Icon(
            painter = painterResource(
                when (state) {
                    StatusState.Ok -> R.drawable.ic_check_circle
                    StatusState.Off -> R.drawable.ic_cancel
                    StatusState.Unknown -> R.drawable.ic_help
                },
            ),
            contentDescription = null,
            tint = stateColor(state),
            modifier = Modifier.size(size),
        )
    }
    // The response usually comes quickly, so it switches to a spinner only when the check takes long. Until then, the icon stays.
    if (checking && state == StatusState.Unknown) {
        Spinner(size = SummarySpinner, before = mark)
    } else {
        mark()
    }
}

/**
 * Status colors. Satisfied is this app's color, otherwise red. Things not yet confirmed are not usable now either, so
 * they are red too. Gray is used for "not selected".
 */
@Composable
private fun stateColor(state: StatusState): Color = when (state) {
    StatusState.Ok -> MaterialTheme.colorScheme.primary
    StatusState.Off, StatusState.Unknown -> MaterialTheme.colorScheme.error
}

/** The icon color of the selected one. Unsatisfied ones use the warning color itself, not its pair. */
@Composable
private fun onIndicatorColor(state: StatusState): Color = when (state) {
    StatusState.Ok -> MaterialTheme.colorScheme.onSecondaryContainer
    StatusState.Off, StatusState.Unknown -> stateColor(state)
}

@Composable
private fun faintColor(): Color = LocalContentColor.current.copy(alpha = FaintAlpha)

/**
 * Icons that show what it is about and whether it is satisfied. Unsatisfied ones have a slash, so they can be told
 * apart by shape without seeing color. Filled or not shows "whether it is selected now". Only connection, when
 * satisfied, shows signal strength as bars (0 if unreadable).
 */
@DrawableRes
private fun statusIcon(item: StatusItem, state: StatusState, signalLevel: Int?, selected: Boolean): Int {
    val (outline, fill) = if (state == StatusState.Ok) {
        when (item) {
            StatusItem.Connection -> SignalIcons[signalLevel?.coerceIn(0, 4) ?: 0]
            StatusItem.Group -> R.drawable.ic_folder to R.drawable.ic_folder_fill
            StatusItem.Metadata -> R.drawable.ic_visibility to R.drawable.ic_visibility_fill
            StatusItem.Write -> R.drawable.ic_edit to R.drawable.ic_edit_fill
            StatusItem.Harvest -> R.drawable.ic_database to R.drawable.ic_database_fill
        }
    } else {
        when (item) {
            StatusItem.Connection ->
                R.drawable.ic_signal_cellular_off to R.drawable.ic_signal_cellular_off_fill
            StatusItem.Group -> R.drawable.ic_folder_off to R.drawable.ic_folder_off_fill
            StatusItem.Metadata -> R.drawable.ic_visibility_off to R.drawable.ic_visibility_off_fill
            StatusItem.Write -> R.drawable.ic_edit_off to R.drawable.ic_edit_off_fill
            StatusItem.Harvest -> R.drawable.ic_database_off to R.drawable.ic_database_off_fill
        }
    }
    return if (selected) fill else outline
}

/** Icons per signal bar count (outlined and filled). */
private val SignalIcons = listOf(
    R.drawable.ic_signal_cellular_0_bar to R.drawable.ic_signal_cellular_0_bar_fill,
    R.drawable.ic_signal_cellular_1_bar to R.drawable.ic_signal_cellular_1_bar_fill,
    R.drawable.ic_signal_cellular_2_bar to R.drawable.ic_signal_cellular_2_bar_fill,
    R.drawable.ic_signal_cellular_3_bar to R.drawable.ic_signal_cellular_3_bar_fill,
    R.drawable.ic_signal_cellular_4_bar to R.drawable.ic_signal_cellular_4_bar_fill,
)

/** Vertical padding of the closed line. A value that keeps the line at least Material's minimum touch target (48dp). */
private val SummaryPadding = 14.dp
private val TabIcon = 24.dp

/** The indicator spun inside the collapsed line. The same size as the ⌄ at the right end, so the line height does not change. */
private val SummarySpinner = 24.dp

/** The faintness of unselected ones. The same value Material uses for disabled things. */
private const val FaintAlpha = 0.38f
private const val SupportingAlpha = 0.74f

/** The panel's corners. Half the collapsed height, with the same radius when open. */
private val PanelCorner = (SummaryPadding * 2 + 24.dp) / 2
