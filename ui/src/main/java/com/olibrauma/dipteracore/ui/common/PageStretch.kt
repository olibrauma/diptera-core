package com.olibrauma.dipteracore.ui.common

import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity

/**
 * The effect where content stretches when scrolled at the screen's edge (stretch, since Android 12). **Every list on
 * screen stretches with this.**
 *
 * Compose lists do not stretch when their content fits on screen and cannot move. A list that can go neither forward
 * nor back does not pass leftover scroll to overscroll (`ScrollingLogic` in foundation 1.12). Pixel's Settings app
 * stretches even on short screens, so this matches it.
 *
 * Used in two places. Pass [effect] to the list (and tell it the list's state with [follow]), and put
 * [stretchOnEdges] outside the list. When the list can move, it stretches by itself. Only when it cannot does the
 * outside stretch the same effect with the leftover scroll. It goes outside so that pull-to-refresh and the
 * collapsing bar get it first, in the same order as when a movable list stretches at its edge.
 */
@Stable
internal class PageStretch(val effect: OverscrollEffect?) {
    private var list: ScrollableState? = null

    /** The list on screen now. On screens that switch between lists, the visible one calls this. */
    fun follow(state: ScrollableState) {
        list = state
    }

    /** Whether the list does not stretch by itself. Stretching outside too while the list can move would stretch twice. */
    private val listStatic: Boolean
        get() = list?.let { !it.canScrollForward && !it.canScrollBackward } ?: true

    internal val connection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            val effect = effect ?: return Offset.Zero
            if (!listStatic) return Offset.Zero
            // The content does not move, so what is passed goes to stretching or releasing the stretch.
            return effect.applyToScroll(available, source) { Offset.Zero }
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            val effect = effect ?: return Velocity.Zero
            if (!listStatic && !effect.isInProgress) return Velocity.Zero
            // Release when the finger lifts. Fling velocity the content does not take also goes to the stretch.
            effect.applyToFling(available) { Velocity.Zero }
            return available
        }
    }
}

/** Creates a [PageStretch]. On devices that do not stretch (Android 11 and earlier, for example), [PageStretch.effect] is the device default. */
@Composable
internal fun rememberPageStretch(): PageStretch {
    val effect = rememberOverscrollEffect()
    return remember(effect) { PageStretch(effect) }
}

/** Put outside the list (outside pull-to-refresh). See [PageStretch]. */
internal fun Modifier.stretchOnEdges(stretch: PageStretch): Modifier = nestedScroll(stretch.connection)
