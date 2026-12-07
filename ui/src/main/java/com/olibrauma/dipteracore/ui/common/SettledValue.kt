package com.olibrauma.dipteracore.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * The value to show. **While rechecking ([settling]), the last settled value ([last]) stays shown.**
 *
 * When pulling to refresh, the failure appears to vanish until the response comes. Showing that as is would switch to
 * another display for a moment and switch back when the response comes (flicker). If there is no last settled value,
 * the current value is shown.
 */
internal fun <T : Any> settledValue(last: T?, current: T?, settling: Boolean): T? =
    if (settling) last ?: current else current

/** The form of [settledValue] used on screen. Remembers the value while settled. */
@Composable
internal fun <T : Any> rememberSettledValue(current: T?, settling: Boolean): T? {
    var last by remember { mutableStateOf<T?>(null) }
    LaunchedEffect(current, settling) { if (!settling) last = current }
    return settledValue(last, current, settling)
}
