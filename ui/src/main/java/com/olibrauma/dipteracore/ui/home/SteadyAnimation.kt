package com.olibrauma.dipteracore.ui.home

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.runtime.withFrameNanos

/**
 * Advances motion by frames. Each frame's time step is capped ([MaxStepNanos]), so when the main thread is congested
 * the motion stretches instead of jumping (right after launch, 370ms may go undrawn). [onFrame] gets the value and
 * velocity. The velocity carries the momentum over when advanced again midway.
 */
suspend fun animateByFrames(
    from: Float,
    to: Float,
    velocity: Float,
    spec: AnimationSpec<Float>,
    onFrame: (value: Float, velocity: Float) -> Unit,
) {
    val curve = TargetBasedAnimation(
        spec,
        Float.VectorConverter,
        from,
        to,
        AnimationVector1D(velocity),
    )
    var last = withFrameNanos { it }
    var played = 0L
    while (played < curve.durationNanos) {
        val now = withFrameNanos { it }
        played = (played + (now - last).coerceAtMost(MaxStepNanos))
            .coerceAtMost(curve.durationNanos)
        last = now
        onFrame(curve.getValueFromNanos(played), curve.getVelocityVectorFromNanos(played).value)
    }
    onFrame(to, 0f)
}

/** The maximum step per frame. Two frames (about 33ms at 60Hz). */
private const val MaxStepNanos = 34_000_000L
