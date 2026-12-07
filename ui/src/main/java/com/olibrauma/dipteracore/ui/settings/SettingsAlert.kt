package com.olibrauma.dipteracore.ui.settings

import com.olibrauma.dipteracore.ui.common.InlineIconSize
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.GroupCorner
import com.olibrauma.dipteracore.ui.common.CodeBlock
import com.olibrauma.dipteracore.ui.common.rememberCodeCopy
import androidx.compose.ui.res.stringResource

/**
 * A callout (colored frame) that tells something on the spot. M3 has no component for this, so it uses the same
 * [Surface] as sections with only the color changed. [tone] decides color and icon (not relying on color alone).
 *
 * @param body Left empty when the title is enough.
 * @param code A string for the user to paste into the console. Pressing the frame copies it.
 * @param copyLabel The copy icon's accessibility label.
 */
@Composable
fun SettingsAlert(
    title: String,
    tone: AlertTone,
    body: String? = null,
    code: String? = null,
    copyLabel: String? = null,
    copiedLabel: String? = null,
) {
    AlertSurface(title, tone, listOfNotNull(body?.let(::AnnotatedString)), code, copyLabel, copiedLabel)
}

/** When the body has decorations such as links. */
@Composable
fun SettingsAlert(title: String, tone: AlertTone, body: AnnotatedString) {
    SettingsAlert(title, tone, listOf(body))
}

/**
 * When the body has several paragraphs. Paragraphs are separated by [ParagraphGap] (joined by a single line break, they
 * could not be told apart from line wraps).
 */
@Composable
fun SettingsAlert(title: String, tone: AlertTone, paragraphs: List<AnnotatedString>) {
    AlertSurface(title, tone, paragraphs, code = null, copyLabel = null, copiedLabel = null)
}

/**
 * When the body cannot be written as sentences (a table, for example). [content] is drawn at the body's text size (bodySmall) and color.
 */
@Composable
fun SettingsAlert(title: String, tone: AlertTone, content: @Composable () -> Unit) {
    AlertSurface(title, tone, paragraphs = emptyList(), code = null, copyLabel = null, copiedLabel = null, content = content)
}

@Composable
private fun AlertSurface(
    title: String,
    tone: AlertTone,
    paragraphs: List<AnnotatedString>,
    code: String?,
    copyLabel: String?,
    copiedLabel: String?,
    content: (@Composable () -> Unit)? = null,
) {
    val container = tone.container()
    val onColor = tone.content()

    Surface(
        shape = RoundedCornerShape(GroupCorner),
        color = container,
        contentColor = onColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The title is right beside it, so the icon is not announced.
                Icon(
                    painter = painterResource(tone.icon),
                    contentDescription = null,
                    modifier = Modifier.size(InlineIconSize),
                )
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleSmall)
            }
            paragraphs.forEachIndexed { i, paragraph ->
                Spacer(Modifier.height(if (i == 0) 6.dp else ParagraphGap))
                Text(paragraph, style = MaterialTheme.typography.bodySmall)
            }
            if (content != null) {
                Spacer(Modifier.height(6.dp))
                ProvideTextStyle(MaterialTheme.typography.bodySmall, content)
            }

            if (code != null) {
                Spacer(Modifier.height(12.dp))
                CodeBlock(
                    code,
                    on = onColor,
                    // A fixed string to paste; it does not identify anyone.
                    copy = rememberCodeCopy(
                        label = title,
                        text = code,
                        sensitive = false,
                        copyLabel = copyLabel ?: stringResource(R.string.action_copy),
                        copiedLabel = copiedLabel ?: stringResource(R.string.copied_format, title),
                    ),
                )
            }
        }
    }
}

/** The gap between body paragraphs. Wider than line spacing (bodySmall's line height), and not narrower than the gap to the title. */
private val ParagraphGap = 8.dp

/**
 * A callout's severity. A pair of color and icon; screens placing callouts only choose this.
 *
 * @property icon Placed before the title. Not relying on color alone.
 */
enum class AlertTone(@param:DrawableRes internal val icon: Int) {
    /** A mismatch. It will not work or is risky unless fixed. Red with (!). */
    Warning(R.drawable.ic_error),

    /** Good to know. Not a warning, so not red, with (i). */
    Info(R.drawable.ic_info_fill),
}

@Composable
private fun AlertTone.container(): Color = when (this) {
    AlertTone.Warning -> MaterialTheme.colorScheme.errorContainer
    AlertTone.Info -> MaterialTheme.colorScheme.secondaryContainer
}

@Composable
private fun AlertTone.content(): Color = when (this) {
    AlertTone.Warning -> MaterialTheme.colorScheme.onErrorContainer
    AlertTone.Info -> MaterialTheme.colorScheme.onSecondaryContainer
}
