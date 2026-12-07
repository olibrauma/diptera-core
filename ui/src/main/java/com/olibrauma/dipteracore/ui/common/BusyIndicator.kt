package com.olibrauma.dipteracore.ui.common

import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/*
 * How waiting is shown.
 *
 * | Where                                                                    | Component                                           |
 * |--------------------------------------------------------------------------|-----------------------------------------------------|
 * | A wide area that shows the wait itself (waiting to connect)              | [BusyIndicator] (M3 Expressive loading indicator, 48dp or more) |
 * | Next to other elements (avatar, button, a row, list end, response field) | [Spinner] (circular progress indicator)             |
 *
 * **Short waits are not shown.** [Spinner] appears only when the wait exceeds [WaitShowDelayMillis]. A display that
 * flashes and disappears is flicker before it is a sign of waiting. Callers just place [Spinner] while waiting and do
 * not write the delay.
 */

/** The loading indicator. Its shape keeps changing, so use it only when shown large in a wide area. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BusyIndicator(modifier: Modifier = Modifier, size: Dp = DefaultSize) {
    LoadingIndicator(modifier.size(size))
}

/**
 * A spinner (circular progress indicator without progress). **For [WaitShowDelayMillis] after it is placed, it is not
 * shown, and [before] is shown instead** (nothing by default). The count restarts each time a wait begins. The standard
 * is 40dp in diameter with a 4dp stroke; when smaller, the stroke stays 1/10 of the diameter. [modifier] applies only
 * once it appears (it may include spacing from neighbors).
 */
@Composable
internal fun Spinner(modifier: Modifier = Modifier, size: Dp = SpinnerSize, before: @Composable () -> Unit = {}) {
    AfterWaitDelay(before) { CircularProgressIndicator(modifier.size(size), strokeWidth = size / 10) }
}

/** Shows [content] once the wait exceeds [WaitShowDelayMillis]. Until then, [before]. */
@Composable
private fun AfterWaitDelay(before: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(WaitShowDelayMillis)
        shown = true
    }
    if (shown) content() else before()
}

/** Until the wait starts showing. A wait under 1 second does not feel like waiting. */
internal const val WaitShowDelayMillis = 1_000L

/** The loading indicator's default size. Material's default (48dp). */
private val DefaultSize = 48.dp

/** The spinner's default size. Material's default (40dp). */
private val SpinnerSize = 40.dp
