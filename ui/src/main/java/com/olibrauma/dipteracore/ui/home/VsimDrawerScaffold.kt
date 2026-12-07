package com.olibrauma.dipteracore.ui.home

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Where the drawer is. Only two: closed or fully open. */
enum class VsimDrawerValue { Closed, Open }

/** How far the drawer is open. 0 = closed, 1 = fully open. Actually the amount the main content shifts right. */
@Stable
class VsimDrawerState internal constructor(initial: VsimDrawerValue = VsimDrawerValue.Closed) {

    /** The drawer itself. [AnchoredDraggableState] owns both following the finger and where it settles after release. */
    internal val anchors = AnchoredDraggableState(initial)

    /** The shift when fully open. Set once layout is decided. */
    internal var openOffsetPx by mutableFloatStateOf(0f)

    /** The settling motion. Provided from the screen's [MaterialTheme]. */
    internal var settleSpec: AnimationSpec<Float> = spring()

    /** The motion when opening or closing without a finger. Shown slowly at the same speed both ways. */
    internal var pacedSpec: AnimationSpec<Float> = spring()

    /** The shift. Treated as 0 on the first frame, before there are anchors. */
    internal val offsetPx: Float
        get() = anchors.offset.let { if (it.isNaN()) 0f else it }

    val progress: Float
        get() = if (openOffsetPx <= 0f) 0f else (offsetPx / openOffsetPx).coerceIn(0f, 1f)

    /** Whether it "will be" open. Looks at the destination after release, so it is true even mid-settle. */
    val isOpen: Boolean get() = anchors.targetValue == VsimDrawerValue.Open

    suspend fun open() {
        awaitLayout()
        anchors.animateTo(VsimDrawerValue.Open, pacedSpec)
    }

    suspend fun close() {
        awaitLayout()
        anchors.animateTo(VsimDrawerValue.Closed, pacedSpec)
    }

    /**
     * Waits until [AnchoredDraggableState]'s anchors are set. `animateTo` before then does nothing. So that open/close
     * requests arriving right after recreation (a rotation, for example) are not ignored.
     */
    private suspend fun awaitLayout() {
        snapshotFlow { openOffsetPx > 0f }.first { it }
    }

    /** Sets the shift directly. To follow how far back is pulled. */
    internal fun dragTo(offset: Float) {
        anchors.dispatchRawDelta(offset - offsetPx)
    }
}

/**
 * **The open/closed state is saved across Activity recreation (rotation and so on).** While open, the tunnel is
 * disconnected, so restoring it closed would show the drawer closed while not connected.
 */
@Composable
fun rememberVsimDrawerState(): VsimDrawerState = rememberSaveable(saver = VsimDrawerStateSaver) { VsimDrawerState() }

/** Only the open/closed target is saved. A mid-drag offset means nothing at the recreated width. */
private val VsimDrawerStateSaver = Saver<VsimDrawerState, Boolean>(
    save = { it.isOpen },
    restore = { open -> VsimDrawerState(if (open) VsimDrawerValue.Open else VsimDrawerValue.Closed) },
)

/**
 * A drawer shaped like the Gemini app's. The drawer is laid full screen under the main content, and the main content
 * itself is shifted right (ModalNavigationDrawer covers the main content, so it is not used). The content scales up
 * and becomes opaque following how far it is pulled, not time.
 *
 * A right swipe from the very left edge is taken by the system's back first, so it is not taken here.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun VsimDrawerScaffold(
    state: VsimDrawerState,
    gesturesEnabled: Boolean,
    drawerContent: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()

    // The settling motion comes from M3's motion scheme.
    val settleSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val pacedSpec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    val fling = AnchoredDraggableDefaults.flingBehavior(
        state = state.anchors,
        // Past halfway it opens. With enough velocity it opens even without reaching this line.
        positionalThreshold = { distance -> distance * 0.5f },
        animationSpec = settleSpec,
    )

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            // Drags are received by the container, because fully open the main content goes off screen.
            .anchoredDraggable(
                state = state.anchors,
                orientation = Orientation.Horizontal,
                enabled = gesturesEnabled,
                flingBehavior = fling,
            ),
    ) {
        val openOffsetPx = with(LocalDensity.current) { maxWidth.toPx() }
        // Anchors and open width are set once layout is decided.
        SideEffect {
            state.openOffsetPx = openOffsetPx
            state.settleSpec = settleSpec
            state.pacedSpec = pacedSpec
            state.anchors.updateAnchors(
                DraggableAnchors {
                    VsimDrawerValue.Closed at 0f
                    VsimDrawerValue.Open at openOffsetPx
                },
            )
        }

        // Back follows how far it is pulled (predictive back). On paths without prediction, it goes straight to close()
        // below.
        PredictiveBackHandler(enabled = state.isOpen) { events ->
            try {
                events.collect { event ->
                    state.dragTo(state.openOffsetPx * (1f - event.progress))
                }
                state.close()
            } catch (cancelled: CancellationException) {
                // Back was cancelled. Return to where it was open.
                state.open()
            }
        }

        // Bottom layer: the drawer, spread over the whole screen.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // The further it is pulled, the more it comes forward from behind and darkens.
                    val p = state.progress
                    val scale = MinScale + (1f - MinScale) * p
                    scaleX = scale
                    scaleY = scale
                    alpha = MinAlpha + (1f - MinAlpha) * p
                    transformOrigin = TransformOrigin.Center
                },
        ) { drawerContent() }

        // Top layer: the main content
        Box(
            Modifier
                .fillMaxSize()
                .offset { IntOffset(state.offsetPx.roundToInt(), 0) }
                .graphicsLayer {
                    // The more it shifts, the rounder the corners and the stronger the shadow, to show depth.
                    val p = state.progress
                    shape = RoundedCornerShape(ContentCorner * p)
                    clip = p > 0f
                    shadowElevation = ContentElevation.toPx() * p
                },
        ) {
            content()

            if (state.progress > 0f) {
                // While pulled, pressing the main content only closes.
                Box(
                    Modifier
                        .matchParentSize()
                        .pointerInput(Unit) {
                            detectTapGestures { scope.launch { state.close() } }
                        },
                )
            }
        }
    }
}

// Values measured from a recording of Gemini (scale 0.955→1.0, opacity 0.38→1.0).
private const val MinScale = 0.955f
private const val MinAlpha = 0.38f

private val ContentCorner = 28.dp
private val ContentElevation = 16.dp
