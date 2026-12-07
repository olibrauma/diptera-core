package com.olibrauma.dipteracore.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * A vertical reel. Each time [reel] (how many items it has advanced) increases, it advances one item: the next item
 * drops in from above and the current one exits below. **The only way to show a replacement** (home's heading, the
 * drawer's SIM and ID).
 *
 * Even when advances overlap, an item partway in is not pushed back (AnimatedContent does that and leaves a blank row).
 * The position follows the advance count with a spring and advances by frames, not real time ([animateByFrames]), so it
 * does not jump even in the busy period right after launch.
 *
 * @param item Draws the item at [index]. Only the current item and the items entering and leaving around it are visible.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Reel(
    reel: Int,
    itemHeight: Dp,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.CenterStart,
    item: @Composable (index: Int) -> Unit,
) {
    val spin = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    var position by remember { mutableFloatStateOf(reel.toFloat()) }
    var velocity by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(reel) {
        animateByFrames(position, reel.toFloat(), velocity, spin) { value, v ->
            position = value
            velocity = v
        }
    }
    val itemHeightPx = with(LocalDensity.current) { itemHeight.toPx() }
    // It overshoots and comes back, so look one item ahead and behind.
    val top by remember { derivedStateOf { floor(position).toInt() } }

    Box(modifier.height(itemHeight).clipToBounds(), contentAlignment = contentAlignment) {
        for (index in top - 1..top + 2) {
            key(index) {
                Box(
                    Modifier
                        .height(itemHeight)
                        .offset { IntOffset(0, ((position - index) * itemHeightPx).roundToInt()) }
                        // Faint at the entrance and exit.
                        .graphicsLayer { alpha = (1f - abs(position - index)).coerceIn(0f, 1f) },
                    contentAlignment = contentAlignment,
                ) {
                    item(index)
                }
            }
        }
    }
}

/** What [rememberReel] returns. Pass [reel] to [Reel], and look up each item with [valueAt]. */
internal class ReelState<T>(val reel: Int, private val values: Map<Int, T>) {
    /** The value of the item at [index]. Null for items already gone or not there yet. */
    fun valueAt(index: Int): T? = values[index]
}

/**
 * The state of a reel that advances one item each time [key] changes. Each item keeps the [value] at that time (while
 * replacing, the exiting item keeps the previous value). **Even with the same value, it advances if [key] changes**: it
 * can also be used for an effect where the same picture replaces the same picture. The first time, what is shown is
 * already that, so it does not advance.
 *
 * @param animate Whether to advance when [key] changes. If false, it replaces the current item without advancing (when
 *   only catching up with changes made while not visible). Decided by the value when it changed.
 */
@Composable
internal fun <T> rememberReel(key: Any?, value: T, animate: Boolean = true): ReelState<T> {
    var reel by remember { mutableIntStateOf(0) }
    val values = remember { mutableStateMapOf(0 to value) }
    var shownKey by remember { mutableStateOf(key) }
    // Whether to advance is decided within the pass where it changed.
    val rolls = key != shownKey && animate
    // Write after drawing. Writing state while drawing would redraw on the spot.
    LaunchedEffect(key, value) {
        if (key != shownKey && rolls) {
            shownKey = key
            reel++
            values[reel] = value
            // Discard items no longer visible (one before and after may be visible during the overshoot's return).
            values.keys.filter { it < reel - 2 }.forEach(values::remove)
        } else {
            // Only the value arrived for the same endpoint (an ID read, for example), or catching up without advancing. Just rewrite.
            shownKey = key
            values[reel] = value
        }
    }
    return ReelState(reel, values)
}
