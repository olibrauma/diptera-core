package com.olibrauma.dipteracore.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp

/** The upper limit of compact in Material's window height classes. Lower than this (a phone in landscape, for example) is compact. */
internal val CompactHeight = 480.dp

/** Whether the window height is compact (below [CompactHeight]). */
@Composable
internal fun isWindowHeightCompact(): Boolean =
    with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < CompactHeight
