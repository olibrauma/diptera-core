package com.olibrauma.dipteracore.ui.common

import android.text.Annotation
import android.text.Spanned
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration

/**
 * Makes words wrapped in `<annotation link="…">` in the text into links that call [onLink] when pressed. [onLink] gets
 * the `link` value. `stringResource` strips styling, so the caller reads the resource with its styling
 * (`LocalResources.current.getText`) and passes it.
 */
@Composable
internal fun linkedText(text: CharSequence, onLink: (String) -> Unit): AnnotatedString {
    val styles = TextLinkStyles(
        SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline),
    )
    return buildAnnotatedString {
        append(text.toString())
        val spanned = text as? Spanned ?: return@buildAnnotatedString
        spanned.getSpans(0, spanned.length, Annotation::class.java)
            .filter { it.key == "link" }
            .forEach { span ->
                addLink(
                    LinkAnnotation.Clickable(tag = span.value, styles = styles) { onLink(span.value) },
                    spanned.getSpanStart(span),
                    spanned.getSpanEnd(span),
                )
            }
    }
}
