package com.olibrauma.dipteracore.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import com.olibrauma.dipteracore.engine.vsim.ArcProfile
import com.olibrauma.dipteracore.ui.R

/**
 * The vSIM label shown in home's heading. One line only. Until the name is known it shows the public key; once the
 * name is shown, tapping switches back to the key (to tell apart vSIMs with the same name).
 *
 * It is shown with a vertical reel ([Reel]), advancing one item when the name arrives, when tapped, and when the vSIM
 * changes.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun VsimTitle(profile: ArcProfile, modifier: Modifier = Modifier) {
    // How many items it has advanced. The position follows this with a spring.
    var reel by remember { mutableIntStateOf(0) }
    // The index of the name item. From here, every other item is a name, with keys in between.
    var nameIndex by remember { mutableIntStateOf(0) }
    /**
     * The name shown in items. Swapped here together with advancing. Looking at the profile directly would insert a
     * flicker where only the content turns into the name before advancing.
     */
    var displayedName by remember { mutableStateOf<String?>(null) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(profile.id, profile.simName) {
        // The first time, what is shown is already that, so it does not advance.
        if (first) first = false else reel++
        nameIndex = reel
        displayedName = profile.simName
    }

    // One item's height matches the name, so the tap area does not shrink while the key is shown.
    val density = LocalDensity.current
    val nameStyle = MaterialTheme.typography.titleLarge.centered()
    val rowHeight = with(density) { nameStyle.lineHeight.toDp() }
    val rowHeightPx = with(density) { rowHeight.toPx() }

    val toggleLabel = stringResource(R.string.action_toggle_vsim_title)
    // With no name yet, tapping has nothing to show.
    val toggle: Modifier = if (displayedName == null) {
        Modifier
    } else {
        Modifier
            // The ripple follows the item's shape.
            .clip(MaterialTheme.shapes.small)
            .clickable(onClickLabel = toggleLabel) { reel++ }
    }

    Reel(reel = reel, itemHeight = rowHeight, modifier = modifier.then(toggle)) { index ->
        val name = displayedName?.takeIf { (index - nameIndex) % 2 == 0 }
        if (name != null) {
            Text(
                name,
                style = nameStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            // The key is monospace and less prominent than the name.
            val key = MaterialTheme.typography.titleMedium
                .copy(fontFamily = FontFamily.Monospace).centered()
            Text(
                profile.id,
                style = key,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Centers text in the line. The line height is 1.5 times the text, the remainder split evenly above and below, without
 * trimming. By default, the skewed ascent/descent of Japanese fonts makes kana and kanji look lower than the adjacent
 * icon. All three are needed (https://developer.android.com/develop/ui/compose/text/style-paragraph).
 */
private fun TextStyle.centered(): TextStyle = copy(
    lineHeight = fontSize * 1.5f,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.None,
    ),
)
