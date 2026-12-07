package com.olibrauma.dipteracore.ui.common

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** The enter/exit progress of the current destination. Set per NavHost destination. */
val LocalPageAnimationScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** Whether the screen was returned to. The screen frame passes it to the content to skip the content's entrance ([pageEntrance]). */
val LocalPageReturned = compositionLocalOf { false }

/**
 * This screen's current display.
 *
 * @property settled Whether the content may be composed.
 * @property returned Whether it was shown before and returned to.
 */
class PageVisit(val settled: Boolean, val returned: Boolean)

/**
 * When to show the screen's content.
 *
 * **On first open, wait until it finishes sliding in.** Heavy content composition is deferred so it does not eat the
 * transition's first frames. The skeleton (top bar and back navigation) is shown first.
 *
 * **On return, do not wait.** While swiping right to go back, the screen below is visible the whole time, and waiting
 * until the end would show it empty meanwhile. Whether it has been shown is kept with the destination screen's state
 * (rememberSaveable). Where there is no scaffolding, it may always be shown.
 */
@Composable
fun pageVisit(): PageVisit {
    val scope = LocalPageAnimationScope.current ?: return PageVisit(settled = true, returned = false)
    var shown by rememberSaveable { mutableStateOf(false) }
    val returned = remember { shown }
    // Only whether it "has not come in yet" matters. The content of a leaving screen is not removed.
    val settled = shown || scope.transition.currentState != EnterExitState.PreEnter
    SideEffect { if (settled) shown = true }
    return PageVisit(settled, returned)
}

/** How deferred content appears. Rising while appearing, slightly later for each [order] (top-down order). */
@Composable
fun Modifier.pageEntrance(order: Int = 0): Modifier {
    // Not animated on a returned screen. Content already seen would reappear mid-slide.
    val returned = LocalPageReturned.current
    val progress = remember { Animatable(if (returned) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (returned) return@LaunchedEffect
        delay(order * EntranceStaggerMillis)
        progress.animateTo(1f, tween(EntranceMillis, easing = LinearOutSlowInEasing))
    }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * EntranceRise.toPx()
    }
}

private const val EntranceMillis = 180
private const val EntranceStaggerMillis = 45L
private val EntranceRise = 10.dp
