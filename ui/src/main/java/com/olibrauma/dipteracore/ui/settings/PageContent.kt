package com.olibrauma.dipteracore.ui.settings

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.olibrauma.dipteracore.ui.R
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.olibrauma.dipteracore.ui.common.ApartGap
import com.olibrauma.dipteracore.ui.common.ContinueGap
import com.olibrauma.dipteracore.ui.common.Hint
import com.olibrauma.dipteracore.ui.common.MenuAction
import com.olibrauma.dipteracore.ui.common.SplitMenuButton
import com.olibrauma.dipteracore.ui.common.SectionLabelInset
import com.olibrauma.dipteracore.ui.common.pageEntrance

/*
 * The spec for the content of one settings page. A page ([SettingsPage]) stacks stages ([stage]) from the top, and
 * lays out blocks inside each stage. Only this ([gapAbove]) decides the gaps between blocks. Screens place no Spacers
 * and add no horizontal padding ([SettingsPage] owns the sides).
 *
 * | Block                    | What it is                               | Gap above |
 * |--------------------------|------------------------------------------|-----------|
 * | [StageScope.error]       | Failure of an action (an edition screen's action and so on), with retry. Read failures are [com.olibrauma.dipteracore.ui.common.pageEmpty] | None (the callout owns the 12dp below) |
 * | [StageScope.section]     | A section, below its heading if it has one | With heading: the heading's 24dp. Without: 12dp when continuing |
 * | [StageScope.button]      | An action button (placed apart from what is read) | 24dp |
 * | [StageScope.splitButton] | A main action and a menu of alternatives  | 24dp |
 * | [StageScope.note]        | A note placed outside a section          | 8dp |
 * | [StageScope.block]       | A dedicated component that cannot be a row | Same as section |
 *
 * Many items are not stacked as stages but composed lazily as a list ([rowList]).
 */

/** The kind of block. The gap above is decided by this and the kind of the block above. Headings own the gap above themselves. */
private enum class BlockKind { Labeled, Plain, Apart, Note }

/**
 * Stacks one stage on the page. [order] is the top-down order, used for the slide-in delay. The page's first stage is
 * 0, so the page never shows nothing (the first block of stage 0 gets no gap above).
 *
 * Blocks are drawn in place, and the gaps are decided when the parent ([StageLayout]) measures. That way, when state
 * read inside changes and the lambda reruns, it simply redraws.
 *
 * @param entrance Whether it slides in. Off for long lists (later items would be delayed more).
 */
fun LazyListScope.stage(
    order: Int,
    key: Any? = null,
    entrance: Boolean = true,
    content: @Composable StageScope.() -> Unit,
) = item(key = key) {
    StageLayout(
        pageStart = order == 0,
        modifier = Modifier.fillMaxWidth().then(if (entrance) Modifier.pageEntrance(order) else Modifier),
    ) {
        StageScope.content()
    }
}

/** Rows that look like one section. Each row is composed lazily, so even many are not all composed at once. */
fun <T> LazyListScope.rowList(
    items: List<T>,
    key: (index: Int, item: T) -> Any,
    label: String? = null,
    labelKey: Any? = null,
    row: @Composable (index: Int, item: T, shapes: ListItemShapes) -> Unit,
) {
    if (label != null) item(key = labelKey) { SectionLabel(label) }
    itemsIndexed(items, key = key) { index, item ->
        Column {
            if (index > 0) Spacer(Modifier.height(ListItemDefaults.SegmentedGap))
            row(index, item, ListItemDefaults.segmentedShapes(index = index, count = items.size))
        }
    }
}

/**
 * Where a stage's content is built. Blocks stack from the top in call order.
 *
 * The functions inside start with lowercase letters. They are not screen components but building words written as
 * `stage { section { … } }`, so they read in the same order as [RowsScope]'s rows.
 */
@Suppress("ComposableNaming")
object StageScope {

    /** A section. [label] is the heading. */
    @Composable
    inline fun section(label: String? = null, rows: RowsScope.() -> Unit) {
        Section(label, RowsScope().apply(rows).rows)
    }

    /**
     * An action button. **A screen-wide button rather than a row, so it can be told apart from value rows by shape.**
     * Things that make something happen when pressed (disconnect, leave, terminate, regenerate keys, add) go here,
     * placed apart from what is read.
     *
     * @param destructive An action this device alone cannot undo. The outline and text are red (the confirmation's
     *   main button is red too; [com.olibrauma.dipteracore.ui.common.SettingsDialog]).
     * @param icon An icon before the text. Only when the icon can show what it does, like adding.
     * @param enabled Whether it can be pressed. Why not is shown in the [note] right below.
     */
    @Composable
    fun button(
        label: String,
        onClick: () -> Unit,
        destructive: Boolean = false,
        @DrawableRes icon: Int? = null,
        enabled: Boolean = true,
    ) {
        Block(BlockKind.Apart) { ActionButton(label, onClick, destructive, icon, enabled) }
    }

    /**
     * A button combining the main action and a menu of alternatives ([SplitMenuButton]). Placed like [button]. Used
     * when most people choose the main action. The main action is filled.
     */
    @Composable
    fun splitButton(
        label: String,
        onClick: () -> Unit,
        moreLabel: String,
        actions: List<MenuAction>,
        @DrawableRes icon: Int? = null,
    ) {
        Block(BlockKind.Apart) { SplitMenuButton(label, onClick, moreLabel, actions, icon = icon) }
    }

    /** A note placed outside a section. */
    @Composable
    fun note(text: String) {
        Block(BlockKind.Note) { Note(text) }
    }

    /** A component not in the spec. Only for things that cannot be rows. [label] is the heading. */
    @Composable
    fun block(label: String? = null, content: @Composable () -> Unit) {
        Block(if (label != null) BlockKind.Labeled else BlockKind.Plain) {
            if (label != null) SectionLabel(label)
            content()
        }
    }

    @PublishedApi
    @Composable
    internal fun Section(label: String?, rows: List<SettingsRow>) {
        // With no rows at all, the heading is not placed either (whether to place an empty row is decided by [RowsScope.empty]).
        if (rows.isEmpty()) return
        val kind = if (label != null) BlockKind.Labeled else BlockKind.Plain
        Block(kind) {
            if (label != null) SectionLabel(label)
            SettingsGroup(rows)
        }
    }

    /** One block. One child for [StageLayout], with its kind attached as the layoutId. */
    @Composable
    private fun Block(kind: BlockKind, content: @Composable () -> Unit) {
        Column(Modifier.layoutId(kind)) { content() }
    }
}

/** Where a section's rows are laid out. Takes the arguments of row components ([ValueRow] and so on) as is. */
class RowsScope @PublishedApi internal constructor() {
    @PublishedApi
    internal val rows = mutableListOf<SettingsRow>()

    /** [ValueRow]. */
    fun value(
        title: String,
        value: String?,
        /** Whether this is the first read in progress ([com.olibrauma.dipteracore.ui.common.isFirstRead]). False on rereads. */
        loading: Boolean = false,
        monospace: Boolean = false,
        onEdit: (() -> Unit)? = null,
        maxLines: Int = Int.MAX_VALUE,
        /** When the row is pressed (opening a detail dialog, for example). Unlike [onEdit], no pencil is shown. */
        onClick: (() -> Unit)? = null,
    ) {
        rows += valueRow(title, value, loading, monospace, onEdit, maxLines, onClick)
    }

    /**
     * [ChevronRow]. With [help], an (i) is placed left of the arrow at the row's end; pressing it shows the text in a
     * tooltip ([com.olibrauma.dipteracore.ui.common.InfoTooltip]).
     */
    fun chevron(
        title: String,
        value: String?,
        onClick: () -> Unit,
        monospace: Boolean = false,
        @DrawableRes icon: Int? = null,
        help: String? = null,
    ) {
        rows += { shapes ->
            WithHelp(title, help) { infoButton -> ChevronRow(shapes, title, value, onClick, monospace, icon, help = infoButton) }
        }
    }

    /** [switchRow]. The whole row is the press target. [subtitle], on the second line, says what toggling changes. */
    fun switch(
        title: String,
        checked: Boolean,
        onCheckedChange: (Boolean) -> Unit,
        enabled: Boolean = true,
        onLocked: (() -> Unit)? = null,
        subtitle: String? = null,
        help: String? = null,
    ) {
        rows += switchRow(title, checked, onCheckedChange, enabled, onLocked, subtitle, help)
    }

    /** [RemovableRow]. */
    fun removable(
        title: String,
        value: String?,
        onEdit: (() -> Unit)?,
        onDelete: (() -> Unit)?,
        onLocked: (() -> Unit)? = null,
        monospace: Boolean = false,
    ) {
        rows += { RemovableRow(it, title, value, onEdit, onDelete, onLocked, monospace) }
    }

    /** [EmptyRow]. For when "none" can always be shown, like values on the device. */
    fun empty(text: String) {
        rows += { EmptyRow(it, text) }
    }

    /**
     * The row for when a list checked by reading is empty. **The only way an empty list row is decided.**
     *
     * - Read and empty: [none]. Once read, the previous response stays while refreshing.
     * - Never read yet and reading: "Loading".
     * - Could not read: nothing is placed. "None" cannot be shown either, and the empty state
     *   ([com.olibrauma.dipteracore.ui.common.pageEmpty]) shows the reason.
     *
     * @param known Whether it was read and a response came.
     * @param loading Whether it is reading.
     */
    fun empty(known: Boolean, loading: Boolean, none: String) {
        when {
            known -> empty(none)
            loading -> rows += { EmptyRow(it, stringResource(R.string.state_loading)) }
        }
    }

    /** A row not in the spec. */
    fun row(row: SettingsRow) {
        rows += row
    }
}

/** Stacks a stage's blocks from the top. If [pageStart], its first block gets no gap above. */
@Composable
private fun StageLayout(pageStart: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val child = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
        val placeables = measurables.map { it.measure(child) }
        val kinds = measurables.map { it.layoutId as BlockKind }
        val gaps = kinds.mapIndexed { index, kind ->
            gapAbove(kind, first = pageStart && index == 0).roundToPx()
        }
        val height = placeables.indices.sumOf { gaps[it] + placeables[it].height }
        layout(constraints.maxWidth, height) {
            var y = 0
            placeables.forEachIndexed { index, placeable ->
                y += gaps[index]
                placeable.place(0, y)
                y += placeable.height
            }
        }
    }
}

/** The gap above a block of [kind]. [first] is whether it is the page's first block. */
private fun gapAbove(kind: BlockKind, first: Boolean): Dp = when (kind) {
    BlockKind.Labeled -> 0.dp
    BlockKind.Apart -> ApartGap
    BlockKind.Note -> NoteGap
    BlockKind.Plain -> if (first) 0.dp else ContinueGap
}

/** The gap between a section and its note. */
private val NoteGap = 8.dp

/** A section heading. */
@Composable
fun SectionLabel(
    text: String,
    /** Left padding. On pages, [SectionLabelInset] from the row's edge. Above a sheet's options, 0 (aligned with the radio button's edge). */
    inset: Dp = SectionLabelInset,
    top: Dp = ApartGap,
) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = inset, top = top, bottom = 8.dp),
    )
}

/** A note placed outside a section. */
@Composable
fun Note(text: String) = Hint(text, Modifier.padding(horizontal = 8.dp))
