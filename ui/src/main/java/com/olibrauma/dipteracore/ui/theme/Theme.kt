package com.olibrauma.dipteracore.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.olibrauma.dipteracore.ui.R
import java.util.Locale

/** The color scheme for devices that cannot build one from the wallpaper (Android 11 and earlier). */
private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFD0BCFF),
    secondary = Color(0xFFCCC2DC),
    tertiary = Color(0xFFEFB8C8),
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF6650A4),
    secondary = Color(0xFF625B71),
    tertiary = Color(0xFF7D5260),
)

/**
 * The app's color scheme. On Android 12 and later, built from the wallpaper. The Expressive theme rather than the
 * standard MaterialTheme; what changes is the motion default (MotionScheme).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DipteraTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    val language = Locale.forLanguageTag(stringResource(R.string.locale_tag)).language
    val typography = if (language in DenseLanguages) DenseTypography else Typography()
    MaterialExpressiveTheme(colorScheme = colorScheme, typography = typography, content = content)
}

/**
 * Scripts Material calls Dense (Japanese, Chinese, Korean). The characters are dense, so lines are taller than for
 * Latin. The screen language is decided by `locale_tag` (only translated languages).
 */
private val DenseLanguages = setOf("ja", "zh", "ko")

/**
 * Body text for Dense scripts. M3's defaults (for Latin; bodySmall is 12/16, 1.33x) are too tight for Japanese. M3 does
 * not publish Dense values, so this follows the older version's Dense ratios (caption 13/20, body 15/26, 1.5–1.7x).
 * Font sizes do not change.
 *
 * **Only bodyMedium and bodySmall, used for paragraphs, are widened.** bodyLarge is used only for single lines such as
 * row titles, so widening it would not improve readability and would only make custom rows (settings status rows and
 * so on) taller. Titles and labels are also single-line, so they keep the defaults.
 */
private val DenseTypography = Typography().run {
    copy(
        bodyMedium = bodyMedium.copy(lineHeight = 22.sp),
        bodySmall = bodySmall.copy(lineHeight = 20.sp),
    )
}

/** The screen background. One step darker, to lift the surface the content sits on ([contentSurface]). */
val ColorScheme.pageBackground: Color get() = surfaceContainerLow

/** The surface cards and rows sit on. Lighter than [pageBackground]. */
val ColorScheme.contentSurface: Color get() = surface

/** The record button's red. The same value as the scheme's error, but a different meaning (red for recording). */
val ColorScheme.recordRed: Color get() = error
