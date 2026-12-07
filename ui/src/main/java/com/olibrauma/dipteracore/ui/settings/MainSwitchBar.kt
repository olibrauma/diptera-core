package com.olibrauma.dipteracore.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * The main switch that defines the screen. Fixed above the list and filled while on. The whole bar is one switch; the
 * switch itself does not take input. The height is the same regardless of content (whether there is [help]).
 */
@Composable
internal fun MainSwitchBar(
    title: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** What goes next to the heading ((i) and so on). It takes input before the bar. */
    help: (@Composable () -> Unit)? = null,
) {
    Surface(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        // On a wide bar, CircleShape makes both ends exact semicircles.
        shape = CircleShape,
        color = if (checked) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        contentColor = if (checked) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = MainSwitchBarHeight)
                .padding(start = 24.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            help?.invoke()
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                Switch(
                    checked = checked,
                    onCheckedChange = null,
                    enabled = enabled,
                    thumbContent = { SwitchThumbIcon(checked) },
                )
            }
        }
    }
}

/** The main switch bar's height. The (i)'s touch target (48dp) plus 12dp above and below. */
private val MainSwitchBarHeight = 72.dp

/** The gap between the main switch bar and the list below. */
internal val MainSwitchBarGap = 24.dp
