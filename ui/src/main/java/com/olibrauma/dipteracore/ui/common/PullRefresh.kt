package com.olibrauma.dipteracore.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember

/** Whether to spin the pull-to-refresh indicator. It shows only when the user pulled and something started. */
@Composable
internal fun rememberUserRefreshing(busy: Boolean): MutableState<Boolean> {
    val pulled = remember { mutableStateOf(false) }
    LaunchedEffect(busy) { if (!busy) pulled.value = false }
    return pulled
}
