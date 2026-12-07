package com.olibrauma.dipteracore.ui.settings

import com.olibrauma.dipteracore.engine.concurrent.BackgroundDispatcher
import android.graphics.Bitmap
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.GroupCorner
import com.olibrauma.dipteracore.ui.common.text
import com.olibrauma.dipteracore.ui.qr.QrEncoder
import com.olibrauma.dipteracore.ui.theme.contentSurface
import com.olibrauma.dipteracore.ui.viewmodel.VsimViewModel
import kotlin.math.abs
import kotlinx.coroutines.withContext

/**
 * Shows the current vSIM's config as a QR code, in the form it came in (wg-quick text). Works with any reader.
 *
 * It includes the private key, so it is drawn only after being pressed. Screenshots are allowed (no FLAG_SECURE).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigQrScreen(viewModel: VsimViewModel = viewModel(factory = VsimViewModel.Factory), onBack: () -> Unit) {
    val activeProfile by viewModel.activeProfile.collectAsStateWithLifecycle()

    var shown by rememberSaveable(activeProfile?.id) { mutableStateOf(false) }

    // Drawn outside composition. At higher QR versions it is tens of thousands of modules.
    val code by produceState<Bitmap?>(null, activeProfile?.configText, shown) {
        val text = activeProfile?.configText
        value = if (!shown || text == null) {
            null
        } else {
            withContext(BackgroundDispatcher) { QrEncoder.encode(text, CodePixels) }
        }
    }


    SettingsPage(
        title = stringResource(R.string.config_qr_title),
        onBack = onBack,
    ) {
        stage(0) {
            // Shown first. Being told it is dangerous after showing it is too late.
            block {
                SettingsAlert(
                    title = stringResource(R.string.config_qr_warning_title),
                    body = stringResource(R.string.config_qr_warning_body),
                    tone = AlertTone.Warning,
                )
            }
        }
        stage(1) {
            block {
                CodeArea(
                    code = code,
                    shown = shown,
                    available = activeProfile != null,
                    onShow = { shown = true },
                    onHide = { shown = false },
                )
            }
        }
    }
}

/** The surface for the code. The same size is reserved before pressing so what is below does not jump when it appears. */
@Composable
private fun CodeArea(
    code: Bitmap?,
    shown: Boolean,
    available: Boolean,
    onShow: () -> Unit,
    onHide: () -> Unit,
) {
    // For when it cannot be read, pressing the area switches to black on white and maximum screen brightness. Some
    // readers cannot read the color scheme as is, and some cameras cannot read without enough brightness. Restored when hidden.
    var boosted by remember(shown) { mutableStateOf(false) }
    if (boosted) MaxBrightnessWindow()
    val colors = MaterialTheme.colorScheme
    val colorSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val background by animateColorAsState(if (boosted) Color.White else colors.contentSurface, colorSpec)
    val modules by animateColorAsState(if (boosted) Color.Black else colors.primary, colorSpec)

    // The side fits the screen's height. A full-width square would overflow top and bottom in landscape and not be readable at once.
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val maxSide = windowHeight - insets.calculateTopPadding() - insets.calculateBottomPadding() - 32.dp

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            shape = RoundedCornerShape(GroupCorner),
            // In a dark scheme, light modules on a dark surface (black and white reversed). The quiet zone uses this background too.
            color = background,
            modifier = Modifier.widthIn(max = maxSide).fillMaxWidth().aspectRatio(1f),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.clickable(
                    enabled = shown,
                    onClickLabel = stringResource(R.string.config_qr_boost),
                    onClick = { boosted = !boosted },
                ),
            ) {
                BouncingCode(code, modules)
            }
        }

        Spacer(Modifier.height(16.dp))

        // Show/hide is one toggle. Shape and width stay; only the text changes. An action alone in the screen's flow, so
        // full width (same rule as settings action buttons). The screen's main action, so filled.
        Button(
            onClick = if (shown) onHide else onShow,
            enabled = shown || available,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(if (shown) R.string.config_qr_hide else R.string.config_qr_show))
        }
    }
}

/**
 * The code's entrance and exit. **Exiting is the entrance in reverse.** It swells once, then shrinks away.
 *
 * Size uses the same spring as home's record button, and opacity Effects' slow motion. Both are functions of elapsed
 * time, and that time is advanced or rewound. Pressing again midway turns back from that point, so it does not jump.
 * Once fully gone, the image is released too.
 */
@Composable
private fun BouncingCode(code: Bitmap?, modules: Color) {
    var drawn by remember { mutableStateOf<Bitmap?>(null) }
    // A longer Effects motion. Reversed, opacity is weighted toward the end, so too short looks like it vanished instantly.
    val fadeSpec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    val scaleCurve = remember {
        TargetBasedAnimation(
            animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow),
            typeConverter = Float.VectorConverter,
            initialValue = RevealStartScale,
            targetValue = 1f,
        )
    }
    val alphaCurve = remember(fadeSpec) {
        TargetBasedAnimation(fadeSpec, Float.VectorConverter, initialValue = 0f, targetValue = 1f)
    }
    val endMillis = scaleCurve.durationNanos / NanosPerMilli
    // Where it is playing now (ms).
    val playhead = remember { Animatable(0f) }

    LaunchedEffect(code) {
        val target = if (code != null) endMillis.toFloat() else 0f
        if (code != null) drawn = code
        val remaining = abs(target - playhead.value).toInt()
        playhead.animateTo(target, tween(remaining / PlaybackSpeed, easing = LinearEasing))
        if (code == null) drawn = null
    }

    drawn?.let { bitmap ->
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            // No interpolation when scaling. Blurred module edges slow scanning.
            filterQuality = FilterQuality.None,
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(modules),
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp)
                .graphicsLayer {
                    val nanos = playhead.value.toLong() * NanosPerMilli
                    val scale = scaleCurve.getValueFromNanos(nanos)
                    scaleX = scale
                    scaleY = scale
                    alpha = alphaCurve.getValueFromNanos(nanos)
                },
        )
    }
}

/** The starting size. The same ratio as the record button (72 dp ⇔ 96 dp). */
private const val RevealStartScale = 0.75f

private const val NanosPerMilli = 1_000_000L

/** Playback speed. Speeds up the whole without changing the curve's shape. */
private const val PlaybackSpeed = 2

/** The drawing size. Larger than any device's screen, then scaled down. Stretching makes modules uneven. */
private const val CodePixels = 1024

/** While this is on screen, the screen is at maximum brightness. When it leaves, the device setting is restored. */
@Composable
private fun MaxBrightnessWindow() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        window.attributes = window.attributes.apply {
            screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
        }
        onDispose {
            window.attributes = window.attributes.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
    }
}
