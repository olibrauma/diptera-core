package com.olibrauma.dipteracore.ui.common

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.graphics.Shape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.theme.contentSurface
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * What the caller needs when building a card.
 *
 * @param raw Which page is being viewed now.
 * @param expanded Whether it is expanded.
 * @param faint The color of secondary text ([rememberFaintReadable]).
 * @param rawness How far toward raw it is (0 = summary, 1 = raw). Made from the finger position. **Read it only inside
 *   `graphicsLayer`.** Reading it outside would recompose the whole header on every swipe.
 */
@Immutable
internal class RecordCardScope(
    val raw: Boolean,
    val expanded: Boolean,
    val faint: Color,
    val rawness: () -> Float,
)

/**
 * The card for one received entry. Used for both sent data and session history.
 *
 * When collapsed, only the time and meta information ([meta]). When expanded, swipe horizontally between the summary
 * ([summary]) and the received JSON ([prettyContent]). While raw is shown, the time is the raw value too, to draw the
 * line between what was received and what is interpretation.
 *
 * @param rawTime The header while raw is shown. This is also what a long press copies.
 * @param contentKey A value identifying this entry. When it changes, the page being viewed is discarded.
 * @param onExpandedChange If null, the card cannot collapse, and neither the toggle tap area nor the chevron is shown.
 * @param summary The default page when expanded. Put the given [Modifier] directly on its root (one transparent copy
 *   is laid underneath to estimate the height).
 * @param shape The card's shape. In a list it depends on its position in the group ([androidx.compose.material3.ListItemDefaults.segmentedShapes]).
 */
@Composable
internal fun RecordCard(
    rawTime: String,
    prettyContent: String,
    contentKey: Any,
    modifier: Modifier = Modifier,
    shape: Shape = CardDefaults.shape,
    expanded: Boolean = true,
    onExpandedChange: ((Boolean) -> Unit)? = null,
    avatar: (@Composable () -> Unit)? = null,
    identity: @Composable ColumnScope.(RecordCardScope) -> Unit,
    meta: (@Composable RowScope.(RecordCardScope) -> Unit)? = null,
    summary: @Composable (Modifier) -> Unit,
) {
    // The card remembers which page. Kept on the body side, it would leave the composition and be forgotten when collapsed.
    var raw by rememberSaveable(contentKey) { mutableStateOf(false) }
    val pagerState = rememberPagerState(initialPage = LoopStart + if (raw) 1 else 0) { LoopPages }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { raw = it.isCodePage }
    }
    // The page number and fraction are used separately without adding. The page number is around a billion, so
    // converting to Float would drop the fraction.
    val rawness = {
        val offset = abs(pagerState.currentPageOffsetFraction)
        if (pagerState.currentPage.isCodePage) 1f - offset else offset
    }
    val context = LocalContext.current
    val messages = LocalMessages.current
    val haptics = LocalHapticFeedback.current
    val timeLabel = stringResource(R.string.record_copy_time)
    val faint = rememberFaintReadable(
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        background = MaterialTheme.colorScheme.contentSurface,
    )
    val toggleLabel = stringResource(if (expanded) R.string.record_collapse else R.string.record_expand)

    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.contentSurface),
        modifier = modifier.fillMaxWidth(),
    ) {
        // The whole header is the toggle tap area. Only while raw is shown, a long press copies that value.
        val copyRaw: (() -> Unit)? = if (raw) {
            {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                copyToClipboard(context, messages, timeLabel, rawTime)
            }
        } else {
            null
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (onExpandedChange != null) {
                        Modifier.combinedClickable(
                            onClickLabel = toggleLabel,
                            onClick = { onExpandedChange(!expanded) },
                            onLongClickLabel = timeLabel,
                            onLongClick = copyRaw,
                        )
                    } else {
                        Modifier
                    },
                )
                // The collapsed height matches Material's two-line list item (72dp).
                .padding(horizontal = CardPadding, vertical = HeaderVerticalPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            avatar?.let {
                it()
                Spacer(Modifier.width(AvatarGap))
            }
            Column(
                // Keep a gap from the chevron, so long meta information does not look like it touches the arrow.
                modifier = Modifier.weight(1f).padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(HeaderLineGap),
            ) {
                val scope = RecordCardScope(raw, expanded, faint, rawness)
                Column { identity(scope) }
                meta?.let { Row(Modifier.fillMaxWidth()) { it(scope) } }
            }
            if (onExpandedChange != null) ExpandChevron(expanded, toggleLabel)
        }
        val body = @Composable {
            // No divider between header and body; only spacing ([BodyGap]) separates them.
            RecordBody(prettyContent, contentKey, raw, pagerState, summary)
        }
        if (onExpandedChange != null) {
            AnimatedVisibility(visible = expanded) { body() }
        } else {
            body()
        }
    }
}

/**
 * The value that identifies a card (time, connection state). The same style as the item name of settings rows
 * (`bodyLarge`, the card's content color). Cards are list items, so they look like rows.
 */
@Composable
internal fun Headline(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * The expanded content. Cycles the summary and the received JSON with a [HorizontalPager]. With only two kinds, having
 * ends would add a rule not worth learning, so it uses a large apparent page count and assigns even pages to the
 * summary and odd pages to raw.
 *
 * The height is fixed by the summary. If the card grew and shrank when switching, the neighboring card would move
 * under the finger. An invisible summary is laid down to take the space, and JSON that overflows scrolls inside it.
 */
@Composable
private fun RecordBody(
    prettyContent: String,
    contentKey: Any,
    raw: Boolean,
    pagerState: PagerState,
    summary: @Composable (Modifier) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val toggleLabel = stringResource(if (raw) R.string.record_show_fields else R.string.record_show_json)
    Box(Modifier.fillMaxWidth()) {
        summary(Modifier.alpha(0f).then(PageInsets))
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .matchParentSize()
                // So switching is not only by finger gesture, it is also exposed to accessibility.
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction(toggleLabel) {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                            true
                        },
                    )
                },
        ) { page ->
            // Do not remove clipToBounds. A page mid-swipe would draw over the neighboring card.
            if (page.isCodePage) {
                RawPage(prettyContent, contentKey)
            } else {
                Box(Modifier.fillMaxSize().clipToBounds()) { summary(PageInsets) }
            }
        }
    }
}

/** The received JSON page. A long press anywhere on the page copies all of it. */
@Composable
private fun RawPage(prettyContent: String, contentKey: Any) {
    val context = LocalContext.current
    val messages = LocalMessages.current
    val haptics = LocalHapticFeedback.current
    val jsonLabel = stringResource(R.string.record_copy_json)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(contentKey) {
                detectTapGestures(
                    onLongPress = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        copyToClipboard(context, messages, jsonLabel, prettyContent, sensitive = true)
                    },
                )
            }
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(jsonLabel) {
                        copyToClipboard(context, messages, jsonLabel, prettyContent, sensitive = true)
                        true
                    },
                )
            },
    ) {
        // Padding goes inside the scroll frame, and the frame fills the page. Outside, JSON would be cut at top and
        // bottom; sized to the text, scrolling the right side would move the list instead of the content.
        Text(
            text = prettyContent,
            style = MonoSmall,
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .then(PageInsets),
        )
    }
}

/**
 * One piece of meta information added to the time: an icon and a short value. Meant to be placed two side by side,
 * each half; the position does not move even when empty.
 */
@Composable
internal fun CompactMeta(
    painter: Painter,
    faint: Color,
    @StringRes label: Int,
    value: String,
    wrap: Boolean,
    modifier: Modifier = Modifier,
) {
    // labelSmall is the bottom of M3's type scale. Never smaller.
    val style = MaterialTheme.typography.labelSmall
    val capHalf = with(LocalDensity.current) { style.fontSize.toPx() * CapHeightRatio / 2f }
    Row(modifier = modifier, verticalAlignment = Alignment.Top) {
        Icon(
            painter = painter,
            contentDescription = stringResource(label),
            tint = faint,
            modifier = Modifier
                // Center the icon on the cap height. The values beside it are short and have no descenders (g, y),
                // so centering on the line would sink only the icon.
                .alignBy { placeable -> (placeable.measuredHeight / 2f + capHalf).roundToInt() }
                .padding(end = 6.dp)
                .size(CompactIconSize),
        )
        Text(
            text = value,
            modifier = Modifier.alignBy(FirstBaseline),
            style = style,
            color = faint,
            maxLines = if (wrap) Int.MAX_VALUE else 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * A text color blended into the background as far as possible, stopping just before the contrast ratio drops below
 * [minRatio]. The ratio is found by binary search.
 */
@Composable
internal fun rememberFaintReadable(
    color: Color,
    background: Color,
    minRatio: Float = MinTextContrast,
): Color = remember(color, background, minRatio) {
    var readable = 0f
    var tooFaint = 1f
    repeat(FadeSteps) {
        val mid = (readable + tooFaint) / 2f
        if (contrastRatio(lerp(color, background, mid), background) >= minRatio) {
            readable = mid
        } else {
            tooFaint = mid
        }
    }
    lerp(color, background, readable)
}

/** WCAG contrast ratio. */
private fun contrastRatio(a: Color, b: Color): Float {
    val first = a.luminance()
    val second = b.luminance()
    return (max(first, second) + 0.05f) / (min(first, second) + 0.05f)
}

/** The contrast ratio small text needs (WCAG AA). */
private const val MinTextContrast = 4.5f
private const val FadeSteps = 8

/** The cap height as a fraction of the font size. Roboto's cap height (1456/2048). */
private const val CapHeightRatio = 0.711f

/** Even is summary, odd is raw. */
internal val Int.isCodePage: Boolean get() = this % 2 == 1

/** The apparent page count for cycling. The end is reached after 500 million swipes in one direction. */
internal const val LoopPages = Int.MAX_VALUE
internal const val LoopStart = LoopPages / 2 / 2 * 2

/** The card's horizontal padding. Date headings also start here to align with the card's left edge. */
internal val CardMargin = 16.dp

/** The gap between the avatar and the header. The same as Material list items' leading element. */
internal val AvatarGap = 16.dp
internal val CompactIconSize = 14.dp
internal val CardPadding = 20.dp

/** The header row's vertical padding. */
private val HeaderVerticalPadding = 12.dp

/** In the header row, the gap between the identifying value (time and so on) and the meta information. */
private val HeaderLineGap = 4.dp
internal val BodyGap = 16.dp
internal val PageInsets = Modifier.padding(
    start = CardPadding,
    top = BodyGap,
    end = CardPadding,
    bottom = CardPadding,
)
